package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartBackupStorage;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartStorage;
import cn.qingtianxiaoyu.rhythmcmaker.chart.Rhythmc3Files;
import cn.qingtianxiaoyu.rhythmcmaker.chart.Rhythmc3Exporter;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditingSnapshot;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartCreationProgress;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartImportProgress;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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
    private static final ExecutorService IMPORT_EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "rhythmc-maker-chart-io");
        thread.setDaemon(true);
        return thread;
    });
    private static final ScheduledExecutorService IMPORT_TIMEOUT_EXECUTOR = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "rhythmc-maker-import-timeout");
        thread.setDaemon(true);
        return thread;
    });
    private static final long IMPORT_TIMEOUT_SECONDS = 15L;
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

    static ChartManifest duplicate(ChartManifest chart) throws IOException {
        return ChartStorage.duplicate(server(), chart);
    }

    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path stagedAudio) throws IOException { return ChartStorage.importRhythmc3(server(), difficultyFile, manifestFile, stagedAudio); }
    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio) throws IOException {
        return ChartStorage.importRhythmc3(server(), difficultyFile, manifestFile, projectFile, stagedAudio);
    }
    static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio) throws IOException {
        return ChartStorage.importRhythmc3(server, difficultyFile, manifestFile, projectFile, stagedAudio);
    }
    static void installImportedScenes(ChartManifest chart, List<ImportedScene> scenes) throws IOException {
        ChartStorage.installImportedScenes(server(), chart, scenes.stream().map(scene -> new ChartStorage.ImportedScene(scene.rma())).toList());
    }
    static void installImportedScenes(MinecraftServer server, ChartManifest chart, List<ImportedScene> scenes) throws IOException {
        ChartStorage.installImportedScenes(server, chart, scenes.stream().map(scene -> new ChartStorage.ImportedScene(scene.rma())).toList());
    }
    static ChartManifest importRhythmc2(Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level) throws IOException { return ChartStorage.importRhythmc2(server(), difficultyFile, stagedAudio, bpm, difficulty, level); }
    static ChartManifest importRhythmc2(MinecraftServer server, Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level) throws IOException { return ChartStorage.importRhythmc2(server, difficultyFile, stagedAudio, bpm, difficulty, level); }
    static void ensureReferencedScenes(MinecraftServer server, ChartManifest chart) throws IOException { cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.ensureReferencedScenes(server, chart, ChartStorage.referencedSceneNames(chart)); }
    static boolean isChartImporting(String chartId) { return cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.isChartImporting(chartId); }
    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path stagedAudio, List<ImportedScene> scenes) throws IOException {
        return importRhythmc3(difficultyFile, manifestFile, null, stagedAudio, scenes);
    }
    static ChartManifest importRhythmc3(Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio, List<ImportedScene> scenes) throws IOException {
        return ChartStorage.importRhythmc3(server(), difficultyFile, manifestFile, projectFile, stagedAudio, scenes.stream().map(scene -> new ChartStorage.ImportedScene(scene.rma())).toList());
    }
    record ImportedScene(Path rma) {}

    static void setActiveChart(ChartManifest chart) {
        if (chart != null) synchronizeServer(MinecraftClient.getInstance().getServer());
        if (chart == null || activeChart == null || !java.util.Objects.equals(chart.id, activeChart.id)) { clearPendingLayout(); Workstation.reset(); }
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
            if (cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.isChartWorld(worldKey)) {
                // A completed chart-entry transfer already supplied a full chart. Don't parse the
                // RMCD again on the render thread, and don't reuse a menu's metadata-only row.
                if (activeChart != null && !activeChart.partialSnapshot && activeChart.id != null
                        && worldKey.equals(cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.key(activeChart.id))) {
                    activeChartWorld = worldKey;
                    return activeChart;
                }
                ChartManifest chart = ChartStorage.findByDimensionId(client.getServer(), worldKey.getValue().getPath());
                setActiveChart(chart);
                if (chart != null) activeChartWorld = worldKey;
                return chart;
            }
        } catch (IOException ignored) {
        }
        return activeChart;
    }

    static ChartStorage.MenuData chartMenuSnapshot() {
        ChartManifest current = resolveActiveChart();
        if (current == null) return null;
        try {
            var snapshot = cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.activeChartMenuData(server(), current.id);
            if (snapshot != null) {
                applyPendingLayout(snapshot.chart());
                return snapshot;
            }
        } catch (IOException ignored) {
        }
        return ChartStorage.menuData(current);
    }

    static ChartManifest refreshActiveChartNow() {
        ChartManifest current = resolveActiveChart();
        if (current == null) return null;
        try {
            ChartManifest inMemory = cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.activeChartSnapshot(server(), current.id);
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

    static void invalidateTempoRead(){
        refreshGeneration++;
        lastRefreshRequest=null;
        activeChartModifiedTime=null;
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
            if (!cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.isChartWorld(worldKey)) return changed;
            boolean sameChart = activeChart != null && worldKey.equals(activeChartWorld);
            FileTime modified = null;
            long size = -1L;
            if (sameChart) {
                var attributes = ChartStorage.manifestAttributes(client.getServer(), activeChart.id);
                modified = attributes.lastModifiedTime();
                size = attributes.size();
                if (modified.equals(activeChartModifiedTime) && size == activeChartFileSize) return changed;
            }
            String request =
                    worldKey.getValue().getPath()
                            + "|"
                            + (sameChart ? activeChart.id : "")
                            + "|"
                            + modified
                            + "|"
                            + size;
            if (refreshTask == null || refreshTask.isDone()) {
                if (!request.equals(lastRefreshRequest) && !request.equals(lastRefreshError)) {
                    long generation = ++refreshGeneration;
                    lastRefreshRequest = request;
                    Path root = ChartStorage.root(client.getServer());
                    String chartId = sameChart ? activeChart.id : null;
                    FileTime requestedModified = modified;
                    long requestedSize = size;
                    refreshTask = REFRESH_EXECUTOR.submit(() -> loadRefresh(root, worldKey, chartId, requestedModified, requestedSize, generation, request));
                }
            }
            return changed;
        } catch (IOException ignored) {
            return changed;
        }
    }

    private static void loadRefresh(Path root, RegistryKey<World> worldKey, String chartId, FileTime modified, long size, long generation, String request) {
        RefreshResult result;
        try {
            if (generation != refreshGeneration) return;
            var read = ChartStorage.readForRefresh(root, worldKey.getValue().getPath(), chartId);
            result = read == null
                    ? new RefreshResult(generation, null, worldKey, null, -1L, request, "未找到对应谱面文件")
                    : new RefreshResult(generation, read.chart(), worldKey, read.modified(), read.bytes(), request, null);
        } catch (Exception exception) {
            String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
            result = new RefreshResult(generation, null, worldKey, modified, size, request, message);
        }
        if (generation == refreshGeneration) completedRefresh = result;
    }

    private static boolean applyCompletedRefresh(MinecraftServer server) {
        RefreshResult result = completedRefresh;
        if (result == null) return false;
        completedRefresh = null;
        if (result.generation != refreshGeneration || server != activeChartServer) return false;
        lastRefreshRequest = null;
        if (result.error != null) {
            lastRefreshError = result.request;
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
        if (pendingLayoutDivisions > 0) clearPendingLayout();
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

    static Path activeAudioPath() throws IOException {
        ChartManifest chart = resolveActiveChart();
        Path transferred = RhythmcMakerClient.transferredAudio(chart);
        return transferred != null ? transferred : ChartStorage.audioPath(server(), chart);
    }

    private static void clearPendingLayout() {
        pendingLayoutDivisions = pendingLayoutLanes = pendingLayoutHeight = -1;
        pendingLayoutExpiresAtNanos = 0L;
    }

    static void disconnect() { Workstation.reset(); synchronizeServer(null); }

    private static void synchronizeServer(MinecraftServer server) {
        if (server != null && activeChartServer == server) return;
        activeChartServer = server;
        refreshGeneration++;
        completedRefresh = null;
        if (refreshTask != null) refreshTask.cancel(false);
        refreshTask = null;
        lastRefreshRequest = null;
        lastRefreshError = null;
        activeChartRefreshCheckNanos = 0L;
        clearPendingLayout();
        activeChart = null;
        activeChartWorld = null;
        activeChartModifiedTime = null;
        activeChartFileSize = -1L;
    }

    private record RefreshResult(long generation, ChartManifest chart, RegistryKey<World> worldKey,
                                 FileTime modified, long size, String request, String error) {}


    public static cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig config() { return cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.currentConfig(); }

    public static CompletableFuture<Void> saveNoteDistance(int blocks) {
        MinecraftServer server;
        try { server = server(); } catch (IOException error) { return CompletableFuture.failedFuture(error); }
        return runOnServerAsync(server, () -> {
            RhythmcMaker.editConfig(server, next -> next.noteAppearDistance =
                    cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore.clampDistance(blocks));
            return null;
        });
    }

    public static void editConfig(Consumer<cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig> change) throws IOException {
        RhythmcMaker.editConfig(server(), change);
    }

    public static void saveConfig(cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig config) throws IOException { cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.updateConfig(server(), config); }

    static CompletableFuture<Void> updateAsync(ChartManifest chart) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        ChartMetadataSnapshot snapshot = ChartMetadataSnapshot.of(chart);
        return runOnServerAsync(server, () -> {
            return cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.updateChartMetadataAndWaitForPersistence(server, snapshot.toChartManifest());
        }).thenCompose(completion -> completion);
    }

    private record ChartMetadataSnapshot(String id, String title, String artist, String charter, String alias,
                                         String description, List<String> comments, String initialTime,
                                         String initialWeather, String initialGlowColor, double bpm,
                                         List<ChartManifest.BpmEvent> bpms, long offsetMillis, String difficulty,
                                         double level, String coverItemId, String version, int selectedStartBeat, Double preciseStartBeat) {
        private static ChartMetadataSnapshot of(ChartManifest chart) {
            return new ChartMetadataSnapshot(chart.id, chart.title, chart.artist, chart.charter, chart.alias,
                    chart.description, chart.comments == null ? List.of() : new java.util.ArrayList<>(chart.comments),
                    chart.initialTime, chart.initialWeather, chart.initialGlowColor, chart.bpm,
                    chart.bpms == null ? List.of() : chart.bpms.stream().map(event -> new ChartManifest.BpmEvent(event.beat, event.bpm)).toList(), chart.offsetMillis,
                    chart.difficulty, chart.level, chart.coverItemId, chart.version, chart.selectedStartBeat, chart.preciseStartBeat);
        }

        private ChartManifest toChartManifest() {
            ChartManifest chart = new ChartManifest();
            chart.id = id; chart.title = title; chart.artist = artist; chart.charter = charter;
            chart.alias = alias; chart.description = description; chart.comments = new java.util.ArrayList<>(comments);
            chart.initialTime = initialTime; chart.initialWeather = initialWeather; chart.initialGlowColor = initialGlowColor;
            chart.bpm = bpm; chart.bpms = bpms.stream().map(event -> new ChartManifest.BpmEvent(event.beat, event.bpm)).toList();
            chart.offsetMillis = offsetMillis; chart.difficulty = difficulty; chart.level = level;
            chart.coverItemId = coverItemId; chart.version = version; chart.selectedStartBeat = selectedStartBeat; chart.preciseStartBeat = preciseStartBeat;
            return chart;
        }
    }

    static CompletableFuture<NoteEditingSnapshot.Target> noteEditingSnapshotAsync(String chartId, String noteId,
                                                                                    int x, int y, int z) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        return runOnServerAsync(server,
                () -> RhythmcMaker.activeChartNoteEditingSnapshot(server, chartId, noteId, x, y, z));
    }

    static CompletableFuture<Void> createAsync(ChartManifest chart, Path stagedAudio) {
        return createAsync(chart, stagedAudio, progress -> { }).thenApply(ignored -> null);
    }

    static CompletableFuture<ChartManifest> createAsync(ChartManifest chart, Path stagedAudio,
                                                         Consumer<ChartCreationProgress> progress) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        ChartManifest snapshot = ChartStorage.copy(chart);
        UUID playerId = MinecraftClient.getInstance().player == null ? null : MinecraftClient.getInstance().player.getUuid();
        notifyCreationProgress(progress, null, ChartCreationProgress.Stage.PREPARING, 2);
        return measureAudioDuration(stagedAudio)
                .thenCompose(duration -> {
                    notifyCreationProgress(progress, snapshot.id, ChartCreationProgress.Stage.WRITING_CHART, 45);
                    return runOnServerAsync(server, () -> {
                        ChartStorage.create(server, snapshot, stagedAudio, duration, playerId);
                        return snapshot;
                    });
                })
                .thenApply(created -> {
                    notifyCreationProgress(progress, created.id, ChartCreationProgress.Stage.INITIALIZING_SCENES, 70);
                    return created;
                });
    }

    static CompletableFuture<ChartManifest> createFromSourceAsync(ChartManifest chart, Path sourceAudio,
                                                                   Consumer<ChartCreationProgress> progress) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        notifyCreationProgress(progress, null, ChartCreationProgress.Stage.PREPARING, 2);
        return CompletableFuture.supplyAsync(() -> {
            try {
                notifyCreationProgress(progress, null, ChartCreationProgress.Stage.STAGING_AUDIO, 10);
                Path staged = ChartStorage.stageAudio(server, sourceAudio);
                notifyCreationProgress(progress, null, ChartCreationProgress.Stage.READING_AUDIO, 25);
                return staged;
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }, IMPORT_EXECUTOR).thenCompose(staged -> createAsync(chart, staged, progress));
    }
    private static Path backupDirectory() {
        return net.fabricmc.loader.api.FabricLoader.getInstance()
                .getGameDir()
                .resolve(ChartStorage.ROOT_FOLDER)
                .resolve("bak");
    }

    static CompletableFuture<ChartBackupStorage.Listing> listBackupsAsync() {
        return runBackupIo(() -> ChartBackupStorage.list(backupDirectory()));
    }

    static CompletableFuture<ChartBackupStorage.Entry> backupAsync(String chartId) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        return runOnServerAsync(server, () -> new BackupSource(ChartStorage.chartDirectoryPath(server, chartId),
                server.getSaveProperties().getLevelName(), RhythmcMaker.activeChartSnapshot(server, chartId)))
                .thenCompose(source -> runBackupIo(() -> ChartBackupStorage.create(backupDirectory(), source.directory(),
                        source.worldName(), source.snapshot())));
    }

    static CompletableFuture<Void> deleteBackupAsync(ChartBackupStorage.Entry entry) {
        return runBackupIo(() -> { ChartBackupStorage.delete(backupDirectory(), entry); return null; });
    }

    static CompletableFuture<ChartManifest> restoreBackupAsync(ChartBackupStorage.Entry entry, Consumer<ChartImportProgress> progress) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        return runOnServerAsync(server, () -> ChartStorage.root(server)).thenCompose(worldRoot -> runBackupIo(() ->
                ChartBackupStorage.restoreProject(backupDirectory(), entry, worldRoot, percent -> notifyImportProgress(progress, null,
                        percent < 88 ? ChartImportProgress.Stage.READING_CHART : ChartImportProgress.Stage.WRITING_CHART, percent))));
    }

    private static <T> CompletableFuture<T> runBackupIo(ServerSupplier<T> action) {
        return CompletableFuture.supplyAsync(() -> {
            try { return action.get(); }
            catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
        }, IMPORT_EXECUTOR);
    }

    private record BackupSource(Path directory, String worldName, ChartManifest snapshot) { }

    static CompletableFuture<ChartManifest> duplicateAsync(ChartManifest chart) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        ChartManifest snapshot = ChartStorage.copy(chart);
        return runOnServerAsync(server, () -> ChartStorage.duplicate(server, snapshot));
    }
    static CompletableFuture<Void> deleteAsync(ChartManifest chart) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        ChartManifest snapshot = ChartStorage.copy(chart);
        return runOnServerAsync(server, () -> {
            ChartStorage.delete(server, snapshot);
            cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.invalidateChart(snapshot.id);
            return null;
        });
    }
    static CompletableFuture<ChartManifest> importRhythmc2Async(Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level) {
        return importRhythmc2Async(difficultyFile, stagedAudio, bpm, difficulty, level, progress -> { });
    }

    static CompletableFuture<ChartManifest> importRhythmc2Async(Path difficultyFile, Path stagedAudio, double bpm,
                                                                 String difficulty, double level,
                                                                 Consumer<ChartImportProgress> progress) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        AtomicReference<ChartManifest> createdChart = new AtomicReference<>();
        notifyImportProgress(progress, null, ChartImportProgress.Stage.READING_AUDIO, 8);
        CompletableFuture<ChartManifest> operation = measureAudioDuration(stagedAudio)
                .thenCompose(duration -> {
                    notifyImportProgress(progress, null, ChartImportProgress.Stage.READING_CHART, 25);
                    return runOnServerAsync(server,
                            () -> ChartStorage.importRhythmc2Core(server, difficultyFile, stagedAudio, bpm, difficulty, level, duration));
                })
                .thenCompose(chart -> {
                    createdChart.set(chart);
                    notifyImportProgress(progress, chart.id, ChartImportProgress.Stage.INITIALIZING_SCENES, 55);
                    return RhythmcMaker.beginRhythmc2SceneImport(server, chart);
                });
        return withImportTimeout(operation, server, "2.0", createdChart);
    }
    private record ImportContext(Path directory, int divisions) {}
    private record PreparedImport(ChartManifest chart, Path stagedAudio) {}

    static CompletableFuture<ChartManifest> importRhythmc3Async(Rhythmc3Files files,
                                                                 Consumer<ChartImportProgress> progress) {
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return CompletableFuture.failedFuture(exception); }
        var created = new AtomicReference<ChartManifest>();
        var operation = new CompletableFuture<ChartManifest>();
        notifyImportProgress(progress, null, ChartImportProgress.Stage.READING_AUDIO, 8);
        runOnServerAsync(server, () -> new ImportContext(ChartStorage.root(server).resolve("imports"), defaultDivisionsPerBeat()))
                .thenApplyAsync(context -> {
                    try {
                        files.validate();
                        double duration = ChartStorage.audioDuration(files.audio());
                        notifyImportProgress(progress, null, ChartImportProgress.Stage.READING_CHART, 25);
                        var chart = ChartStorage.prepareRhythmc3(files, duration, context.divisions());
                        if (operation.isDone()) throw new IOException("导入已结束");
                        return new PreparedImport(chart, ChartStorage.stageAudioIn(context.directory(), files.audio()));
                    } catch (IOException exception) {
                        throw new java.util.concurrent.CompletionException(exception);
                    }
                }, IMPORT_EXECUTOR)
                .thenCompose(prepared -> runOnServerAsync(server, () -> {
                    try {
                        if (operation.isDone()) throw new IOException("导入已结束");
                        var chart = ChartStorage.installRhythmc3(server, prepared.chart(), prepared.stagedAudio(),
                                files.scenes().stream().map(ChartStorage.ImportedScene::new).toList());
                        created.set(chart);
                        if (operation.isCancelled() && created.compareAndSet(chart, null)) {
                            RhythmcMaker.cancelChartImport(server, chart.id);
                            ChartStorage.delete(server, chart);
                            RhythmcMaker.invalidateChart(chart.id);
                        }
                        if (operation.isCancelled()) throw new IOException("导入已取消");
                        notifyImportProgress(progress, chart.id, ChartImportProgress.Stage.IMPORTING_SCENES, 70);
                        return chart;
                    } finally {
                        java.nio.file.Files.deleteIfExists(prepared.stagedAudio());
                    }
                })).whenComplete((chart, failure) -> {
                    if (failure == null) operation.complete(chart);
                    else operation.completeExceptionally(failure);
                });
        return withImportTimeout(operation, server, "3.0", created);
    }

    static ChartImportProgress sceneImportProgress(String chartId) {
        return RhythmcMaker.chartSceneImportProgress(chartId);
    }

    static String sceneImportFailure(String chartId) {
        return RhythmcMaker.chartSceneImportFailure(chartId);
    }

    static String consumeSceneImportWarning(String chartId) {
        return RhythmcMaker.consumeChartImportWarning(chartId);
    }

    static void rollbackFailedImportAsync(String chartId) {
        if (chartId == null || chartId.isBlank()) return;
        MinecraftServer server;
        try { server = server(); } catch (IOException exception) { return; }
        runOnServerAsync(server, () -> {
            ChartManifest chart = ChartStorage.find(server, chartId);
            if (chart != null) {
                ChartStorage.delete(server, chart);
                RhythmcMaker.invalidateChart(chartId);
            }
            RhythmcMaker.clearChartSceneImportFailure(chartId);
            return null;
        });
    }

    private static void notifyImportProgress(Consumer<ChartImportProgress> progress, String chartId,
                                             ChartImportProgress.Stage stage, int percent) {
        ChartImportProgress snapshot = ChartImportProgress.percent(chartId, stage, percent);
        MinecraftClient.getInstance().execute(() -> progress.accept(snapshot));
    }

    private static void notifyCreationProgress(Consumer<ChartCreationProgress> progress, String chartId,
                                               ChartCreationProgress.Stage stage, int percent) {
        ChartCreationProgress snapshot = ChartCreationProgress.percent(chartId, stage, percent);
        MinecraftClient.getInstance().execute(() -> progress.accept(snapshot));
    }

    private static CompletableFuture<ChartManifest> withImportTimeout(CompletableFuture<ChartManifest> operation, MinecraftServer server, String version, AtomicReference<ChartManifest> createdChart) {
        CompletableFuture<ChartManifest> result = new CompletableFuture<>();
        AtomicBoolean timedOut = new AtomicBoolean();
        ScheduledFuture<?> timeout = IMPORT_TIMEOUT_EXECUTOR.schedule(() -> {
            if (result.completeExceptionally(new IOException(version + " 谱面导入超过 15 秒，已强制终止并回退"))) {
                timedOut.set(true);
                operation.cancel(true);
                ChartManifest chart = createdChart.getAndSet(null);
                if (chart != null) runOnServerAsync(server, () -> { RhythmcMaker.cancelChartImport(server, chart.id); ChartStorage.delete(server, chart); RhythmcMaker.invalidateChart(chart.id); return null; });
            }
        }, IMPORT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        operation.whenComplete((chart, failure) -> {
            timeout.cancel(false);
            if (timedOut.get()) return;
            if (failure != null) result.completeExceptionally(failure);
            else result.complete(chart);
        });
        return result;
    }

    private static CompletableFuture<Double> measureAudioDuration(Path audio) {
        return CompletableFuture.supplyAsync(() -> {
            try { return ChartStorage.audioDuration(audio); }
            catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
        }, IMPORT_EXECUTOR);
    }

    record ExportResult(Path folder, boolean ignoredPreviewProperties, String changes) {}

    static CompletableFuture<ExportResult> exportRhythmc3Async(
            String chartId, cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ExportOptions options, Path root,
            java.util.function.BiConsumer<String, Integer> progress) throws IOException {
        MinecraftServer server = server();
        var clientPlayer = MinecraftClient.getInstance().player;
        if (clientPlayer == null || chartId == null || chartId.isBlank())
            throw new IOException("当前没有可导出的谱面");
        UUID playerId = clientPlayer.getUuid();
        return runOnServerAsync(
                        server,
                        () -> {
                            var player = server.getPlayerManager().getPlayer(playerId);
                            if (player == null) throw new IOException("玩家已离开谱面世界");
                            if (RhythmcMaker.isEditorOperationBusy(playerId)
                                    || RhythmcMaker.isChartImporting(chartId)) {
                                throw new IOException("谱面正在同步，请稍后导出");
                            }
                            return Rhythmc3Exporter.source(server, exportSnapshot(
                                    server,
                                    chartId,
                                    RhythmcMaker.activeChart(player),
                                    player.getEntityWorld().getRegistryKey()));
                        })
                .thenApplyAsync(
                        snapshot -> {
                            try {
                                var changes = new StringBuilder();
                                Path folder = Rhythmc3Exporter.export(snapshot, progress, options, root, changes::append);
                                return new ExportResult(folder, hasRhythmc3ExportWarnings(snapshot.snapshot()), changes.toString());
                            } catch (IOException failure) {
                                throw new java.util.concurrent.CompletionException(failure);
                            }
                        },
                        IMPORT_EXECUTOR);
    }

    private static ChartManifest exportSnapshot(
            MinecraftServer server, String requestedId, String activeId, RegistryKey<World> world)
            throws IOException {
        if (!requestedId.equals(activeId)) throw new IOException("活动谱面已切换，请重新打开谱面菜单");
        if (!cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.key(requestedId).equals(world)) {
            throw new IOException("请先进入该谱面制谱维度，再进行导出");
        }
        // Never export the metadata-only projection held by ChartMenuScreen.
        ChartManifest full = RhythmcMaker.activeChartSnapshot(server, requestedId);
        if (full == null) throw new IOException("当前谱面尚未就绪，请稍后导出");
        return full;
    }

    static boolean hasRhythmc3ExportWarnings(ChartManifest chart) {
        if (chart == null || chart.effects == null) return false;
        for (com.google.gson.JsonObject effect : chart.effects) if (Rhythmc3EffectCodec.containsLocalPreviewProperties(effect)) return true;
        return false;
    }

    private static <T> CompletableFuture<T> runOnServerAsync(MinecraftServer server, ServerSupplier<T> action) {
        CompletableFuture<T> completion = new CompletableFuture<>();
        Runnable task = () -> {
            try { completion.complete(action.get()); }
            catch (Throwable exception) { completion.completeExceptionally(exception); }
        };
        if (server.isOnThread()) task.run(); else server.execute(task);
        return completion;
    }

    @FunctionalInterface
    private interface ServerSupplier<T> { T get() throws IOException; }

    static int defaultDivisionsPerBeat() {
        return cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.defaultDivisionsPerBeat();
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
        return difficultyText(chart.difficulty, chart.level);
    }

    static String difficultyText(String difficulty, double level) {
        return difficulty + "  " + String.format(Locale.ROOT, "%.1f", level);
    }

    static int difficultyColor(String difficulty) {
        return switch (difficulty) {
            case "WD" -> 0x63D98A;
            case "NR" -> 0xF05B64;
            case "ED" -> 0xB77BFF;
            case "VD" -> 0xA7ADB7;
            default -> 0xFFFFFF;
        };
    }

    public static void status(String message) {
        HudEventOverlay.getInstance().notifySaveStatus(message);
        if (containsPathInformation(message)) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null && isFailureStatus(message)) client.player.sendMessage(Text.literal(message), false);
    }

    private static boolean isFailureStatus(String message) {
        return message.contains("失败") || message.contains("错误") || message.contains("无效")
                || message.contains("无法") || message.contains("不能") || message.contains("没有")
                || message.contains("必须") || message.contains("取消") || message.contains("稍后");
    }

    static void reportImportFailure(String message) { reportImportFailure("2.0", message); }

    static void reportImportFailure(String version, String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        String value = message == null || message.isBlank() ? "未知错误" : message;
        String[] parts = value.split("｜", -1);
        String stage = parts.length > 1 ? parts[1] : "阶段：未知";
        String reason = parts.length > 2 ? parts[2] : "原因：" + value;
        client.player.sendMessage(
                Text.literal("━━━━━━━━ " + version + " 谱面导入失败 ━━━━━━━━")
                        .formatted(Formatting.DARK_RED),
                false);
        client.player.sendMessage(Text.literal(stage).formatted(Formatting.YELLOW), false);
        client.player.sendMessage(Text.literal(reason).formatted(Formatting.RED), false);
        client.player.sendMessage(Text.literal("状态：已取消导入并完成回滚").formatted(Formatting.GRAY), false);
        client.player.sendMessage(
                Text.literal("━━━━━━━━━━━━━━━━━━━━━━━━").formatted(Formatting.DARK_RED), false);
    }

    static void statusWarning(String message) {
        if (containsPathInformation(message)) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) client.player.sendMessage(Text.literal(message).formatted(net.minecraft.util.Formatting.RED), false);
    }

    private static boolean containsPathInformation(String message) {
        if (message == null || message.isBlank()) return false;
        return message.contains("\\") || message.contains("/") || message.contains("留当前谱面");
    }
}
