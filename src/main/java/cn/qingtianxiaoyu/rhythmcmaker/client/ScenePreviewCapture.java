package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.MinecraftClient;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

final class ScenePreviewCapture {
    private static final ConcurrentLinkedQueue<String> PENDING = new ConcurrentLinkedQueue<>();
    private static final Set<String> QUEUED = ConcurrentHashMap.newKeySet();
    private static final Set<String> REQUESTED = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    private ScenePreviewCapture() {}

    static void request(String sceneId, double ignoredSceneX) {
        request(sceneId);
    }

    static void request(String sceneId) {
        if (sceneId == null || sceneId.isBlank() || !REQUESTED.add(sceneId) || !QUEUED.add(sceneId)) return;
        PENDING.offer(sceneId);
    }

    static void tick(MinecraftClient client) {
        if (BUSY.get()) return;
        String sceneId = PENDING.poll();
        if (sceneId == null) return;
        BUSY.set(true);
        ClientSceneAccess.loadStructureAsync(sceneId, structure ->
                SceneThumbRenderer.renderStructure(structure).whenComplete((png, failure) -> {
                    if (failure != null || png == null) {
                        finish(sceneId, false);
                        return;
                    }
                    ClientSceneAccess.savePreviewAsync(sceneId, png,
                            ignored -> finish(sceneId, true), error -> finish(sceneId, false));
                }), error -> finish(sceneId, false));
    }

    static void invalidate(String sceneId) {
        REQUESTED.remove(sceneId);
        QUEUED.remove(sceneId);
    }

    private static void finish(String sceneId, boolean success) {
        QUEUED.remove(sceneId);
        if (!success) REQUESTED.remove(sceneId);
        BUSY.set(false);
    }
}
