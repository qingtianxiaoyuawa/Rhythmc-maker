package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorStageView;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;
import imgui.ImGui;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

/** Screen-scoped B toggle. A late server reply cannot resurrect a closed editor's camera. */
final class EditorStageCamera {
    private static int serial;
    private static boolean held, outlineHeld, wanted, active;
    private static String lastDraft;
    private static long sentRevision = -1, nextUpdate, sentAt;
    private static boolean pending, editing;
    private static long interval = 33_000_000L;
    private EditorStageCamera() {}

    static boolean down(MinecraftClient mc,int key){
        return mc!=null && mc.isWindowFocused() && GLFW.glfwGetKey(mc.getWindow().getHandle(),key)==GLFW.GLFW_PRESS;
    }
    static boolean active() { return active; }
    static net.minecraft.util.math.Vec3d origin;
    static void receiveOrigin(EditorStageView.Origin point) {
        if (active && wanted && point.serial() == serial && Double.isFinite(point.x())
                && Double.isFinite(point.y()) && Double.isFinite(point.z()))
            origin = new net.minecraft.util.math.Vec3d(point.x(), point.y(), point.z());
    }
    static boolean requested() { return wanted || active; }
    static void clear() {
        origin = null;
        outlineHeld = false;
        ++serial; active = wanted = pending = editing = held = false;
        lastDraft = null; sentRevision = -1; nextUpdate = 0; interval = 33_000_000L;
        StageFlight.close();
    }

    static boolean control(KeyInput key) { return StageFlight.key(key); }

    /** At most one live revision in flight. Coalesce intermediate samples, never the release sample. */
    static void frame(cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectPreviewViewport view,
                      boolean locked, long revision) {
        if(held&&!down(MinecraftClient.getInstance(),GLFW.GLFW_KEY_B))held=false;
        if(outlineHeld&&!down(MinecraftClient.getInstance(),GLFW.GLFW_KEY_X))outlineHeld=false;
        if (!active || !wanted) return;
        StageFlight.frame(view,locked,revision);
        cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay.getInstance().renderGuide(view);
        boolean continuous = ImGui.isMouseDown(0) || ImGui.getIO().getWantTextInput();
        boolean finished = editing && !continuous;
        editing = continuous;
        if (finished) nextUpdate = 0;
        if (pending || revision == sentRevision || locked) return;
        long now = System.nanoTime();
        if (now < nextUpdate && (continuous || lastDraft==null)) return;
        nextUpdate = now + interval;
        if (!request(true,true)) {
            lastDraft=null;
            nextUpdate=now+500_000_000L;
        }
    }
    static void release(int key) {
        if (key == GLFW.GLFW_KEY_B) held = false;
        if (key == GLFW.GLFW_KEY_X) outlineHeld = false;
    }

    static boolean press(KeyInput key, boolean locked) {
        if (active && (TrackGuideRenderer.shortcut(key)||TrackGuideRenderer.pathShortcut(key))) {
            if (outlineHeld) return true;
            outlineHeld = true;
            var player = MinecraftClient.getInstance().player;
            if (!locked && player != null && ImGuiRuntime.isInitialized() && !ImGui.getIO().getWantTextInput()
                    && (!ImGui.isMouseDown(0) || StageFlight.captured()))
                if(TrackGuideRenderer.pathShortcut(key))TrackGuideRenderer.togglePath(true);
                else TrackGuideRenderer.toggle(true);
            return true;
        }
        if (key.key() != GLFW.GLFW_KEY_B || (key.modifiers() & GLFW.GLFW_MOD_CONTROL)!=0) return false;
        if (held) return true;
        held = true;
        if (locked || (key.modifiers() & (GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0
                || !ImGuiRuntime.isInitialized() || ImGui.getIO().getWantTextInput() || ImGui.isMouseDown(0) && !StageFlight.captured()) return true;
        request(!wanted, false);
        return true;
    }

    static boolean beforePlay() { return !wanted || request(true, true); }

    private static boolean request(boolean stage, boolean onlyIfChanged) {
        var client = MinecraftClient.getInstance();
        var screen = client.currentScreen;
        boolean track = screen instanceof TrackEditorScreen;
        if (!track && !(screen instanceof EffectTrackScreen)) return false;
        var chart = ClientChartAccess.resolveActiveChart();
        if (chart == null || !ClientPlayNetworking.canSend(EditorStageView.Request.ID)) {
            message("播放区域预览不可用，请检查谱面和服务端版本"); return false;
        }
        try {
            long revision = track ? ((TrackEditorScreen)screen).stageRevision() : ((EffectTrackScreen)screen).stageRevision();
            if (onlyIfChanged && revision == sentRevision && pending) return true;
            String draft = !stage ? "" : track ? ((TrackEditorScreen) screen).stageDraft() : ((EffectTrackScreen) screen).stageDraft();
            if (onlyIfChanged && draft.equals(lastDraft)) { sentRevision = revision; return true; }
            if (draft.length() > TrackEditorPackets.MAX_DOCUMENT) throw new IllegalArgumentException("草稿过大，请先保存再预览");
            if (!RhythmcMakerClient.isEffectEditorPreviewPrepared()) RhythmcMakerClient.prepareEffectEditorPreview();
            if (!RhythmcMakerClient.isEffectEditorPreviewPrepared()) return false;
            if (!onlyIfChanged) RhythmcMakerClient.flushEffectEditorPreviewSeek();
            if (!stage) StageFlight.close();
            ClientPlayNetworking.send(new EditorStageView.Request(chart.id, ++serial, stage, track,
                    track && TrackEditorClient.state != null ? TrackEditorClient.state.revision() : -1,
                    RhythmcMakerClient.effectEditorCurrentBeat(), RhythmcMakerClient.stageAudioRunning(),
                    RhythmcMakerClient.getPlaybackPitchPercent() / 100.0, draft));
            sentRevision = revision;
            // A quick exit and re-entry can precede both replies. Do not reuse the old world origin.
            if (!stage) origin = null;
            wanted = stage; lastDraft = stage ? draft : null;
            pending = true; sentAt = System.nanoTime();
            return true;
        } catch (RuntimeException e) {
            message(e.getMessage() == null ? "无法预览当前草稿" : e.getMessage()); return false;
        }
    }

    static void receive(MinecraftClient client, EditorStageView.State reply) {
        if (reply.serial() != serial || !TrackEditorClient.matches(client, reply.chart()) || !RhythmcMakerClient.isEffectEditorPreviewPrepared()) return;
        boolean refreshing = active && wanted && reply.stage();
        pending = false;
        if (refreshing) interval = Math.clamp((System.nanoTime()-sentAt)/2, 33_000_000L, 160_000_000L);
        boolean lostSession = active && wanted && !reply.stage();
        active = wanted = reply.stage();
        if (lostSession) {
            RhythmcMakerClient.stopEffectEditorPreview();
            RhythmcMakerClient.prepareEffectEditorPreview();
        }
        if (!active) { origin = null; StageFlight.close(); }
        if (!active || !reply.error().isEmpty()) {
            lastDraft = null;
            sentRevision = -1;
            nextUpdate = System.nanoTime()+500_000_000L;
        }
        if (refreshing && reply.error().isEmpty()) return;
        message(!reply.error().isEmpty() ? reply.error() : active ? "播放区域视角 · 再按 B 返回编辑视角" : "已返回编辑视角");
    }

    private static void message(String text) {
        var screen = MinecraftClient.getInstance().currentScreen;
        if (screen instanceof TrackEditorScreen track) track.stageMessage(text);
        else if (screen instanceof EffectTrackScreen fx) fx.stageMessage(text);
    }
}
