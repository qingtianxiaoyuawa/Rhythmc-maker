package cn.qingtianxiaoyu.rhythmcmaker;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Function;

/** A single RMA addition with an initially empty workspace. All world writes, including
 * rollback, run on server ticks. IO workers own only files and immutable snapshots. */
final class SceneAddition {
    private static final int SIDE = SceneManifest.MAX_SIZE;
    private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
    private record Prepared(ScenePackageStorage.PackageSnapshot pack, SceneStructure structure) {}
    final ChartManifest chart;
    final CompletableFuture<String> result = new CompletableFuture<>();
    private final ServerWorld world;
    private final Path root;
    private final int center;
    private final Executor io;
    private final Function<String, BlockState> resolve;
    private final SceneArea area;
    private final BlockPos.Mutable pos = new BlockPos.Mutable();
    private CompletableFuture<Prepared> preparation;
    private Prepared prepared;
    private BlockState[] palette;
    private int cursor;
    private CompletableFuture<SceneManifest> publishing;
    private SceneManifest installed;
    private CompletableFuture<Void> saving;
    private Throwable failure;

    SceneAddition(ServerWorld world, ChartManifest chart, Path root, int center, Path file, SceneManifest original,
                  List<SceneEditStorage.Scene> scenes, Executor io, Function<String, BlockState> resolve) {
        this.world = world;
        this.chart = chart;
        this.root = root;
        this.center = center;
        this.io = io;
        this.resolve = resolve;
        area = new SceneArea(center, SceneEditStorage.SCENE_CENTER_Y, SIDE, SIDE, SIDE, true);
        Set<String> names = new HashSet<>(), ids = new HashSet<>();
        for (var scene : scenes) { names.add(scene.displayName); ids.add(scene.sceneId); }
        if (chart.arenaBindings != null) names.addAll(chart.arenaBindings.keySet());
        preparation = CompletableFuture.supplyAsync(() -> {
            try {
                var addition = SceneEditStorage.prepareAddition(file, original, names, ids);
                var size = addition.manifest().size();
                var anchor = addition.manifest().anchor();
                if (!fits(size.width(), anchor.x()) || !fits(size.height(), anchor.y()) || !fits(size.length(), anchor.z()))
                    throw new IOException("场景超出以锚点为中心的搭建范围，请调整场景锚点");
                return new Prepared(addition, SceneStructure.read(addition.structure()));
            } catch (IOException ex) { throw new CompletionException(ex); }
        }, io);
    }

    private static boolean fits(int length, int anchor) {
        return anchor <= SIDE / 2 && length - anchor <= SIDE / 2;
    }

    boolean step(boolean drain) {
        try {
            if (prepared == null) {
                if (!drain && !preparation.isDone()) return false;
                prepared = preparation.join();
                preparation = null;
                palette = prepared.structure.palette().stream().map(resolve).toArray(BlockState[]::new);
                for (int i = 0; i < palette.length; i++) {
                    if (palette[i].isAir() && !prepared.structure.palette().get(i).matches("(minecraft:)?(cave_|void_)?air"))
                        throw new IOException("当前版本无法解析场景方块 " + prepared.structure.palette().get(i));
                }
            }
            var pack = prepared.pack;
            var requested = pack.manifest();
            Path target = root.resolve(requested.id() + ".rma");
            if (publishing == null) {
                if (RhythmcMaker.isChartImportCancelled(chart.id)) throw new IOException("已取消场景导入");
                if (cursor == 0) {
                    if (!area.step(world, drain)) return false;
                    if (area.hasBlocks()) throw new IOException("场景位置已有方块，未覆盖原有搭建");
                }
                if (!write(drain)) return false;
                publishing = CompletableFuture.supplyAsync(() -> {
                    try { return ScenePackageStorage.installNew(target, pack).manifest(); }
                    catch (IOException ex) { throw new CompletionException(ex); }
                }, io);
            }
            if (installed == null) {
                if (!drain && !publishing.isDone()) return false;
                installed = publishing.join();
                if (chart.arenaBindings == null) chart.arenaBindings = new java.util.LinkedHashMap<>();
                if (chart.arenaBindings.putIfAbsent(installed.name(), installed.id()) != null)
                    throw new IOException("场景绑定已变化，请重试");
                saving = RhythmcMaker.updateChartAndWaitForPersistence(world.getServer(), chart);
            }
            if (!drain && !saving.isDone()) return false;
            saving.join();
            return true;
        } catch (IOException | RuntimeException ex) {
            failure = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
            if (installed != null) {
                chart.arenaBindings.remove(installed.name(), installed.id());
                Path file = root.resolve(installed.id() + ".rma");
                try {
                    if (installed.equals(ScenePackageStorage.overview(file).manifest())) Files.delete(file);
                } catch (IOException rollback) { failure.addSuppressed(rollback); }
            }
            try { rollback(); }
            catch (RuntimeException rollback) { failure.addSuppressed(rollback); }
            if (failure.getSuppressed().length > 0) RhythmcMaker.LOGGER.warn("场景导入回退未完成", failure);
            return true;
        }
    }

    private boolean write(boolean drain) throws IOException {
        var size = prepared.structure.size();
        int total = size.width() * size.height() * size.length();
        long deadline = System.nanoTime() + 6_000_000L;
        int changed = 0;
        while (cursor < total) {
            BlockState state = stateAt(cursor);
            if (!state.isAir()) {
                locate(cursor);
                if (!world.getBlockState(pos).isAir() || !world.setBlockState(pos, state, FLAGS))
                    throw new IOException("无法放置场景方块，原有搭建已保留");
                changed++;
            }
            cursor++;
            if (!drain && (changed >= 4096 || (cursor & 255) == 0 && System.nanoTime() >= deadline)) return false;
        }
        return true;
    }

    private void rollback() {
        while (cursor > 0) {
            BlockState state = stateAt(--cursor);
            if (state.isAir()) continue;
            locate(cursor);
            if (world.getBlockState(pos).equals(state)) world.setBlockState(pos, Blocks.AIR.getDefaultState(), FLAGS);
        }
    }

    private BlockState stateAt(int index) {
        return palette[prepared.structure.paletteIndex(index)];
    }

    private void locate(int i) {
        var size = prepared.structure.size();
        var anchor = prepared.pack.manifest().anchor();
        pos.set(center - anchor.x() + i % size.width(),
                SceneEditStorage.SCENE_CENTER_Y - anchor.y() + i / (size.width() * size.length()),
                -anchor.z() + (i / size.width()) % size.length());
    }

    void complete() {
        if (failure == null) result.complete(installed.name());
        else result.completeExceptionally(failure);
    }
}
