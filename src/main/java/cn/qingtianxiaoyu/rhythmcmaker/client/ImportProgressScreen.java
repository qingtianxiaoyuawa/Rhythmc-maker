package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImportProgressDialog;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartImportProgress;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

final class ImportProgressScreen extends Screen {
    private final State state;
    private final String importType;
    private long successVisibleAtNanos;

    ImportProgressScreen(State state, String importType) {
        super(Text.literal("导入谱面"));
        this.state = state;
        this.importType = importType;
    }

    @Override
    protected void init() { }

    @Override
    public void tick() {
        if (state.awaitingSceneImport && state.chart != null) {
            if (ClientChartAccess.isChartImporting(state.chart.id)) {
                state.update(88, "正在写入导入场景...");
                return;
            }
            String sceneFailure = ClientChartAccess.sceneImportFailure(state.chart.id);
            if (sceneFailure != null) {
                ClientChartAccess.rollbackFailedImportAsync(state.chart.id);
                state.fail(new java.io.IOException(sceneFailure));
                return;
            }
            state.awaitingSceneImport = false;
            state.success(state.chart);
        }
        if (!state.finished) return;
        if (state.failure != null) return;
        if (successVisibleAtNanos == 0L) successVisibleAtNanos = System.nanoTime();
        if (System.nanoTime() - successVisibleAtNanos >= 1_000_000_000L && state.chart != null) {
            ClientChartAccess.status("导入成功");
            client.setScreen(new StartChartWorkspaceScreen());
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            ChartImportProgress progress = new ChartImportProgress(null, state.stage, state.percent, 100);
            if (ImportProgressDialog.render(importType, progress, state.failure, "返回开始写谱主菜单")) {
                client.setScreen(new StartChartWorkspaceScreen());
            }
        } finally {
            ImGuiRuntime.endFrame();
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return state.failure != null;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        ImGuiRuntime.discardPendingDrawData();
    }

    static final class State {
        volatile int percent;
        volatile String message = "准备导入...";
        volatile ChartImportProgress.Stage stage = ChartImportProgress.Stage.PREPARING;
        volatile boolean finished;
        volatile Throwable failure;
        volatile ChartManifest chart;
        volatile boolean awaitingSceneImport;

        void update(int percent, String message) {
            this.percent = Math.max(0, Math.min(99, percent));
            this.message = message;
            this.stage = stageFor(message);
        }

        void awaitSceneImport(ChartManifest chart) {
            this.chart = chart;
            this.awaitingSceneImport = true;
            this.message = "等待场景导入完成...";
            this.stage = ChartImportProgress.Stage.IMPORTING_SCENES;
        }

        void success(ChartManifest chart) {
            this.chart = chart;
            this.percent = 100;
            this.message = "导入完成";
            this.stage = ChartImportProgress.Stage.COMPLETED;
            this.finished = true;
        }

        void fail(Throwable failure) {
            this.failure = failure;
            this.message = "导入失败";
            this.finished = true;
        }

        private static ChartImportProgress.Stage stageFor(String message) {
            if (message.contains("音频")) return ChartImportProgress.Stage.READING_AUDIO;
            if (message.contains("场景")) return ChartImportProgress.Stage.INITIALIZING_SCENES;
            if (message.contains("读取") || message.contains("转换")) return ChartImportProgress.Stage.READING_CHART;
            if (message.contains("维度") || message.contains("绑定")) return ChartImportProgress.Stage.WRITING_CHART;
            return ChartImportProgress.Stage.PREPARING;
        }
    }
}
