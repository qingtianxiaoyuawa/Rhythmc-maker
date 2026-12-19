package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartImportProgress;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartCreationProgress;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;

public final class ImportProgressDialog {
    private static final String WINDOW_ID = "导入进度##chart-import-progress";

    private ImportProgressDialog() {
    }

    public static boolean render(String importType, ChartImportProgress progress, Throwable failure, String returnButtonLabel) {
        int percent = progress.percent();
        String title = percent == 100 ? "导入成功" : "正在导入 " + importType + " 谱面";
        return renderDialog(WINDOW_ID, title, progress.stage().label(), percent, failure, returnButtonLabel);
    }

    public static boolean renderCreation(ChartCreationProgress progress, Throwable failure, String returnButtonLabel) {
        int percent = progress.percent();
        String title = percent == 100 ? "谱面创建成功" : "正在创建谱面";
        return renderDialog("创建进度##chart-creation-progress", title, progress.stage().label(), percent,
                failure, returnButtonLabel);
    }

    public static boolean renderSceneCreation(String stageLabel, int percent, Throwable failure,
                                              String returnButtonLabel) {
        int clamped = Math.max(0, Math.min(100, percent));
        String title = clamped == 100 ? "场景创建成功" : "正在创建场景";
        return renderDialog("场景创建进度##scene-creation-progress", title, stageLabel, clamped,
                failure, returnButtonLabel);
    }

    private static boolean renderDialog(String windowId, String title, String stageLabel, int percent,
                                        Throwable failure, String returnButtonLabel) {
        boolean closeRequested = false;
        float displayWidth = ImGui.getIO().getDisplaySizeX();
        float displayHeight = ImGui.getIO().getDisplaySizeY();
        float availableWidth = Math.max(1.0f, displayWidth - 24.0f);
        float availableHeight = Math.max(1.0f, displayHeight - 24.0f);
        float width = Math.min(availableWidth, 640.0f);
        float height = Math.min(availableHeight, failure == null ? 240.0f : 360.0f);

        ImGui.getBackgroundDrawList().addRectFilled(0.0f, 0.0f, displayWidth, displayHeight, 0xA6000000);
        ImGui.setNextWindowPos((displayWidth - width) * 0.5f, (displayHeight - height) * 0.5f, ImGuiCond.Always);
        ImGui.setNextWindowSize(width, height, ImGuiCond.Always);
        boolean visible = ImGui.begin(windowId, ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize
                | ImGuiWindowFlags.NoMove);
        if (visible) {
            ImGui.textColored(failure == null ? 0xFFFFCE95 : 0xFF9296FF, title);
            ImGui.separator();
            ImGui.text("当前类型：" + stageLabel);
            renderProgressBar(percent, failure != null);
            ImGui.text("进度：" + percent + "%");
            if (failure != null) {
                ImGui.separator();
                String message = failure.getMessage();
                ImGui.pushTextWrapPos(ImGui.getCursorPosX() + width - 32.0f);
                ImGui.textColored(1.0f, 0.35f, 0.35f, 1.0f,
                        message == null || message.isBlank() ? "导入失败" : message);
                ImGui.popTextWrapPos();
                closeRequested = ImGui.button(returnButtonLabel + "##chart-import-return", -1.0f, 34.0f);
            } else if (percent == 100) {
                ImGui.textColored(0.4f, 0.9f, 0.55f, 1.0f, "即将返回开始写谱主界面");
                closeRequested = ImGui.button(returnButtonLabel + "##chart-import-return", -1.0f, 34.0f);
            }
        }
        ImGui.end();
        return closeRequested;
    }

    private static void renderProgressBar(int percent, boolean failed) {
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        float width = Math.max(1.0f, ImGui.getContentRegionAvailX());
        float height = 18.0f;
        ImGui.invisibleButton("##chart-import-progress-bar", width, height);
        ImGui.getWindowDrawList().addRectFilled(x, y + 4, x + width, y + height - 4, 0xFF413123, 5.0f);
        float filled = width * Math.max(0, Math.min(100, percent)) / 100.0f;
        if (filled > 0.0f) {
            int color = failed ? 0xFF7778FF : percent == 100 ? 0xFFABD76A : 0xFFFFB565;
            ImGui.getWindowDrawList().addRectFilled(x, y + 4, x + filled, y + height - 4, color, 5.0f);
        }
    }
}
