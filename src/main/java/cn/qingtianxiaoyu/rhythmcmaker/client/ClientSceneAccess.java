package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.MinecraftServer;
import net.minecraft.registry.Registries;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class ClientSceneAccess {
    private ClientSceneAccess() {}
    private static MinecraftServer server() throws IOException {
        MinecraftServer server = MinecraftClient.getInstance().getServer();
        if (server == null) throw new IOException("当前版本仅支持单人制谱器世界");
        return server;
    }
    static List<SceneEditStorage.Scene> list() throws IOException { return onServer(() -> RhythmcMaker.sceneEditors(server(), chartId())); }
    public static List<String> savedSceneNames() throws IOException {
        return list().stream().filter(scene -> scene.saved && scene.name != null && !scene.name.isBlank())
                .map(scene -> scene.name).distinct().toList();
    }
    public static List<SceneEditStorage.Scene> savedScenes() throws IOException {
        return list().stream().filter(scene -> scene.saved && scene.name != null && !scene.name.isBlank()).toList();
    }
    static SceneEditStorage.Scene create() throws IOException {
        var player = MinecraftClient.getInstance().player;
        String icon = player == null || player.getMainHandStack().isEmpty() ? null : Registries.ITEM.getId(player.getMainHandStack().getItem()).toString();
        java.util.UUID playerId = player == null ? null : player.getUuid();
        return onServer(() -> RhythmcMaker.createSceneEditor(server(), chartId(), icon, playerId));
    }
    static void save(SceneEditStorage.Scene scene) throws IOException { onServer(() -> { RhythmcMaker.saveSceneEditor(server(), chartId(), scene); return null; }); }
    static void restoreDraft(String sceneId) throws IOException { onServer(() -> { SceneEditStorage.restoreDraft(server(), chartId(), sceneId); return null; }); }
    static void discardDraft(String sceneId) throws IOException { onServer(() -> { SceneEditStorage.discardDraft(server(), chartId(), sceneId); return null; }); }
    static void reset(int index) { RhythmcMakerClient.sendChartCommand("rhythmc_scene_reset " + index); }
    static void teleport(int index) { RhythmcMakerClient.sendChartCommand("rhythmc_scene_editor " + index); }
    static void status(String message) { ClientChartAccess.status(message); }
    static boolean operationBusy() {
        var player = MinecraftClient.getInstance().player;
        return player != null && RhythmcMaker.isEditorOperationBusy(player.getUuid());
    }
    static String operationStatus() {
        var player = MinecraftClient.getInstance().player;
        return player == null ? null : RhythmcMaker.sceneOperationStatus(player.getUuid());
    }
    static String consumeOperationNotice() {
        var player = MinecraftClient.getInstance().player;
        return player == null ? null : RhythmcMaker.consumeSceneOperationNotice(player.getUuid());
    }
    static RhythmcMaker.EditorOperationProgress editorOperationProgress() {
        var player = MinecraftClient.getInstance().player;
        return player == null ? null : RhythmcMaker.editorOperationProgress(player.getUuid());
    }

    static void listAsync(Consumer<List<SceneEditStorage.Scene>> success, Consumer<String> failure) {
        runSceneTask((server, chart) -> RhythmcMaker.sceneEditors(server, chart), success, failure);
    }

    static void saveAsync(SceneEditStorage.Scene scene, Runnable success, Consumer<String> failure) {
        runSceneTask((server, chart) -> { RhythmcMaker.saveSceneEditor(server, chart, scene); return null; }, ignored -> success.run(), failure);
    }

    static void createAsync(Consumer<SceneEditStorage.Scene> success, Consumer<String> failure) {
        createAsync(null, success, failure);
    }

    static void createAsync(SceneEditStorage.Scene template, Consumer<SceneEditStorage.Scene> success,
                            Consumer<String> failure) {
        var player = MinecraftClient.getInstance().player;
        String icon = template != null && template.icon != null && !template.icon.isBlank() ? template.icon
                : player == null || player.getMainHandStack().isEmpty() ? null
                : Registries.ITEM.getId(player.getMainHandStack().getItem()).toString();
        java.util.UUID playerId = player == null ? null : player.getUuid();
        runSceneTask((server, chart) -> RhythmcMaker.createSceneEditor(server, chart, template, icon, playerId),
                success, failure);
    }

    static void importAsync(java.nio.file.Path source, Consumer<String> success, Consumer<String> failure) {
        MinecraftClient client = MinecraftClient.getInstance();
        MinecraftServer server;
        String chart;
        java.nio.file.Path root;
        try { server = server(); chart = chartId(); root = SceneEditStorage.sceneRoot(server, chart); }
        catch (IOException exception) { failure.accept(exception.getMessage()); return; }
        Thread.ofPlatform().daemon().name("rhythmc-scene-import").start(() -> {
            try {
                SceneEditStorage.importPackageAt(root, source);
                client.execute(() -> success.accept("场景已导入"));
            } catch (IOException | RuntimeException exception) {
                client.execute(() -> failure.accept(exception.getMessage()));
            }
        });
    }

    static void exportAsync(String sceneId, java.nio.file.Path target, Consumer<String> success, Consumer<String> failure) {
        MinecraftClient client = MinecraftClient.getInstance();
        java.nio.file.Path root;
        try { root = SceneEditStorage.sceneRoot(server(), chartId()); }
        catch (IOException exception) { failure.accept(exception.getMessage()); return; }
        Thread.ofPlatform().daemon().name("rhythmc-scene-export").start(() -> {
            try {
                SceneEditStorage.exportPackageAt(root, sceneId, target);
                client.execute(() -> success.accept("场景已导出"));
            } catch (IOException | RuntimeException exception) {
                client.execute(() -> failure.accept(exception.getMessage()));
            }
        });
    }

    static void copyAsync(String sceneId, Consumer<String> success, Consumer<String> failure) {
        runSceneTask((server, chart) -> RhythmcMaker.copySceneEditor(server, chart, sceneId),
                copied -> success.accept("已复制场景：" + copied.displayName), failure);
    }

    static void deleteAsync(int sceneIndex, Consumer<String> success, Consumer<String> failure) {
        runSceneTask((server, chart) -> {
            RhythmcMaker.deleteSceneEditorFromClient(server, chart, sceneIndex);
            return "场景已删除";
        }, success, failure);
    }

    static void delete(int sceneIndex) {
        deleteAsync(sceneIndex, message -> HudEventOverlay.getInstance().showToast("删除场景", message),
                error -> status("删除失败：" + error));
    }

    static void setInitialSceneAsync(String sceneId, boolean enabled, Runnable success, Consumer<String> failure) {
        runSceneTask((server, chart) -> RhythmcMaker.setInitialSceneFromClient(server, chart, sceneId, enabled),
                completion -> completion.whenComplete((ignored, error) -> MinecraftClient.getInstance().execute(() -> {
                    if (error == null) success.run(); else failure.accept(error.getMessage());
                })), failure);
    }

    static void loadPreviewAsync(String sceneId, java.util.function.Consumer<byte[]> success) {
        MinecraftClient client = MinecraftClient.getInstance();
        java.nio.file.Path root;
        try { root = SceneEditStorage.sceneRoot(server(), chartId()); } catch (IOException exception) { return; }
        Thread.ofPlatform().daemon().name("rhythmc-scene-preview-read").start(() -> {
            try { byte[] preview = SceneEditStorage.readPreview(root, sceneId); client.execute(() -> success.accept(preview)); } catch (IOException ignored) { client.execute(() -> success.accept(null)); }
        });
    }

    static void loadStructureAsync(String sceneId, java.util.function.Consumer<byte[]> success,
                                   java.util.function.Consumer<String> failure) {
        MinecraftClient client = MinecraftClient.getInstance();
        java.nio.file.Path root;
        try {
            root = SceneEditStorage.sceneRoot(server(), chartId());
        } catch (IOException exception) {
            failure.accept(exception.getMessage());
            return;
        }
        Thread.ofPlatform().daemon().name("rhythmc-scene-thumb-source").start(() -> {
            try {
                byte[] structure = SceneEditStorage.packageStructure(root, sceneId);
                client.execute(() -> success.accept(structure));
            } catch (IOException | RuntimeException exception) {
                client.execute(() -> failure.accept(exception.getMessage()));
            }
        });
    }

    static void savePreviewAsync(String sceneId, byte[] preview, java.util.function.Consumer<String> success, java.util.function.Consumer<String> failure) {
        MinecraftClient client = MinecraftClient.getInstance();
        java.nio.file.Path root;
        try { root = SceneEditStorage.sceneRoot(server(), chartId()); } catch (IOException exception) { failure.accept(exception.getMessage()); return; }
        Thread.ofPlatform().daemon().name("rhythmc-scene-preview").start(() -> {
            try {
                SceneEditStorage.savePreview(root, sceneId, preview);
                client.execute(() -> {
                    ScenePreviewTextures.invalidate(sceneId);
                    success.accept("场景缩略图已保存");
                });
            } catch (IOException | RuntimeException exception) {
                client.execute(() -> failure.accept(exception.getMessage()));
            }
        });
    }

    private static <T> void runSceneTask(SceneTask<T> task, Consumer<T> success, Consumer<String> failure) {
        MinecraftClient client = MinecraftClient.getInstance();
        MinecraftServer server;
        String chart;
        try { server = server(); chart = chartId(); }
        catch (IOException exception) { failure.accept(exception.getMessage()); return; }
        MinecraftServer targetServer = server;
        String targetChart = chart;
        server.execute(() -> {
            try {
                T result = task.call(targetServer, targetChart);
                client.execute(() -> success.accept(result));
            } catch (Exception exception) {
                client.execute(() -> failure.accept(exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage()));
            }
        });
    }

    @FunctionalInterface
    private interface SceneTask<T> {
        T call(MinecraftServer server, String chart) throws Exception;
    }
    private static String chartId() throws IOException {
        var chart = ClientChartAccess.resolveActiveChart();
        if (chart == null || chart.id == null || chart.id.isBlank()) throw new IOException("请先进入谱面维度");
        return chart.id;
    }
    private static <T> T onServer(java.util.concurrent.Callable<T> action) throws IOException {
        MinecraftServer server = server();
        if (server.isOnThread()) {
            try { return action.call(); }
            catch (IOException exception) { throw exception; }
            catch (Exception exception) { throw new IOException("场景服务端操作失败", exception); }
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        server.execute(() -> {
            try { future.complete(action.call()); }
            catch (Throwable failure) { future.completeExceptionally(failure); }
        });
        try { return future.join(); }
        catch (java.util.concurrent.CompletionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException io) throw io;
            throw new IOException("场景服务端操作失败", cause);
        }
    }
}
