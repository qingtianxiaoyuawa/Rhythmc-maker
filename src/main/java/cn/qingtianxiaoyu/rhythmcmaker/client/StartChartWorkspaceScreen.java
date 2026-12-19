package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartBackupStorage;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImportProgressDialog;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartCreationProgress;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartImportProgress;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.WeatherOptions;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.registry.Registries;

final class StartChartWorkspaceScreen extends Screen {
    private enum Page { LIST, BACKUPS, IMPORT_TYPE, IMPORT_2, IMPORT_3, FORM, INITIAL, COMMENTS }
    private static final String BACKUP_IMPORT_TYPE = "备份";
    private List<ChartBackupStorage.Entry> backups = List.of();
    private ChartBackupStorage.Entry selectedBackup;
    private int unreadableBackups;
    private boolean cancelConfirmation;
    private Page page = Page.LIST;
    private List<ChartManifest> charts = List.of();
    private ChartManifest selected;
    private ChartManifest draft;
    private boolean editing;
    private String message = "";
    private boolean busy;
    private String pendingSceneImportChartId;
    private String pendingImportWarning;
    private String activeImportType;
    private ChartImportProgress importProgress;
    private Throwable importFailure;
    private ChartCreationProgress creationProgress;
    private Throwable creationFailure;
    private ChartManifest pendingCreatedChart;
    private long creationSuccessAtNanos;
    private boolean returnToImportAfterFailure;
    private long importSuccessAtNanos;
    private String pendingConfirmation;
    private final ImVec2 measuredTextSize = new ImVec2();
    private Path audioPath;
    private Path difficultyPath;
    private Path manifestPath;
    private Path layoutPath;
    private Path importRoot;
    private int importVersionIndex = 1;
    private int importModeIndex;
    private DrawContext currentDrawContext;
    private final List<SceneDraft> scenes = new ArrayList<>();

    private final ImString title = new ImString(256);
    private final ImString artist = new ImString(256);
    private final ImString alias = new ImString(256);
    private final ImString description = new ImString(1024);
    private final ImString charter = new ImString(256);
    private final ImString cover = new ImString(256);
    private final ImString version = new ImString(64);
    private final ImString difficulty = new ImString(32);
    private final ImDouble level = new ImDouble(1.0);
    private final ImDouble bpm = new ImDouble(120.0);
    private final ImInt offset = new ImInt(0);
    private final ImString initialTime = new ImString(64);
    private final ImInt initialTimeValue = new ImInt(6000);
    private final ImString initialWeather = new ImString(64);
    private final ImString initialGlow = new ImString(64);
    static final String[] COMMENT_TYPE_LABELS = {"无", "FINE", "WARN", "SEVERE"};
    private static final String[] COMMENT_PREFIXES = {"", "[FINE]", "[WARN]", "[SEVERE]"};
    static final String[] INITIAL_TIME_OPTIONS = {"不设置", "日出", "正午", "日落", "午夜"};
    static final String[] INITIAL_WEATHER_OPTIONS = WeatherOptions.initialLabels().toArray(String[]::new);
    static final String[] INITIAL_GLOW_OPTIONS = {"不设置", "黑", "蓝", "绿", "青", "红", "紫", "橙", "浅灰", "灰", "亮蓝", "亮绿", "粉", "黄", "白"};
    private final ImString commentType = new ImString(64);
    private final ImString commentText = new ImString(512);
    private int commentIndex = -1;
    private int importDifficultyIndex;
    private final ImInt importLevel = new ImInt(1);
    private final ImDouble importBpm = new ImDouble(120.0);
    private final ImString importDifficulty = new ImString(32);

    StartChartWorkspaceScreen() {
        this(false);
    }

