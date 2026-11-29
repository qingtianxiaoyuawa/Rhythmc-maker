package cn.frkovo.rhythmcmaker.client;

import cn.frkovo.rhythmcmaker.RhythmcMaker;
import cn.frkovo.rhythmcmaker.chart.ChartManifest;
import cn.frkovo.rhythmcmaker.chart.ChartTiming;
import cn.frkovo.rhythmcmaker.chart.PlaybackCoordinates;
import cn.frkovo.rhythmcmaker.client.camera.EffectEditorCameraPreferences;
import cn.frkovo.rhythmcmaker.client.camera.EffectEditorCameraState;
import cn.frkovo.rhythmcmaker.client.playback.InternalAudioEngine;
import cn.frkovo.rhythmcmaker.client.playback.AudioPlaybackTiming;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.text.Text;
import net.minecraft.item.Item;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class RhythmcMakerClient implements ClientModInitializer {
    private static KeyBinding settingsKey;
    private static KeyBinding selectPlaybackStartKey;
    private static boolean controlSpeedHandled;
    private static int selectedPlaybackBeat = 1;
    private static String selectedPlaybackChartId;
    private static final InternalAudioEngine audioEngine = new InternalAudioEngine();

    private static volatile AudioPlaybackTiming audioTiming = AudioPlaybackTiming.at(0L, 0.0, 1.0);
    private static long lastAudioSyncNanos;
    private static ChartTiming.Prepared playbackTimingProfile;
    private static boolean playbackStopRequested;
    private static double playbackStartSeconds;
    private static boolean audioAttempted;
    private static int playbackAudioDelayTicks;
    private static int playbackToggleCooldownTicks;
    private static int playbackStartBeatIndex = 1;
    private static double playbackStartBeat;
    private static boolean playbackAudioRequested;
    private static boolean playbackSessionActive;
    private static boolean playbackPaused;
    private static String pendingPlaybackCommand;
    private static String preloadedAudioChartId;
    private static long audioLoadRequest;
    private static String playbackMode = "formal";
    private static boolean effectEditorPreviewPrepared;
    private static boolean effectEditorPlaybackRequested;
    private static boolean effectEditorPlaybackPaused;
    private static boolean effectEditorCameraLocked;
    private static double effectEditorPlayheadBeat;
    private static boolean pendingEffectEditorSeek;
    private static float effectEditorFov = -1.0f;
    private static double effectEditorCameraX;
    private static double effectEditorCameraHeight = 74.0;
    private static double effectEditorCameraZOffset;
    private static final double EFFECT_EDITOR_CAMERA_MIN_HEIGHT = 72.0;
    private static final double EFFECT_EDITOR_CAMERA_MAX_HEIGHT = 90.0;
    private static final double EFFECT_EDITOR_CAMERA_DRAG_SCALE = 0.08;
    private static final long AUDIO_SYNC_INTERVAL_NANOS = 250_000_000L;
    private static Perspective effectEditorPreviousPerspective;
    private static SidebarSnapshot sidebarSnapshot;
    private static long sidebarSnapshotNanos;
    private static String sidebarSnapshotContext = "";
    private static double sidebarSnapshotIntervalSeconds = -1.0;
    private static boolean sidebarRefreshRequested = true;

    static void requestSidebarRefresh() {
        clearSidebarSnapshot();
    }

    public static void refreshEditorLayout() {
        ClientChartAccess.refreshActiveChartNow();
        requestSidebarRefresh();
        if (MinecraftClient.getInstance().currentScreen instanceof ChartMenuScreen menu) menu.refreshLayoutFields();
    }

    public static boolean interceptNoteItemDrop(net.minecraft.client.network.ClientPlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != player || client.world == null
                || !(cn.frkovo.rhythmcmaker.ChartDimensionManager.isChartWorld(client.world.getRegistryKey())
                    || client.world.getRegistryKey().equals(RhythmcMaker.CHARTER_DIMENSION))) return false;
        Item held = player.getMainHandStack().getItem();
        if (held != RhythmcMaker.HOLD_NOTE_ITEM && held != RhythmcMaker.HOLD_GROUP_NOTE_ITEM) return false;
        player.networkHandler.sendChatCommand("rhythmc_hold_toggle");
        return true;
    }

    @Override public void onInitializeClient() {
        Runtime.getRuntime().addShutdownHook(new Thread(audioEngine::close, "rhythmc-maker-audio-shutdown"));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> cn.frkovo.rhythmcmaker.client.render.ImGuiRuntime.dispose());
        WorldRenderEvents.AFTER_ENTITIES.register(RhythmcMakerClient::renderScrollPlaybackBox);
        WorldRenderEvents.AFTER_ENTITIES.register(SceneEditorGuides::render);
        var category = KeyBinding.Category.create(net.minecraft.util.Identifier.of("rhythmc_maker", "main"));
        settingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, category));
        selectPlaybackStartKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.select_playback_start", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, category));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of(RhythmcMaker.MOD_ID, "editor_sidebar"),
                (drawContext, tickCounter) -> renderEditorSidebar(drawContext));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of(RhythmcMaker.MOD_ID, "operation_progress"),
                (drawContext, tickCounter) -> renderOperationProgress(drawContext));
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!world.isClient()) return ActionResult.PASS;
            var stack = player.getStackInHand(hand);
            if (RhythmcMaker.isNoteEditTool(stack)) {
                return cn.frkovo.rhythmcmaker.ChartDimensionManager.isChartWorld(world.getRegistryKey())
                        ? ActionResult.SUCCESS : ActionResult.PASS;
            }
            Item item = stack.getItem();
            if (ClientSceneAccess.operationBusy() && isRhythmcMenuItem(item)) return ActionResult.SUCCESS;
            MinecraftClient client = MinecraftClient.getInstance();
            if (item == RhythmcMaker.START_CHART_ITEM) client.setScreen(new StartChartWorkspaceScreen());
            else if (item == RhythmcMaker.AWA_ITEM) client.setScreen(new PlaceholderScreen("awa~", "awa-menu"));
            else if (item == RhythmcMaker.SETTINGS_ITEM) client.setScreen(new SettingsScreen());
            else if (item == RhythmcMaker.CHART_MENU_ITEM) client.setScreen(new ChartMenuScreen());
            else if (item == RhythmcMaker.MORE_SETTINGS_ITEM) sendCommand(client, "rhythmc_more_options");
            else if (item == RhythmcMaker.MORE_OPTIONS_RETURN_ITEM) sendCommand(client, "rhythmc_more_return");
            else if (item == RhythmcMaker.EXPORT_ITEM) client.setScreen(new ExportChartScreen());
            else if (item == RhythmcMaker.SCENE_EDITOR_ITEM) client.setScreen(new SceneEditScreen());
            else if (item == RhythmcMaker.EFFECT_TRACK_ITEM) client.setScreen(new EffectTrackScreen());
            else if (item == RhythmcMaker.SAVE_SCENE_ITEM) sendCommand(client, "rhythmc_scene_save");
            else if (item == RhythmcMaker.PLAYBACK_PAUSE_ITEM) {
                if (!playbackSessionActive) return ActionResult.SUCCESS;
                playbackPaused = !playbackPaused;
                if (playbackPaused) {
                    audioEngine.pause();
                    playbackAudioRequested = false;
                    pendingPlaybackCommand = null;
                    sendCommand(client, "rhythmc_pause_playback_at "
                            + String.format(Locale.ROOT, "%.9f", audioEngine.seconds()));
                } else {
                    audioEngine.resume();
                    playbackAudioRequested = true;
                    audioTiming = AudioPlaybackTiming.at(0L, audioEngine.seconds(), playbackPitchRate());
                    pendingPlaybackCommand = "rhythmc_resume_playback_at";
                    lastAudioSyncNanos = 0L;
                }
                sidebarRefreshRequested = true;
                return ActionResult.SUCCESS;
            }
            else if (item == RhythmcMaker.PLAYBACK_FORWARD_ITEM || item == RhythmcMaker.PLAYBACK_REWIND_ITEM) {
                if (!playbackSessionActive) return ActionResult.SUCCESS;
                double delta = item == RhythmcMaker.PLAYBACK_FORWARD_ITEM ? 1.0 : -1.0;
                ChartManifest chart = ClientChartAccess.resolveActiveChart();
                if (chart != null && playbackTimingProfile != null) {
                    double beat = PlaybackCoordinates.beatAtSongTime(chart, playbackTimingProfile, audioEngine.seconds());
                    double targetBeat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), beat + delta));
                    double targetSeconds = PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, targetBeat);
                    boolean resumeAfterSeek = !playbackPaused;
                    audioEngine.seek(targetSeconds, resumeAfterSeek, playbackPitchRate());
                    audioTiming = AudioPlaybackTiming.at(0L, targetSeconds, playbackPitchRate());
                    lastAudioSyncNanos = 0L;
                    if (resumeAfterSeek) {
                        pendingPlaybackCommand = "rhythmc_resume_playback_at";
                        sendCommand(client, "rhythmc_pause_playback_at "
                                + String.format(Locale.ROOT, "%.9f", targetSeconds));
                    }
                    sendCommand(client, "rhythmc_set_playback_time " + String.format(Locale.ROOT, "%.9f", targetSeconds));
                    sidebarRefreshRequested = true;
                }
                return ActionResult.SUCCESS;
            }
            else if (item == RhythmcMaker.PLAY_ITEM) {
                if (client.player != null && client.player.getInventory().getStack(0).isOf(RhythmcMaker.SAVE_SCENE_ITEM)) {
                    client.player.sendMessage(Text.literal("场景搭建期间不能播放谱面"), true);
                    return ActionResult.SUCCESS;
                }
                if (isShiftPressed(client)) {
                    syncPlaybackPreference();
                    client.setScreen(new PlaybackMenuScreen());
                    return ActionResult.SUCCESS;
                }
                if (playbackToggleCooldownTicks > 0) return ActionResult.SUCCESS;
                syncPlaybackPreference();
                beginPlayback(client);
            }
            else return ActionResult.PASS;
            return ActionResult.SUCCESS;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!world.isClient()) return ActionResult.PASS;
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player != player || client.currentScreen != null || !isEditorDimension(client) || !isAltPressed(client)) return ActionResult.PASS;
            if (ClientSceneAccess.operationBusy()) return ActionResult.FAIL;
            ChartManifest chart = ClientChartAccess.resolveActiveChart();
            if (chart == null) return ActionResult.PASS;
            int divisions = Math.max(1, chart.divisionsPerBeat > 0 ? chart.divisionsPerBeat : chart.beatsPerMeasure);
            int currentBeat = Math.max(1, Math.min(Math.max(1, chart.beatCount), (int) Math.floor(Math.max(0.0, -player.getZ() - 3.0) / divisions) + 1));
            selectedPlaybackChartId = chart.id;
            selectedPlaybackBeat = currentBeat;
            sendCommand(client, "rhythmc_start_beat_set " + currentBeat);
            return ActionResult.FAIL;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ScenePreviewCapture.tick(client);
            if ((effectEditorPreviewPrepared || playbackAudioRequested) && !isEditorDimension(client)) {
                stopEffectEditorPreview();
            }
            processEffectEditorSeek(client);
            if (effectEditorPreviewPrepared) applyEffectEditorPerspective();
            if (client.player != null && client.world != null && client.world.getTime() % 5L == 0L
                    && ClientChartAccess.refreshActiveChartIfChanged()) {
                sidebarRefreshRequested = true;
                syncSelectedPlaybackBeat(ClientChartAccess.activeChart());
                if (playbackAudioRequested || audioEngine.isPlaying()) finishPlayback(client, true);
            }
            if (client.player != null && RhythmcMaker.consumeTrackSnapUndoInvalidation(client.player.getUuid())) PlaceholderScreen.invalidateTrackSnapState();
            String operationNotice = ClientSceneAccess.consumeOperationNotice();
            if (operationNotice != null) {
                ClientSceneAccess.status(operationNotice);
                if (operationNotice.startsWith("轨道吸附完成：") && client.player != null) {
                    PlaceholderScreen.setTrackSnapUndoAvailable(client.player.getUuid(), ClientChartAccess.activeChart());
                }
            }
            if (ClientSceneAccess.operationBusy() && client.currentScreen != null && isRhythmcScreen(client.currentScreen)) client.setScreen(null);
            updateEditorSidebarSnapshot(client);
            while (settingsKey.wasPressed()) if (!ClientSceneAccess.operationBusy()) client.setScreen(new SettingsScreen());
            boolean inPlaybackArea = client.player != null && isEditorDimension(client) && Math.abs(client.player.getX() - 200.5) < 2.0 && Math.abs(client.player.getY() - 66.0) < 2.0 && Math.abs(client.player.getZ() - 0.0) < 2.0;
            boolean inChartDimension = client.player != null && isEditorDimension(client);
            if (inChartDimension) preloadActiveChartAudio();
            else preloadedAudioChartId = null;
            if (playbackToggleCooldownTicks > 0) playbackToggleCooldownTicks--;
            if (inChartDimension && playbackAudioDelayTicks > 0) playbackAudioDelayTicks--;
            if (playbackAudioRequested && playbackAudioDelayTicks <= 0 && !audioAttempted) {
                if (effectEditorPreviewPrepared) startAudioAtBeat(playbackStartBeat);
                else startAudio(playbackStartBeatIndex);
            }
            Throwable audioOutputFailure = audioEngine.outputFailure();
            if (playbackAudioRequested && audioOutputFailure != null) {
                ClientChartAccess.status("音频播放失败：" + safeAudioFailure(audioOutputFailure));
                finishPlayback(client, true);
            }
            if (playbackAudioRequested && pendingPlaybackCommand != null
                    && (audioEngine.isPlaying() || audioEngine.isSettled())) {
                long now = System.nanoTime();
                double audibleSeconds = audioEngine.seconds();
                audioTiming = AudioPlaybackTiming.at(now, audibleSeconds, audioTiming.rate());
                lastAudioSyncNanos = now - AUDIO_SYNC_INTERVAL_NANOS;
                if ("rhythmc_effect_preview_resume".equals(pendingPlaybackCommand)) {
                    sendCommand(client, String.format(Locale.ROOT, "%s %.9f %.9f", pendingPlaybackCommand, audibleSeconds, audioTiming.rate()));
                } else if ("rhythmc_resume_playback_at".equals(pendingPlaybackCommand)) {
                    sendCommand(client, String.format(Locale.ROOT, "%s %.9f %.9f", pendingPlaybackCommand, audibleSeconds, audioTiming.rate()));
                } else if (pendingPlaybackCommand.startsWith("rhythmc_play_beat_sync ")) {
                    sendCommand(client, pendingPlaybackCommand + " " + String.format(Locale.ROOT, "%.9f", audibleSeconds));
                } else {
                    sendCommand(client, pendingPlaybackCommand);
                }
                pendingPlaybackCommand = null;
            }
            if (playbackAudioRequested && audioEngine.isAtEnd()) finishPlayback(client, true);
            if (playbackAudioRequested && audioTiming.started() && audioEngine.isSettled()) {
                long now = System.nanoTime();
                if (now - lastAudioSyncNanos >= AUDIO_SYNC_INTERVAL_NANOS) {
                    sendCommand(client, "rhythmc_sync_formal_playback " + String.format(Locale.ROOT, "%.6f", currentPlaybackSongTime()));
                    lastAudioSyncNanos = now;
                }
            }
            if (client.player == null || client.getWindow() == null) return;
            boolean control = GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS || GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
            int speedKey = 0;
            if (control) {
                if (GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_1) == GLFW.GLFW_PRESS) speedKey = 1;
                else if (GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_2) == GLFW.GLFW_PRESS) speedKey = 2;
                else if (GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_3) == GLFW.GLFW_PRESS) speedKey = 3;
                else if (GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_4) == GLFW.GLFW_PRESS) speedKey = 4;
            }
            if (speedKey == 0) { controlSpeedHandled = false; return; }
            if (!controlSpeedHandled) { setFlightSpeed(speedKey); controlSpeedHandled = true; }
        });
    }

    static void startConfiguredPlayback() {
        MinecraftClient client = MinecraftClient.getInstance();
        syncPlaybackPreference();
        client.setScreen(null);
        beginPlayback(client);
    }

    private static void beginPlayback(MinecraftClient client) {
        if (client.player == null) return;
        playbackToggleCooldownTicks = 6;
        boolean stopping = playbackSessionActive || playbackAudioRequested || audioEngine.isPlaying();
        if (stopping) {
            finishPlayback(client, true);
            return;
        }
        playbackAudioRequested = true;
        playbackSessionActive = true;
        playbackPaused = false;
        playbackStopRequested = false;
        audioAttempted = false;
        playbackAudioDelayTicks = 2;
        var activeChart = ClientChartAccess.resolveActiveChart();
        syncSelectedPlaybackBeat(activeChart);
        int startBeat = activeChart == null ? selectedPlaybackBeat : Math.max(1, Math.min(Math.max(1, activeChart.beatCount), selectedPlaybackBeat));
        selectedPlaybackBeat = startBeat;
        playbackStartBeatIndex = startBeat;
        playbackStartBeat = activeChart == null ? 0.0 : PlaybackCoordinates.beatAtIndex(startBeat);
        playbackStartSeconds = activeChart == null ? 0.0 : PlaybackCoordinates.songTimeAtBeat(activeChart, ChartTiming.prepare(activeChart), playbackStartBeat);
        audioTiming = AudioPlaybackTiming.at(0L, playbackStartSeconds, playbackPitchRate());
        playbackTimingProfile = null;
        pendingPlaybackCommand = String.format(Locale.ROOT, "rhythmc_play_beat_sync %d %s %.9f", startBeat, playbackMode, playbackPitchRate());
        startAudio(startBeat);
    }

    static void prepareEffectEditorPreview() {
        MinecraftClient client = MinecraftClient.getInstance();
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (client.player == null || chart == null || chart.bpm <= 0) return;
        if (effectEditorPreviewPrepared) return;
        EffectEditorCameraState cameraState;
        try {
            cameraState = EffectEditorCameraPreferences.getInstance().load();
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException("无法读取特效编辑器摄像头位置", exception);
        }
        if (playbackAudioRequested || audioEngine.isPlaying()) finishPlayback(client, true);
        syncPlaybackPreference();
        playbackMode = "scroll";
        effectEditorPreviewPrepared = true;
        effectEditorPlaybackRequested = false;
        effectEditorPlaybackPaused = false;
        effectEditorCameraLocked = true;
        effectEditorCameraX = cameraState.horizontalOffset();
        effectEditorCameraHeight = cameraState.height();
        effectEditorCameraZOffset = cameraState.timelineOffset();
        effectEditorPreviousPerspective = client.options.getPerspective();
        applyEffectEditorPerspective();
        effectEditorFov = client.options.getFov().getValue().floatValue();
        effectEditorPlayheadBeat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), effectEditorPlayheadBeat));
        playbackStartBeat = effectEditorPlayheadBeat;
        playbackTimingProfile = ChartTiming.prepare(chart);
        playbackStartSeconds = PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, playbackStartBeat);
        sendCommand(client, "rhythmc_effect_preview_prepare");
        sendCommand(client, "rhythmc_effect_preview_seek " + String.format(Locale.ROOT, "%.6f", effectEditorPlayheadBeat));
        pendingEffectEditorSeek = false;
    }

    static void toggleEffectEditorPlayback() {
        if (effectEditorPlaybackRequested && playbackAudioRequested) {
            pauseEffectEditorPlayback();
            return;
        }
        playEffectEditorPlayback();
    }

    static void playEffectEditorPlayback() {
        MinecraftClient client = MinecraftClient.getInstance();
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (client.player == null || chart == null || chart.bpm <= 0
                || effectEditorPlaybackRequested && playbackAudioRequested) return;
        if (!effectEditorPreviewPrepared) prepareEffectEditorPreview();
        flushEffectEditorPreviewSeek();
        startEffectEditorPlayback(effectEditorPlayheadBeat);
    }

    static void replayEffectEditorPlayback() {
        if (effectEditorPlaybackRequested && playbackAudioRequested) stopEffectEditorPlaybackAudio();
        seekEffectEditorPreview(0.0);
    }

    public static double getPlaybackPitchPercent() {
        return ClientChartAccess.config().playbackPitchPercent;
    }

    public static void setPlaybackPitchPercent(double percent) {
        if (!Double.isFinite(percent)) return;
        double normalizedPercent = Math.max(1.0, Math.min(1000.0, percent));
        var config = ClientChartAccess.config();
        if (Double.compare(config.playbackPitchPercent, normalizedPercent) == 0) return;

        boolean restartPlayback = effectEditorPreviewPrepared && effectEditorPlaybackRequested && playbackAudioRequested;
        double currentBeat = restartPlayback ? effectEditorCurrentBeat() : effectEditorPlayheadBeat;
        config.playbackPitchPercent = normalizedPercent;
        try {
            ClientChartAccess.saveConfig(config);
        } catch (IOException exception) {
            ClientChartAccess.status("全局音高设置保存失败");
        }
        if (restartPlayback) seekEffectEditorPreview(currentBeat);
    }

    static void pauseEffectEditorPlayback() {
        if (!effectEditorPlaybackRequested || !playbackAudioRequested) return;
        MinecraftClient client = MinecraftClient.getInstance();
        flushEffectEditorPreviewSeek();
        audioEngine.pause();
        playbackStartSeconds = audioEngine.seconds();
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart != null) effectEditorPlayheadBeat = PlaybackCoordinates.beatAtSongTime(chart, playbackTimingProfile, playbackStartSeconds);
        effectEditorPlaybackPaused = true;
        playbackAudioRequested = false;
        effectEditorPlaybackRequested = false;
        pendingPlaybackCommand = null;
        sendCommand(client, "rhythmc_effect_preview_seek " + String.format(Locale.ROOT, "%.9f", effectEditorPlayheadBeat));
    }

    private static void stopEffectEditorPlaybackAudio() {
        effectEditorPlayheadBeat = effectEditorCurrentBeat();
        stopAudio();
        effectEditorPlaybackPaused = false;
        playbackAudioRequested = false;
        effectEditorPlaybackRequested = false;
        pendingPlaybackCommand = null;
    }

    static void seekEffectEditorPreview(double beat) {
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return;
        effectEditorPlayheadBeat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), beat));
        playbackStartBeat = effectEditorPlayheadBeat;
        pendingEffectEditorSeek = true;
    }

    public static void flushEffectEditorPreviewSeek() {
        if (pendingEffectEditorSeek) processEffectEditorSeek(MinecraftClient.getInstance());
    }

    private static void processEffectEditorSeek(MinecraftClient client) {
        if (!pendingEffectEditorSeek || !effectEditorPreviewPrepared) return;
        pendingEffectEditorSeek = false;
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return;
        playbackTimingProfile = ChartTiming.prepare(chart);
        playbackStartSeconds = PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, playbackStartBeat);
        sendCommand(client, "rhythmc_effect_preview_seek " + String.format(Locale.ROOT, "%.9f", effectEditorPlayheadBeat));
        if (!effectEditorPlaybackRequested || !playbackAudioRequested) {
            if (effectEditorPlaybackPaused) audioEngine.seek(playbackStartSeconds, false, playbackPitchRate());
            return;
        }
        audioTiming = AudioPlaybackTiming.at(0L, playbackStartSeconds, playbackPitchRate());
        playbackAudioRequested = true;
        effectEditorPlaybackRequested = true;
        audioEngine.seek(playbackStartSeconds, true, playbackPitchRate());
        audioAttempted = true;
        playbackAudioDelayTicks = 0;
        pendingPlaybackCommand = "rhythmc_effect_preview_resume";
        effectEditorCameraLocked = true;
    }

    private static void startEffectEditorPlayback(double beat) {
        MinecraftClient client = MinecraftClient.getInstance();
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return;
        effectEditorPlayheadBeat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), beat));
        playbackStartBeat = effectEditorPlayheadBeat;
        playbackTimingProfile = ChartTiming.prepare(chart);
        playbackStartSeconds = PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, playbackStartBeat);
        if (effectEditorPlaybackPaused) {
            playbackStartSeconds = audioEngine.seconds();
            audioEngine.seek(playbackStartSeconds, true, playbackPitchRate());
            audioTiming = AudioPlaybackTiming.at(0L, playbackStartSeconds, playbackPitchRate());
            playbackAudioRequested = true;
            effectEditorPlaybackRequested = true;
            effectEditorPlaybackPaused = false;
            pendingPlaybackCommand = "rhythmc_effect_preview_resume";
            return;
        }
        effectEditorPlaybackPaused = false;
        playbackAudioRequested = true;
        effectEditorPlaybackRequested = true;
        effectEditorCameraLocked = true;
        playbackStopRequested = false;
        audioAttempted = false;
        playbackAudioDelayTicks = 0;
        pendingPlaybackCommand = null;
        startAudioAtBeat(effectEditorPlayheadBeat);
    }

    static void stopEffectEditorPreview() {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean previewActive = effectEditorPreviewPrepared;
        if (previewActive) {
            try {
                EffectEditorCameraPreferences.getInstance().save(new EffectEditorCameraState(
                        effectEditorCameraX, effectEditorCameraHeight, effectEditorCameraZOffset));
            } catch (java.io.IOException exception) {
                org.slf4j.LoggerFactory.getLogger("rhythmc_maker").error("无法保存特效编辑器摄像头位置", exception);
                ClientChartAccess.status("摄像头位置保存失败，请检查日志");
            }
        }
        boolean active = effectEditorPreviewPrepared || effectEditorPlaybackRequested || playbackAudioRequested || audioEngine.isPlaying();
        effectEditorPreviewPrepared = false;
        effectEditorPlaybackRequested = false;
        effectEditorPlaybackPaused = false;
        effectEditorCameraLocked = false;
        effectEditorFov = -1.0f;
        restoreEffectEditorPerspective();
        pendingPlaybackCommand = null;
        if (active) stopAudio();
        pendingEffectEditorSeek = false;
        playbackAudioRequested = false;
        if (active) sendCommand(client, previewActive ? "rhythmc_effect_preview_close" : "rhythmc_stop_playback");
    }

    private static void applyEffectEditorPerspective() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (effectEditorPreviewPrepared && client.options.getPerspective() != Perspective.FIRST_PERSON) {
            client.options.setPerspective(Perspective.FIRST_PERSON);
        }
    }

    private static void restoreEffectEditorPerspective() {
        MinecraftClient client = MinecraftClient.getInstance();
        Perspective previousPerspective = effectEditorPreviousPerspective;
        effectEditorPreviousPerspective = null;
        if (previousPerspective != null && client.options.getPerspective() != previousPerspective) {
            client.options.setPerspective(previousPerspective);
        }
    }

    public static boolean isEffectEditorCameraLocked() {
        return effectEditorPreviewPrepared && effectEditorCameraLocked;
    }

    public static Vec3d effectEditorCameraPosition() {
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return new Vec3d(effectEditorCameraX, effectEditorCameraHeight,
                PlaybackCoordinates.CHART_ORIGIN_Z + effectEditorCameraZOffset);
        double beat = effectEditorCurrentBeat();
        double z = PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        return new Vec3d(effectEditorCameraX, effectEditorCameraHeight, z + effectEditorCameraZOffset);
    }

    public static void adjustEffectEditorCamera(double mouseDeltaX, double mouseDeltaY) {
        if (!effectEditorPreviewPrepared || !Double.isFinite(mouseDeltaX) || !Double.isFinite(mouseDeltaY)) return;
        effectEditorCameraLocked = true;
        effectEditorCameraZOffset += mouseDeltaX * EFFECT_EDITOR_CAMERA_DRAG_SCALE * 0.5;
        effectEditorCameraX -= mouseDeltaY * EFFECT_EDITOR_CAMERA_DRAG_SCALE * 0.5;
    }

    public static void adjustEffectEditorCameraHeight(double wheelDelta) {
        if (!effectEditorPreviewPrepared || !Double.isFinite(wheelDelta)) return;
        effectEditorCameraLocked = true;
        effectEditorCameraHeight = Math.max(EFFECT_EDITOR_CAMERA_MIN_HEIGHT,
                Math.min(EFFECT_EDITOR_CAMERA_MAX_HEIGHT, effectEditorCameraHeight + wheelDelta));
    }

    public static float effectEditorCameraFov(float fallback) {
        return effectEditorFov > 0.0f ? effectEditorFov : fallback;
    }

    public static double effectEditorCurrentBeat() {
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null || playbackTimingProfile == null || !effectEditorPlaybackRequested || !audioTiming.started()) return effectEditorPlayheadBeat;
        double beat = PlaybackCoordinates.beatAtSongTime(chart, playbackTimingProfile, currentPlaybackSongTime());
        return Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), beat));
    }

    static double selectPlaybackSongTime(boolean audioClockStarted, boolean playbackTransportActive,
                                         double audioSeconds, double playbackStartSeconds) {
        return audioClockStarted || playbackTransportActive ? audioSeconds : playbackStartSeconds;
    }

    private static double currentPlaybackSongTime() {
        return selectPlaybackSongTime(audioTiming.started(), playbackSessionActive || playbackAudioRequested
                || playbackPaused || audioEngine.isPlaying(), audioEngine.seconds(), playbackStartSeconds);
    }

    private static double playbackPitchRate() {
        return ClientChartAccess.config().playbackPitchPercent / 100.0;
    }

    public static boolean isEffectEditorPlaybackActive() {
        return effectEditorPlaybackRequested && playbackAudioRequested && audioEngine.isPlaying();
    }

    public static boolean isEffectEditorPlaybackRequested() {
        return effectEditorPlaybackRequested && playbackAudioRequested;
    }

    public static boolean isEffectEditorPreviewPrepared() {
        return effectEditorPreviewPrepared;
    }

    private static void syncPlaybackPreference() {
        var config = ClientChartAccess.config();
        playbackMode = "scroll".equals(config.playbackMode) ? "scroll" : "formal";
    }

    private static boolean isShiftPressed(MinecraftClient client) {
        if (client.getWindow() == null) return false;
        long handle = client.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
            || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }

    static void setFlightSpeed(int multiplier) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        float value = switch (multiplier) { case 1 -> 0.05f; case 2 -> 0.075f; case 3 -> 0.1f; default -> 0.2f; };
        client.player.getAbilities().setFlySpeed(value);
        client.player.sendMessage(net.minecraft.text.Text.literal("飞行速度已设置为 " + (multiplier == 1 ? "1" : multiplier == 2 ? "1.5" : multiplier == 3 ? "2" : "4") + " 倍"), true);
    }

    private static boolean isAltPressed(MinecraftClient client) {
        if (client.getWindow() == null) return false;
        long handle = client.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
            || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS;
    }

    public static boolean consumePlaybackStartScroll(double vertical) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.currentScreen != null || selectPlaybackStartKey == null || !selectPlaybackStartKey.isPressed() || vertical == 0.0) return false;
        if (!isEditorDimension(client)) return false;
        int delta = vertical > 0.0 ? 1 : -1;
        if (client.getServer() != null) {
            var playerId = client.player.getUuid();
            client.getServer().execute(() -> RhythmcMaker.adjustStartBeatFromClient(client.getServer(), playerId, delta));
        } else {
            sendCommand(client, "rhythmc_start_beat " + delta);
        }
        var chart = ClientChartAccess.activeChart();
        if (chart != null) {
            syncSelectedPlaybackBeat(chart);
            selectedPlaybackBeat = Math.max(1, Math.min(Math.max(1, chart.beatCount), selectedPlaybackBeat + (vertical > 0.0 ? 1 : -1)));
        }
        return true;
    }

    private static void syncSelectedPlaybackBeat(ChartManifest chart) {
        if (chart == null || chart.id == null || chart.id.equals(selectedPlaybackChartId)) return;
        selectedPlaybackChartId = chart.id;
        selectedPlaybackBeat = Math.max(1, Math.min(Math.max(1, chart.beatCount), chart.selectedStartBeat));
    }
    private static void renderEditorSidebar(DrawContext drawContext) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.currentScreen != null || sidebarSnapshot == null) return;
        drawSidebar(drawContext, client, sidebarSnapshot);
    }

    private static void updateEditorSidebarSnapshot(MinecraftClient client) {
        if (client.player == null || client.currentScreen != null) {
            clearSidebarSnapshot();
            return;
        }
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        boolean playing = playbackSessionActive || playbackAudioRequested || audioEngine.isPlaying();
        String mode = playing && isEditorDimension(client) && chart != null && chart.bpm > 0 ? "playback"
                : !playing && isEditorDimension(client) && chart != null && chart.bpm > 0 ? "editor"
                : !playing && isHubDimension(client) ? "hub" : "hidden";
        if ("hidden".equals(mode)) {
            clearSidebarSnapshot();
            return;
        }
        double configuredIntervalSeconds = sidebarRefreshIntervalSeconds();
        double intervalSeconds = "playback".equals(mode) || "editor".equals(mode)
                ? 0.05 : configuredIntervalSeconds;
        String context = sidebarContext(client, chart, mode);
        long now = System.nanoTime();
        boolean contextChanged = !context.equals(sidebarSnapshotContext);
        if (contextChanged) {
            sidebarAnimationStartedNanos = now;
            sidebarAnimatedProgress = Double.NaN;
        }
        boolean intervalChanged = Double.compare(intervalSeconds, sidebarSnapshotIntervalSeconds) != 0;
        boolean due = sidebarSnapshot == null || sidebarRefreshRequested || contextChanged || intervalChanged
                || now - sidebarSnapshotNanos >= secondsToNanos(intervalSeconds);
        if (due) {
            sidebarSnapshot = switch (mode) {
                case "playback" -> playbackSidebar(chart);
                case "editor" -> editorSidebar(client, chart);
                case "hub" -> hubSidebar();
                default -> null;
            };
            sidebarSnapshotContext = context;
            sidebarSnapshotIntervalSeconds = intervalSeconds;
            sidebarSnapshotNanos = now;
            sidebarRefreshRequested = false;
        }
    }
    private static SidebarSnapshot playbackSidebar(ChartManifest chart) {
        double totalSeconds = chart.durationSeconds > 0.0 ? chart.durationSeconds : ChartTiming.beatToSeconds(chart, chart.totalBeats);
        if (!Double.isFinite(totalSeconds) || totalSeconds <= 0.0) totalSeconds = Math.max(1.0, chart.beatCount * 60.0 / chart.bpm);
        double currentSeconds = Math.max(0.0, Math.min(totalSeconds, currentPlaybackSongTime()));
        int divisions = Math.max(1, Math.min(32, chart.divisionsPerBeat > 0 ? chart.divisionsPerBeat : chart.beatsPerMeasure));
        ChartTiming.Prepared timing = playbackTimingProfile;
        if (timing == null) timing = ChartTiming.prepare(chart);
        double songBeats = PlaybackCoordinates.beatAtSongTime(chart, timing, currentSeconds);
        int totalBeatCount = Math.max(1, chart.beatCount);
        int currentBeat = Math.max(1, Math.min(totalBeatCount, (int) Math.floor(songBeats) + 1));
        int currentDivision = Math.max(1, Math.min(divisions, (int) Math.floor((songBeats - Math.floor(songBeats)) * divisions) + 1));
        return new SidebarSnapshot(playbackPaused ? "暂停" : "播放中", formatHudTime(currentSeconds),
                formatHudTime(totalSeconds), currentSeconds / totalSeconds, new String[] {
                    "Beat " + currentBeat + " / " + totalBeatCount + "  ·  Step " + currentDivision + "/" + divisions
                }, false);
    }

    private static SidebarSnapshot editorSidebar(MinecraftClient client, ChartManifest chart) {
        int divisions = Math.max(1, Math.min(32, chart.divisionsPerBeat > 0 ? chart.divisionsPerBeat : chart.beatsPerMeasure));
        double progress = Math.max(0.0, (-client.player.getZ() - 2.0) / divisions);
        int totalBeatCount = Math.max(1, chart.beatCount);
        int currentBeat = Math.max(1, Math.min(totalBeatCount, (int) Math.floor(progress) + 1));
        double totalSeconds = chart.durationSeconds > 0.0 ? chart.durationSeconds : ChartTiming.beatToSeconds(chart, chart.totalBeats);
        if (!Double.isFinite(totalSeconds) || totalSeconds <= 0.0) totalSeconds = totalBeatCount * 60.0 / chart.bpm;
        double currentSeconds = Math.max(0.0, Math.min(totalSeconds,
                PlaybackCoordinates.songTimeAtBeat(chart, ChartTiming.prepare(chart), progress)));
        return new SidebarSnapshot("制谱器", formatHudTime(currentSeconds), formatHudTime(totalSeconds),
                currentSeconds / totalSeconds, new String[] {
                    "Beat " + currentBeat + " / " + totalBeatCount + "  ·  " + divisions + " 分/Beat  ·  轨道 "
                            + Math.max(1, Math.min(9, chart.laneCount)) + "×" + chart.trackHeight
                }, false);
    }

    private static SidebarSnapshot hubSidebar() {
        return new SidebarSnapshot("大厅", "", "", 0.0,
                ClientChartAccess.config().lobbySidebarContent.split("\\R", -1), true);
    }

    private static double sidebarRefreshIntervalSeconds() {
        double value = ClientChartAccess.config().sidebarRefreshIntervalSeconds;
        return Double.isFinite(value) ? Math.max(0.05, Math.min(3600.0, value)) : 1.0;
    }

    private static long secondsToNanos(double seconds) {
        return Math.max(1L, (long) Math.ceil(seconds * 1_000_000_000.0));
    }

    private static String sidebarContext(MinecraftClient client, ChartManifest chart, String mode) {
        String dimension = client.player == null ? "" : client.player.getEntityWorld().getRegistryKey().getValue().toString();
        if (chart == null) return mode + "|" + dimension + "|" + ClientChartAccess.config().lobbySidebarContent;
        return mode + "|" + dimension + "|" + String.valueOf(chart.id) + "|" + chart.divisionsPerBeat + "|"
                + chart.beatsPerMeasure + "|" + chart.laneCount + "|" + chart.trackHeight + "|" + chart.beatCount + "|" + chart.totalBeats + "|"
                + chart.durationSeconds + "|" + playbackStartBeat + "|" + playbackStartSeconds;
    }

    private static void clearSidebarSnapshot() {
        sidebarSnapshot = null;
        sidebarSnapshotNanos = 0L;
        sidebarSnapshotContext = "";
        sidebarSnapshotIntervalSeconds = -1.0;
        sidebarAnimatedProgress = Double.NaN;
        sidebarAnimationStartedNanos = 0L;
        sidebarLastRenderNanos = 0L;
        sidebarRefreshRequested = true;
    }

    private record SidebarSnapshot(String status, String currentTime, String totalTime, double progress,
                                   String[] details, boolean hubContent) {}

    // The HUD is drawn from primitives instead of Minecraft-style bitmap panels.
    // This keeps it crisp at every GUI scale and removes the pixel-art texture language.
    private static final int HUD_CARD_PADDING = 12;
    private static final int HUD_CARD_RADIUS = 13;
    private static final int HUD_ACCENT = 0xFFFFB553;
    private static double sidebarAnimatedProgress = Double.NaN;
    private static long sidebarAnimationStartedNanos;
    private static long sidebarLastRenderNanos;

    static double easeHudProgress(double current, double target, double deltaSeconds) {
        if (!Double.isFinite(current)) return target;
        double delta = Double.isFinite(deltaSeconds) ? Math.max(0.0, Math.min(0.1, deltaSeconds)) : 0.0;
        double amount = 1.0 - Math.exp(-delta * 18.0);
        return current + (target - current) * amount;
    }

    private static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    private static Text hudText(String value, boolean small) {
        // Use the project default MiSans/fallback chain; a separate HUD font storage can turn CJK into tofu boxes.
        return Text.literal(value);
    }

    private static void drawHudText(DrawContext drawContext, MinecraftClient client, String value,
                                    int x, int y, int color, boolean small) {
        drawContext.drawText(client.textRenderer, hudText(value, small), x, y, color, false);
    }

    private static int hudTextWidth(MinecraftClient client, String value, boolean small) {
        return client.textRenderer.getWidth(hudText(value, small));
    }

    private static void drawGlassCard(DrawContext drawContext, int x, int y, int width, int height, int alpha) {
        // DrawContext uses GUI-scaled logical coordinates. The caller scales this whole
        // component before drawing, so these values describe the design grid rather than
        // the physical pixel size of the screenshot.
        int shadowAlpha = alpha * 30 / 255;
        int surfaceAlpha = alpha * 104 / 255;
        int innerAlpha = alpha * 24 / 255;
        int highlightAlpha = alpha * 78 / 255;
        drawRoundedRect(drawContext, x + 1, y + 2, width, height, HUD_CARD_RADIUS,
                withAlpha(0xFF000000, shadowAlpha));
        drawRoundedRect(drawContext, x, y, width, height, HUD_CARD_RADIUS,
                withAlpha(0xFF151B24, surfaceAlpha));
        if (width > 2 && height > 2) {
            drawRoundedRect(drawContext, x + 1, y + 1, width - 2, height - 2, HUD_CARD_RADIUS - 1,
                    withAlpha(0xFFEAF0F8, innerAlpha));
            drawRoundedRect(drawContext, x + 2, y + 1, width - 4, 1, 2,
                    withAlpha(0xFFFFFFFF, highlightAlpha));
            drawRoundedRect(drawContext, x + 2, y + height - 2, width - 4, 1, 1,
                    withAlpha(0xFF000000, alpha * 28 / 255));
        }
        // One restrained accent pixel line is enough; the old heavy bitmap border is gone.
        drawRoundedRect(drawContext, x + 1, y + 10, 1, Math.max(1, height - 20), 1,
                withAlpha(HUD_ACCENT, alpha * 135 / 255));
    }

    private static void drawHudWaveIcon(DrawContext drawContext, int x, int y, int size, int alpha) {
        int radius = Math.max(5, size / 2);
        drawRoundedRect(drawContext, x, y, size, size, radius,
                withAlpha(0xFFFFFFFF, alpha * 18 / 255));
        drawRoundedRect(drawContext, x + 1, y + 1, size - 2, size - 2, Math.max(4, radius - 1),
                withAlpha(0xFFFFFFFF, alpha * 32 / 255));
        int[] heights = {7, 13, 19, 12, 7};
        int barWidth = 3;
        int gap = Math.max(2, (size - 8 - barWidth * heights.length) / Math.max(1, heights.length - 1));
        int totalWidth = barWidth * heights.length + gap * (heights.length - 1);
        int startX = x + (size - totalWidth) / 2;
        int centerY = y + size / 2;
        for (int index = 0; index < heights.length; index++) {
            int barHeight = Math.min(size - 6, heights[index]);
            int barX = startX + index * (barWidth + gap);
            drawRoundedRect(drawContext, barX, centerY - barHeight / 2, barWidth, barHeight, 1,
                    withAlpha(HUD_ACCENT, alpha));
        }
    }

    private static void drawSidebar(DrawContext drawContext, MinecraftClient client, SidebarSnapshot snapshot) {
        int screenWidth = drawContext.getScaledWindowWidth();
        int screenHeight = drawContext.getScaledWindowHeight();
        if (screenWidth <= 32 || screenHeight <= 32) return;

        long now = System.nanoTime();
        if (sidebarAnimationStartedNanos == 0L) sidebarAnimationStartedNanos = now;
        double delta = sidebarLastRenderNanos == 0L ? 1.0 / 60.0
                : Math.max(0.0, Math.min(0.1, (now - sidebarLastRenderNanos) / 1_000_000_000.0));
        sidebarLastRenderNanos = now;
        double targetProgress = Double.isFinite(snapshot.progress())
                ? Math.max(0.0, Math.min(1.0, snapshot.progress())) : 0.0;
        sidebarAnimatedProgress = easeHudProgress(sidebarAnimatedProgress, targetProgress, delta);

        double enter = Math.max(0.0, Math.min(1.0, (now - sidebarAnimationStartedNanos) / 180_000_000.0));
        double easedEnter = 1.0 - Math.pow(1.0 - enter, 3.0);
        int alpha = (int) Math.round(255.0 * easedEnter);

        // Keep the physical card roughly the same size across Minecraft GUI scales.
        // At GUI scale 4, the old 192 logical units became a 768 px card.
        int designWidth = 192;
        int designHeight = snapshot.hubContent()
                ? Math.min(96, 38 + Math.max(1, Math.min(5, snapshot.details().length)) * 11) : 52;
        double guiScale = client.getWindow() == null ? 1.0 : client.getWindow().getScaleFactor();
        float visualScale = (float) Math.max(0.55, Math.min(1.0, 2.2 / Math.max(1.0, guiScale)));
        visualScale = Math.min(visualScale, Math.max(0.45f, (screenWidth - 24.0f) / designWidth));
        int visibleWidth = Math.max(1, Math.round(designWidth * visualScale));
        int visibleHeight = Math.max(1, Math.round(designHeight * visualScale));
        if (visibleWidth <= 32 || visibleHeight <= 24) return;

        int anchorX = screenWidth - visibleWidth - Math.max(6, Math.round(12 * visualScale));
        int anchorY = Math.max(6, Math.round(12 * visualScale));
        drawContext.getMatrices().pushMatrix();
        drawContext.getMatrices().translate(
                anchorX + Math.round((1.0 - easedEnter) * 8.0 * visualScale), anchorY);
        drawContext.getMatrices().scale(visualScale, visualScale);
        try {
            int x = 0;
            int y = 0;
            int cardWidth = designWidth;
            int cardHeight = designHeight;
            drawGlassCard(drawContext, x, y, cardWidth, cardHeight, alpha);

            int contentX = x + HUD_CARD_PADDING;
            if (!snapshot.hubContent()) {
                int iconSize = 24;
                int iconX = x + 10;
                int iconY = y + (cardHeight - iconSize) / 2;
                drawHudWaveIcon(drawContext, iconX, iconY, iconSize, alpha);
                contentX = iconX + iconSize + 10;
                int contentWidth = x + cardWidth - HUD_CARD_PADDING - contentX;

                int statusDotColor = "暂停".equals(snapshot.status()) ? 0xFF9CA8B8 : HUD_ACCENT;
                drawRoundedRect(drawContext, contentX, y + 8, 5, 5, 3,
                        withAlpha(statusDotColor, alpha));
                drawHudText(drawContext, client, snapshot.status(), contentX + 9, y + 5,
                        withAlpha(0xFFE8ECF2, alpha), true);
                String current = snapshot.currentTime();
                String total = " / " + snapshot.totalTime();
                int currentWidth = hudTextWidth(client, current, false);
                int totalWidth = hudTextWidth(client, total, true);
                if (currentWidth + totalWidth > contentWidth) {
                    current = client.textRenderer.trimToWidth(hudText(current, false), Math.max(1, contentWidth - totalWidth)).getString();
                    currentWidth = hudTextWidth(client, current, false);
                }
                drawHudText(drawContext, client, current, contentX, y + 17,
                        withAlpha(0xFFF7F9FC, alpha), false);
                drawHudText(drawContext, client, total,
                        Math.min(contentX + currentWidth + 2, x + cardWidth - HUD_CARD_PADDING), y + 20,
                        withAlpha(0xFF9DA8B6, alpha), true);

                int barY = y + 33;
                int barWidth = Math.max(1, contentWidth);
                drawRoundedRect(drawContext, contentX, barY, barWidth, 3, 2,
                        withAlpha(0xFF7D8794, alpha * 76 / 255));
                int filledWidth = (int) Math.round(barWidth * sidebarAnimatedProgress);
                if (filledWidth > 0) {
                    drawRoundedRect(drawContext, contentX, barY, filledWidth, 3, 2,
                            withAlpha(HUD_ACCENT, alpha));
                }

                if (snapshot.details().length > 0) {
                    String detail = snapshot.details()[0];
                    int maxDetailWidth = Math.max(1, contentWidth);
                    if (hudTextWidth(client, detail, true) > maxDetailWidth) {
                        detail = client.textRenderer.trimToWidth(hudText(detail, true), maxDetailWidth).getString();
                    }
                    drawHudText(drawContext, client, detail, contentX, y + 41,
                            withAlpha(0xFFAAB4C0, alpha), true);
                }
                return;
            }

            drawHudText(drawContext, client, "大厅", contentX, y + 8,
                    withAlpha(0xFFE7E7E0, alpha), true);
            int lines = Math.min(6, snapshot.details().length);
            for (int index = 0; index < lines; index++) {
                String detail = snapshot.details()[index];
                int maxWidth = Math.max(1, cardWidth - HUD_CARD_PADDING * 2);
                if (hudTextWidth(client, detail, true) > maxWidth) {
                    detail = client.textRenderer.trimToWidth(hudText(detail, true), maxWidth).getString();
                }
                drawHudText(drawContext, client, detail, contentX, y + 20 + index * 11,
                        withAlpha(0xFFD2D2CA, alpha), true);
            }
        } finally {
            drawContext.getMatrices().popMatrix();
        }
    }

    private static void drawRoundedRect(DrawContext drawContext, int x, int y, int width, int height,
                                        int radius, int color) {
        if (width <= 0 || height <= 0) return;
        int corner = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
        if (corner == 0) {
            drawContext.fill(x, y, x + width, y + height, color);
            return;
        }
        drawContext.fill(x, y + corner, x + width, y + height - corner, color);
        for (int row = 0; row < corner; row++) {
            int inset = corner - (int) Math.floor(Math.sqrt(corner * corner - (corner - row) * (corner - row)));
            drawContext.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
            drawContext.fill(x + inset, y + height - row - 1, x + width - inset, y + height - row, color);
        }
    }

    private static boolean isHubDimension(MinecraftClient client) {
        return client.player != null && client.player.getEntityWorld().getRegistryKey().equals(net.minecraft.world.World.OVERWORLD);
    }
    private static String formatHudTime(double seconds) {
        int totalCentiseconds = Math.max(0, (int) Math.floor(seconds * 100.0));
        int minutes = totalCentiseconds / 6000;
        return String.format(Locale.ROOT, "%02d:%05.2f", minutes, (totalCentiseconds % 6000) / 100.0);
    }

    private static boolean isEditorDimension(MinecraftClient client) {
        if (client.player == null) return false;
        var dimension = client.player.getEntityWorld().getRegistryKey().getValue();
        return cn.frkovo.rhythmcmaker.ChartDimensionManager.isChartWorld(client.player.getEntityWorld().getRegistryKey())
            || dimension.equals(RhythmcMaker.CHARTER_DIMENSION.getValue());
    }

    private static void preloadActiveChartAudio() {
        try {
            ChartManifest chart = ClientChartAccess.resolveActiveChart();
            if (chart == null || chart.id == null || chart.id.equals(preloadedAudioChartId)) return;
            Path audio = ClientChartAccess.activeAudioPath();
            if (!Files.isRegularFile(audio)) return;
            preloadedAudioChartId = chart.id;
            audioEngine.open(audio, 0.0, playbackPitchRate(), ClientChartAccess.config().musicVolumeMultiplier, false);
        } catch (IOException | RuntimeException ignored) {
            // Playback reports the actionable error if the chart audio is missing or unreadable.
        }
    }

    private static void startAudio(int startBeat) {
        startAudioAtBeat(PlaybackCoordinates.beatAtIndex(startBeat));
    }

    private static void startAudioAtBeat(double startBeat) {
        if (audioAttempted) return;
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null || chart.audioFile == null || chart.audioFile.isBlank() || chart.bpm <= 0) {
            audioAttempted = true;
            ClientChartAccess.status("音频播放失败：当前谱面或音频未加载");
            finishPlayback(MinecraftClient.getInstance(), true);
            return;
        }
        try {
            Path audio = ClientChartAccess.activeAudioPath();
            if (!Files.isRegularFile(audio)) throw new IOException("音频文件不存在");
            playbackStartBeat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), startBeat));
            playbackTimingProfile = ChartTiming.prepare(chart);
            playbackStartSeconds = PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, playbackStartBeat);
            audioTiming = AudioPlaybackTiming.at(0L, playbackStartSeconds, playbackPitchRate());
            audioAttempted = true;
            if (effectEditorPreviewPrepared) {
                pendingPlaybackCommand = "rhythmc_effect_preview_resume";
            }
            long request = ++audioLoadRequest;
            audioEngine.open(audio, playbackStartSeconds, playbackPitchRate(),
                    ClientChartAccess.config().musicVolumeMultiplier, true).whenComplete((ignored, failure) -> {
                if (failure != null) {
                    MinecraftClient client = MinecraftClient.getInstance();
                    client.execute(() -> {
                        if (request != audioLoadRequest) return;
                        ClientChartAccess.status("音频播放失败：" + safeAudioFailure(failure));
                        finishPlayback(client, true);
                    });
                }
            });
        } catch (IOException exception) {
            audioAttempted = true;
            ClientChartAccess.status("音频播放失败：" + safeAudioFailure(exception));
            finishPlayback(MinecraftClient.getInstance(), true);
        }
    }

    private static String safeAudioFailure(Throwable cause) {
        Throwable actual = cause instanceof java.util.concurrent.CompletionException && cause.getCause() != null ? cause.getCause() : cause;
        String message = actual == null ? null : actual.getMessage();
        return message == null || message.isBlank() ? "内部音频引擎不可用" : message;
    }

    private static void stopAudio() {
        ++audioLoadRequest;
        audioEngine.stop();
        audioAttempted = false;
        playbackStartSeconds = 0;
        audioTiming = AudioPlaybackTiming.at(0L, 0.0, 1.0);
        playbackTimingProfile = null;
    }

    private static void finishPlayback(MinecraftClient client, boolean stopServer) {
        effectEditorPlaybackPaused = false;
        if (effectEditorPlaybackRequested) {
            effectEditorPlayheadBeat = effectEditorCurrentBeat();
            effectEditorPlaybackRequested = false;
        }
        stopAudio();
        playbackAudioRequested = false;
        playbackSessionActive = false;
        playbackPaused = false;
        sidebarRefreshRequested = true;
        pendingPlaybackCommand = null;
        if (stopServer && effectEditorPreviewPrepared) {
            sendCommand(client, "rhythmc_effect_preview_seek " + String.format(Locale.ROOT, "%.6f", effectEditorPlayheadBeat));
        } else if (stopServer && !playbackStopRequested) {
            playbackStopRequested = true;
            sendCommand(client, "rhythmc_stop_playback");
        }
    }

    private static void renderScrollPlaybackBox(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean frozenEditorPreview = isEffectEditorCameraLocked() && !playbackAudioRequested;
        if ((!playbackAudioRequested && !frozenEditorPreview) || !"scroll".equals(playbackMode) || client.player == null || !isEditorDimension(client)) return;
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return;

        double centerZ;
        if (effectEditorPreviewPrepared) {
            centerZ = PlaybackCoordinates.editorWorldZAtBeat(chart, effectEditorCurrentBeat());
        } else {
            if (playbackTimingProfile == null) return;
            double songTime = currentPlaybackSongTime();
            double beat = PlaybackCoordinates.beatAtSongTime(chart, playbackTimingProfile, songTime);
            centerZ = PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        }
        int halfWidth = Math.max(0, Math.min(9, chart.laneCount) / 2);
        int left = -halfWidth - 1;
        int right = halfWidth + 1;
        Vec3d camera = client.gameRenderer.getCamera().getCameraPos();

        context.matrices().push();
        context.matrices().translate(-camera.x, -camera.y, -camera.z);
        VertexRendering.drawOutline(
            context.matrices(),
            context.consumers().getBuffer(RenderLayers.linesTranslucent()),
            VoxelShapes.cuboid(left, 65.0, centerZ - 0.5, right + 1.0, 70.0, centerZ + 0.5),
            0.0, 0.0, 0.0, 0xDFFFFFFF, 2.0f
        );
        context.matrices().pop();
    }
    public static boolean isSceneOperationBusy() { return ClientSceneAccess.operationBusy(); }
    public static boolean tryOpenNoteEditor(MinecraftClient client) {
        if (client.player == null || client.currentScreen != null || !isEditorDimension(client)
                || !RhythmcMaker.isNoteEditTool(client.player.getMainHandStack())) return false;
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        NoteTargetResolver.Reference reference = NoteTargetResolver.resolve(client, chart);
        if (reference == null) {
            client.player.sendMessage(Text.literal("没有选中音符"), true);
            return true;
        }
        ClientChartAccess.noteEditingSnapshotAsync(reference.chartId(), reference.noteId(),
                reference.x(), reference.y(), reference.z()).whenComplete((target, failure) -> client.execute(() -> {
            if (failure != null || target == null) {
                if (client.player != null) client.player.sendMessage(Text.literal("没有选中音符"), true);
                return;
            }
            client.setScreen(new NoteEditScreen(target.chart(), target.note()));
        }));
        return true;
    }
    private static boolean isRhythmcScreen(net.minecraft.client.gui.screen.Screen screen) {
        return screen instanceof RhythmcScreen || screen instanceof EffectTrackScreen || screen instanceof NoteEditScreen
                || screen instanceof ChartMenuScreen || screen instanceof PlaybackMenuScreen
                || screen instanceof StartChartWorkspaceScreen
                || screen instanceof ExportChartScreen || screen instanceof SnapConfirmScreen;
    }
    public static boolean shouldHideStartChartHud(net.minecraft.client.gui.screen.Screen screen) {
        return screen instanceof StartChartWorkspaceScreen;
    }
    private static boolean isRhythmcMenuItem(Item item) {
        if (item == RhythmcMaker.PLAYBACK_PAUSE_ITEM || item == RhythmcMaker.PLAYBACK_FORWARD_ITEM
                || item == RhythmcMaker.PLAYBACK_REWIND_ITEM) return true;
        return item == RhythmcMaker.START_CHART_ITEM || item == RhythmcMaker.AWA_ITEM
                || item == RhythmcMaker.SETTINGS_ITEM || item == RhythmcMaker.CHART_MENU_ITEM
                || item == RhythmcMaker.MORE_SETTINGS_ITEM
                || item == RhythmcMaker.MORE_OPTIONS_RETURN_ITEM || item == RhythmcMaker.EXPORT_ITEM
                || item == RhythmcMaker.SCENE_EDITOR_ITEM
                || item == RhythmcMaker.EFFECT_TRACK_ITEM || item == RhythmcMaker.SAVE_SCENE_ITEM
                || item == RhythmcMaker.PLAY_ITEM;
    }
    private static void renderOperationProgress(DrawContext drawContext) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getServer() == null) return;
        if (client.currentScreen instanceof SceneEditScreen sceneScreen && sceneScreen.hasSceneCreationProgress()) return;
        RhythmcMaker.EditorOperationProgress progress = RhythmcMaker.editorOperationProgress(client.player.getUuid());
        if (progress == null) return;
        int width = drawContext.getScaledWindowWidth();
        int barWidth = Math.min(360, Math.max(180, width / 3));
        int left = (width - barWidth) / 2;
        int top = drawContext.getScaledWindowHeight() - 38;
        int filled = barWidth * progress.percent() / 100;
        drawContext.fill(left, top, left + barWidth, top + 8, 0xB0000000);
        drawContext.fill(left, top, left + filled, top + 8, 0xFF55CCFF);
        Text label = Text.literal(progress.label() + " " + progress.percent() + "%");
        drawContext.drawTextWithShadow(client.textRenderer, label, left, top - 12, 0xFFFFFFFF);
    }
    public static void sendChartCommand(String command) { sendCommand(MinecraftClient.getInstance(), command); }
    private static void sendCommand(MinecraftClient client, String command) { if (client.player != null) client.player.networkHandler.sendChatCommand(command); }
}
