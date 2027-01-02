package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.client.input.UseClickGate;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.WebSidebarHud;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorDeletionNotice;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorHudNotice;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneSettings;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneSettingSelection;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.client.camera.EffectEditorCameraPreferences;
import cn.qingtianxiaoyu.rhythmcmaker.client.camera.EffectEditorCameraState;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.InternalAudioEngine;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioPlaybackTiming;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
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
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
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
    private static SceneSettingSelectionState sceneSettingSelection;
    private static boolean sceneSettingsOpenRequested;
    private static int selectedPlaybackBeat = 1;
    private static String selectedPlaybackChartId;
    private static long selectedTempoEpoch;
    private static final InternalAudioEngine audioEngine = new InternalAudioEngine(true);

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
    private static Boolean previousEditorDimension;
    private static final UseClickGate USE_CLICK_GATE = new UseClickGate();
    private static final ChartEntryTransfer CHART_ENTRY_TRANSFER = new ChartEntryTransfer();
    private static long audioLoadRequest;
    private static String playbackMode = "formal";
    private static boolean canUndoTrackSnap;
    private static boolean effectEditorPreviewPrepared;
    private static boolean effectEditorPlaybackRequested;
    private static boolean effectEditorPlaybackPaused;
    private static boolean effectEditorCameraLocked;
    private static double effectEditorPlayheadBeat;
    private static boolean pendingEffectEditorSeek;
    private static boolean scrubbingStage, resumeAfterScrub;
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
    private static final WebSidebarHud WEB_SIDEBAR = new WebSidebarHud();
    private static long sidebarSnapshotNanos;
    private static String sidebarSnapshotContext = "";
    private static double sidebarSnapshotIntervalSeconds = -1.0;
    private static boolean sidebarRefreshRequested = true;

    static void requestSidebarRefresh() {
        // Keep reserving space for the last card until its replacement is ready.
        sidebarRefreshRequested = true;
    }

    public static void refreshEditorLayout() {
        ClientChartAccess.refreshActiveChartNow();
        requestSidebarRefresh();
        if (MinecraftClient.getInstance().currentScreen instanceof ChartMenuScreen menu) menu.refreshLayoutFields();
    }

    public static boolean interceptNoteItemDrop(net.minecraft.client.network.ClientPlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != player || client.world == null
                || !(cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.isChartWorld(client.world.getRegistryKey())
                    || client.world.getRegistryKey().equals(RhythmcMaker.CHARTER_DIMENSION))) return false;
        Item held = player.getMainHandStack().getItem();
        if (held != RhythmcMaker.HOLD_NOTE_ITEM && held != RhythmcMaker.HOLD_GROUP_NOTE_ITEM) return false;
        player.networkHandler.sendChatCommand("rhythmc_hold_toggle");
        return true;
    }

    @Override public void onInitializeClient() {
        Runtime.getRuntime().addShutdownHook(new Thread(audioEngine::close, "rhythmc-maker-audio-shutdown"));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime.dispose());
        RhythmcAccountUi.register();
        WEB_SIDEBAR.register();
        // Release both thread-local OpenAL contexts before the game's sound
        // system shuts down. The JVM hook above is only an emergency fallback.
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->{
            audioEngine.close();
            PlayTestClient.shutdown();
        });
        HudEventOverlay.getInstance().register();
        ClientPlayNetworking.registerGlobalReceiver(SceneSettings.Open.ID, (packet, context) ->
                context.client().execute(() -> {
                    sceneSettingSelection = new SceneSettingSelectionState(packet.sceneId(), packet.centerX(), packet.settings());
                    SceneEditorGuides.activateSceneSettings(packet.centerX(), packet.settings());
                    if (sceneSettingsOpenRequested) {
                        sceneSettingsOpenRequested = false;
                        openSceneSettingsScreen();
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(SceneSettings.Result.ID, (packet, context) ->
                context.client().execute(() -> {
                    SceneSettingSelectionState state = sceneSettingSelection;
                    if (state == null || !state.sceneId.equals(packet.sceneId())) return;
                    state.pending = false;
                    if (packet.accepted()) {
                        state.settings = packet.settings();
                        SceneEditorGuides.activateSceneSettings(state.centerX, state.settings);
                        HudEventOverlay.getInstance().showToast("场景设置已同步", packet.message());
                    } else {
                        HudEventOverlay.getInstance().showToast("场景设置失败", packet.message());
                    }
                    if (state.reopenOnUpdate) {
                        state.reopenOnUpdate = false;
                        openSceneSettingsScreen();
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(ChartEntryPayload.ID, (packet, context) -> context.client().execute(() ->
                CHART_ENTRY_TRANSFER.receive(context.client(), packet, audioEngine, playbackPitchRate(), ClientChartAccess.config().musicVolumeMultiplier)));
        ClientPlayNetworking.registerGlobalReceiver(EditorDeletionNotice.ID, (packet, context) -> context.client().execute(() -> {
            HudEventOverlay overlay = HudEventOverlay.getInstance();
            switch (packet.target()) {
                case NOTE -> { } // Ordinary note mining never creates a HUD event.
                case HOLD -> overlay.showToast("删除长按音符", "已删除 " + packet.count() + " 个长按音符段");
                case SCENE -> overlay.showToast("删除场景", "场景已删除，列表已更新");
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorStageView.Origin.ID,
                (packet, context) -> context.client().execute(() -> EditorStageCamera.receiveOrigin(packet)));
        ClientPlayNetworking.registerGlobalReceiver(cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorStageView.State.ID,
                (packet, context) -> context.client().execute(() -> EditorStageCamera.receive(context.client(), packet)));
        ClientPlayNetworking.registerGlobalReceiver(EditorHudNotice.ID, (packet, context) -> context.client().execute(() -> receiveEditorHud(packet)));
        ClientPlayNetworking.registerGlobalReceiver(
                cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Tempo.ID,
                (packet, context) ->
                        context.client()
                                .execute(
                                        () ->
                                                TrackEditorClient.receiveTempo(
                                                        context.client(), packet)));
        ClientPlayNetworking.registerGlobalReceiver(cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.State.ID,
                (packet, context) -> context.client().execute(() -> TrackEditorClient.receive(context.client(), packet)));
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> command.equals("rhythmc_effect_preview_close") || !CHART_ENTRY_TRANSFER.isLoading() && !TrackEditorClient.busy());
        // Fabric may issue the play disconnect event from Netty. Both the camera and the
        // thumbnail GL resources must be released on the client thread, including on shutdown.
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            BuildingImages.disconnect();
            ScenePreviewTextures.clear();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            EditorStageCamera.clear();
            closeEffectEditorCamera();
            PlayTestClient.disconnect();
            stopAudio();
            pendingPlaybackCommand = preloadedAudioChartId = null;
            previousEditorDimension = null;
            playbackAudioRequested = playbackSessionActive = playbackPaused = playbackStopRequested = false;
            effectEditorPreviewPrepared = effectEditorPlaybackRequested = effectEditorPlaybackPaused = false;
            pendingEffectEditorSeek = false;
            playbackToggleCooldownTicks = playbackAudioDelayTicks = 0;
            clearSidebarSnapshot();
            CHART_ENTRY_TRANSFER.disconnect();
            ClientChartAccess.disconnect();
            BuildingImages.disconnect();
            ScenePreviewTextures.clear();
            TrackEditorClient.clear();
            canUndoTrackSnap = false;
            sceneSettingSelection = null;
            sceneSettingsOpenRequested = false;
            SceneEditorGuides.clear();
        }));
        WorldRenderEvents.AFTER_ENTITIES.register(RhythmcMakerClient::renderScrollPlaybackBox);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(TrackGuideRenderer::render);
        WorldRenderEvents.AFTER_ENTITIES.register(RhythmcMakerClient::renderTempoLabels);
        WorldRenderEvents.AFTER_ENTITIES.register(SceneEditorGuides::render);
        var category = KeyBinding.Category.create(net.minecraft.util.Identifier.of("rhythmc_maker", "main"));
        TrackWheelScreen.register(category);
        RegionClient.register(category);
        settingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, category));
        selectPlaybackStartKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.select_playback_start", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, category));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of(RhythmcMaker.MOD_ID, "editor_sidebar"),
                (drawContext, tickCounter) -> renderEditorSidebar(drawContext));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of(RhythmcMaker.MOD_ID, "operation_progress"),
                (drawContext, tickCounter) -> renderOperationProgress(drawContext));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of(RhythmcMaker.MOD_ID, "event_overlay"),
                (drawContext, tickCounter) -> renderHudEvents(drawContext));
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!world.isClient()) return ActionResult.PASS;
            var stack = player.getStackInHand(hand);
            if (RhythmcMaker.isNoteEditTool(stack)) {
                return cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.isChartWorld(world.getRegistryKey())
                        ? ActionResult.SUCCESS : ActionResult.PASS;
            }
            Item item = stack.getItem();
            if ((ClientSceneAccess.operationBusy() || TrackEditorClient.busy()) && isRhythmcMenuItem(item)) return ActionResult.SUCCESS;
            MinecraftClient client = MinecraftClient.getInstance();
            if (item == RhythmcMaker.START_CHART_ITEM) client.setScreen(new StartChartWorkspaceScreen());
            else if (RhythmcMaker.isAboutMenuItem(item)) client.setScreen(new AboutScreen());
            else if (item == RhythmcMaker.SETTINGS_ITEM) client.setScreen(new SettingsScreen());
            else if (item == RhythmcMaker.CHART_MENU_ITEM) client.setScreen(PlayTestClient.chartMenu(confirmedEditorChartId()));
            else if (item == RhythmcMaker.MORE_SETTINGS_ITEM) sendCommand(client, "rhythmc_more_options");
            else if (item == RhythmcMaker.MORE_OPTIONS_RETURN_ITEM) sendCommand(client, "rhythmc_more_return");
            else if (item == RhythmcMaker.SCENE_EDITOR_ITEM) client.setScreen(new SceneEditScreen());
            else if (item == RhythmcMaker.TRACK_EDITOR_ITEM) {
                if (canEditTracks(client)) client.setScreen(new TrackEditorScreen());
            }
            else if (item == RhythmcMaker.EFFECT_TRACK_ITEM) client.setScreen(new EffectVersionScreen());
            else if (item == RhythmcMaker.SAVE_SCENE_ITEM) return ActionResult.SUCCESS;
            else if (item == RhythmcMaker.PLAYBACK_PAUSE_ITEM) {
                if (!playbackSessionActive) return ActionResult.SUCCESS;
                playbackPaused = !playbackPaused;
                HudEventOverlay.getInstance().showToast(playbackTitle() + (playbackPaused ? "已暂停" : "已继续"),
                        playbackSpeedLabel());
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
                    HudEventOverlay.getInstance().showToast(delta > 0 ? "快进 1 Beat" : "快退 1 Beat",
                            delta > 0 ? "播放位置前进 1 Beat" : "播放位置后退 1 Beat");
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
                if (inSceneEditor(client)) {
                    sendClientFeedback(client.player, Text.literal("场景搭建期间不能播放谱面"));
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
            chart.preciseStartBeat=null;chart.selectedStartBeat=currentBeat;
            Workstation.startMoved(chart);
            sendCommand(client, "rhythmc_start_beat_set " + currentBeat);
            return ActionResult.FAIL;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if(PlayTestClient.tick()){
                while(settingsKey.wasPressed()){}
                return;
            }
            PlayTestClient.highlight();
            StyleClient.tick(client);
            boolean inEditorDimension = isEditorDimension(client);
            if (client.player != null && previousEditorDimension != null && previousEditorDimension != inEditorDimension) {
                HudEventOverlay.getInstance().showToast(inEditorDimension ? "进入谱面" : "返回大厅",
                        inEditorDimension ? "已进入谱面维度，正在预加载" : "已返回制谱器大厅");
            }
            if (client.player != null) previousEditorDimension = inEditorDimension;
            if (!inSceneEditor(client) && (sceneSettingSelection != null || sceneSettingsOpenRequested)) {
                finishSceneSettings();
            }
            if (CHART_ENTRY_TRANSFER.isLoading()) return;
            CHART_ENTRY_TRANSFER.clearOutsideEditor(client);
            TrackEditorClient.tick(client);
            QuickTools.tick(client);
            TrackWheelScreen.tickBinding(client);
            if (!inEditorDimension) {
                if (effectEditorPreviewPrepared) stopEffectEditorPreview();
                else if (playbackAudioRequested) finishPlayback(client, false);
                closeEffectEditorCamera();
            }
            if(scrubbingStage && (!client.isWindowFocused() || !isEditorStageView()))endStageScrub();
            processEffectEditorSeek(client);
            if (isEffectEditorCameraLocked()) applyEffectEditorPerspective();
            if (client.player != null && client.world != null && client.world.getTime() % 5L == 0L
                    && ClientChartAccess.refreshActiveChartIfChanged()) {
                sidebarRefreshRequested = true;
                syncSelectedPlaybackBeat(ClientChartAccess.activeChart());
                if (playbackAudioRequested || audioEngine.isPlaying()) finishPlayback(client, true);
            }
            String operationNotice = ClientSceneAccess.consumeOperationNotice();
            if (operationNotice != null) {
                ClientSceneAccess.status(operationNotice);
            }
            if (ClientSceneAccess.operationBusy() && client.currentScreen != null && isRhythmcScreen(client.currentScreen)
                    && !waitingForGrid(client)) client.setScreen(null);
            updateEditorSidebarSnapshot(client);
            while (settingsKey.wasPressed()) if (!ClientSceneAccess.operationBusy() && !TrackEditorClient.busy()
                    && !(client.currentScreen instanceof TrackWheelScreen) && !(client.currentScreen instanceof TrackPreviewScreen)) client.setScreen(new SettingsScreen());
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

        });
    }

    public static void choosePictureFont(java.util.function.Consumer<Path> selected,Runnable dismissed) {
        GenericFileChooser.choose("导入画面字体|*.ttf;*.otf",null,selected,dismissed);
    }

    static Path transferredAudio(ChartManifest chart) { return CHART_ENTRY_TRANSFER.audioFor(chart); }

    static boolean playing(){return playbackSessionActive||playbackAudioRequested;}
    static boolean chartEditing(MinecraftClient mc){
        return isEditorDimension(mc)&&!inSceneEditor(mc)&&!playing()&&!PlayTestClient.active()&&!effectEditorPreviewPrepared;
    }
    static void updateRegion(){
        var mc=MinecraftClient.getInstance();
        var chart=ClientChartAccess.activeChart();
        if(!playing()||chart==null||mc.player==null)return;
        var d=Workstation.data(chart);
        boolean loop=Workstation.looping(chart);
        if((loop||(!effectEditorPreviewPrepared&&d.out!=null))&&d.valid(chart)){
            double start=cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,Math.max(0,d.start(chart)-(loop?d.lead:0)));
            double end=cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,d.end(chart));
            audioEngine.region(new cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion(mc.player.getUuid(),chart.id,start,end,d.gap,loop));
        }else audioEngine.region(null);
    }
    static double navigatorBeat(){
        var chart=ClientChartAccess.activeChart();
        if(chart==null)return 0;
        return playing()?cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.fromTime(chart,audioEngine.seconds()):Workstation.playerBeat(chart);
    }
    static void startConfiguredPlayback() {
        MinecraftClient client = MinecraftClient.getInstance();
        syncPlaybackPreference();
        client.setScreen(null);
        beginPlayback(client);
    }

    private static void beginPlayback(MinecraftClient client) {
        if (client.player == null || CHART_ENTRY_TRANSFER.isLoading() || TrackEditorClient.busy()) return;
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
        playbackStartBeat = activeChart == null ? 0.0 : activeChart.playbackStart(startBeat);
        if(activeChart!=null){
            var region=Workstation.data(activeChart);
            boolean loop=Workstation.looping(activeChart);
            if(region.in!=null||loop)playbackStartBeat=Math.max(0,region.start(activeChart)-(loop?region.lead:0));
            startBeat=playbackStartBeatIndex=Math.max(1,(int)Math.floor(playbackStartBeat)+1);
        }
        playbackStartSeconds = activeChart == null ? 0.0 : PlaybackCoordinates.songTimeAtBeat(activeChart, ChartTiming.prepare(activeChart), playbackStartBeat);
        audioTiming = AudioPlaybackTiming.at(0L, playbackStartSeconds, playbackPitchRate());
        playbackTimingProfile = null;
        pendingPlaybackCommand = String.format(Locale.ROOT, "rhythmc_play_beat_sync %d %s %.9f", startBeat, playbackMode, playbackPitchRate());
        startAudio(startBeat);
    }

    static void prepareEffectEditorPreview() {
        MinecraftClient client = MinecraftClient.getInstance();
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if ((!isEffectEditorCameraLocked() && !isTrackEditorCameraLocked()) || chart == null || chart.bpm <= 0 || effectEditorPreviewPrepared) return;
        if (playbackAudioRequested || audioEngine.isPlaying()) finishPlayback(client, true);
        syncPlaybackPreference();
        playbackMode = "scroll";
        effectEditorPreviewPrepared = true;
        effectEditorPlaybackRequested = false;
        effectEditorPlaybackPaused = false;
        effectEditorPlayheadBeat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), effectEditorPlayheadBeat));
        playbackStartBeat = effectEditorPlayheadBeat;
        playbackTimingProfile = ChartTiming.prepare(chart);
        playbackStartSeconds = PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, playbackStartBeat);
        sendCommand(client, isTrackEditorCameraLocked() ? "rhythmc_effect_preview_prepare track" : "rhythmc_effect_preview_prepare");
        sendCommand(client, "rhythmc_effect_preview_seek " + String.format(Locale.ROOT, "%.6f", effectEditorPlayheadBeat));
        pendingEffectEditorSeek = false;
    }

    static void toggleEffectEditorPlayback() {
        if(scrubbingStage){resumeAfterScrub=!resumeAfterScrub && effectEditorPlaybackPaused;return;}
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
        if (!effectEditorPreviewPrepared || !EditorStageCamera.beforePlay()) return;
        boolean resuming = effectEditorPlaybackPaused;
        if(Workstation.looping(chart)&&!resuming){
            var range=Workstation.data(chart);
            seekEffectEditorPreview(Math.max(0,range.start(chart)-range.lead));
        }
        flushEffectEditorPreviewSeek();
        startEffectEditorPlayback(effectEditorPlayheadBeat);
        HudEventOverlay.getInstance().showToast(resuming ? "继续预览" : "播放预览",
                resuming ? "继续播放" : isTrackEditorCameraLocked() ? "轨道预览已开始" : "特效预览已开始");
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
        try {
            ClientChartAccess.editConfig(next -> next.playbackPitchPercent = normalizedPercent);
        } catch (IOException exception) {
            ClientChartAccess.status("全局音高设置保存失败");
            return;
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
        HudEventOverlay.getInstance().showToast("暂停预览", isTrackEditorCameraLocked() ? "轨道预览已暂停" : "特效预览已暂停");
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

    public static void beginStageScrub() {
        if(scrubbingStage || !effectEditorPreviewPrepared || !isEditorStageView())return;
        scrubbingStage=true;
        resumeAfterScrub=isEffectEditorPlaybackRequested();
        if(resumeAfterScrub){
            audioEngine.pause();
            pendingPlaybackCommand=null;
            playbackAudioRequested=effectEditorPlaybackRequested=false;
            effectEditorPlaybackPaused=true;
        }
    }

    public static void endStageScrub() {
        if(!scrubbingStage)return;
        flushEffectEditorPreviewSeek();
        scrubbingStage=false;
        boolean resume=resumeAfterScrub;
        resumeAfterScrub=false;
        if(!effectEditorPreviewPrepared || !effectEditorPlaybackPaused)return;
        // The stage followed the cursor. Reposition the audio transport only once.
        audioEngine.seek(playbackStartSeconds,resume,playbackPitchRate());
        if(resume) {
            audioTiming=AudioPlaybackTiming.at(0L,playbackStartSeconds,playbackPitchRate());
            effectEditorPlaybackPaused=false;
            playbackAudioRequested=effectEditorPlaybackRequested=true;
            pendingPlaybackCommand="rhythmc_effect_preview_resume";
        }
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
            if (effectEditorPlaybackPaused && !scrubbingStage) audioEngine.seek(playbackStartSeconds, false, playbackPitchRate());
            return;
        }
        audioTiming = AudioPlaybackTiming.at(0L, playbackStartSeconds, playbackPitchRate());
        playbackAudioRequested = true;
        effectEditorPlaybackRequested = true;
        audioEngine.seek(playbackStartSeconds, true, playbackPitchRate());
        audioAttempted = true;
        playbackAudioDelayTicks = 0;
        pendingPlaybackCommand = "rhythmc_effect_preview_resume";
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
            updateRegion();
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
        playbackStopRequested = false;
        audioAttempted = false;
        playbackAudioDelayTicks = 0;
        pendingPlaybackCommand = null;
        startAudioAtBeat(effectEditorPlayheadBeat);
    }

    static void stopEffectEditorPreview() {
        scrubbingStage=resumeAfterScrub=false;
        EditorStageCamera.clear();
        MinecraftClient client = MinecraftClient.getInstance();
        pendingEffectEditorSeek = false;
        if (!effectEditorPreviewPrepared) return;
        effectEditorPlayheadBeat = effectEditorCurrentBeat();
        effectEditorPreviewPrepared = false;
        effectEditorPlaybackRequested = false;
        effectEditorPlaybackPaused = false;
        pendingPlaybackCommand = null;
        stopAudio();
        playbackAudioRequested = false;
        sendCommand(client, "rhythmc_effect_preview_close");
    }

    static void openEffectEditorCamera() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (effectEditorCameraLocked || !isEditorDimension(client)) return;
        EffectEditorCameraState cameraState;
        try {
            cameraState = EffectEditorCameraPreferences.getInstance().load();
        } catch (java.io.IOException | com.google.gson.JsonParseException | IllegalArgumentException | NullPointerException exception) {
            org.slf4j.LoggerFactory.getLogger("rhythmc_maker").error("无法读取特效编辑器摄像头位置", exception);
            ClientChartAccess.status("摄像头位置读取失败，请检查配置文件");
            return;
        }
        effectEditorCameraX = cameraState.horizontalOffset();
        effectEditorCameraHeight = cameraState.height();
        effectEditorCameraZOffset = cameraState.timelineOffset();
        effectEditorPreviousPerspective = client.options.getPerspective();
        effectEditorFov = client.options.getFov().getValue().floatValue();
        effectEditorCameraLocked = true;
        applyEffectEditorPerspective();
    }

    static void closeEffectEditorCamera() {
        if (!effectEditorCameraLocked) return;
        effectEditorCameraLocked = false;
        effectEditorFov = -1.0f;
        restoreEffectEditorPerspective();
        try {
            EffectEditorCameraPreferences.getInstance().save(new EffectEditorCameraState(
                    effectEditorCameraX, effectEditorCameraHeight, effectEditorCameraZOffset));
        } catch (java.io.IOException exception) {
            org.slf4j.LoggerFactory.getLogger("rhythmc_maker").error("无法保存特效编辑器摄像头位置", exception);
            ClientChartAccess.status("摄像头位置保存失败，请检查日志");
        }
    }

    private static void applyEffectEditorPerspective() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.getPerspective() != Perspective.FIRST_PERSON) {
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
        MinecraftClient client = MinecraftClient.getInstance();
        return effectEditorCameraLocked && client.currentScreen instanceof EffectTrackScreen && isEditorDimension(client);
    }

    public static void presentTrackEditorPreview(MinecraftClient client) {
        if (client.currentScreen instanceof TrackPreviewScreen editor) editor.presentPreview(client);
    }

    public static boolean isTimelineEditor(net.minecraft.client.gui.screen.Screen screen) {
        return screen instanceof EffectTrackScreen || screen instanceof TrackPreviewScreen;
    }

    public static boolean isTrackEditorCameraLocked() {
        var client = MinecraftClient.getInstance();
        return client.currentScreen instanceof TrackPreviewScreen && isEditorDimension(client);
    }

    private static double editorPreviewFrameBeat;

    /** Called once by Camera.update, after ticking and before drawing the world or either timeline. */
    public static Vec3d editorCameraPosition() {
        if (MinecraftClient.getInstance().currentScreen instanceof TrackPreviewScreen editor) {
            editorPreviewFrameBeat = effectEditorPreviewPrepared ? effectEditorCurrentBeat() : editor.idleCameraBeat();
            return editor.cameraPosition(editorPreviewFrameBeat);
        }
        editorPreviewFrameBeat = effectEditorCurrentBeat();
        return effectEditorCameraPosition(editorPreviewFrameBeat);
    }

    public static double editorPreviewFrameBeat() { return isEditorStageView() ? effectEditorCurrentBeat() : editorPreviewFrameBeat; }

    public static boolean isEditorStageView() { return EditorStageCamera.active(); }
    public static boolean isStudioStageView() {
        return isEditorStageView() && MinecraftClient.getInstance().currentScreen instanceof EffectTrackScreen editor
                && editor.secondVersion();
    }
    public static double editorStageSeconds() {
        if (stageAudioRunning()) return currentPlaybackSongTime();
        var chart = ClientChartAccess.resolveActiveChart();
        return chart == null ? playbackStartSeconds :
                PlaybackCoordinates.songTimeAtBeat(chart, playbackTimingProfile, effectEditorPlayheadBeat);
    }

    static boolean stageAudioRunning() { return isEffectEditorPlaybackRequested() && audioTiming.started(); }

    public static float editorCameraFov(float fallback) {
        if (MinecraftClient.getInstance().currentScreen instanceof TrackPreviewScreen editor) {
            return editor.previewFov() > 0 ? editor.previewFov() : fallback;
        }
        return effectEditorCameraFov(fallback);
    }

    private static Vec3d effectEditorCameraPosition(double beat) {
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return new Vec3d(effectEditorCameraX, effectEditorCameraHeight,
                PlaybackCoordinates.CHART_ORIGIN_Z + effectEditorCameraZOffset);
        double z = PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        return new Vec3d(effectEditorCameraX, effectEditorCameraHeight, z + effectEditorCameraZOffset);
    }

    public static void adjustEffectEditorCamera(double mouseDeltaX, double mouseDeltaY) {
        if (EditorStageCamera.requested() || !effectEditorPreviewPrepared || !isEffectEditorCameraLocked()
                || !Double.isFinite(mouseDeltaX) || !Double.isFinite(mouseDeltaY)) return;
        effectEditorCameraZOffset += mouseDeltaX * EFFECT_EDITOR_CAMERA_DRAG_SCALE * 0.5;
        effectEditorCameraX -= mouseDeltaY * EFFECT_EDITOR_CAMERA_DRAG_SCALE * 0.5;
    }

    public static void adjustEffectEditorCameraHeight(double wheelDelta) {
        if (EditorStageCamera.requested() || !effectEditorPreviewPrepared || !isEffectEditorCameraLocked() || !Double.isFinite(wheelDelta)) return;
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

    static void profileFrame(java.util.UUID owner){
        cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackProfile.frame(owner,
                PlayTestClient.active()?PlayTestClient.profileSeconds():audioEngine.isPlaying()?audioEngine.seconds():Double.NaN);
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

    private static void receiveEditorHud(EditorHudNotice notice) {
        canUndoTrackSnap = notice.undoAvailable();
        HudEventOverlay overlay = HudEventOverlay.getInstance();
        switch (notice.kind()) {
            case UNDO_STATE -> { }
            case START_BEAT -> overlay.showToast("起始 Beat 已修改", notice.detail());
            case SCROLL_PLAYBACK -> overlay.showToast("滚动播放", notice.detail());
            case FORMAL_PLAYBACK -> overlay.showToast("正式播放", notice.detail());
            case TRACK_PLAYBACK -> overlay.showToast("轨道播放", notice.detail());
            case SNAP, UNDO -> {
                boolean snap = notice.kind() == EditorHudNotice.Kind.SNAP;
                String key = snap ? "track-snap" : "track-snap-undo";
                if (notice.percent() >= 0 && notice.percent() < 100) {
                    overlay.updateTrackedProgress(key, snap ? "正在吸附音符" : "正在撤销吸附", notice.detail(), notice.percent());
                } else {
                    String action = snap ? "音符吸附" : "撤销吸附";
                    boolean success = notice.percent() == 100;
                    overlay.finishTrackedProgress(key, action + (success ? "完成" : "失败"), notice.detail(), success);
                }
            }
        }
    }

    static boolean canUndoTrackSnap() { return canUndoTrackSnap; }

    private static String playbackTitle() { return "scroll".equals(playbackMode) ? "滚动播放" : "track".equals(playbackMode) ? "轨道播放" : "正式播放"; }

    private static String playbackSpeedLabel() {
        return java.math.BigDecimal.valueOf(playbackPitchRate()).stripTrailingZeros().toPlainString() + "×";
    }

    private static void syncPlaybackPreference() {
        var config = ClientChartAccess.config();
        playbackMode = config.playbackMode;
    }

    private static boolean isShiftPressed(MinecraftClient client) {
        if (client.getWindow() == null) return false;
        long handle = client.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
            || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }

    public static boolean handleFlightSpeedKey(long window, int action, net.minecraft.client.input.KeyInput input) {
        if (input.key() < GLFW.GLFW_KEY_1 || input.key() > GLFW.GLFW_KEY_4
                || (input.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) != GLFW.GLFW_MOD_CONTROL
                || (action != GLFW.GLFW_PRESS && action != GLFW.GLFW_REPEAT)) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.currentScreen != null || client.getWindow().getHandle() != window
                || CHART_ENTRY_TRANSFER.isLoading() || !client.player.getAbilities().allowFlying) return false;
        if (action == GLFW.GLFW_PRESS) {
            int multiplier = 1 << (input.key() - GLFW.GLFW_KEY_1);
            client.player.getAbilities().setFlySpeed(0.05f * multiplier);
            HudEventOverlay.getInstance().showToast("飞行速度", "已切换为 " + multiplier + " 倍");
        }
        return true; // Consume the chord (including repeats), not ordinary hotbar number keys.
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
            if(chart.selectedStartBeat!=selectedPlaybackBeat){chart.preciseStartBeat=null;chart.selectedStartBeat=selectedPlaybackBeat;}
            Workstation.startMoved(chart);
        }
        return true;
    }

    private static void syncSelectedPlaybackBeat(ChartManifest chart) {
        if (chart == null || chart.id == null || chart.id.equals(selectedPlaybackChartId)&&selectedTempoEpoch==TrackEditorClient.tempoEpoch) return;
        selectedTempoEpoch=TrackEditorClient.tempoEpoch;
        selectedPlaybackChartId = chart.id;
        selectedPlaybackBeat = Math.max(1, Math.min(Math.max(1, chart.beatCount), chart.selectedStartBeat));
    }
    private static void renderHudEvents(DrawContext context) {
        if(PlayTestClient.active()){PlayTestClient.hud(context);return;}
        MinecraftClient client = MinecraftClient.getInstance();
        int scale = Math.max(1, (int) client.getWindow().getScaleFactor());
        int sidebarHeight = RegionClient.showsHud() || WEB_SIDEBAR.regionExiting() ? WebSidebarHud.viewportHeight(false,false,scale,true)
                : client.currentScreen == null && sidebarSnapshot != null
                ? WebSidebarHud.viewportHeight(sidebarSnapshot.hubContent(), !sidebarSnapshot.editingTrack().isEmpty(), scale,false) : 0;
        HudEventOverlay.getInstance().render(context, sidebarHeight);
    }

    private static void renderEditorSidebar(DrawContext drawContext) {
        if(PlayTestClient.active())return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden ||
                (client.currentScreen != null && !(client.currentScreen instanceof RegionScreen))) return;
        var workshop=StyleClient.hud(client);
        if(workshop!=null) {
            WEB_SIDEBAR.render(drawContext,"workshop",workshop);
            return;
        }
        var region=RegionClient.hud();
        if(region!=null && client.currentScreen==null)RegionScreen.renderToolbar(client);
        SidebarSnapshot snapshot = sidebarSnapshot;
        if(snapshot==null) {
            if(region==null){
                WEB_SIDEBAR.render(drawContext,sidebarSnapshotContext,null);
                return;
            }
            snapshot=new SidebarSnapshot("制谱器","","",0,new String[0],false);
        }
        WEB_SIDEBAR.render(drawContext, sidebarSnapshotContext,
                new WebSidebarHud.Content(snapshot.status(), snapshot.currentTime(), snapshot.totalTime(),
                        snapshot.progress(), snapshot.details(), snapshot.hubContent(), snapshot.editingTrack(), region));
    }

    private static void updateEditorSidebarSnapshot(MinecraftClient client) {
        if (client.player == null || (client.currentScreen != null && !(client.currentScreen instanceof RegionScreen))) {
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
                }, false, TrackEditorClient.activeLabel(chart));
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
        sidebarRefreshRequested = true;
    }

    private record SidebarSnapshot(String status, String currentTime, String totalTime, double progress,
                                   String[] details, boolean hubContent, String editingTrack) {
        SidebarSnapshot(String status, String currentTime, String totalTime, double progress, String[] details, boolean hubContent) {
            this(status, currentTime, totalTime, progress, details, hubContent, "");
        }
    }

    static double easeHudProgress(double current, double target, double deltaSeconds) {
        if (!Double.isFinite(current)) return target;
        double delta = Double.isFinite(deltaSeconds) ? Math.max(0.0, Math.min(0.1, deltaSeconds)) : 0.0;
        double amount = 1.0 - Math.exp(-delta * 18.0);
        return current + (target - current) * amount;
    }

    static float hudVisualScale(double guiScale, int scaledScreenWidth) {
        float scale = (float) Math.min(1.0, 2.5 / Math.max(1.0, guiScale));
        return Math.min(scale, Math.max(0.1f, (scaledScreenWidth - 24.0f) / 240.0f));
    }

    static int hudPlaybackCardHeight(float scale, int detailLineCount) {
        int detailY = Math.round(52 * scale);
        int requiredHeight = Math.max(Math.round(46 * scale), detailY + Math.max(0, detailLineCount) * 10 + 6);
        return (int) Math.ceil(requiredHeight / scale);
    }

    private static boolean isHubDimension(MinecraftClient client) {
        return client.player != null && client.player.getEntityWorld().getRegistryKey().equals(net.minecraft.world.World.OVERWORLD);
    }
    private static String formatHudTime(double seconds) {
        int totalCentiseconds = Math.max(0, (int) Math.floor(seconds * 100.0));
        int minutes = totalCentiseconds / 6000;
        return String.format(Locale.ROOT, "%02d:%05.2f", minutes, (totalCentiseconds % 6000) / 100.0);
    }

    static String confirmedEditorChartId() { return CHART_ENTRY_TRANSFER.confirmedChartId(); }

    // The requesting timeline already locks input. Closing it here would discard its draft
    // before the completion packet can update the toolbar.
    private static boolean waitingForGrid(MinecraftClient client) {
        return client.player != null && RhythmcMaker.isEditorTrackAdjustmentPending(client.player.getUuid())
                && (client.currentScreen instanceof TrackEditorScreen && TrackEditorClient.busy()
                || client.currentScreen instanceof EffectTrackScreen fx && fx.changingDivisions());
    }

    static boolean canEditTracks(MinecraftClient client) {
        if(PlayTestClient.active())return false;
        return client.player != null && TrackEditorClient.matches(client, null)
                && !CHART_ENTRY_TRANSFER.isLoading() && (!ClientSceneAccess.operationBusy() || waitingForGrid(client)) && !inSceneEditor(client)
                && !playbackSessionActive && (!effectEditorPreviewPrepared || client.currentScreen instanceof TrackPreviewScreen);
    }

    static boolean isEditorDimension(MinecraftClient client) {
        if (client.player == null) return false;
        var dimension = client.player.getEntityWorld().getRegistryKey().getValue();
        return cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.isChartWorld(client.player.getEntityWorld().getRegistryKey())
            || dimension.equals(RhythmcMaker.CHARTER_DIMENSION.getValue());
    }

    private static void preloadActiveChartAudio() {
        try {
            ChartManifest chart = ClientChartAccess.resolveActiveChart();
            if (chart == null || chart.id == null || chart.id.equals(preloadedAudioChartId)) return;
            Path audio = ClientChartAccess.activeAudioPath();
            if (!Files.isRegularFile(audio)) return;
            preloadedAudioChartId = chart.id;
            if (!audio.equals(CHART_ENTRY_TRANSFER.audioFor(chart))) {
                audioEngine.open(audio, 0.0, playbackPitchRate(), ClientChartAccess.config().musicVolumeMultiplier, false);
            }
        } catch (IOException | RuntimeException ignored) {
            // Playback reports the actionable error if the chart audio is missing or unreadable.
        }
    }

    private static void startAudio(int startBeat) {
        startAudioAtBeat(startBeat==playbackStartBeatIndex?playbackStartBeat:PlaybackCoordinates.beatAtIndex(startBeat));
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
            updateRegion();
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
        boolean wasPlaying = playbackSessionActive || playbackAudioRequested || effectEditorPlaybackRequested;
        stopAudio();
        playbackAudioRequested = false;
        playbackSessionActive = false;
        playbackPaused = false;
        sidebarRefreshRequested = true;
        pendingPlaybackCommand = null;
        if (wasPlaying && !effectEditorPreviewPrepared) HudEventOverlay.getInstance().showToast(playbackTitle() + "已停止", playbackSpeedLabel());
        if (stopServer && effectEditorPreviewPrepared) {
            sendCommand(client, "rhythmc_effect_preview_seek " + String.format(Locale.ROOT, "%.6f", effectEditorPlayheadBeat));
        } else if (stopServer && !playbackStopRequested) {
            playbackStopRequested = true;
            sendCommand(client, "rhythmc_stop_playback");
        }
    }

    private static void renderTempoLabels(WorldRenderContext context) {
        if(PlayTestClient.active())return;
        var mc=MinecraftClient.getInstance();
        var points=TrackEditorClient.tempos;
        if(points.isEmpty()||mc.player==null||!isEditorDimension(mc)||isEditorStageView()||playbackSessionActive&&!effectEditorPreviewPrepared)return;
        var c=ClientChartAccess.activeChart();
        if(c==null||TrackEditorClient.state==null||!c.id.equals(TrackEditorClient.state.chart()))return;
        var camera=mc.gameRenderer.getCamera();var eye=camera.getCameraPos();
        double x=-Math.floor(c.laneCount/2d)-3.5;
        if(Math.abs(eye.x-x)>80)return;
        var matrices=context.matrices();
        int lo=0,hi=points.size();
        while(lo<hi){int mid=(lo+hi)>>>1;
            if(PlaybackCoordinates.editorWorldZAtBeat(c,points.get(mid).beat)>eye.z+88)lo=mid+1;else hi=mid;}
        for(int i=lo;i<points.size();i++){
            var p=points.get(i);
            double z=PlaybackCoordinates.editorWorldZAtBeat(c,p.beat)-eye.z;
            if(z< -88)break;
            String label="BPM "+java.math.BigDecimal.valueOf(p.bpm).stripTrailingZeros().toPlainString();
            matrices.push();
            try{
                matrices.translate(x-eye.x,68.0-eye.y,z);
                matrices.multiply(camera.getRotation());
                matrices.scale(.086f,-.086f,.086f);
                mc.textRenderer.draw(label,-mc.textRenderer.getWidth(label)*.5f,-mc.textRenderer.fontHeight*.5f,0xffffffff,true,
                        matrices.peek().getPositionMatrix(),context.consumers(),
                        net.minecraft.client.font.TextRenderer.TextLayerType.NORMAL,0,0xf000f0);
            }finally{matrices.pop();}
        }
    }

    private static void renderScrollPlaybackBox(WorldRenderContext context) {
        if(PlayTestClient.active())return;
        if (isEditorStageView()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        boolean frozenEditorPreview = effectEditorPreviewPrepared && (isEffectEditorCameraLocked() || isTrackEditorCameraLocked()) && !playbackAudioRequested;
        if ((!playbackAudioRequested && !frozenEditorPreview) || !"scroll".equals(playbackMode) || client.player == null || !isEditorDimension(client)) return;
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        if (chart == null) return;

        double centerZ;
        if (effectEditorPreviewPrepared) {
            boolean editorCamera = isEffectEditorCameraLocked() || isTrackEditorCameraLocked();
            centerZ = PlaybackCoordinates.editorWorldZAtBeat(chart,
                    editorCamera ? editorPreviewFrameBeat() : effectEditorCurrentBeat());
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
    public static void captureUseClick() { USE_CLICK_GATE.capture(); }
    public static boolean consumeUseClick() { return USE_CLICK_GATE.consume(); }
    public static boolean isSceneOperationBusy() { return ClientSceneAccess.operationBusy(); }

    private static boolean inSceneEditor(MinecraftClient client) {
        return client.player != null && isEditorDimension(client)
                && client.player.getInventory().getStack(RhythmcMaker.SCENE_SETTINGS_SLOT).isOf(RhythmcMaker.SCENE_SETTINGS_ITEM);
    }

    public static boolean handleSceneSettingsUse(MinecraftClient client, boolean freshClick) {
        if (client.currentScreen != null || !inSceneEditor(client)) return false;
        var state = sceneSettingSelection;
        boolean compass = client.player.getMainHandStack().isOf(RhythmcMaker.SCENE_SETTINGS_ITEM);
        boolean selecting = state != null && state.armed != SceneSettingSelectionState.NONE;
        if (!compass && !selecting) return false;
        if (!freshClick || CHART_ENTRY_TRANSFER.isLoading() || ClientSceneAccess.operationBusy()
                || state != null && state.pending) return true;
        if (selecting && client.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var block = hit.getBlockPos();
            int y = SceneEditStorage.SCENE_CENTER_Y, z = SceneEditStorage.SCENE_CENTER_Z;
            boolean spawn = state.armed == SceneSettingSelectionState.SPAWN;
            var stage = spawn ? SceneSettingSelection.spawnOnBlock(state.settings.stage(), block.getX(), block.getY(),
                    block.getZ(), state.centerX, y, z) : SceneSettingSelection.judgeAtZ(state.settings.stage(), hit.getPos().z, z);
            if (!SceneSettingSelection.insideWorkArea(block.getX() - state.centerX, block.getY() - y, block.getZ() - z)
                    || !SceneSettingSelection.isValidStage(stage)) {
                HudEventOverlay.getInstance().showToast("未选中有效方块", "请选择工作区内有效位置；手持指南针对空气右键可取消");
                return true;
            }
            state.armed = SceneSettingSelectionState.NONE;
            state.reopenOnUpdate = true;
            sendSceneSettingsUpdate(state, state.settings.withStage(stage));
        } else if (compass && !sceneSettingsOpenRequested && ClientPlayNetworking.canSend(SceneSettings.Fetch.ID)) {
            cancelSceneSelection();
            sceneSettingsOpenRequested = true;
            ClientPlayNetworking.send(new SceneSettings.Fetch());
        }
        return true;
    }

    static void openSceneSettingsScreen() {
        MinecraftClient.getInstance().setScreen(new SceneSettingsScreen());
    }

    static void finishSceneSettings() {
        sceneSettingsOpenRequested = false;
        sceneSettingSelection = null;
        SceneEditorGuides.clear();
    }

    static void cancelSceneSelection() {
        SceneSettingSelectionState state = sceneSettingSelection;
        if (state != null && state.armed != SceneSettingSelectionState.NONE) {
            state.armed = SceneSettingSelectionState.NONE;
        }
    }

    static SceneSettingSelectionState sceneSettingSelection() { return sceneSettingSelection; }

    static void armSceneSpawnSelection() {
        if (sceneSettingSelection != null && !sceneSettingSelection.pending) {
            sceneSettingSelection.armed = SceneSettingSelectionState.SPAWN;
            MinecraftClient.getInstance().setScreen(null);
        }
    }

    static void armSceneJudgeSelection() {
        if (sceneSettingSelection != null && !sceneSettingSelection.pending) {
            sceneSettingSelection.armed = SceneSettingSelectionState.JUDGE;
            MinecraftClient.getInstance().setScreen(null);
        }
    }

    static void changeSceneJudgeDistance(double delta) {
        SceneSettingSelectionState state = sceneSettingSelection;
        if (state == null || state.pending) return;
        sendSceneSettingsUpdate(state, state.settings.withStage(state.settings.stage().withJudgeDistance(
                state.settings.stage().judgeDistance() + delta)));
    }

    static void resetSceneColors() {
        SceneSettingSelectionState state = sceneSettingSelection;
        if (state == null || state.pending) return;
        sendSceneSettingsUpdate(state, state.settings.withColors(new SceneManifest.Colors(
                state.settings.colors().border(), SceneManifest.Colors.defaults().frames(), java.util.List.of())));
    }

    static void setSceneBorder(String id) {
        SceneSettingSelectionState state = sceneSettingSelection;
        if (state == null || state.pending) return;
        sendSceneSettingsUpdate(state, state.settings.withColors(new SceneManifest.Colors(id,
                state.settings.colors().frames(), java.util.List.of())));
    }

    static void setSceneFrameColor(String name, String id) {
        SceneSettingSelectionState state = sceneSettingSelection;
        if (state == null || state.pending) return;
        var frames = new java.util.LinkedHashMap<>(state.settings.colors().frames());
        frames.put(name, id);
        sendSceneSettingsUpdate(state, state.settings.withColors(new SceneManifest.Colors(
                state.settings.colors().border(), frames, java.util.List.of())));
    }

    private static void sendSceneSettingsUpdate(SceneSettingSelectionState state, SceneSettings settings) {
        state.pending = true;
        ClientPlayNetworking.send(new SceneSettings.Update(state.sceneId, settings));
    }

    static final class SceneSettingSelectionState {
        static final int NONE = 0, SPAWN = 1, JUDGE = 2;
        final String sceneId;
        final int centerX;
        SceneSettings settings;
        int armed;
        boolean pending;
        boolean reopenOnUpdate;
        SceneSettingSelectionState(String sceneId, int centerX, SceneSettings settings) {
            this.sceneId = sceneId; this.centerX = centerX; this.settings = settings;
        }
    }
    public static boolean tryOpenNoteEditor(MinecraftClient client) {
        if (TrackEditorClient.busy()) return false;
        if (client.player == null || client.currentScreen != null || !isEditorDimension(client)
                || !RhythmcMaker.isNoteEditTool(client.player.getMainHandStack())) return false;
        ChartManifest chart = ClientChartAccess.resolveActiveChart();
        NoteTargetResolver.Reference reference = NoteTargetResolver.resolve(client, chart);
        if (reference == null) {
            HudEventOverlay.getInstance().showToast("未选中音符", "请右键点击要编辑的音符");
            sendClientFeedback(client.player, Text.literal("没有选中音符"));
            return true;
        }
        ClientChartAccess.noteEditingSnapshotAsync(reference.chartId(), reference.noteId(),
                reference.x(), reference.y(), reference.z()).whenComplete((target, failure) -> client.execute(() -> {
            if (failure != null || target == null) {
                HudEventOverlay.getInstance().showToast("未选中音符", "请右键点击要编辑的音符");
                if (client.player != null) sendClientFeedback(client.player, Text.literal("没有选中音符"));
                return;
            }
            client.setScreen(new NoteEditScreen(target.chart(), target.note()));
        }));
        return true;
    }
    private static boolean isRhythmcScreen(net.minecraft.client.gui.screen.Screen screen) {
        return screen instanceof EffectTrackScreen || screen instanceof TrackPreviewScreen || screen instanceof TrackWheelScreen || screen instanceof NoteEditScreen
                || screen instanceof StyleScreen || screen instanceof RegionScreen || screen instanceof SceneSettingsScreen || screen instanceof AboutScreen
                || screen instanceof ChartMenuScreen || screen instanceof PlaybackMenuScreen
                || screen instanceof StartChartWorkspaceScreen
                || screen instanceof SnapConfirmScreen || screen instanceof SupportQrScreen;
    }
    public static boolean shouldHideEditorHud(net.minecraft.client.gui.screen.Screen screen) {
        return screen instanceof StartChartWorkspaceScreen || screen instanceof TrackPreviewScreen || screen instanceof EffectTrackScreen;
    }
    private static boolean isRhythmcMenuItem(Item item) {
        if (item == RhythmcMaker.PLAYBACK_PAUSE_ITEM || item == RhythmcMaker.PLAYBACK_FORWARD_ITEM
                || item == RhythmcMaker.PLAYBACK_REWIND_ITEM) return true;
        return item == RhythmcMaker.START_CHART_ITEM || RhythmcMaker.isAboutMenuItem(item)
                || item == RhythmcMaker.SETTINGS_ITEM || item == RhythmcMaker.CHART_MENU_ITEM
                || item == RhythmcMaker.MORE_SETTINGS_ITEM
                || item == RhythmcMaker.MORE_OPTIONS_RETURN_ITEM
                || item == RhythmcMaker.SCENE_EDITOR_ITEM
                || item == RhythmcMaker.EFFECT_TRACK_ITEM || item == RhythmcMaker.TRACK_EDITOR_ITEM || item == RhythmcMaker.SAVE_SCENE_ITEM
                || item == RhythmcMaker.REGION_EDITOR_ITEM || item == RhythmcMaker.SCENE_SETTINGS_ITEM || item == RhythmcMaker.PLAY_ITEM;
    }
    private static void sendClientFeedback(net.minecraft.client.network.ClientPlayerEntity player, Text message) {
        String value = message.getString();
        if (value.contains("失败") || value.contains("无法") || value.contains("不能")
                || value.contains("没有") || value.contains("请先")) player.sendMessage(message, false);
    }

    private static void renderOperationProgress(DrawContext drawContext) {
        if(PlayTestClient.active())return;
        MinecraftClient client = MinecraftClient.getInstance();
        HudEventOverlay events = HudEventOverlay.getInstance();
        if (client.player == null) { events.finishProgress(); return; }
        if (client.getServer() == null) return;
        if (client.currentScreen instanceof SceneEditScreen sceneScreen && sceneScreen.hasSceneCreationProgress()) {
            events.finishProgress();
            return;
        }
        RhythmcMaker.EditorOperationProgress progress = RhythmcMaker.editorOperationProgress(client.player.getUuid());
        if (progress == null || !isHudProgressLabel(progress.label())) { events.finishProgress(); return; }
        events.updateProgress(progress.label(), "请稍候", progress.percent());
    }

    private static boolean isHudProgressLabel(String label) {
        return label.equals("正在保存场景") || label.equals("正在生成场景")
                || label.equals("正在生成制谱器轨道") || label.equals("正在调整制谱器轨道")
                || label.equals("正在同步轨道音符");
    }
    public static void sendChartCommand(String command) { sendCommand(MinecraftClient.getInstance(), command); }
    private static void sendCommand(MinecraftClient client, String command) { if (client.player != null) client.player.networkHandler.sendChatCommand(command); }
}