    StartChartWorkspaceScreen(boolean openCreateForm) {
        super(Text.literal("RhythMC Maker - 开始写谱"));
        importDifficulty.set("WD");
        loadCharts();
        if (openCreateForm) startCreate();
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        currentDrawContext = context;
        if (!ImGuiRuntime.beginFrame(client)) { currentDrawContext = null; return; }
        try { renderWorkspace(); } finally { currentDrawContext = null; ImGuiRuntime.endFrame(); }
        HudEventOverlay.getInstance().render(context, 0);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void tick() {
        if (creationProgress != null) {
            tickCreationProgress();
            return;
        }
        if (importProgress == null || importFailure != null) return;
        if (importSuccessAtNanos > 0L) {
            if (System.nanoTime() - importSuccessAtNanos >= 1_000_000_000L) finishSuccessfulImport();
            return;
        }
        if (pendingSceneImportChartId == null) return;
        if (ClientChartAccess.isChartImporting(pendingSceneImportChartId)) {
            ChartImportProgress sceneProgress = ClientChartAccess.sceneImportProgress(pendingSceneImportChartId);
            if (sceneProgress != null) {
                int overallPercent = sceneImportPercent(sceneProgress);
                importProgress = ChartImportProgress.percent(pendingSceneImportChartId, sceneProgress.stage(), overallPercent);
            }
            return;
        }
        finishSceneImportOrFail(pendingSceneImportChartId);
    }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }
    @Override public void blur() { }
    @Override protected void applyBlur(DrawContext context) { }
    @Override public boolean shouldCloseOnEsc() { return importProgress == null && creationProgress == null; }
    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape() && creationProgress != null) {
            if (creationFailure != null) closeCreationDialog();
            return true;
        }
        if (input.isEscape() && importProgress != null) {
            if (importFailure != null) closeImportDialog();
            return true;
        }
        if (input.isEscape() && pendingConfirmation != null) {
            cancelConfirmation = true;
            return true;
        }
        if (input.isEscape()) { if (!busy) closeOrBack(); return true; }
        return true;
    }
    @Override public boolean charTyped(CharInput input) { return true; }
    @Override public void removed() { ImGuiRuntime.discardPendingDrawData(); ImGuiRuntime.saveWindowSettings(); }

    private void renderWorkspace() {
        if (creationProgress != null) {
            if (ImportProgressDialog.renderCreation(creationProgress, creationFailure, "返回新建谱面")) {
                closeCreationDialog();
                page = Page.FORM;
            }
            return;
        }
        if (importProgress != null) {
            boolean returnToBackups = importFailure != null && BACKUP_IMPORT_TYPE.equals(activeImportType);
            String returnLabel = returnToBackups ? "返回备份管理" : returnToImportAfterFailure ? "返回导入界面" : "返回开始写谱主菜单";
            if (ImportProgressDialog.render(activeImportType, importProgress, importFailure, returnLabel)) {
                if (importFailure == null) finishSuccessfulImport();
                else {
                    boolean returnToImport = returnToImportAfterFailure;
                    String completedImportType = activeImportType;
                    closeImportDialog();
                    page = returnToBackups ? Page.BACKUPS : returnToImport ? importPageFor(completedImportType) : Page.LIST;
                }
            }
            return;
        }
        float displayWidth = ImGui.getIO().getDisplaySizeX(), displayHeight = ImGui.getIO().getDisplaySizeY();
        float width = Math.max(1.0f, Math.min(displayWidth - 20.0f, Math.max(520.0f, displayWidth * .92f)));
        float height = Math.max(1.0f, Math.min(displayHeight - 20.0f, Math.max(360.0f, displayHeight * .92f)));
        ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, height, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSizeConstraints(Math.min(460, width), Math.min(320, height), Math.max(1, displayWidth - 8), Math.max(1, displayHeight - 8));
        boolean visible = ImGui.begin("开始写谱##rhythmc-start-workspace", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoBackground);
        if (visible) { ImGuiRuntime.keepFloatingWindowVisible(displayWidth, displayHeight); fillCurrentWindow(0xF010131A); renderHeader(); ImGui.separator(); renderPage(); renderConfirmationDialog(); }
        ImGui.end();
    }

    private void renderHeader() {
        ImGui.textColored(0xFFFFCE95, pageTitle());
        ImGui.sameLine();
        if (page != Page.LIST && ImGui.button("返回##workspace-back") && !busy) closeOrBack();
        ImGui.sameLine();
        if (ImGui.button((page == Page.BACKUPS ? "刷新备份" : "刷新谱面") + "##workspace-refresh") && !busy) {
            if (page == Page.BACKUPS) loadBackups(); else loadCharts();
        }
        if (!message.isBlank()) { ImGui.textWrapped(message); }
    }

    private String pageTitle() { return switch (page) {
        case LIST -> "谱面库"; case BACKUPS -> "备份管理"; case IMPORT_TYPE -> "导入谱面"; case IMPORT_2 -> "导入 2.0 谱面"; case IMPORT_3 -> "导入 3.0 谱面";
        case FORM -> editing ? "编辑谱面信息" : "新建谱面"; case INITIAL -> "开场状态设置";
        case COMMENTS -> "注释设置";
    }; }

    private Page importPageFor(String importType) {
        return "2.0".equals(importType) ? Page.IMPORT_2 : Page.IMPORT_3;
    }

    private void renderPage() { switch (page) {
        case LIST -> renderList(); case BACKUPS -> renderLibraryPanels(true); case IMPORT_TYPE -> renderImportType(); case IMPORT_2 -> renderImport2(); case IMPORT_3 -> renderImport3();
        case FORM, INITIAL, COMMENTS -> renderFormArea();
    } }

    private void renderList() {
        if (!busy && ImGui.button("导入谱面##list-import")) { page = Page.IMPORT_TYPE; importVersionIndex = 1; importModeIndex = 0; clearMessage(); }
        ImGui.sameLine(); if (ImGui.button("新建谱面##list-create") && !busy) startCreate();
        ImGui.sameLine(); if (ImGui.button("备份管理##list-backup") && !busy) {
            page = Page.BACKUPS;
            clearMessage();
            loadBackups();
        }
        float next = ImGui.getItemRectMaxX() + ImGui.getStyle().getItemSpacingX();
        ImGui.calcTextSize(measuredTextSize, "一键导入 3.0");
        if (next + measuredTextSize.x + 2 * ImGui.getStyle().getFramePaddingX()
                <= ImGui.getCursorScreenPosX() + ImGui.getContentRegionAvailX()) ImGui.sameLine();
        ImGui.beginDisabled(busy);
        if (ImGui.button("一键导入 3.0##library-native-import")) chooseImportRoot();
        ImGui.endDisabled();
        ImGui.separator();
        renderLibraryPanels(false);
    }

    private void renderLibraryPanels(boolean backupPage) {
        ImGui.pushID(backupPage ? "backup-library" : "chart-library");
        float available = ImGui.getContentRegionAvailX();
        float availableHeight = Math.max(160.0f, ImGui.getContentRegionAvailY());
        float libraryWidth = backupPage ? Math.max(1.0f, available - Math.max(180.0f, available * .26f)) : available * .74f;
        float infoWidth = available - libraryWidth - ImGui.getStyle().getItemSpacingX();
        boolean libraryVisible = ImGui.beginChild("chart-library##workspace", libraryWidth, availableHeight, true, ImGuiWindowFlags.NoBackground);
        if (libraryVisible) fillCurrentWindow(0xF01A1E27);
        if (libraryVisible) renderLibrary(backupPage);
        ImGui.endChild(); ImGui.sameLine();
        boolean infoVisible = ImGui.beginChild("chart-information##workspace", 0, availableHeight, true, ImGuiWindowFlags.NoBackground);
        if (infoVisible) fillCurrentWindow(0xF01A1E27);
        if (infoVisible) {
            if (backupPage) renderBackupInformation(infoWidth); else renderChartInformation(infoWidth);
        }
        ImGui.endChild();
        ImGui.popID();
    }

    private void renderLibrary(boolean backupPage) {
        float availableHeight = Math.max(160.0f, ImGui.getContentRegionAvailY());
        boolean listVisible = ImGui.beginChild("chart-list##workspace", 0, availableHeight, true, ImGuiWindowFlags.NoBackground);
        if (listVisible) fillCurrentWindow(0xD51E242F);
        if (listVisible) {
            if (backupPage) {
                if (backups.isEmpty()) ImGui.textWrapped(busy ? "正在读取备份…" : "暂无谱面备份。");
                if (unreadableBackups > 0) ImGui.textDisabled("无法读取的 ZIP：" + unreadableBackups);
            } else if (charts.isEmpty()) ImGui.textWrapped("暂无谱面，点击上方新建或导入。");
            float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
            float clipX = ImGui.getWindowPosX(), clipY = ImGui.getWindowPosY();
            currentDrawContext.enableScissor((int) (clipX / scale), (int) (clipY / scale), (int) ((clipX + ImGui.getWindowSizeX()) / scale), (int) ((clipY + ImGui.getWindowSizeY()) / scale));
            try {
                if (backupPage) {
                    for (ChartBackupStorage.Entry entry : backups) {
                        if (renderChartListItem(entry.archive().getFileName().toString(), entry.title(), ClientChartAccess.difficultyText(entry.difficulty(), entry.level()),
                                entry.level(), entry.coverItemId(), entry.version(), "备份 " + entry.displayTime(), entry.equals(selectedBackup))) {
                            selectedBackup = entry;
                        }
                    }
                } else for (ChartManifest chart : charts) {
                    if (renderChartListItem(chart.id, chart.title, ClientChartAccess.difficultyText(chart), chart.level,
                            chart.coverItemId, chart.version, "最后修改 " + safe(chart.lastEdited, "—"),
                            selected != null && chart.id.equals(selected.id))) selected = chart;
                }
            } finally { currentDrawContext.disableScissor(); }
        }
        ImGui.endChild();
    }

    private boolean renderChartListItem(String id, String song, String difficulty, double level,
                                        String coverId, String chartVersion, String dateLabel, boolean active) {
        float rowX = ImGui.getCursorScreenPosX();
        float rowY = ImGui.getCursorScreenPosY();
        float rowWidth = Math.max(1.0f, ImGui.getContentRegionAvailX());
        float rowHeight = 64.0f;
        float cursorX = ImGui.getCursorPosX();
        float cursorY = ImGui.getCursorPosY();
        boolean clicked = ImGui.invisibleButton("##chart-row-" + id, rowWidth, rowHeight) && !busy;
        fillPanel(rowX, rowY, rowWidth, rowHeight, active || clicked ? 0xDF1D4161 : 0xC0202B3B);
        ImGuiRuntime.libraryCard(rowX, rowY, rowWidth, rowHeight, active || clicked);
        if (currentDrawContext != null) drawCoverItem(coverId, rowX + 5, rowY + 8, 48.0f);
        float textWidth = Math.max(1.0f, rowWidth - 62.0f);
        ImGui.setCursorPos(cursorX + 58.0f, cursorY + 5.0f);
        ImGui.text(clipText(safe(song, "未命名"), textWidth));
        ImGui.setCursorPos(cursorX + 58.0f, cursorY + 23.0f);
        ImGui.textColored(0xFFFFCE95, clipText(safe(difficulty, "—") + " · " + level, textWidth));
        ImGui.setCursorPos(cursorX + 58.0f, cursorY + 42.0f);
        ImGui.textDisabled(clipText("版本 " + safe(chartVersion, "1.0") + "   " + dateLabel, textWidth));
        ImGui.setCursorPos(cursorX, cursorY + rowHeight + ImGui.getStyle().getItemSpacingY());
        return clicked;
    }

    private void renderChartInformation(float infoWidth) {
        ImGui.text("谱面信息");
        ImGui.separator();
        if (selected == null) { ImGui.textWrapped("选择谱面后显示谱师与 BPM。"); return; }
        float iconSize = Math.max(64.0f, Math.min(infoWidth - 24.0f, 144.0f));
        renderItemIcon(selected.coverItemId, iconSize, "##workspace-cover");
        ImGui.textWrapped("谱师：" + safe(selected.charter, "未填写"));
        ImGui.text("BPM：" + selected.bpm);
        ImGui.separator();
        float buttonBlockHeight = 5.0f * ImGui.getFrameHeightWithSpacing();
        ImGui.setCursorPosY(ImGui.getCursorPosY() + Math.max(0.0f, ImGui.getContentRegionAvailY() - buttonBlockHeight));
        if (!busy && ImGui.button("开始写谱##chart-edit", -1.0f, 0.0f)) openEditor(selected);
        if (!busy && ImGui.button("编辑信息##chart-info", -1.0f, 0.0f)) startEdit(selected);
        if (!busy && ImGui.button("复制谱面##chart-copy", -1.0f, 0.0f)) pendingConfirmation = "duplicate";
        if (!busy && ImGui.button("备份##chart-backup", -1.0f, 0.0f)) backupSelected();
        if (!busy && ImGui.button("删除谱面##chart-delete", -1.0f, 0.0f)) pendingConfirmation = "delete";
    }

    private void renderBackupInformation(float infoWidth) {
        ImGui.text("备份信息");
        ImGui.separator();
        if (selectedBackup == null) { ImGui.textWrapped("选择备份后查看详细信息。"); return; }
        float iconSize = Math.max(32.0f, Math.min(infoWidth - 24.0f, 128.0f));
        renderItemIcon(selectedBackup.coverItemId(), iconSize, "##backup-cover");
        ImGui.textWrapped("歌曲名称：" + selectedBackup.title());
        ImGui.textWrapped("来源世界：" + selectedBackup.worldName());
        ImGui.text("备份时间：" + selectedBackup.displayTime());
        ImGui.textWrapped("版本：" + safe(selectedBackup.version(), "1.0"));
        ImGui.separator();
        ImGui.setCursorPosY(ImGui.getCursorPosY() + Math.max(0.0f,
                ImGui.getContentRegionAvailY() - 2.0f * ImGui.getFrameHeightWithSpacing()));
        ImGui.beginDisabled(busy);
        if (ImGui.button("删除备份##backup-delete", -1.0f, 0.0f)) pendingConfirmation = "backup-delete";
        if (ImGui.button("导入备份##backup-restore", -1.0f, 0.0f)) pendingConfirmation = "backup-restore";
        ImGui.endDisabled();
    }

    private void renderConfirmationDialog() {
        if (pendingConfirmation == null) return;
        String popup = "确认谱面操作##chart-confirm-" + pendingConfirmation;
        if (!ImGui.isPopupOpen(popup)) ImGui.openPopup(popup);
        if (ImGui.beginPopupModal(popup, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text(switch (pendingConfirmation) {
                case "delete" -> "确定删除所选谱面？此操作无法撤销。";
                case "backup-delete" -> "确定删除此 ZIP 备份？不会删除游戏中的谱面。";
                case "backup-restore" -> "确定导入所选备份？将在当前世界创建独立副本。";
                default -> "确定复制所选谱面？将创建一份独立副本。";
            });
            if (selectedBackup != null && pendingConfirmation.startsWith("backup-")) {
                ImGui.textWrapped(selectedBackup.title() + " · " + selectedBackup.displayTime());
            }
            if (ImGui.button("确认##chart-confirm-ok")) {
                String action = pendingConfirmation;
                pendingConfirmation = null;
                ImGui.closeCurrentPopup();
                switch (action) {
                    case "delete" -> deleteSelected();
                    case "backup-delete" -> deleteSelectedBackup();
                    case "backup-restore" -> restoreSelectedBackup();
                    default -> duplicateSelected();
                }
            }
            ImGui.sameLine();
            if (ImGui.button("取消##chart-confirm-cancel") || cancelConfirmation) {
                cancelConfirmation = false;
                pendingConfirmation = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    private void renderItemIcon(String itemId, float size, String id) {
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton(id, size, size);
        if (currentDrawContext == null) return;
        float itemSize = Math.min(96.0f, Math.max(48.0f, size - 16.0f));
        drawCoverItem(itemId, x + (size - itemSize) * .5f, y + (size - itemSize) * .5f, itemSize);
    }

    private String clipText(String value, float availableWidth) {
        ImGui.calcTextSize(measuredTextSize, value);
        if (measuredTextSize.x <= availableWidth) return value;
        int end = value.length();
        while (end > 0) {
            end = value.offsetByCodePoints(end, -1);
            String clipped = value.substring(0, end) + "…";
            ImGui.calcTextSize(measuredTextSize, clipped);
            if (measuredTextSize.x <= availableWidth) return clipped;
        }
        return "…";
    }

    private void drawCoverItem(String itemId, float screenX, float screenY, float screenSize) {
        if (currentDrawContext == null) return;
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        var matrices = currentDrawContext.getMatrices();
        matrices.pushMatrix();
        matrices.translate(screenX / scale, screenY / scale);
        matrices.scale(screenSize / scale / 16.0f, screenSize / scale / 16.0f);
        currentDrawContext.drawItem(ClientChartAccess.coverStack(itemId), 0, 0);
        matrices.popMatrix();
    }

    private void fillCurrentWindow(int color) {
        fillPanel(ImGui.getWindowPosX(), ImGui.getWindowPosY(), ImGui.getWindowSizeX(), ImGui.getWindowSizeY(), color);
    }

    private void fillPanel(float x, float y, float width, float height, int color) {
        if (currentDrawContext == null) return;
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        currentDrawContext.fill((int) (x / scale), (int) (y / scale), (int) ((x + width) / scale), (int) ((y + height) / scale), color);
    }

    private void renderImportType() {
        ImGui.textWrapped("选择谱面格式与导入方式。3.0 为默认格式；一键导入时选择 .rmcc 难度文件，自动识别同目录资源。");
        ImGui.text("谱面类型");
        ImInt selectedVersion = new ImInt(importVersionIndex);
        ImGui.setNextItemWidth(-1);
        if (ImGui.combo("##import-version", selectedVersion, new String[]{"2.0", "3.0"})) importVersionIndex = selectedVersion.get();
        if (importVersionIndex == 1) {
            ImGui.text("导入方式");
            ImInt selectedMode = new ImInt(importModeIndex);
            ImGui.setNextItemWidth(-1);
            if (ImGui.combo("##import-mode", selectedMode, new String[]{"一键导入 3.0", "离散导入文件"})) importModeIndex = selectedMode.get();
        }
        if (ImGui.button((importVersionIndex == 1 && importModeIndex == 0 ? "打开系统文件选择器" : "继续") + "##import-continue") && !busy) {
            if (importVersionIndex == 0) page = Page.IMPORT_2;
            else if (importModeIndex == 0) chooseImportRoot();
            else page = Page.IMPORT_3;
        }
    }

    private void renderSummary(ChartManifest chart) { ImGui.text("歌曲名称：" + safe(chart.title, "未命名")); ImGui.text("曲师：" + safe(chart.artist, "未填写")); ImGui.text("谱师：" + safe(chart.charter, "未填写")); ImGui.text("难度：" + safe(chart.difficulty, "未填写") + "  定数：" + chart.level); ImGui.text("BPM：" + chart.bpm); ImGui.text("音频：" + safe(chart.audioFile, "未绑定")); }

    private void renderImport2() {
        ImGui.textWrapped("选择 2.0 难度文件和歌曲文件；必要数据校验通过后一次性创建，不生成残缺谱面。");
        if (ImGui.button("选择谱面文件##import2-chart")) GenericFileChooser.choose("谱面文件|*.json;*.rmcc", path -> difficultyPath = path);
        ImGui.sameLine(); ImGui.text(pathText(difficultyPath));
        if (ImGui.button("选择歌曲文件##import2-audio")) GenericFileChooser.choose("音频文件|*.mp3;*.ogg;*.wav;*.flac", path -> audioPath = path);
        ImGui.sameLine(); ImGui.text(pathText(audioPath));
        inputText("BPM", importBpm, "##import2-bpm"); inputText("定数", importLevel, "##import2-level");
        combo("难度", importDifficulty, new String[]{"WD", "NR", "ED", "VD"}, "##import2-difficulty");
        if (ImGui.button("开始导入##import2-submit")) import2();
    }

    private void renderImport3() {
        ImGui.textWrapped("上传的文件可逐项替换或清除；缺少必需文件时不会创建不完整谱面。");
        if (importModeIndex == 0) {
            if (ImGui.button("选择 3.0 谱面文件…##import3-root")) chooseImportRoot();
            if (importRoot != null) {
                ImGui.sameLine();
                if (ImGui.smallButton("清除选择##import3-clear-root") && !busy) { importRoot = null; difficultyPath = null; manifestPath = null; layoutPath = null; audioPath = null; scenes.clear(); }
                ImGui.textWrapped("难度文件：" + pathText(difficultyPath));
                ImGui.textWrapped("谱面信息：" + pathText(manifestPath));
                ImGui.textWrapped("歌曲文件：" + pathText(audioPath));
                ImGui.textWrapped("布局文件：" + pathText(layoutPath));
            }
        } else {
            importPathRow("难度文件（必需）", difficultyPath, true, "难度文件|*.rmcc;*.json", path -> difficultyPath = path);
            importPathRow("谱面信息文件（必需）", manifestPath, true, "谱面信息|manifest.yml;*.yml;*.yaml;manifests.json", path -> manifestPath = path);
            importPathRow("布局文件", layoutPath, false, "制谱器布局|*.json", path -> layoutPath = path);
            importPathRow("歌曲文件（必需）", audioPath, true, "音频文件|*.mp3;*.ogg;*.wav;*.flac;*.m4a;*.aac", path -> audioPath = path);
        }
        ImGui.separator(); ImGui.text(importModeIndex == 0 ? "目录中识别到的场景" : "场景文件（可选）");
        for (int i = 0; i < scenes.size(); i++) {
            SceneDraft scene = scenes.get(i);
            ImGui.text("场景：" + pathText(scene.rma));
            if (importModeIndex == 1) { ImGui.sameLine(); if (ImGui.smallButton("删除##scene-remove-" + i)) scenes.remove(i--); }
        }
        if (importModeIndex == 1 && ImGui.button("添加场景##import3-scene")) chooseScene();
        ImGui.separator(); ImGui.beginDisabled(busy); if (ImGui.button("开始导入##import3-submit")) import3(); ImGui.endDisabled();
    }

    private void importPathRow(String label, Path path, boolean required, String filter, java.util.function.Consumer<Path> setter) {
        ImGui.text(label + (required ? "" : "（可选）")); ImGui.sameLine();
        if (ImGui.button("上传##" + label)) GenericFileChooser.choose(filter, setter);
        ImGui.sameLine(); ImGui.text(pathText(path));
        if (path != null) { ImGui.sameLine(); if (ImGui.smallButton("清除##" + label)) setter.accept(null); }
    }

    private void renderFormArea() { if (page == Page.FORM) renderForm(); else if (page == Page.INITIAL) renderInitial(); else renderComments(); }
    private void renderForm() {
        ImGui.text("曲绘物品");
        ImGui.sameLine();
        renderItemIcon(cover.get(), 72.0f, "##form-cover-preview");
        ImGui.sameLine();
        if (ImGui.button("选择曲绘物品##form-cover")) MinecraftClient.getInstance().setScreen(new ItemPickerScreen(this, stack -> cover.set(Registries.ITEM.getId(stack.getItem()).toString())));
        field("歌曲名称", title); field("曲师", artist); field("别名", alias); field("描述", description); field("谱师", charter); field("版本", version); field("曲绘物品 ID", cover);
        if (!editing) { ImGui.text("歌曲文件：" + pathText(audioPath));
            if (ImGui.button("选择歌曲文件##form-audio")) GenericFileChooser.choose("音频文件|*.mp3;*.ogg;*.wav;*.flac", path -> audioPath = path);
        }
        combo("难度", difficulty, new String[]{"WD", "NR", "ED", "VD"}, "##form-difficulty"); inputText("定数", level, "##form-level");
        ImGui.text("BPM"); if (editing) { ImGui.beginDisabled(); ImGui.inputDouble("##form-bpm", bpm); ImGui.endDisabled(); } else ImGui.inputDouble("##form-bpm", bpm);
        inputText("延迟（毫秒）", offset, "##form-offset"); ImGui.separator();
        if (ImGui.button("开场状态##form-initial")) page = Page.INITIAL; ImGui.sameLine(); if (ImGui.button("注释##form-comments")) page = Page.COMMENTS;
        if (ImGui.button((editing ? "保存谱面信息" : "保存并创建谱面") + "##form-submit")) submitForm();
        if (ImGui.button("取消##form-cancel")) { page = Page.LIST; }
    }
    private void renderInitial() {
        ImGui.text("时间");
        if (chooseOption("不设置", initialTime, INITIAL_TIME_OPTIONS, "##initial-time")) syncInitialTimeValue();
        ImGui.setNextItemWidth(-1);
        int[] timeValue = {initialTimeValue.get()};
        if (ImGui.sliderInt("时间刻度（0-23999）##initial-time-value", timeValue, 0, 23999)) { initialTimeValue.set(timeValue[0]); initialTime.set(Integer.toString(timeValue[0])); }
        ImGui.text("天气");
        combo("天气", initialWeather, INITIAL_WEATHER_OPTIONS, "##initial-weather");
        combo("发光颜色", initialGlow, INITIAL_GLOW_OPTIONS, "##initial-glow");
        if (ImGui.button("保存开场状态##initial-save")) { syncDraft(); page = Page.FORM; }
    }
    private void renderComments() {
        if (draft.comments == null) draft.comments = new ArrayList<>();
        if (draft.comments.isEmpty()) ImGui.textWrapped("暂无注释，点击下方按钮新建一行。");
        for (int i = 0; i < draft.comments.size(); i++) {
            String value = draft.comments.get(i);
            ImGui.text("第 " + (i + 1) + " 行");
            ImGui.sameLine();
            ImGui.textColored(commentColor(value), commentBody(value));
            ImGui.sameLine();
            if (ImGui.smallButton("编辑##comment-edit-" + i)) { commentIndex = i; commentType.set(commentTypeLabel(value)); commentText.set(commentBody(value)); }
            ImGui.sameLine();
            if (ImGui.smallButton("删除##comment-remove-" + i)) { draft.comments.remove(i--); if (commentIndex == i + 1) commentIndex = -1; }
        }
        if (ImGui.button("新建行##comment-add")) { commentType.set("无"); commentText.set(""); draft.comments.add(""); commentIndex = draft.comments.size() - 1; }
        if (commentIndex >= 0 && commentIndex < draft.comments.size()) {
            combo("类型", commentType, COMMENT_TYPE_LABELS, "##comment-type");
            ImGui.inputText("注释内容##comment-edit", commentText);
            if (ImGui.button("写入当前行##comment-save")) draft.comments.set(commentIndex, composeComment(commentType.get(), commentText.get()));
        }
        if (ImGui.button("保存注释##comments-save")) { syncDraft(); page = Page.FORM; }
    }
    private void renderReadOnly() { ChartManifest chart = selected == null ? draft : selected; if (chart == null) { ImGui.text("没有可显示的谱面"); return; } renderSummary(chart); ImGui.separator(); readOnly("别名", chart.alias); readOnly("描述", chart.description); readOnly("初始时间", chart.initialTime); readOnly("初始天气", chart.initialWeather); readOnly("发光颜色", chart.initialGlowColor); readOnly("注释", chart.comments == null ? "" : String.join("；", chart.comments)); }

    private void startCreate() {
        draft = newDraft();
        editing = false;
        audioPath = null;
        syncFields();
        page = Page.FORM;
        message = "填写完整信息后点击“保存并创建谱面”；在此之前不会写入谱面或场景。";
    }
    private void startEdit(ChartManifest chart) { draft = chart; editing = true; audioPath = null; syncFields(); page = Page.FORM; }
    private void syncFields() { if (draft == null) return; title.set(safe(draft.title, "")); artist.set(safe(draft.artist, "")); alias.set(safe(draft.alias, "")); description.set(safe(draft.description, "")); charter.set(safe(draft.charter, "")); cover.set(safe(draft.coverItemId, "")); version.set(safe(draft.version, "1.0")); difficulty.set(safe(draft.difficulty, "WD")); level.set(draft.level); bpm.set(draft.bpm); offset.set((int)Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, draft.offsetMillis))); initialTime.set(safe(draft.initialTime, "")); initialTimeValue.set(parseInitialTime(initialTime.get())); initialWeather.set(safe(draft.initialWeather, "")); initialGlow.set(safe(draft.initialGlowColor, "")); }
    private void syncDraft() { draft.title = title.get().trim(); draft.artist = artist.get().trim(); draft.alias = alias.get().trim(); draft.description = description.get().trim(); draft.charter = charter.get().trim(); draft.coverItemId = cover.get().trim(); draft.version = version.get().trim(); draft.difficulty = difficulty.get().trim(); draft.level = clamp(level.get(), 0, 15); if (!editing) draft.bpm = clamp(bpm.get(), 1, 1000); draft.offsetMillis = offset.get(); draft.initialTime = initialTime.get().trim(); draft.initialWeather = initialWeather.get().trim(); draft.initialGlowColor = initialGlow.get().trim(); if (draft.comments == null) draft.comments = new ArrayList<>(); }
    private void submitForm() {
        if (busy) return;
        try {
            syncDraft();
            if (draft.title.isBlank() || draft.artist.isBlank() || draft.charter.isBlank()
                    || draft.version.isBlank() || draft.difficulty.isBlank()
                    || !Double.isFinite(draft.level) || draft.level < 0
                    || !Double.isFinite(draft.bpm) || draft.bpm <= 0) {
                throw new IOException("请完整填写歌曲名称、曲师、谱师、版本、难度、定数、BPM 和延迟");
            }
            if (draft.coverItemId.isBlank()) throw new IOException("请选择曲绘物品");
            if (editing) {
                finishOperation(ClientChartAccess.updateAsync(draft), "谱面信息已更新", () -> {
                    loadCharts();
                    page = Page.LIST;
                });
                return;
            }
            if (audioPath == null) throw new IOException("必须选择歌曲文件");
            beginCreation();
            ClientChartAccess.createFromSourceAsync(draft, audioPath, this::receiveCreationProgress)
                    .whenComplete((created, failure) -> MinecraftClient.getInstance().execute(() -> {
                        if (failure != null) {
                            failCreation(failure);
                            return;
                        }
                        pendingCreatedChart = created;
                        if (!ClientSceneAccess.operationBusy()) completeCreation();
                    }));
        } catch (Exception exception) {
            message = "保存失败：" + safe(exception.getMessage(), "未知错误");
        }
    }

    private void beginCreation() {
        creationProgress = ChartCreationProgress.percent(null, ChartCreationProgress.Stage.PREPARING, 2);
        creationFailure = null;
        pendingCreatedChart = null;
        creationSuccessAtNanos = 0L;
        busy = true;
        message = "";
    }

    private void receiveCreationProgress(ChartCreationProgress progress) {
        if (creationProgress == null || creationFailure != null || creationSuccessAtNanos > 0L) return;
        int displayedPercent = Math.max(creationProgress.percent(), progress.percent());
        creationProgress = ChartCreationProgress.percent(progress.chartId(), progress.stage(), displayedPercent);
    }

    private void tickCreationProgress() {
        if (creationFailure != null) return;
        if (creationSuccessAtNanos > 0L) {
            if (System.nanoTime() - creationSuccessAtNanos >= 1_000_000_000L) {
                String chartTitle = pendingCreatedChart == null ? draft.title : pendingCreatedChart.title;
                closeCreationDialog();
                loadCharts();
                page = Page.LIST;
                ClientChartAccess.status("已创建谱面：" + chartTitle);
            }
            return;
        }
        if (pendingCreatedChart == null) return;
        if (!ClientSceneAccess.operationBusy() && !ClientChartAccess.isChartImporting(pendingCreatedChart.id)) {
            completeCreation();
            return;
        }
        var operation = ClientSceneAccess.editorOperationProgress();
        int scenePercent = operation == null ? Math.max(creationProgress.percent(), 75)
                : 75 + operation.percent() * 22 / 100;
        creationProgress = ChartCreationProgress.percent(pendingCreatedChart.id,
                ChartCreationProgress.Stage.INITIALIZING_SCENES,
                Math.max(creationProgress.percent(), scenePercent));
    }

    private void completeCreation() {
        ChartManifest created = pendingCreatedChart;
        if (created == null || creationFailure != null || creationSuccessAtNanos > 0L) return;
        creationProgress = ChartCreationProgress.percent(created.id, ChartCreationProgress.Stage.COMPLETED, 100);
        creationSuccessAtNanos = System.nanoTime();
        busy = false;
        message = "谱面已创建";
    }

    private void failCreation(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        creationFailure = cause;
        pendingCreatedChart = null;
        creationSuccessAtNanos = 0L;
        busy = false;
        message = "创建谱面失败：" + safe(cause.getMessage(), cause.getClass().getSimpleName());
    }

    private void closeCreationDialog() {
        creationProgress = null;
        creationFailure = null;
        pendingCreatedChart = null;
        creationSuccessAtNanos = 0L;
        busy = false;
    }
    private void import2() {
        if (busy) return;
        String validation = validateImport2();
        if (validation != null) {
            showImportValidationFailure("2.0", validation);
            return;
        }
        beginImportView("2.0");
        try {
            ClientChartAccess.importRhythmc2Async(difficultyPath, ClientChartAccess.stageAudio(audioPath),
                    clamp(importBpm.get(), 1, 1000), importDifficulty.get(), Math.max(0, importLevel.get()),
                    this::receiveImportProgress).whenComplete((chart, failure) -> MinecraftClient.getInstance().execute(() -> {
                if (failure != null) failImportView(failure);
                else completeImport(chart.id);
            }));
        } catch (Exception exception) {
            failImportView(exception);
        }
    }

    private void import3() {
        if (busy) return;
        String validation = validateImport3();
        if (validation != null) {
            showImportValidationFailure("3.0", validation);
            return;
        }
        beginImportView("3.0");
        try {
            List<ClientChartAccess.ImportedScene> imported = scenes.stream()
                    .map(scene -> new ClientChartAccess.ImportedScene(scene.rma)).toList();
            ClientChartAccess.importRhythmc3Async(difficultyPath, manifestPath, layoutPath,
                    ClientChartAccess.stageAudio(audioPath), imported, this::receiveImportProgress)
                    .whenComplete((chart, failure) -> MinecraftClient.getInstance().execute(() -> {
                if (failure != null) {
                    failImportView(failure);
                    return;
                }
                pendingSceneImportChartId = chart.id;
                importProgress = ChartImportProgress.percent(chart.id, ChartImportProgress.Stage.IMPORTING_SCENES, 70);
                if (!ClientChartAccess.isChartImporting(chart.id)) finishSceneImportOrFail(chart.id);
            }));
        } catch (Exception exception) {
            failImportView(exception);
        }
    }

    private void beginImportView(String type) {
        activeImportType = type;
        importProgress = ChartImportProgress.percent(null, ChartImportProgress.Stage.PREPARING, 2);
        importFailure = null;
        returnToImportAfterFailure = false;
        importSuccessAtNanos = 0L;
        pendingSceneImportChartId = null;
        busy = true;
        message = "正在导入 " + type + " 谱面…";
    }

    private String validateImport2() {
        if (difficultyPath == null || !Files.isRegularFile(difficultyPath)) return "请选择有效的 2.0 谱面文件";
        if (audioPath == null || !Files.isRegularFile(audioPath)) return "请选择有效的歌曲文件";
        if (!Double.isFinite(importBpm.get()) || importBpm.get() <= 0) return "BPM 必须大于 0";
        if (!Double.isFinite(importLevel.get()) || importLevel.get() < 0) return "定数必须为大于或等于 0 的有效数字";
        if (importDifficulty.get() == null || !List.of("WD", "NR", "ED", "VD").contains(importDifficulty.get())) return "请选择有效难度";
        return null;
    }

    private String validateImport3() {
        if (difficultyPath == null || !Files.isRegularFile(difficultyPath)) return "请选择有效的难度文件";
        if (manifestPath == null || !Files.isRegularFile(manifestPath)) return "请选择有效的谱面信息文件";
        if (audioPath == null || !Files.isRegularFile(audioPath)) return "请选择有效的歌曲文件";
        return null;
    }

    private void showImportValidationFailure(String type, String message) {
        activeImportType = type;
        importProgress = ChartImportProgress.percent(null, ChartImportProgress.Stage.PREPARING, 0);
        importFailure = new IOException(message);
        returnToImportAfterFailure = true;
        importSuccessAtNanos = 0L;
        pendingSceneImportChartId = null;
        busy = false;
        this.message = type + " 导入未开始：" + message;
    }

    private void receiveImportProgress(ChartImportProgress progress) {
        if (importProgress == null || importFailure != null || importSuccessAtNanos > 0L) return;
        if (progress.chartId() != null) pendingSceneImportChartId = progress.chartId();
        int displayedPercent = Math.max(importProgress.percent(), progress.percent());
        importProgress = ChartImportProgress.percent(progress.chartId(), progress.stage(), displayedPercent);
    }

    private int sceneImportPercent(ChartImportProgress progress) {
        int displayed = switch (progress.stage()) {
            case INITIALIZING_SCENES -> 55 + progress.percent() * 20 / 100;
            case IMPORTING_SCENES -> 75 + progress.percent() * 15 / 100;
            case SAVING_SCENES -> 90 + progress.percent() * 8 / 100;
            default -> 55 + progress.percent() * 43 / 100;
        };
        return Math.max(importProgress.percent(), displayed);
    }

    private void failImportView(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        String failedChartId = pendingSceneImportChartId != null ? pendingSceneImportChartId : importProgress == null ? null : importProgress.chartId();
        ClientChartAccess.rollbackFailedImportAsync(failedChartId);
        importFailure = cause;
        returnToImportAfterFailure = false;
        busy = false;
        String detail = safe(cause.getMessage(), cause.getClass().getSimpleName());
        message = activeImportType + " 导入失败：" + detail;
        ClientChartAccess.reportImportFailure(activeImportType, detail);
    }

    private void completeImport(String chartId) {
        if (importProgress == null || importFailure != null || importSuccessAtNanos > 0L) return;
        pendingSceneImportChartId = chartId;
        pendingImportWarning = ClientChartAccess.consumeSceneImportWarning(chartId);
        importProgress = ChartImportProgress.percent(chartId, ChartImportProgress.Stage.COMPLETED, 100);
        importSuccessAtNanos = System.nanoTime();
        message = importSuccessMessage(activeImportType);
    }

    private void finishSceneImportOrFail(String chartId) {
        String failure = ClientChartAccess.sceneImportFailure(chartId);
        if (failure != null) failImportView(new IOException(failure));
        else {
            completeImport(chartId);
        }
    }

    private void finishSuccessfulImport() {
        String completedType = activeImportType;
        closeImportDialog();
        busy = false;
        message = importSuccessMessage(completedType);
        pendingImportWarning = null;
        loadCharts();
        page = Page.LIST;
    }

    private String importSuccessMessage(String type) {
        return pendingImportWarning == null || pendingImportWarning.isBlank()
                ? type + " 谱面导入成功" : type + " 谱面导入成功；" + pendingImportWarning;
    }

    private void closeImportDialog() {
        importProgress = null;
        importFailure = null;
        importSuccessAtNanos = 0L;
        pendingSceneImportChartId = null;
        activeImportType = null;
        returnToImportAfterFailure = false;
        busy = false;
    }
    private void loadBackups() {
        busy = true;
        ClientChartAccess.listBackupsAsync().whenComplete((listing, failure) -> MinecraftClient.getInstance().execute(() -> {
            busy = false;
            if (failure != null) { message = "读取备份失败：" + operationError(failure); return; }
            backups = listing.entries();
            unreadableBackups = listing.unreadable();
            if (selectedBackup != null && !backups.contains(selectedBackup)) selectedBackup = null;
        }));
    }

    private void backupSelected() {
        if (selected == null || busy) return;
        busy = true;
        message = "正在备份谱面…";
        ClientChartAccess.backupAsync(selected.id).whenComplete((entry, failure) -> MinecraftClient.getInstance().execute(() -> {
            busy = false;
            if (failure != null) { message = "备份失败：" + operationError(failure); return; }
            message = "已备份：" + entry.archive().getFileName();
            HudEventOverlay.getInstance().showToast("谱面备份成功", entry.title());
        }));
    }

    private void deleteSelectedBackup() {
        if (selectedBackup == null || busy) return;
        ChartBackupStorage.Entry entry = selectedBackup;
        finishOperation(ClientChartAccess.deleteBackupAsync(entry), "备份已删除", () -> {
            selectedBackup = null;
            HudEventOverlay.getInstance().showToast("删除备份", entry.title());
            loadBackups();
        });
    }

    private void restoreSelectedBackup() {
        if (selectedBackup == null || busy) return;
        beginImportView(BACKUP_IMPORT_TYPE);
        ClientChartAccess.restoreBackupAsync(selectedBackup, this::receiveImportProgress)
                .whenComplete((chart, failure) -> MinecraftClient.getInstance().execute(() -> {
                    if (failure != null) { failImportView(failure); return; }
                    completeImport(chart.id);
                    HudEventOverlay.getInstance().showToast("备份导入成功", chart.title);
                }));
    }

    private static String operationError(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        return safe(cause.getMessage(), cause.getClass().getSimpleName());
    }

    private void duplicateSelected() { if (busy || selected == null) return; finishOperation(ClientChartAccess.duplicateAsync(selected), "谱面复制成功", this::loadCharts); }
    private void deleteSelected() { if (busy || selected == null) return; ChartManifest deleting = selected; finishOperation(ClientChartAccess.deleteAsync(deleting), "谱面已删除", () -> { HudEventOverlay.getInstance().showToast("删除谱面", "谱面已删除"); selected = null; loadCharts(); page = Page.LIST; }); }
    private void finishOperation(CompletableFuture<?> operation, String success, Runnable afterSuccess) { busy = true; message = "正在处理谱面操作…"; operation.whenComplete((result, failure) -> MinecraftClient.getInstance().execute(() -> { busy = false; if (failure != null) { Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure; message = "操作失败：" + safe(cause.getMessage(), cause.getClass().getSimpleName()); return; } message = success; afterSuccess.run(); })); }
    private void openEditor(ChartManifest chart) { ClientChartAccess.setActiveChart(chart); MinecraftClient client = MinecraftClient.getInstance(); if (client.player == null) { message = "当前没有可用玩家"; return; } client.player.networkHandler.sendChatCommand("rhythmc_enter " + chart.id); }
    private void loadCharts() { try { charts = ClientChartAccess.charts(); } catch (Exception exception) { message = "读取谱面失败：" + safe(exception.getMessage(), "未知错误"); } }

    private void chooseImportRoot() {
        if (busy) return;
        var client = MinecraftClient.getInstance();
        Page requestPage = page;
        busy = true;
        GenericFileChooser.choose("RhythMC 3.0 谱面|*.rmcc", importRoot == null ? null : difficultyPath, file -> {
            if (client.currentScreen != this || page != requestPage) { busy = false; return; }
            if (!extension(file).equals("rmcc")) { busy = false; message = "请选择 .rmcc 难度文件"; return; }
            Path root = file.toAbsolutePath().getParent();
            if (root == null) { busy = false; message = "无法从所选谱面文件确定资源目录"; return; }
            message = "正在查找同一目录下的谱面资源…";
            Thread.ofVirtual().name("rhythmc-maker-import-discovery").start(() -> {
                try {
                    if (!Files.isRegularFile(file)) throw new IOException("所选谱面文件不存在");
                    ImportResources resources = detectImportResources(root);
                    client.execute(() -> {
                        busy = false;
                        if (client.currentScreen != this || page != requestPage) return;
                        importRoot = root;
                        importVersionIndex = 1;
                        importModeIndex = 0;
                        difficultyPath = file;
                        manifestPath = resources.manifest();
                        layoutPath = resources.layout();
                        audioPath = resources.audio();
                        scenes.clear();
                        resources.scenes().stream().map(SceneDraft::new).forEach(scenes::add);
                        message = "";
                        page = Page.IMPORT_3;
                    });
                } catch (IOException | RuntimeException exception) {
                    client.execute(() -> {
                        busy = false;
                        if (client.currentScreen == this && page == requestPage) message = "读取谱面目录失败：" + exception.getMessage();
                    });
                }
            });
        }, () -> busy = false);
    }
    private record ImportResources(Path manifest, Path layout, Path audio, List<Path> scenes) {}

    private static ImportResources detectImportResources(Path root) throws IOException {
        Path manifest = null, layout = null, audio = null;
        List<Path> scenes = new ArrayList<>();
        // Maker exports put the song and manifest beside the difficulty and resources one level down.
        boolean makerExport = Files.isRegularFile(root.resolve("export.json")) && Files.isRegularFile(root.resolve("manifest.yml"));
        try (var paths = Files.walk(root, makerExport ? 2 : Integer.MAX_VALUE)) {
            // Prefer files beside the chosen difficulty over files farther down in the export tree.
            var discovered = paths.filter(Files::isRegularFile)
                    .sorted(Comparator.comparingInt(Path::getNameCount)
                            .thenComparing(path -> path.toString().toLowerCase(Locale.ROOT))).iterator();
            while (discovered.hasNext()) {
                Path path = discovered.next();
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                String ext = extension(path);
                if (manifest == null && (name.equals("manifest.yml") || name.equals("manifests.json"))) manifest = path;
                else if (layout == null && name.contains("layout") && ext.equals("json")) layout = path;
                else if (audio == null && List.of("mp3", "ogg", "wav", "flac", "m4a", "aac").contains(ext)) audio = path;
                else if (ext.equals("rma")) scenes.add(path);
            }
        }
        return new ImportResources(manifest, layout, audio, scenes);
    }
    private void chooseScene() { GenericFileChooser.choose("RMA 场景包|*.rma", rma -> scenes.add(new SceneDraft(rma))); }

    static boolean chooseOption(String fallback, ImString value, String[] options, String id) { boolean changed = false; for (int i = 0; i < options.length; i++) { if (i > 0) ImGui.sameLine(); if (ImGui.button(options[i] + id + "-" + i)) { value.set(options[i]); changed = true; } } return changed; }
    private void syncInitialTimeValue() { initialTimeValue.set(parseInitialTime(initialTime.get())); }
    static int parseInitialTime(String value) { return switch (safe(value, "")) { case "日出" -> 0; case "正午" -> 6000; case "日落" -> 12000; case "午夜" -> 18000; default -> { try { yield Math.max(0, Math.min(23999, Integer.parseInt(value))); } catch (NumberFormatException ignored) { yield 6000; } } }; }
    static String composeComment(String type, String text) {
        String body = safe(text, "").trim();
        int level = List.of(COMMENT_TYPE_LABELS).indexOf(safe(type, "无"));
        if (level <= 0 || body.isEmpty()) return body;
        return COMMENT_PREFIXES[level] + " " + body;
    }
    static String commentBody(String value) {
        String text = safe(value, "").trim();
        for (int i = 1; i < COMMENT_PREFIXES.length; i++) if (text.regionMatches(true, 0, COMMENT_PREFIXES[i], 0, COMMENT_PREFIXES[i].length())) return text.substring(COMMENT_PREFIXES[i].length()).trim();
        return text;
    }
    static String commentTypeLabel(String value) {
        String text = safe(value, "").trim();
        for (int i = 1; i < COMMENT_PREFIXES.length; i++) if (text.regionMatches(true, 0, COMMENT_PREFIXES[i], 0, COMMENT_PREFIXES[i].length())) return COMMENT_TYPE_LABELS[i];
        return COMMENT_TYPE_LABELS[0];
    }
    static int commentColor(String value) {
        return switch (commentTypeLabel(value)) { case "FINE" -> 0xFFFFFFFF; case "WARN" -> 0xFF00FFFF; case "SEVERE" -> 0xFF0000FF; default -> 0xFFAAAAAA; };
    }
    private void field(String label, ImString value) { ImGui.text(label); ImGui.setNextItemWidth(-1); ImGui.inputText("##field-" + label, value, ImGuiInputTextFlags.CallbackResize); }
    private void inputText(String label, ImDouble value, String id) { ImGui.text(label); ImGui.setNextItemWidth(-1); ImGui.inputDouble(id, value); if (!Double.isFinite(value.get())) value.set(0); }
    private void inputText(String label, ImInt value, String id) { ImGui.text(label); ImGui.setNextItemWidth(-1); ImGui.inputInt(id, value); }
        private void combo(String label, ImString value, String[] values, String id) { ImGui.text(label); ImInt selectedIndex = new ImInt(Math.max(0, List.of(values).indexOf(value.get()))); if (ImGui.combo(id, selectedIndex, values)) value.set(values[selectedIndex.get()]); }
    private void readOnly(String label, String value) { ImGui.text(label + "："); ImGui.textWrapped(safe(value, "")); }
    private void closeOrBack() { if (page == Page.LIST) { ImGuiRuntime.discardPendingDrawData(); MinecraftClient.getInstance().setScreen(null); } else page = Page.LIST; }
    private void clearMessage() { message = ""; }
    private static double clamp(double value, double min, double max) { return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : min; }
    private static String safe(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
    private static String pathText(Path path) { return path == null ? "未选择" : path.getFileName().toString(); }
    private static String extension(Path path) { String name = path.getFileName().toString().toLowerCase(Locale.ROOT); int dot = name.lastIndexOf('.'); return dot < 0 ? "" : name.substring(dot + 1); }
    private record SceneDraft(Path rma) {}
    private static ChartManifest newDraft() { ChartManifest chart = new ChartManifest(); chart.id = UUID.randomUUID().toString(); chart.title = ""; chart.artist = ""; chart.charter = MinecraftClient.getInstance().player == null ? "" : MinecraftClient.getInstance().player.getName().getString(); chart.version = "1.0"; chart.difficulty = "WD"; chart.level = 1; chart.bpm = 120; chart.divisionsPerBeat = ClientChartAccess.defaultDivisionsPerBeat(); chart.coverItemId = "minecraft:note_block"; chart.comments = new ArrayList<>(); return chart; }
}
