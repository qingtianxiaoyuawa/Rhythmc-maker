package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.WeatherOptions;

import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDataType;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;

public final class ChartMenuScreen extends Screen {
    private static final int PAGE_QUICK = 0;
    private static final int PAGE_INFO = 1;
    private static final int PAGE_TRACK = 2;
    private static final int PAGE_TEST = 3;
    private static final int PAGE_EXPORT = 4;
    private final PlayTestPanel.Entry trial = new PlayTestPanel.Entry();
    private static final String[] PAGE_LABELS = {"快捷功能", "谱面信息", "修改制谱器轨道", "实机测试", "导出"};
    private final ImInt divisions = new ImInt();
    private final ImInt lanes = new ImInt();
    private final ImInt height = new ImInt();
    private final ImDouble teleportBeat = new ImDouble();
    private int page = PAGE_QUICK;
    private int teleportMode;
    private final ImInt teleportModeSelection = new ImInt();
    private final ImInt laneSelection = new ImInt();
    private ChartManifest chartSnapshot;
    private boolean hasFractional;
    private boolean infoSaveInFlight;
    private boolean infoSaveQueued;
    private long infoSaveAfterNanos;
    private final ImString infoInitialTime = new ImString(64);
    private final ImString infoInitialWeather = new ImString(64);
    private final ImString infoInitialGlow = new ImString(64);
    private final ImString commentType = new ImString(64);
    private final ImString commentText = new ImString(512);
    private final ImInt initialTimeValue = new ImInt(6000);
    private int commentIndex = -1;
    private final ImString infoTitle = new ImString(256);
    private final ImString infoArtist = new ImString(256);
    private final ImString infoCharter = new ImString(256);
    private final ImString infoAlias = new ImString(256);
    private final ImString infoDescription = new ImString(1024);
    private final ImString infoCover = new ImString(256);
    private final ImString infoVersion = new ImString(64);
    private final ImString infoDifficulty = new ImString(32);
    private final ImDouble infoLevel = new ImDouble();
    private final ImInt infoOffset = new ImInt();
    private double maximumNoteY;
    private double maximumAbsoluteX;
    public ChartMenuScreen() { super(Text.literal("谱面菜单")); }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance(); if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            renderMenu(client);
        } finally {
            ImGuiRuntime.endFrame();
            if (client.currentScreen != this) ImGuiRuntime.discardPendingDrawData();
        }
    }
    @Override protected void init() {
        refreshMenuState();
    }
    void refreshMenuState() {
        chartSnapshot = ClientChartAccess.chartMenuSnapshot();
        ChartManifest chart = chartSnapshot;
        if (chart != null) {
            EditorTrackLayout layout = EditorTrackLayout.of(chart);
            divisions.set(layout.divisionsPerBeat());
            lanes.set(layout.laneCount());
            height.set(layout.trackHeight());
            teleportBeat.set(Math.max(1, Math.min(Math.max(1, chart.beatCount), chart.selectedStartBeat)));
            infoInitialTime.set(java.util.Objects.toString(chart.initialTime, ""));
            initialTimeValue.set(StartChartWorkspaceScreen.parseInitialTime(infoInitialTime.get()));
            infoInitialWeather.set(java.util.Objects.toString(chart.initialWeather, ""));
            infoInitialGlow.set(java.util.Objects.toString(chart.initialGlowColor, ""));
            infoTitle.set(chart.title == null ? "" : chart.title);
            infoArtist.set(chart.artist == null ? "" : chart.artist);
            infoCharter.set(chart.charter == null ? "" : chart.charter);
            infoAlias.set(chart.alias == null ? "" : chart.alias);
            infoDescription.set(chart.description == null ? "" : chart.description);
            infoCover.set(chart.coverItemId == null ? "" : chart.coverItemId);
            infoVersion.set(chart.version == null ? "" : chart.version);
            infoDifficulty.set(chart.difficulty == null ? "" : chart.difficulty);
            infoLevel.set(chart.level); infoOffset.set((int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, chart.offsetMillis)));
        }
        hasFractional = false;
        maximumNoteY = 0.0;
        maximumAbsoluteX = 0.0;
        if (chart != null && chart.notes != null) for (ChartManifest.Note note : chart.notes) {
            if (note == null || note.visualOnly) continue;
            if (Math.abs(note.z - Math.rint(note.z)) > 1.0e-6) hasFractional = true;
            maximumAbsoluteX = Math.max(maximumAbsoluteX, Math.abs(note.x));
            if (note.type != 2) maximumNoteY = Math.max(maximumNoteY, note.y);
        }
        MinecraftClient client = MinecraftClient.getInstance();
        RhythmcMakerClient.requestSidebarRefresh();
    }
    void refreshLayoutFields() {
        chartSnapshot = ClientChartAccess.resolveActiveChart();
        if (chartSnapshot == null) return;
        EditorTrackLayout layout = EditorTrackLayout.of(chartSnapshot);
        divisions.set(layout.divisionsPerBeat());
        lanes.set(layout.laneCount());
        height.set(layout.trackHeight());
    }
    private void renderMenu(MinecraftClient client) {
        ChartManifest chart = chartSnapshot;
        float displayWidth = ImGui.getIO().getDisplaySizeX();
        float displayHeight = ImGui.getIO().getDisplaySizeY();
        float width = Math.max(1.0f, Math.min(displayWidth - 24.0f, Math.max(560.0f, displayWidth * 0.82f)));
        float windowHeight = Math.max(1.0f, Math.min(displayHeight - 24.0f, Math.max(360.0f, displayHeight * 0.78f)));
        ImGui.setNextWindowPos((displayWidth - width) * 0.5f, (displayHeight - windowHeight) * 0.5f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, windowHeight, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSizeConstraints(Math.min(360.0f, width), Math.min(260.0f, windowHeight),
                Math.max(1.0f, displayWidth - 16.0f), Math.max(1.0f, displayHeight - 16.0f));
        if (ImGui.begin("谱面菜单##chart-menu", ImGuiWindowFlags.NoCollapse)) {
            ImGuiRuntime.keepFloatingWindowVisible(displayWidth, displayHeight);
            ImGui.text("谱面菜单");
            ImGui.separator();
            float availableWidth = ImGui.getContentRegionAvailX();
            boolean narrow = availableWidth < 450.0f;
            if (narrow) {
                ImInt selected = new ImInt(page);
                ImGui.setNextItemWidth(-1.0f);
                if (ImGui.combo("##chart-menu-page", selected, PAGE_LABELS)) page = selected.get();
            }
            float contentHeight = Math.max(1.0f, ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing() - 8.0f);
            if (!narrow) {
                float side = Math.min(210.0f, Math.max(170.0f, availableWidth * 0.24f));
                boolean sidebarVisible =
                        ImGui.beginChild("chart-menu-sidebar", side, contentHeight, true);
                if (sidebarVisible)
                    for (int i = 0; i < PAGE_LABELS.length; i++) nav(PAGE_LABELS[i], i);
                ImGui.endChild();
                ImGui.sameLine();
            }
            boolean contentVisible =
                    ImGui.beginChild("chart-menu-content", 0.0f, contentHeight, true);
            if (contentVisible) {
                if (page != PAGE_TEST) trial.invalidate();
                if (page == PAGE_QUICK) quickPage(client, chart);
                else if (page == PAGE_TRACK) trackPage(client, chart);
                else if (page == PAGE_TEST) trial.draw(this,chart,infoSaveQueued || infoSaveInFlight);
                else if (page == PAGE_EXPORT)
                    ChartExportPage.render(chart, infoSaveQueued || infoSaveInFlight);
                else infoPage(chart);
            }
            ImGui.endChild();
            flushPendingInfo(chart);
            ImGui.separator();
            if (ImGui.button("关闭##chart-menu-close")) client.setScreen(null);
        }
        ImGui.end();
    }
    private void nav(String label, int target) { if (ImGuiRuntime.sidebarItem(label, page == target)) page = target; }
    private void quickPage(MinecraftClient client, ChartManifest chart) {
        ImGui.text("快捷传送"); ImGui.separator(); if (chart == null) { ImGui.text("当前未加载谱面"); return; }
        String[] modes = {"按 Beat 传送", "按歌曲时间传送"};
        ImGui.text("传送方式");
        ImGui.setNextItemWidth(Math.max(1.0f, ImGui.getContentRegionAvailX()));
        teleportModeSelection.set(teleportMode);
        if (ImGui.combo("##teleport-mode", teleportModeSelection, modes))
            teleportMode = Math.max(0, Math.min(modes.length - 1, teleportModeSelection.get()));
        double maxValue = teleportMode == 0 ? Math.max(1.0, chart.beatCount) : chart.durationSeconds > 0.0 ? chart.durationSeconds : Math.max(1, chart.beatCount) * 60.0 / Math.max(1.0, chart.bpm);
        double minValue = teleportMode == 0 ? 1.0 : 0.0;
        ImGui.text(teleportMode == 0 ? "Beat（1 - " + (int) maxValue + "）" : "歌曲时间（秒）");
        ImGui.setNextItemWidth(Math.max(1.0f, ImGui.getContentRegionAvailX()));
        ImGui.sliderScalar(
                "##teleport-value",
                ImGuiDataType.Double,
                teleportBeat,
                minValue,
                maxValue,
                teleportMode == 0 ? "%.0f" : "%.2f");
        teleportBeat.set(Math.max(minValue, Math.min(maxValue, teleportBeat.get())));
        if (ImGui.button("传送##teleport-selected", -1.0f, 30.0f)) {
            if (teleportMode == 0)
                RhythmcMakerClient.sendChartCommand(
                        "rhythmc_teleport_beat " + (int) Math.round(teleportBeat.get()));
            else RhythmcMakerClient.sendChartCommand("rhythmc_teleport_time " + teleportBeat.get());
        }
        if (ImGui.button("传送至制谱器平台##teleport-editor", -1.0f, 30.0f))
            RhythmcMakerClient.sendChartCommand("rhythmc_teleport_editor_platform");
        ImGui.separator(); ImGui.text("轨道吸附"); ImGui.textWrapped("吸附轨道可能导致音符时机改变，请确认操作");
        if (!hasFractional) ImGui.beginDisabled();
        if (ImGui.button("确认吸附##snap")) client.setScreen(new SnapConfirmScreen(this));
        if (!hasFractional) ImGui.endDisabled();
        boolean canUndo = RhythmcMakerClient.canUndoTrackSnap();
        if (!canUndo) ImGui.beginDisabled();
        if (ImGui.button("撤销吸附##snap-undo"))
            RhythmcMakerClient.sendChartCommand("rhythmc_track_snap_undo");
        if (!canUndo) ImGui.endDisabled();
    }
    private void trackPage(MinecraftClient client, ChartManifest chart) {
        ImGui.text("修改制谱器轨道");
        ImGui.separator();
        if (chart == null) { ImGui.text("当前未加载谱面"); return; }
        ImGui.text("每 beat 分数（1–32）");
        ImGui.setNextItemWidth(Math.max(1.0f, Math.min(420.0f, ImGui.getContentRegionAvailX())));
        ImGui.sliderInt("##divisions", divisions.getData(), 1, 32);
        divisions.set(Math.max(1, Math.min(32, divisions.get())));
        ImGui.text("轨道宽度");
        ImGui.setNextItemWidth(Math.max(1.0f, Math.min(420.0f, ImGui.getContentRegionAvailX())));
        laneSelection.set(laneOptionIndex(lanes.get()));
        String[] laneOptions = {"1", "3", "5", "7", "9"};
        if (ImGui.combo("##lanes", laneSelection, laneOptions))
            lanes.set(Integer.parseInt(laneOptions[laneSelection.get()]));
        ImGui.text("轨道高度");
        String[] heightOptions = {"3", "4", "5"};
        ImGui.setNextItemWidth(Math.max(1.0f, Math.min(420.0f, ImGui.getContentRegionAvailX())));
        ImInt heightSelection = new ImInt(height.get() - 3);
        if (ImGui.combo("##track-height", heightSelection, heightOptions))
            height.set(Integer.parseInt(heightOptions[heightSelection.get()]));
        EditorTrackLayout layout = EditorTrackLayout.of(lanes.get(), divisions.get(), height.get());
        boolean heightBlocked = layout.trackHeight() < chart.trackHeight && maximumNoteY > layout.maximumWorldY() + 1.0e-6;
        boolean widthBlocked = layout.laneCount() < chart.laneCount && maximumAbsoluteX > layout.halfWidth() + 1.0e-6;
        if (heightBlocked) ImGui.textWrapped("存在超高音符，不能降低轨道高度。请先调整音符；不会自动移动或删除音符。");
        if (widthBlocked) ImGui.textWrapped("外侧仍有音符，不能缩窄轨道。请先调整音符。");
        boolean unchanged = layout.laneCount() == chart.laneCount && layout.divisionsPerBeat() == chart.divisionsPerBeat
                && layout.trackHeight() == chart.trackHeight;
        ImGui.beginDisabled(heightBlocked || widthBlocked || unchanged);
        if (ImGui.button("确认修改##track")) {
            RhythmcMakerClient.sendChartCommand(
                    "rhythmc_layout_set "
                            + layout.divisionsPerBeat()
                            + " "
                            + layout.laneCount()
                            + " "
                            + layout.trackHeight());
            ClientChartAccess.status(
                    "正在应用制谱器轨道："
                            + layout.laneCount()
                            + " × "
                            + layout.divisionsPerBeat()
                            + " × "
                            + layout.trackHeight());
        }
        ImGui.endDisabled();
    }
    private void infoPage(ChartManifest chart) {
        ImGui.text("谱面信息"); ImGui.separator();
        if (chart == null) { ImGui.text("当前未加载谱面"); return; }
        boolean changed = false;
        ImGui.text("歌曲名称");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-title", infoTitle);
        ImGui.text("曲师");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-artist", infoArtist);
        ImGui.text("别名");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-alias", infoAlias);
        ImGui.text("描述");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-description", infoDescription);
        ImGui.text("谱师");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-charter", infoCharter);
        ImGui.text("版本");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-version", infoVersion);
        ImGui.text("曲绘物品 ID");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-cover", infoCover);
        ImGui.text("难度");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputText("##chart-info-difficulty", infoDifficulty);
        ImGui.text("定数");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputDouble("##chart-info-level", infoLevel);
        ImGui.text("BPM");
        ImGui.beginDisabled(); ImGui.setNextItemWidth(-1);
        ImGui.inputDouble("##chart-info-bpm", new ImDouble(chart.editorBpmAtStart&&!chart.bpms.isEmpty()?chart.bpms.getFirst().bpm:chart.bpm));
        ImGui.endDisabled();
        var detail=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.details(chart);
        if(!detail.isEmpty())ImGui.textWrapped(detail);
        ImGui.text("延迟（毫秒）");
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.inputInt("##chart-info-offset", infoOffset);
        ImGui.separator();
        ImGui.text("开场状态");
        ImGui.text("时间");
        if (StartChartWorkspaceScreen.chooseOption("不设置", infoInitialTime,
                StartChartWorkspaceScreen.INITIAL_TIME_OPTIONS, "##chart-info-initial-time")) {
            initialTimeValue.set(StartChartWorkspaceScreen.parseInitialTime(infoInitialTime.get()));
            changed = true;
        }
        ImGui.setNextItemWidth(-1);
        int[] timeValue = {initialTimeValue.get()};
        if (ImGui.sliderInt("时间刻度（0-23999）##chart-info-initial-time-value", timeValue, 0, 23999)) {
            initialTimeValue.set(timeValue[0]); infoInitialTime.set(Integer.toString(timeValue[0])); changed = true;
        }
        changed |=
                combo(
                        "天气",
                        infoInitialWeather,
                        WeatherOptions.initialLabels().toArray(String[]::new),
                        "##chart-info-initial-weather");
        changed |=
                combo(
                        "发光颜色",
                        infoInitialGlow,
                        StartChartWorkspaceScreen.INITIAL_GLOW_OPTIONS,
                        "##chart-info-initial-glow");
        ImGui.separator();
        ImGui.text("注释");
        if (chart.comments == null) chart.comments = new ArrayList<>();
        if (chart.comments.isEmpty()) ImGui.textWrapped("暂无注释，点击下方按钮新建一行。");
        for (int i = 0; i < chart.comments.size(); i++) {
            String value = chart.comments.get(i);
            ImGui.text("第 " + (i + 1) + " 行"); ImGui.sameLine();
            ImGui.textColored(StartChartWorkspaceScreen.commentColor(value), StartChartWorkspaceScreen.commentBody(value)); ImGui.sameLine();
            if (ImGui.smallButton("编辑##chart-comment-edit-" + i)) {
                commentIndex = i;
                commentType.set(StartChartWorkspaceScreen.commentTypeLabel(value));
                commentText.set(StartChartWorkspaceScreen.commentBody(value));
            }
            ImGui.sameLine();
            if (ImGui.smallButton("删除##chart-comment-remove-" + i)) {
                chart.comments.remove(i--); changed = true;
                if (commentIndex == i + 1) commentIndex = -1;
            }
        }
        if (ImGui.button("新建行##chart-comment-add")) {
            commentType.set("无");
            commentText.set("");
            chart.comments.add("");
            commentIndex = chart.comments.size() - 1;
            changed = true;
        }
        if (commentIndex >= 0 && commentIndex < chart.comments.size()) {
            changed |=
                    combo(
                            "类型",
                            commentType,
                            StartChartWorkspaceScreen.COMMENT_TYPE_LABELS,
                            "##chart-comment-type");
            if (ImGui.inputText("注释内容##chart-comment-text", commentText)) changed = true;
            if (ImGui.button("写入当前行##chart-comment-save")) {
                chart.comments.set(commentIndex, StartChartWorkspaceScreen.composeComment(commentType.get(), commentText.get()));
                changed = true;
            }
        }
        if (changed) {
            infoSaveQueued = true;
            infoSaveAfterNanos = System.nanoTime() + 300_000_000L;
        }
    }

    private void flushPendingInfo(ChartManifest chart) {
        if (chart != null
                && infoSaveQueued
                && !infoSaveInFlight
                && System.nanoTime() >= infoSaveAfterNanos) {
            chart.title = infoTitle.get().trim(); chart.artist = infoArtist.get().trim(); chart.alias = infoAlias.get().trim(); chart.description = infoDescription.get().trim(); chart.charter = infoCharter.get().trim(); chart.version = infoVersion.get().trim(); chart.coverItemId = infoCover.get().trim();
            chart.difficulty = infoDifficulty.get().trim(); chart.level = Math.max(0.0, Math.min(15.0, infoLevel.get())); chart.offsetMillis = infoOffset.get();
            chart.initialTime = infoInitialTime.get().trim();
            chart.initialWeather = infoInitialWeather.get().trim();
            chart.initialGlowColor = infoInitialGlow.get().trim();
            infoSaveInFlight = true; infoSaveQueued = false;
            ClientChartAccess.updateAsync(chart)
                    .whenComplete(
                            (ignored, failure) ->
                                    MinecraftClient.getInstance()
                                            .execute(
                                                    () -> {
                                                        infoSaveInFlight = false;
                                                        if (failure != null) {
                                                            infoSaveQueued = true;
                                                            infoSaveAfterNanos =
                                                                    System.nanoTime()
                                                                            + 1_000_000_000L;
                                                            ClientChartAccess.status("谱面信息保存失败");
                                                        } else {
                                                            ClientChartAccess.status("谱面信息已自动保存");
                                                            if (MinecraftClient.getInstance()
                                                                                    .currentScreen
                                                                            != this
                                                                    && infoSaveQueued) {
                                                                infoSaveAfterNanos = 0;
                                                                flushPendingInfo(chart);
                                                            }
                                                        }
                                                    }));
        }
    }
    private static boolean combo(String label, ImString value, String[] options, String id) {
        ImGui.text(label);
        int selectedIndex = Math.max(0, java.util.Arrays.asList(options).indexOf(value.get()));
        ImInt selected = new ImInt(selectedIndex);
        if (!ImGui.combo(id, selected, options)) return false;
        value.set(options[Math.max(0, Math.min(options.length - 1, selected.get()))]);
        return true;
    }
    private static int laneOptionIndex(int value) { return switch (value) { case 1 -> 0; case 3 -> 1; case 5 -> 2; case 7 -> 3; default -> 4; }; }

    @Override
    public void removed() {
        infoSaveAfterNanos = 0;
        flushPendingInfo(chartSnapshot);
        ImGuiRuntime.saveWindowSettings();
        ImGuiRuntime.discardPendingDrawData();
        super.removed();
    }

    @Override public boolean shouldPause() { return false; } @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {} @Override public boolean keyPressed(net.minecraft.client.input.KeyInput input) { if (input.isEscape()) { MinecraftClient.getInstance().setScreen(null); return true; } return true; }
}
