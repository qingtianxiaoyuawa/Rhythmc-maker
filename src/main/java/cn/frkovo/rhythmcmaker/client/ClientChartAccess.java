package cn.frkovo.rhythmcmaker.client;

import cn.frkovo.rhythmcmaker.chart.ChartManifest;
import cn.frkovo.rhythmcmaker.chart.ChartStorage;
import cn.frkovo.rhythmcmaker.chart.EditorTrackLayout;
import cn.frkovo.rhythmcmaker.chart.Rhythmc3Exporter;
import cn.frkovo.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ClientChartAccess {
    private static ChartManifest activeChart;
    private static RegistryKey<World> activeChartWorld;
    private static MinecraftServer activeChartServer;
    private static java.nio.file.attribute.FileTime activeChartModifiedTime;
    private static long activeChartFileSize = -1L;
    private static long activeChartRefreshCheckNanos;
    private static final ExecutorService REFRESH_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "rhythmc-maker-chart-refresh");
        thread.setDaemon(true);
        return thread;
    });
    private static Future<?> refreshTask;
    private static volatile RefreshResult completedRefresh;
    private static volatile long refreshGeneration;
    private static String lastRefreshRequest;
    private static String lastRefreshError;
    private static int pendingLayoutDivisions = -1;
    private static int pendingLayoutLanes = -1;
    private static int pendingLayoutHeight = -1;
    private static long pendingLayoutExpiresAtNanos;
    private ClientChartAccess() {
    }

    static MinecraftServer server() throws IOException {
        MinecraftServer server = MinecraftClient.getInstance().getServer();
        if (server == null) {
            throw new IOException("当前版本仅支持单人制谱器世界");
        }
        return server;
    }

    static List<ChartManifest> charts() throws IOException {
        return ChartStorage.list(server());
    }

    static Path stageAudio(Path source) throws IOException {
        return ChartStorage.stageAudio(server(), source);
    }
    static Path stageAudio(MinecraftServer server, Path source) throws IOException {
        return ChartStorage.stageAudio(server, source);
    }

    static void create(ChartManifest chart, Path stagedAudio) throws IOException {
        ChartStorage.create(server(), chart, stagedAudio);
    }

    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path stagedAudio) throws IOException { return ChartStorage.importRhythmc3(server(), difficultyFile, manifestFile, stagedAudio); }
    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path layoutFile, Path stagedAudio) throws IOException {
        return ChartStorage.importRhythmc3(server(), difficultyFile, manifestFile, layoutFile, stagedAudio);
    }
    static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path layoutFile, Path stagedAudio) throws IOException {
        return ChartStorage.importRhythmc3(server, difficultyFile, manifestFile, layoutFile, stagedAudio);
    }
    static void installImportedScenes(ChartManifest chart, List<ImportedScene> scenes) throws IOException {
        ChartStorage.installImportedScenes(server(), chart, scenes.stream().map(scene -> new ChartStorage.ImportedScene(scene.schem(), scene.info(), scene.initial())).toList());
    }
    static void installImportedScenes(MinecraftServer server, ChartManifest chart, List<ImportedScene> scenes) throws IOException {
        ChartStorage.installImportedScenes(server, chart, scenes.stream().map(scene -> new ChartStorage.ImportedScene(scene.schem(), scene.info(), scene.initial())).toList());
    }
    static ChartManifest importRhythmc2(Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level) throws IOException { return ChartStorage.importRhythmc2(server(), difficultyFile, stagedAudio, bpm, difficulty, level); }
    static ChartManifest importRhythmc2(MinecraftServer server, Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level) throws IOException { return ChartStorage.importRhythmc2(server, difficultyFile, stagedAudio, bpm, difficulty, level); }
    static void installDefaultArenaScenes(MinecraftServer server, ChartManifest chart) throws IOException { cn.frkovo.rhythmcmaker.RhythmcMaker.installDefaultArenaScenes(server, chart, ChartStorage.arenaNames(chart)); }
    static boolean isChartImporting(String chartId) { return cn.frkovo.rhythmcmaker.RhythmcMaker.isChartImporting(chartId); }
    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path stagedAudio, List<ImportedScene> scenes) throws IOException {
        return importRhythmc3(difficultyFile, manifestFile, null, stagedAudio, scenes);
    }
    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path layoutFile, Path stagedAudio, List<ImportedScene> scenes) throws IOException {
        return ChartStorage.importRhythmc3(server(), difficultyFile, manifestFile, layoutFile, stagedAudio, scenes.stream().map(scene -> new ChartStorage.ImportedScene(scene.schem(), scene.info(), scene.initial())).toList());
    }
    record ImportedScene(Path schem, Path info, boolean initial) {}

    static void setActiveChart(ChartManifest chart) {
        refreshGeneration++;
        completedRefresh = null;
        lastRefreshRequest = null;
        lastRefreshError = null;
        activeChart = chart;
        activeChartWorld = null;
        activeChartModifiedTime = null;
        activeChartFileSize = -1L;
    }

    static ChartManifest activeChart() { return activeChart; }

    static void applyLocalLayout(EditorTrackLayout layout) {
        if (activeChart == null) return;
        layout.applyTo(activeChart);
        activeChart.trackLength = Math.max(8, Math.max(1, activeChart.beatCount) * activeChart.divisionsPerBeat);
        pendingLayoutDivisions = layout.divisionsPerBeat();
        pendingLayoutLanes = layout.laneCount();
        pendingLayoutHeight = layout.trackHeight();
        pendingLayoutExpiresAtNanos = System.nanoTime() + 8_000_000_000L;
        lastRefreshRequest = null;
        lastRefreshError = null;
        activeChartModifiedTime = null;
        activeChartFileSize = -1L;
        RhythmcMakerClient.requestSidebarRefresh();
    }

    static ChartManifest resolveActiveChart() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getServer() == null) return activeChart;
        synchronizeServer(client.getServer());
        try {
            var serverPlayer = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
            RegistryKey<World> worldKey = serverPlayer == null ? client.player.getEntityWorld().getRegistryKey() : serverPlayer.getEntityWorld().getRegistryKey();
            if (worldKey.equals(activeChartWorld)) return activeChart;
            if (cn.frkovo.rhythmcmaker.ChartDimensionManager.isChartWorld(worldKey)) {
                ChartManifest chart = ChartStorage.findByDimensionId(client.getServer(), worldKey.getValue().getPath());
                if (chart != null) activeChart = chart;
                activeChartWorld = worldKey;
                return chart == null ? activeChart : chart;
            }
        } catch (IOException ignored) {
        }
        return activeChart;
    }

    static ChartManifest refreshActiveChartNow() {
        ChartManifest current = resolveActiveChart();
        if (current == null) return null;
        try {
            ChartManifest inMemory = cn.frkovo.rhythmcmaker.RhythmcMaker.activeChartSnapshot(server(), current.id);
            if (inMemory != null) {
                applyPendingLayout(inMemory);
                activeChart = inMemory;
            } else {
                ChartManifest fresh = ChartStorage.find(server(), current.id);
                if (fresh != null) {
                    applyPendingLayout(fresh);
                    activeChart = fresh;
                    var attributes = ChartStorage.manifestAttributes(server(), fresh.id);
                    activeChartModifiedTime = attributes.lastModifiedTime();
                    activeChartFileSize = attributes.size();
                }
            }
        } catch (IOException ignored) {
        }
        return activeChart;
    }

    private static void applyPendingLayout(ChartManifest chart) {
        if (pendingLayoutDivisions < 1 || System.nanoTime() >= pendingLayoutExpiresAtNanos) return;
        EditorTrackLayout.of(pendingLayoutLanes, pendingLayoutDivisions, pendingLayoutHeight).applyTo(chart);
        chart.trackLength = Math.max(8, Math.max(1, chart.beatCount) * chart.divisionsPerBeat);
    }

    static boolean refreshActiveChartIfChanged() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getServer() == null) return false;
        long now = System.nanoTime();
        if (now - activeChartRefreshCheckNanos < 100_000_000L) return false;
        activeChartRefreshCheckNanos = now;
        synchronizeServer(client.getServer());
        boolean changed = applyCompletedRefresh(client.getServer());
        try {
            var serverPlayer = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
            RegistryKey<World> worldKey = serverPlayer == null ? client.player.getEntityWorld().getRegistryKey() : serverPlayer.getEntityWorld().getRegistryKey();
            if (!cn.frkovo.rhythmcmaker.ChartDimensionManager.isChartWorld(worldKey)) return changed;
            boolean sameChart = activeChart != null && worldKey.equals(activeChartWorld);
            FileTime modified = null;
            long size = -1L;
            if (sameChart) {
                var attributes = ChartStorage.manifestAttributes(client.getServer(), activeChart.id);
                modified = attributes.lastModifiedTime();
                size = attributes.size();
                if (modified.equals(activeChartModifiedTime) && size == activeChartFileSize) return changed;
            }
            String request = worldKey.getValue().getPath() + "|" + (sameChart ? activeChart.id : "") + "|" + modified + "|" + size;
            if (refreshTask == null || refreshTask.isDone()) {
                if (!request.equals(lastRefreshRequest) && !request.equals(lastRefreshError)) {
                    long generation = ++refreshGeneration;
                    lastRefreshRequest = request;
                    MinecraftServer server = client.getServer();
                    String chartId = sameChart ? activeChart.id : null;
                    FileTime requestedModified = modified;
                    long requestedSize = size;
                    refreshTask = REFRESH_EXECUTOR.submit(() -> loadRefresh(server, worldKey, chartId, requestedModified, requestedSize, generation, request));
                }
            }
            return changed;
        } catch (IOException ignored) {
            return changed;
        }
    }

    private static void loadRefresh(MinecraftServer server, RegistryKey<World> worldKey, String chartId, FileTime modified, long size, long generation, String request) {
        try {
            ChartManifest fresh = chartId == null
                    ? ChartStorage.findByDimensionId(server, worldKey.getValue().getPath())
                    : ChartStorage.find(server, chartId);
            if (fresh == null) {
                completedRefresh = new RefreshResult(generation, null, worldKey, null, -1L, request, "未找到对应谱面文件");
                return;
            }
            var attributes = ChartStorage.manifestAttributes(server, fresh.id);
            completedRefresh = new RefreshResult(generation, fresh, worldKey, attributes.lastModifiedTime(), attributes.size(), request, null);
        } catch (Exception exception) {
            String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
            completedRefresh = new RefreshResult(generation, null, worldKey, modified, size, request, message);
        }
    }

    private static boolean applyCompletedRefresh(MinecraftServer server) {
        RefreshResult result = completedRefresh;
        if (result == null || result.generation != refreshGeneration) return false;
        completedRefresh = null;
        if (result.error != null) {
            if (!result.request.equals(lastRefreshError)) {
                lastRefreshError = result.request;
                status("谱面刷新失败，请查看日志（非特殊情况请忽略这条提示）");
            }
            return false;
        }
        lastRefreshError = null;
        if (result.chart == null) return false;
        if (pendingLayoutDivisions > 0 && System.nanoTime() < pendingLayoutExpiresAtNanos
                && (result.chart.divisionsPerBeat != pendingLayoutDivisions || result.chart.laneCount != pendingLayoutLanes
                    || result.chart.trackHeight != pendingLayoutHeight)) {
            activeChartModifiedTime = null;
            activeChartFileSize = -1L;
            return true;
        }
        if (pendingLayoutDivisions > 0 && result.chart.divisionsPerBeat == pendingLayoutDivisions
                && result.chart.laneCount == pendingLayoutLanes && result.chart.trackHeight == pendingLayoutHeight) {
            pendingLayoutDivisions = -1;
            pendingLayoutLanes = -1;
            pendingLayoutHeight = -1;
            pendingLayoutExpiresAtNanos = 0L;
        } else if (pendingLayoutDivisions > 0 && System.nanoTime() >= pendingLayoutExpiresAtNanos) {
            pendingLayoutDivisions = -1;
            pendingLayoutLanes = -1;
            pendingLayoutHeight = -1;
            pendingLayoutExpiresAtNanos = 0L;
        }
        boolean changed = activeChart == null
                || !result.chart.id.equals(activeChart.id)
                || result.chart.divisionsPerBeat != activeChart.divisionsPerBeat
                || result.chart.laneCount != activeChart.laneCount
                || result.chart.trackHeight != activeChart.trackHeight
                || result.chart.trackLength != activeChart.trackLength
                || result.chart.beatCount != activeChart.beatCount;
        activeChart = result.chart;
        activeChartWorld = result.worldKey;
        activeChartModifiedTime = result.modified;
        activeChartFileSize = result.size;
        return changed;
    }

    static Path activeAudioPath() throws IOException { return ChartStorage.audioPath(server(), resolveActiveChart()); }

    private static void synchronizeServer(MinecraftServer server) {
        if (activeChartServer == server) return;
        activeChartServer = server;
        refreshGeneration++;
        completedRefresh = null;
        if (refreshTask != null) refreshTask.cancel(false);
        refreshTask = null;
        lastRefreshRequest = null;
        lastRefreshError = null;
        pendingLayoutDivisions = -1;
        pendingLayoutLanes = -1;
        pendingLayoutExpiresAtNanos = 0L;
        activeChart = null;
        activeChartWorld = null;
        activeChartModifiedTime = null;
        activeChartFileSize = -1L;
    }

    private record RefreshResult(long generation, ChartManifest chart, RegistryKey<World> worldKey,
                                 FileTime modified, long size, String request, String error) {}


    public static cn.frkovo.rhythmcmaker.config.RhythmcMakerConfig config() { return cn.frkovo.rhythmcmaker.RhythmcMaker.currentConfig(); }

    public static void saveConfig(cn.frkovo.rhythmcmaker.config.RhythmcMakerConfig config) throws IOException { cn.frkovo.rhythmcmaker.RhythmcMaker.updateConfig(server(), config); }

    static void update(ChartManifest chart) throws IOException {
        MinecraftServer server = server();
        runOnServer(server, () -> cn.frkovo.rhythmcmaker.RhythmcMaker.updateChart(server, chart));
    }
    static Path exportRhythmc3(ChartManifest chart) throws IOException {
        return Rhythmc3Exporter.export(server(), chart);
    }

    static boolean hasRhythmc3ExportWarnings(ChartManifest chart) {
        if (chart == null || chart.effects == null) return false;
        for (com.google.gson.JsonObject effect : chart.effects) if (Rhythmc3EffectCodec.containsLocalPreviewProperties(effect)) return true;
        return false;
    }

    static void delete(ChartManifest chart) throws IOException {
        MinecraftServer server = server();
        runOnServer(server, () -> {
            ChartStorage.delete(server, chart);
            cn.frkovo.rhythmcmaker.RhythmcMaker.invalidateChart(chart.id);
        });
    }

    @FunctionalInterface
    private interface ServerAction { void run() throws IOException; }

    private static void runOnServer(MinecraftServer server, ServerAction action) throws IOException {
        if (server.isOnThread()) {
            action.run();
            return;
        }
        CompletableFuture<Void> completion = new CompletableFuture<>();
        server.execute(() -> {
            try {
                action.run();
                completion.complete(null);
            } catch (Throwable exception) {
                completion.completeExceptionally(exception);
            }
        });
        try {
            completion.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("等待服务端操作被中断", exception);
        } catch (TimeoutException exception) {
            throw new IOException("服务端操作超时", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException io) throw io;
            throw new IOException("服务端操作失败", cause);
        }
    }

    static int defaultDivisionsPerBeat() {
        return cn.frkovo.rhythmcmaker.RhythmcMaker.defaultDivisionsPerBeat();
    }

    static ItemStack coverStack(String itemId) {
        if (itemId == null || itemId.isBlank()) return new ItemStack(Items.MUSIC_DISC_13);
        try {
            return new ItemStack(Registries.ITEM.get(Identifier.of(itemId)));
        } catch (RuntimeException ignored) {
            return new ItemStack(Items.MUSIC_DISC_13);
        }
    }

    static String itemName(String itemId) {
        return coverStack(itemId).getName().getString();
    }

    static String difficultyText(ChartManifest chart) {
        return chart.difficulty + "  " + String.format(Locale.ROOT, "%.1f", chart.level);
    }

    static int difficultyColor(String difficulty) {
        return switch (difficulty) {
            case "WD" -> 0x63D98A;
            case "NR" -> 0xF05B64;
            case "ED" -> 0xB77BFF;
            case "VO" -> 0xA7ADB7;
            default -> 0xFFFFFF;
        };
    }

    public static void status(String message) {
        if (containsPathInformation(message)) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) client.player.sendMessage(Text.literal(message), true);
    }

    static void statusWarning(String message) {
        if (containsPathInformation(message)) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) client.player.sendMessage(Text.literal(message).formatted(net.minecraft.util.Formatting.RED), true);
    }

    private static boolean containsPathInformation(String message) {
        if (message == null || message.isBlank()) return false;
        return message.contains("\\") || message.contains("/") || message.contains("留当前谱面");
    }
}
