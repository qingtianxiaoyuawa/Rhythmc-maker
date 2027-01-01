package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectEditorImGuiView;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * ImGui-backed effect editor screen. The world remains visible behind the editor.
 */
public final class EffectTrackScreen extends Screen {
    private final ChartManifest chart;
    private final EffectEditorImGuiView editor;
    private final boolean second;
    private boolean previewInitialized;
    private boolean disposed;
    private java.util.concurrent.CompletableFuture<Boolean> layoutRequest;
    private java.util.concurrent.CompletableFuture<Boolean> layoutPoll;
    private int requestedDivisions;
    private java.util.concurrent.CompletableFuture<Void> saveRequest;
    private boolean closeAfterSave;

    EffectTrackScreen(boolean second) {
        this(ClientChartAccess.resolveActiveChart(), second);
    }

    private EffectTrackScreen(ChartManifest chart, boolean second) {
        super(Text.literal("RhythMC 特效编辑器"));
        this.chart = chart;
        this.second = second;
        this.editor = new EffectEditorImGuiView(chart, this::save, this::closeEditor,
                RhythmcMakerClient::toggleEffectEditorPlayback,
                RhythmcMakerClient::replayEffectEditorPlayback,
                RhythmcMakerClient::seekEffectEditorPreview, ClientChartAccess::status, this::requestDivisions,
                RhythmcMakerClient::setPlaybackPitchPercent, second, this::saveAndClose);
    }

    @Override
    protected void init() {
        super.init();
        if (!previewInitialized) {
            RhythmcMakerClient.openEffectEditorCamera();
            RhythmcMakerClient.seekEffectEditorPreview(editor.playheadBeat());
            RhythmcMakerClient.prepareEffectEditorPreview();
            previewInitialized = true;
        }
    }

