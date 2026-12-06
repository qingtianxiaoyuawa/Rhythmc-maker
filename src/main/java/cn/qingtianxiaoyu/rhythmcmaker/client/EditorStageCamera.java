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
    private static boolean held, wanted, active;
    private static String lastDraft;
    private EditorStageCamera() {}

    static boolean active() { return active; }
    static boolean requested() { return wanted || active; }
    static void clear() { ++serial; active = wanted = false; lastDraft = null; held = false; }
    static void release(int key) { if (key == GLFW.GLFW_KEY_B) held = false; }

    static boolean press(KeyInput key, boolean locked) {
        if (key.key() != GLFW.GLFW_KEY_B) return false;
        if (held) return true;
        held = true;
        if (locked || (key.modifiers() & (GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0
                || !ImGuiRuntime.isInitialized() || ImGui.getIO().getWantTextInput() || ImGui.isAnyItemActive()) return true;
        request(!wanted, false);
        return true;
    }

    static boolean beforePlay() { return !wanted || request(true, true); }

    private static boolean request(boolean stage, boolean onlyIfChanged) {
        var client = MinecraftClient.getInstance();
        var screen = client.currentScreen;
        boolean track = screen instanceof TrackEditorScreen;
        if (!track && !(screen instanceof EffectTrackScreen fx && fx.secondVersion())) return false;
        var chart = ClientChartAccess.resolveActiveChart();
        if (chart == null || !ClientPlayNetworking.canSend(EditorStageView.Request.ID)) {
            message("播放区域预览不可用，请检查谱面和服务端版本"); return false;
        }
        try {
            String draft = !stage ? "" : track ? ((TrackEditorScreen) screen).stageDraft() : ((EffectTrackScreen) screen).stageDraft();
            if (onlyIfChanged && draft.equals(lastDraft)) return true;
            if (draft.length() > TrackEditorPackets.MAX_DOCUMENT) throw new IllegalArgumentException("草稿过大，请先保存再预览");
            if (!RhythmcMakerClient.isEffectEditorPreviewPrepared()) RhythmcMakerClient.prepareEffectEditorPreview();
            if (!RhythmcMakerClient.isEffectEditorPreviewPrepared()) return false;
            RhythmcMakerClient.flushEffectEditorPreviewSeek();
            ClientPlayNetworking.send(new EditorStageView.Request(chart.id, ++serial, stage, track,
                    track && TrackEditorClient.state != null ? TrackEditorClient.state.revision() : -1,
                    RhythmcMakerClient.effectEditorCurrentBeat(), RhythmcMakerClient.stageAudioRunning(),
                    RhythmcMakerClient.getPlaybackPitchPercent() / 100.0, draft));
            wanted = stage; lastDraft = stage ? draft : null;
            return true;
        } catch (RuntimeException e) {
            message(e.getMessage() == null ? "无法预览当前草稿" : e.getMessage()); return false;
        }
    }

    static void receive(MinecraftClient client, EditorStageView.State reply) {
        if (reply.serial() != serial || !TrackEditorClient.matches(client, reply.chart()) || !RhythmcMakerClient.isEffectEditorPreviewPrepared()) return;
        boolean lostSession = active && wanted && !reply.stage();
        active = wanted = reply.stage();
        if (lostSession) {
            RhythmcMakerClient.stopEffectEditorPreview();
            RhythmcMakerClient.prepareEffectEditorPreview();
        }
        if (!active || !reply.error().isEmpty()) lastDraft = null;
        message(!reply.error().isEmpty() ? reply.error() : active ? "播放区域视角 · 再按 B 返回编辑视角" : "已返回编辑视角");
    }

    private static void message(String text) {
        var screen = MinecraftClient.getInstance().currentScreen;
        if (screen instanceof TrackEditorScreen track) track.stageMessage(text);
        else if (screen instanceof EffectTrackScreen fx) fx.stageMessage(text);
    }
}