    @Override
    public void render(DrawContext drawContext, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client,editor::routeSpatialInput)) return;
        try {
            editor.render(client);
            EditorStageCamera.frame(editor.viewport(),editor.isInputLocked() || editor.blocksStageShortcut(),editor.stageRevision());
        } finally {
            ImGuiRuntime.endFrame();
            if (client.currentScreen != this) ImGuiRuntime.discardPendingDrawData();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext drawContext, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void blur() {
    }

    @Override
    protected void applyBlur(DrawContext drawContext) {
    }

    @Override
    public void removed() {
        RhythmcMakerClient.stopEffectEditorPreview();
        RhythmcMakerClient.closeEffectEditorCamera();
        ImGuiRuntime.discardPendingDrawData();
        disposeEditor();
        super.removed();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        // ImGui consumes the wheel in the active preview window during its own
        // frame. Keep Minecraft's callback consumed so the event cannot also
        // reach an unrelated screen control.
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (editor.pictureKey(input)) return true;
        if (editor.draggingSpatial()) {
            if (input.isEscape()) editor.escapePressed(false);
            return true;
        }
        boolean consumed=(!StageFlight.captured()&&editor.helpKey(input))||EditorStageCamera.control(input);
        if (input.isEscape()) {
            if(editor.escapePressed(consumed))return true;
            if (ClientSceneAccess.operationBusy()) {
                ClientChartAccess.status("场景操作正在进行，请完成后再退出特效编辑器");
                return true;
            }
            closeEditor();
            return true;
        }
        if (consumed) return true;
        if (EditorStageCamera.press(input, editor.isInputLocked() || editor.blocksStageShortcut())) return true;
        if (editor.isInputLocked()) return true;
        editor.handlePlaybackKey(input);
        return true;
    }

    @Override
    public boolean keyReleased(KeyInput input) {
        EditorStageCamera.release(input.key());
        editor.handlePlaybackKeyRelease(input);
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    private void saveAndClose() {
        if (save()) {
            closeAfterSave = true;
            editor.acceptSaveAndClose();
        }
    }

    private boolean save() {
        if (chart == null || editor.isInputLocked() || saveRequest != null) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getServer() == null || client.player == null) return false;
        try { editor.saveToChart(); } catch (RuntimeException invalid) { editor.markSaveFailed("无法保存：" + invalid.getMessage()); return false; }
        java.util.List<com.google.gson.JsonObject> effects = new java.util.ArrayList<>();
        for (com.google.gson.JsonObject effect : chart.effects) effects.add(effect.deepCopy());
        var layout = chart.effectEditorLayout == null ? null : chart.effectEditorLayout.copy();
        editor.setInputLocked(true, "正在保存特效轨道……");
        var completion = new java.util.concurrent.CompletableFuture<Void>();
        saveRequest = completion;
        java.util.UUID playerId = client.player.getUuid();
        String chartId = chart.id;
        net.minecraft.server.MinecraftServer server = client.getServer();
        server.execute(() -> {
            try {
                net.minecraft.server.network.ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
                if (player == null) throw new java.io.IOException("玩家已离开制谱器");
                if (!java.util.Objects.equals(RhythmcMaker.activeChart(player), chartId))
                    throw new java.io.IOException("活动谱面已变更");
                RhythmcMaker.saveEffectEditorAndWaitForPersistence(server, player, effects, layout)
                        .whenComplete((unused, error) -> {
                            if (error == null) completion.complete(null);
                            else completion.completeExceptionally(error);
                        });
            } catch (java.io.IOException | RuntimeException exception) {
                completion.completeExceptionally(exception);
            }
        });
        return true;
    }

    private void closeEditor() {
        if (editor.isInputLocked()) return;
        if (!editor.hasUnsavedChanges()) {
            closeConfirmed();
            return;
        }
        editor.requestClose(this::closeConfirmed);
    }

    boolean secondVersion() { return second; }
    long stageRevision() { return editor.stageRevision(); }
    String stageDraft() { return editor.stageDraft(); }
    void stageMessage(String text) { editor.setStageMessage(text); }

    public void presentPreview(MinecraftClient client) {
        editor.presentPreview(client);
    }

    boolean changingDivisions() { return layoutRequest != null; }

    private void requestDivisions(int divisions) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (chart == null || client.player == null || client.getServer() == null || editor.isInputLocked()) return;
        requestedDivisions = divisions;
        editor.setInputLocked(true, "正在同步每 Beat 分数，请等待……");
        RhythmcMakerClient.stopEffectEditorPreview();
        java.util.UUID playerId = client.player.getUuid();
        net.minecraft.server.MinecraftServer server = client.getServer();
        layoutRequest = new java.util.concurrent.CompletableFuture<>();
        server.execute(() -> {
            net.minecraft.server.network.ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
            try {
                layoutRequest.complete(player != null && cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.updateEffectEditorDivisions(player, divisions));
            } catch (java.io.IOException | com.mojang.brigadier.exceptions.CommandSyntaxException exception) {
                layoutRequest.complete(false);
            }
        });
    }

    @Override
    public void tick() {
        super.tick();
        if (saveRequest != null && saveRequest.isDone()) {
            boolean saved = !saveRequest.isCompletedExceptionally();
            editor.setInputLocked(false, saved ? "已保存特效轨道" : "保存失败，请重试");
            if (saved) editor.markSaved("已保存特效轨道");
            else editor.markSaveFailed("保存失败，请重试");
            saveRequest = null;
            if (saved && closeAfterSave) { closeAfterSave = false; closeConfirmed(); }
            else if (!saved) closeAfterSave = false;
        }
        if (!editor.isInputLocked() || layoutRequest == null || !layoutRequest.isDone()) return;
        if (!layoutRequest.join()) {
            finishLayout(false);
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getServer() == null || client.player == null) {
            finishLayout(false);
            return;
        }
        if (layoutPoll == null) {
            java.util.UUID playerId = client.player.getUuid();
            layoutPoll = new java.util.concurrent.CompletableFuture<>();
            client.getServer().execute(() -> layoutPoll.complete(cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.isEditorTrackAdjustmentPending(playerId)));
        } else if (layoutPoll.isDone()) {
            if (!layoutPoll.join()) finishLayout(true);
            else layoutPoll = null;
        }
    }

    private void finishLayout(boolean successful) {
        if (successful) {
            cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout layout = cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout.of(chart.laneCount, requestedDivisions, chart.trackHeight);
            layout.applyTo(chart);
            if (chart.notes != null) {
                cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.Prepared timing = cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(chart);
                for (ChartManifest.Note note : chart.notes) {
                    note.time = timing.beatToSeconds(note.beat);
                    note.z = cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates.editorWorldZAtBeat(chart, note.beat);
                }
            }
            chart.trackLength = Math.max(8, Math.max(1, chart.beatCount) * chart.divisionsPerBeat);
            ClientChartAccess.applyLocalLayout(layout);
        }
        editor.setInputLocked(false, successful ? "制谱器轨道调整完成 · 每 Beat "+requestedDivisions+" 分" : "同步失败，已恢复旧值");
        layoutRequest = null;
        layoutPoll = null;
        RhythmcMakerClient.prepareEffectEditorPreview();
    }

    private void closeConfirmed() {
        MinecraftClient.getInstance().setScreen(null);
    }

    private void disposeEditor() {
        if (disposed) return;
        disposed = true;
        editor.dispose();
    }
}
