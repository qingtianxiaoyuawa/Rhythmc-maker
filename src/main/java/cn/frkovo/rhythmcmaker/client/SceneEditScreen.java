package cn.frkovo.rhythmcmaker.client;

import cn.frkovo.rhythmcmaker.client.render.HudEventOverlay;
import cn.frkovo.rhythmcmaker.RhythmcMaker;
import cn.frkovo.rhythmcmaker.chart.ChartManifest;
import cn.frkovo.rhythmcmaker.client.render.ImGuiRuntime;
import cn.frkovo.rhythmcmaker.client.render.ImportProgressDialog;
import cn.frkovo.rhythmcmaker.common.scene.SceneManifest;
import cn.frkovo.rhythmcmaker.scene.SceneEditStorage;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImString;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class SceneEditScreen extends Screen {
    private static final String CONFIRM_POPUP = "确认##scene-confirm-popup";
    private static final String[] ROLES = {"搭建", "设计", "细节", "其他"};
    private static final String[] ROLE_IDS = {"build", "design", "detail", "other"};
    private List<SceneEditStorage.Scene> scenes;
    private SceneEditStorage.Scene selected;
    private boolean editing;
    private boolean creatingNewScene;
    private boolean actionInProgress;
    private boolean loading;
    private boolean confirmDelete;
    private boolean confirmCopy;
    private boolean discardPrompt;
    private boolean dirty;
    private String feedback = "";
    private boolean sceneCreationActive;
    private int sceneCreationPercent;
    private String sceneCreationStage = "";
    private Throwable sceneCreationFailure;
    private SceneEditStorage.Scene pendingCreatedScene;
    private long sceneCreationSuccessAtNanos;
    private final ImString name = new ImString(128);
    private final ImString author = new ImString(128);
    private final ImString description = new ImString(4096);
    private final ImString icon = new ImString(256);
    private final ImDouble spawnX = new ImDouble();
    private final ImDouble spawnY = new ImDouble();
    private final ImDouble spawnZ = new ImDouble();
    private final ImDouble judgeDistance = new ImDouble(3.0);
    private final ImVec2 measuredTextSize = new ImVec2();
    private DrawContext currentDrawContext;
    private final List<ContributorDraft> contributors = new ArrayList<>();

    SceneEditScreen() { super(Text.literal("场景编辑器")); SceneEditorGuides.clear(); load(); }
    SceneEditScreen(SceneEditStorage.Scene scene) { this(); selected = scene; }

    private void load() {
        if (loading) return;
        loading = true;
        ClientSceneAccess.listAsync(values -> {
            scenes = values;
            loading = false;
            for (SceneEditStorage.Scene scene : values) ScenePreviewCapture.request(scene.sceneId);
            if (selected != null) selected = scenes.stream().filter(scene -> scene.sceneId.equals(selected.sceneId)).findFirst().orElse(null);
        }, error -> { feedback = "读取场景失败：" + error; loading = false; });
    }

    private void beginEdit() {
        if (selected == null) return;
        creatingNewScene = false;
        editing = true;
        dirty = false;
        name.set(selected.displayName);
        author.set(selected.author);
        description.set(selected.description);
        icon.set(selected.icon);
        SceneManifest.Stage stage = selected.stage == null
                ? cn.frkovo.rhythmcmaker.common.scene.SceneStageCoordinates.makerDefaults() : selected.stage;
        spawnX.set(stage.spawn().x());
        spawnY.set(stage.spawn().y());
        spawnZ.set(stage.spawn().z());
        judgeDistance.set(Math.max(0.0, stage.spawn().z() - stage.judge().z()));
        contributors.clear();
        for (SceneManifest.Contributor entry : selected.contributors) contributors.add(new ContributorDraft(entry));
    }

    private void beginNewSceneDraft() {
        if (actionInProgress) return;
        List<SceneEditStorage.Scene> current = scenes == null ? List.of() : scenes;
        int nextIndex = current.stream().mapToInt(scene -> scene.index).max().orElse(0) + 1;
        SceneEditStorage.Scene draft = new SceneEditStorage.Scene(nextIndex);
        draft.displayName = SceneEditStorage.nextDefaultName(current);
        draft.author = MinecraftClient.getInstance().player == null
                ? "" : MinecraftClient.getInstance().player.getName().getString();
        draft.icon = "minecraft:grass_block";
        SceneManifest.Stage stage = cn.frkovo.rhythmcmaker.common.scene.SceneStageCoordinates.makerDefaults();
        draft.stage = stage;
        spawnX.set(stage.spawn().x()); spawnY.set(stage.spawn().y()); spawnZ.set(stage.spawn().z());
        judgeDistance.set(3.0);
        selected = draft;
        creatingNewScene = true;
        editing = true;
        dirty = false;
        name.set(draft.displayName);
        author.set(draft.author);
        description.set(draft.description);
        icon.set(draft.icon);
        contributors.clear();
        feedback = "填写场景信息后点击“保存并创建”；在此之前不会生成场景。";
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        currentDrawContext = context;
        if (!ImGuiRuntime.beginFrame(client)) { currentDrawContext = null; return; }
        try {
            if (sceneCreationActive) {
                boolean closeRequested = ImportProgressDialog.renderSceneCreation(sceneCreationStage,
                        sceneCreationPercent, sceneCreationFailure, "返回场景编辑器");
                if (closeRequested) {
                    if (sceneCreationFailure == null) finishSceneCreation();
                    else closeFailedSceneCreation();
                }
                return;
            }
            float displayWidth = ImGui.getIO().getDisplaySizeX(), displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.max(520.0f, Math.min(displayWidth - 20.0f, displayWidth * .92f));
            float height = Math.max(360.0f, Math.min(displayHeight - 20.0f, displayHeight * .92f));
            ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f, ImGuiCond.Appearing);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Appearing);
            ImGui.setNextWindowSizeConstraints(460.0f, 320.0f, Math.max(480.0f, displayWidth - 8.0f), Math.max(340.0f, displayHeight - 8.0f));
            if (ImGui.begin("场景编辑器##scene-manager", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoBackground)) {
                fillCurrentWindow(0xF010131A);
                ImGui.pushStyleColor(ImGuiCol.Text, 0xFFFFFFFF);
                try {
                    if (editing) drawEditor(); else drawManager();
                } finally {
                    ImGui.popStyleColor();
                }
            }
            ImGui.end();
        } finally { currentDrawContext = null; ImGuiRuntime.endFrame(); }
    }

    @Override public void tick() {
        if (!sceneCreationActive || sceneCreationFailure != null) return;
        if (sceneCreationSuccessAtNanos > 0L) {
            if (System.nanoTime() - sceneCreationSuccessAtNanos >= 1_000_000_000L) finishSceneCreation();
            return;
        }
        if (pendingCreatedScene == null) return;
        if (!ClientSceneAccess.operationBusy()) {
            completeSceneCreation();
            return;
        }
        var operation = ClientSceneAccess.editorOperationProgress();
        sceneCreationStage = operation == null ? "正在生成场景区域" : operation.label();
        int scenePercent = operation == null ? 80 : 80 + operation.percent() * 19 / 100;
        sceneCreationPercent = Math.max(sceneCreationPercent, scenePercent);
    }

    @Override public boolean shouldCloseOnEsc() { return !sceneCreationActive; }

    @Override public boolean keyPressed(KeyInput input) {
        if (sceneCreationActive) {
            if (input.isEscape() && sceneCreationFailure != null) closeFailedSceneCreation();
            return true;
        }
        return super.keyPressed(input);
    }

    private void drawManager() {
        renderEventDisplay();
        float totalWidth = Math.max(1.0f, ImGui.getContentRegionAvailX());
        float totalHeight = Math.max(180.0f, ImGui.getContentRegionAvailY());
        float gap = ImGui.getStyle().getItemSpacingX();
        float leftWidth = Math.max(360.0f, totalWidth * .74f);
        float rightWidth = Math.max(220.0f, totalWidth - leftWidth - gap);
        if (leftWidth + rightWidth + gap > totalWidth) leftWidth = Math.max(300.0f, totalWidth - rightWidth - gap);

        boolean leftVisible = ImGui.beginChild("##scene-left-column", leftWidth, totalHeight, true, ImGuiWindowFlags.NoBackground);
        if (leftVisible) {
            float toolbarHeight = ImGui.getFrameHeight() + 14.0f;
            boolean toolbarVisible = ImGui.beginChild("##scene-toolbar", 0, toolbarHeight, false, ImGuiWindowFlags.NoBackground);
            if (toolbarVisible) {
                float buttonGap = ImGui.getStyle().getItemSpacingX();
                float buttonWidth = Math.max(110.0f, (ImGui.getContentRegionAvailX() - buttonGap * 2.0f) / 3.0f);
                if (ImGui.button("新建场景##scene-new", buttonWidth, 32)) beginNewSceneDraft();
                ImGui.sameLine();
                if (ImGui.button("从本地导入##scene-import", buttonWidth, 32)) GenericFileChooser.choose("RMA 场景包|*.rma", this::importScene);
                ImGui.sameLine();
                ImGui.beginDisabled();
                ImGui.button("从云端导入##scene-cloud", buttonWidth, 32);
                ImGui.endDisabled();
            }
            ImGui.endChild();
            ImGui.separator();
            boolean listVisible = ImGui.beginChild("##scene-list-pane", 0, -1, true, ImGuiWindowFlags.NoBackground);
            if (listVisible) renderSceneList();
            ImGui.endChild();
        }
        ImGui.endChild();
        ImGui.sameLine();
        boolean infoVisible = ImGui.beginChild("##scene-info-pane", 0, totalHeight, true, ImGuiWindowFlags.NoBackground);
        if (infoVisible) {
            fillCurrentWindow(0xF01A1E27);
            renderSceneInformation();
        }
        ImGui.endChild();
        if (confirmCopy && selected != null) confirm("复制场景", "将创建“" + selected.displayName + "-副本”。", () -> {
            SceneEditStorage.Scene source = selected;
            confirmCopy = false;
            actionInProgress = true;
            feedback = "正在复制场景…";
            ClientSceneAccess.copyAsync(source.sceneId, message -> {
                actionInProgress = false;
                feedback = message;
                load();
            }, error -> {
                actionInProgress = false;
                feedback = "复制失败：" + error;
            });
        }, () -> confirmCopy = false);
        if (confirmDelete && selected != null) confirm("删除场景", "此操作会删除场景包及其草稿，无法撤销。", () -> {
            SceneEditStorage.Scene deleting = selected;
            confirmDelete = false;
            actionInProgress = true;
            feedback = "正在删除场景…";
            ClientSceneAccess.deleteAsync(deleting.index, message -> {
                HudEventOverlay.getInstance().showToast("删除场景", message);
                actionInProgress = false;
                selected = null;
                feedback = message;
                load();
            }, error -> {
                actionInProgress = false;
                feedback = "删除失败：" + error;
            });
        }, () -> confirmDelete = false);
    }

    private void renderEventDisplay() {
        ImGui.pushTextWrapPos(ImGui.getCursorPosX() + Math.max(1.0f, ImGui.getContentRegionAvailX()));
        ImGui.textColored(0xFFFFFFFF, feedback == null || feedback.isBlank() ? "就绪" : feedback);
        ImGui.popTextWrapPos();
        ImGui.separator();
    }

    private void renderSceneList() {
        ImGui.text("场景列表");
        ImGui.separator();
        if (scenes == null) {
            ImGui.text(loading ? "正在读取场景…" : "场景列表不可用");
            return;
        }
        if (scenes.isEmpty()) {
            ImGui.text("暂无场景");
            return;
        }
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        float clipX = ImGui.getWindowPosX(), clipY = ImGui.getWindowPosY();
        if (currentDrawContext != null) {
            currentDrawContext.enableScissor((int) (clipX / scale), (int) (clipY / scale),
                    (int) ((clipX + ImGui.getWindowSizeX()) / scale),
                    (int) ((clipY + ImGui.getWindowSizeY()) / scale));
        }
        try {
        for (SceneEditStorage.Scene scene : scenes) {
            ImGui.pushID(scene.sceneId);
            boolean active = selected != null && selected.sceneId.equals(scene.sceneId);
            float rowWidth = Math.max(1.0f, ImGui.getContentRegionAvailX());
            float rowHeight = 96.0f;
            float rowX = ImGui.getCursorScreenPosX(), rowY = ImGui.getCursorScreenPosY();
            float cursorX = ImGui.getCursorPosX(), cursorY = ImGui.getCursorPosY();
            if (ImGui.invisibleButton("##scene-card", rowWidth, rowHeight)) selected = scene;
            fillPanel(rowX, rowY, rowWidth, rowHeight, active ? 0xA0353B48 : 0x60303844);
            var draw = ImGui.getWindowDrawList();
            if (active) draw.addRect(rowX, rowY, rowX + rowWidth, rowY + rowHeight,
                    0xFFB77BFF, 0.0f, 0, 1.5f);
            float thumbWidth = Math.max(76.0f, Math.min(112.0f, rowWidth * .15f));
            float thumbHeight = thumbWidth * 9.0f / 16.0f;
            float thumbX = rowX + 10.0f, thumbY = rowY + (rowHeight - thumbHeight) * .5f;
            fillPanel(thumbX, thumbY, thumbWidth, thumbHeight, 0xD0242C36);
            int previewTexture = ScenePreviewTextures.texture(scene.sceneId);
            if (previewTexture != 0) draw.addImage(previewTexture, thumbX, thumbY, thumbX + thumbWidth, thumbY + thumbHeight);
            else draw.addText(thumbX + 10.0f, thumbY + thumbHeight * .5f - 6.0f, 0xFFFFFFFF, "缩略图");

            float iconSize = 64.0f;
            float iconX = rowX + rowWidth - iconSize - 12.0f;
            float iconY = rowY + (rowHeight - iconSize) * .5f;
            fillPanel(iconX - 5.0f, iconY - 5.0f, iconSize + 10.0f, iconSize + 10.0f, 0xD0242C36);
            drawCoverItem(scene.icon, iconX, iconY, iconSize);

            float statusX = iconX - 114.0f;
            float textX = thumbX + thumbWidth + 12.0f;
            float textWidth = Math.max(80.0f, statusX - textX - 8.0f);
            draw.addText(textX, rowY + 12.0f, 0xFFF4F6FA, clipText(scene.displayName + (scene.saved ? "" : "  ·未保存"), textWidth));
            draw.addText(textX, rowY + 36.0f, 0xFFFFFFFF, clipText("大小(" + sceneSize(scene) + ")", textWidth));
            draw.addText(textX, rowY + 58.0f, 0xFFFFFFFF, clipText(sceneVersion(scene), textWidth));
            draw.addText(statusX, rowY + 12.0f, 0xFFFFFFFF,
                    scene.playerVisible ? "玩家可见" : "仅本地");
            ImGui.setCursorPos(cursorX, cursorY + rowHeight + ImGui.getStyle().getItemSpacingY());
            ImGui.popID();
        }
        } finally {
            if (currentDrawContext != null) currentDrawContext.disableScissor();
        }
    }

    private void renderSceneInformation() {
        ImGui.text("场景信息");
        ImGui.separator();
        if (selected == null) {
            ImGui.textWrapped("选择左侧场景以查看信息并进行管理。");
            return;
        }
        float panelWidth = Math.max(1.0f, ImGui.getContentRegionAvailX());
        float previewHeight = Math.max(96.0f, Math.min(180.0f, panelWidth * 9.0f / 16.0f));
        float previewX = ImGui.getCursorScreenPosX(), previewY = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##scene-info-preview", panelWidth, previewHeight);
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(previewX, previewY, previewX + panelWidth, previewY + previewHeight, 0xD0242C36, 5.0f);
        int previewTexture = ScenePreviewTextures.texture(selected.sceneId);
        if (previewTexture != 0) draw.addImage(previewTexture, previewX, previewY, previewX + panelWidth, previewY + previewHeight);
        else draw.addText(previewX + 12.0f, previewY + previewHeight * .5f - 6.0f, 0xFFFFFFFF, "缩略图");

        String status = selected.playerVisible ? "玩家可见" : "仅本地";
        ImGui.calcTextSize(measuredTextSize, status);
        float statusWidth = measuredTextSize.x;
        ImGui.text(clipText(selected.displayName, Math.max(1.0f, panelWidth - statusWidth - 12.0f)));
        ImGui.sameLine(Math.max(1.0f, panelWidth - statusWidth));
        ImGui.textColored(0xFFFFFFFF, status);
        ImGui.text("作者：" + empty(selected.author, "未填写"));
        ImGui.textWrapped("描述：" + empty(selected.description, "暂无描述"));
        ImGui.text("大小：" + sceneSize(selected));
        ImGui.text("最后修改日期：" + lastModified(selected));
        ImGui.text("图标：" + empty(selected.icon, "未设置"));
        ImGui.text("共创者：" + selected.contributors.size());
        ImGui.separator();
        ImGui.text("场景操作");
        if (ImGui.beginTable("##scene-info-actions", 2)) {
            boolean canOperate = !actionInProgress && !creatingNewScene && !ClientSceneAccess.operationBusy();
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            if (!canOperate) ImGui.beginDisabled();
            if (ImGui.button("编辑场景##scene-build", -1, 30) && canOperate) {
                SceneEditorGuides.activate(selected, ClientChartAccess.resolveActiveChart());
                ScenePreviewCapture.invalidate(selected.sceneId);
                ClientSceneAccess.teleport(selected.index);
                MinecraftClient.getInstance().setScreen(null);
            }
            if (!canOperate) ImGui.endDisabled();
            ImGui.tableSetColumnIndex(1);
            if (!canOperate) ImGui.beginDisabled();
            if (ImGui.button("修改场景信息##scene-edit-info", -1, 30) && canOperate) beginEdit();
            if (!canOperate) ImGui.endDisabled();
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            if (!canOperate) ImGui.beginDisabled();
            if (ImGui.button("导出.rma##scene-export", -1, 30) && canOperate) {
                GenericFileChooser.chooseSave("RMA 场景包|*.rma", suggestedRmaName(selected.displayName),
                        path -> exportScene(selected.sceneId, withDisplayName(path, selected.displayName)));
            }
            if (!canOperate) ImGui.endDisabled();
            ImGui.tableSetColumnIndex(1);
            if (!canOperate) ImGui.beginDisabled();
            if (ImGui.button("复制##scene-copy", -1, 30) && canOperate) confirmCopy = true;
            if (!canOperate) ImGui.endDisabled();
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            if (!canOperate) ImGui.beginDisabled();
            if (ImGui.button("发布设置##scene-publish", -1, 30) && canOperate) feedback = "发布设置暂不可用";
            if (!canOperate) ImGui.endDisabled();
            ImGui.tableSetColumnIndex(1);
            ChartManifest chart = ClientChartAccess.resolveActiveChart();
            String opening = chart == null ? null : chart.initialArena;
            boolean selectedOpening = selected.sceneId.equals(opening);
            boolean canSetOpening = canOperate && selected.saved
                    && (selectedOpening || opening == null || opening.isBlank());
            if (!canSetOpening) ImGui.beginDisabled();
            if (ImGui.button((selectedOpening ? "取消设置初始场景" : "设置为初始场景") + "##scene-opening", -1, 30)
                    && canSetOpening) applyInitialScene(!selectedOpening);
            if (!canSetOpening) ImGui.endDisabled();
            ImGui.endTable();
            if (!canOperate) ImGui.beginDisabled();
            if (ImGui.button("删除##scene-delete", -1, 30) && canOperate) {
                String reason = chart == null ? null : RhythmcMaker.sceneDeletionRestriction(chart, selected);
                if (reason == null) confirmDelete = true;
                else feedback = reason;
            }
            if (!canOperate) ImGui.endDisabled();
        }
    }

    private void applyInitialScene(boolean enabled) {
        if (selected == null || actionInProgress) return;
        actionInProgress = true;
        String sceneId = selected.sceneId;
        ClientSceneAccess.setInitialSceneAsync(sceneId, enabled, () -> {
            actionInProgress = false;
            feedback = enabled ? "已设置初始场景" : "已取消设置初始场景";
            ClientChartAccess.refreshActiveChartNow();
            if (enabled) load();
        }, error -> {
            actionInProgress = false;
            feedback = "初始场景设置失败：" + error;
        });
    }

    private void drawEditor() {
        if (selected == null) { editing = false; return; }
        renderEventDisplay();
        ImGui.beginChild("##scene-edit-form", 0, -72, true);
        section("基础信息");
        field("图标");
        ImGui.text("当前物品：" + icon.get()); ImGui.sameLine();
        if (ImGui.button("选择图标物品##scene-icon")) MinecraftClient.getInstance().setScreen(new ItemPickerScreen(this, stack -> {
            icon.set(net.minecraft.registry.Registries.ITEM.getId(stack.getItem()).toString()); dirty = true;
        }));
        field("显示名"); ImGui.setNextItemWidth(-1); if (ImGui.inputText("##scene-name", name)) dirty = true;
        field("作者"); ImGui.setNextItemWidth(-1); if (ImGui.inputText("##scene-author", author)) dirty = true;
        field("描述"); ImGui.setNextItemWidth(-1); if (ImGui.inputTextMultiline("##scene-description", description, -1, 70)) dirty = true;
        field("场景尺寸");
        ImGui.textWrapped(sceneSize(selected));
        section("初始站位与判定面（相对场景锚点）");
        ImGui.text("初始站位 X / Y / Z");
        ImGui.setNextItemWidth(110); if (ImGui.inputDouble("##scene-spawn-x", spawnX)) dirty = true;
        ImGui.sameLine(); ImGui.setNextItemWidth(110); if (ImGui.inputDouble("##scene-spawn-y", spawnY)) dirty = true;
        ImGui.sameLine(); ImGui.setNextItemWidth(110); if (ImGui.inputDouble("##scene-spawn-z", spawnZ)) dirty = true;
        ImGui.text("判定面距离（沿默认朝向，+Z 反向）");
        ImGui.setNextItemWidth(-1); if (ImGui.inputDouble("##scene-judge-distance", judgeDistance)) dirty = true;
        section("共创者");
        ImGui.textWrapped("RhythMC 数字账号为身份依据；显示名为快照，负责人无需重复添加。受邀者确认前不会公开显示。");
        for (int index = 0; index < contributors.size(); index++) {
            ContributorDraft entry = contributors.get(index); ImGui.pushID("coauthor-" + index);
            ImGui.setNextItemWidth(145); if (ImGui.inputText("账号 ID##id", entry.id)) dirty = true;
            ImGui.sameLine(); ImGui.setNextItemWidth(210); if (ImGui.inputText("名字（快照）##name", entry.displayName)) dirty = true;
            for (int role = 0; role < ROLES.length; role++) {
                if (role > 0) ImGui.sameLine();
                String roleId = ROLE_IDS[role];
                if (ImGui.button((entry.roles.contains(roleId) ? "● " : "") + ROLES[role] + "##role-" + role)) {
                    if (entry.roles.contains(roleId)) {
                        entry.roles.remove(roleId);
                        feedback = "已取消共创者身份：" + ROLES[role];
                    } else {
                        entry.roles.add(roleId);
                        feedback = "已添加共创者身份：" + ROLES[role];
                    }
                    dirty = true;
                }
            }
            ImGui.sameLine(); if (ImGui.button("删除##remove")) { contributors.remove(index--); dirty = true; feedback = "共创者已删除"; }
            ImGui.popID();
        }
        if (ImGui.button("添加共创者##scene-add-contributor")) { contributors.add(new ContributorDraft()); dirty = true; feedback = "已添加共创者，请填写 RhythMC 数字账号"; }
        section("来源与发布");
        field("改编自"); ImGui.text(empty(selected.derivedFromName, "无来源信息"));
        ImGui.separator();
        field("是否进入玩家可见场景列表");
        boolean visible = selected.playerVisible;
        if (ImGui.checkbox("可见##scene-visible", visible)) { selected.playerVisible = !visible; dirty = true; }
        ImGui.sameLine(); ImGui.text(visible ? "开" : "关");
        ImGui.endChild();
        if (!actionInProgress && ImGui.button((creatingNewScene ? "保存并创建" : "保存") + "##scene-save", 140, 34)) save();
        ImGui.sameLine();
        if (!actionInProgress && ImGui.button("取消##scene-cancel", 140, 34)) {
            if (dirty) discardPrompt = true;
            else cancelEditing();
        }
        if (discardPrompt) confirm("放弃修改", "未保存内容将丢失。", () -> {
            discardPrompt = false;
            cancelEditing();
        }, () -> discardPrompt = false);
    }

    private void save() {
        if (actionInProgress) return;
        String cleanName = name.get().trim(), cleanAuthor = author.get().trim();
        if (cleanName.isBlank()) { feedback = "保存失败：场景显示名不能为空"; return; }
        if (cleanName.length() > 64 || cleanAuthor.length() > 64 || description.get().length() > 2048) { feedback = "保存失败：名称、作者或描述超过长度限制"; return; }
        List<SceneManifest.Contributor> values = new ArrayList<>();
        for (ContributorDraft entry : contributors) {
            String account = entry.id.get().trim(), displayName = entry.displayName.get().trim();
            if (account.isBlank() && displayName.isBlank()) continue;
            if (!account.matches("[0-9]{1,20}") || displayName.length() > 64) { feedback = "保存失败：共创者需填写有效数字账号，名字最多 64 字"; return; }
            if (entry.roles.isEmpty()) { feedback = "保存失败：每个共创者至少选择一个身份"; return; }
            values.add(new SceneManifest.Contributor(account, displayName, entry.roleValue()));
        }
        String cleanIcon = icon.get().trim();
        if (!cleanIcon.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) { feedback = "保存失败：图标必须是有效物品 ID"; return; }
        if (!Double.isFinite(spawnX.get()) || !Double.isFinite(spawnY.get()) || !Double.isFinite(spawnZ.get())
                || !Double.isFinite(judgeDistance.get()) || judgeDistance.get() < 0 || judgeDistance.get() > 128) {
            feedback = "保存失败：站位必须为有效坐标，判定面距离需在 0 到 128 之间"; return;
        }
        selected.stage = new SceneManifest.Stage(
                new SceneManifest.Spawn(spawnX.get(), spawnY.get(), spawnZ.get(),
                        selected.stage == null ? 180.0 : selected.stage.spawn().yaw()),
                new SceneManifest.Point(spawnX.get(), spawnY.get(), spawnZ.get() - judgeDistance.get()));
        selected.displayName = cleanName; selected.author = cleanAuthor; selected.description = description.get();
        selected.icon = cleanIcon; selected.contributors = values;
        feedback = "正在保存…";
        if (creatingNewScene) {
            beginSceneCreation();
            ClientSceneAccess.createAsync(selected, created -> {
                if (!sceneCreationActive || sceneCreationFailure != null) return;
                pendingCreatedScene = created;
                sceneCreationStage = "正在生成场景区域";
                sceneCreationPercent = Math.max(sceneCreationPercent, 80);
                if (!ClientSceneAccess.operationBusy()) completeSceneCreation();
            }, error -> {
                failSceneCreation(error);
            });
            return;
        }
        actionInProgress = true;
        ClientSceneAccess.saveAsync(selected, () -> {
            actionInProgress = false;
            feedback = "场景信息已保存";
            dirty = false;
            editing = false;
            load();
        }, error -> {
            actionInProgress = false;
            feedback = "保存失败：" + error;
        });
    }

    private void beginSceneCreation() {
        sceneCreationActive = true;
        sceneCreationPercent = 2;
        sceneCreationStage = "准备创建场景";
        sceneCreationFailure = null;
        pendingCreatedScene = null;
        sceneCreationSuccessAtNanos = 0L;
        actionInProgress = true;
    }

    private void completeSceneCreation() {
        if (!sceneCreationActive || pendingCreatedScene == null || sceneCreationFailure != null) return;
        sceneCreationStage = "场景创建完成";
        sceneCreationPercent = 100;
        sceneCreationSuccessAtNanos = System.nanoTime();
        feedback = "场景已创建";
        dirty = false;
    }

    private void finishSceneCreation() {
        SceneEditStorage.Scene created = pendingCreatedScene;
        sceneCreationActive = false;
        sceneCreationFailure = null;
        pendingCreatedScene = null;
        sceneCreationSuccessAtNanos = 0L;
        actionInProgress = false;
        creatingNewScene = false;
        dirty = false;
        editing = false;
        if (created != null) selected = created;
        feedback = "场景已创建";
        load();
    }

    private void failSceneCreation(String error) {
        sceneCreationStage = "创建失败";
        sceneCreationFailure = new IOException(error);
        pendingCreatedScene = null;
        sceneCreationSuccessAtNanos = 0L;
        actionInProgress = false;
        feedback = "创建失败：" + error;
    }

    private void closeFailedSceneCreation() {
        sceneCreationActive = false;
        sceneCreationPercent = 0;
        sceneCreationStage = "";
        sceneCreationFailure = null;
        pendingCreatedScene = null;
        sceneCreationSuccessAtNanos = 0L;
        actionInProgress = false;
        creatingNewScene = true;
        editing = true;
    }

    boolean hasSceneCreationProgress() {
        return sceneCreationActive;
    }

    private void cancelEditing() {
        if (creatingNewScene) selected = null;
        creatingNewScene = false;
        dirty = false;
        editing = false;
    }

    private void importScene(Path source) {
        feedback = "正在导入…";
        ClientSceneAccess.importAsync(source, message -> { feedback = message; load(); }, error -> feedback = "导入失败：" + error);
    }

    private void exportScene(String id, Path target) {
        feedback = "正在导出…";
        ClientSceneAccess.exportAsync(id, target, message -> feedback = message + "：" + target, error -> feedback = "导出失败：" + error);
    }

    private void confirm(String title, String message, Runnable accept, Runnable cancel) {
        if (!ImGui.isPopupOpen(CONFIRM_POPUP)) ImGui.openPopup(CONFIRM_POPUP);
        float displayWidth = ImGui.getIO().getDisplaySizeX();
        float displayHeight = ImGui.getIO().getDisplaySizeY();
        float popupWidth = Math.max(1.0f, Math.min(Math.max(280.0f, displayWidth - 40.0f), 680.0f));
        ImGui.setNextWindowPos(displayWidth * .5f, displayHeight * .5f, ImGuiCond.Always, .5f, .5f);
        ImGui.setNextWindowSizeConstraints(popupWidth, 0.0f, popupWidth, Math.max(1.0f, displayHeight - 20.0f));
        if (ImGui.beginPopupModal(CONFIRM_POPUP, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text(title);
            ImGui.separator();
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + popupWidth - 32.0f);
            ImGui.textWrapped(message);
            ImGui.popTextWrapPos();
            ImGui.spacing();
            ImGui.separator();
            float buttonWidth = Math.max(120.0f, (popupWidth - 44.0f) * .5f);
            if (ImGui.button("确认##scene-confirm-yes", buttonWidth, 32)) { ImGui.closeCurrentPopup(); accept.run(); }
            ImGui.sameLine(); if (ImGui.button("取消##scene-confirm-no", buttonWidth, 32)) { ImGui.closeCurrentPopup(); cancel.run(); }
            ImGui.endPopup();
        }
    }

    private String clipText(String value, float availableWidth) {
        String text = safe(value);
        ImGui.calcTextSize(measuredTextSize, text);
        if (measuredTextSize.x <= availableWidth) return text;
        int end = text.length();
        while (end > 0) {
            end = text.offsetByCodePoints(end, -1);
            String clipped = text.substring(0, end) + "…";
            ImGui.calcTextSize(measuredTextSize, clipped);
            if (measuredTextSize.x <= availableWidth) return clipped;
        }
        return "…";
    }

    private void fillPanel(float x, float y, float width, float height, int color) {
        if (currentDrawContext == null) return;
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        currentDrawContext.fill((int) (x / scale), (int) (y / scale), (int) ((x + width) / scale),
                (int) ((y + height) / scale), color);
    }

    private void fillCurrentWindow(int color) {
        fillPanel(ImGui.getWindowPosX(), ImGui.getWindowPosY(),
                ImGui.getWindowSizeX(), ImGui.getWindowSizeY(), color);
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

    private static String sceneSize(SceneEditStorage.Scene scene) {
        if (scene.sizeWidth <= 0 || scene.sizeHeight <= 0 || scene.sizeLength <= 0) return "保存后自动检测";
        return scene.sizeWidth + "*" + scene.sizeHeight + "*" + scene.sizeLength;
    }

    private static String sceneVersion(SceneEditStorage.Scene scene) {
        int revision = scene.manifest == null ? 1 : Math.max(1, scene.manifest.revision());
        return "版本 v" + revision;
    }

    private static String lastModified(SceneEditStorage.Scene scene) {
        String updated = scene.manifest == null ? "" : safe(scene.manifest.updatedAt());
        return updated.length() >= 10 ? updated.substring(0, 10) : "尚未保存";
    }

    private static String suggestedRmaName(String displayName) {
        return safeFileName(displayName) + ".rma";
    }

    private static Path withDisplayName(Path selected, String displayName) {
        String fileName = suggestedRmaName(displayName);
        return selected.resolveSibling(fileName);
    }

    private static String safeFileName(String value) {
        String normalized = safe(value).trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (normalized.isBlank()) normalized = "scene";
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static void section(String label) {
        ImGui.spacing();
        ImGui.separator();
        ImGui.textColored(0xFFFFFFFF, label);
    }

    private static void field(String label) { ImGui.text(label); }
    private static String empty(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private static final class ContributorDraft {
        final ImString id = new ImString(32);
        final ImString displayName = new ImString(128);
        final java.util.LinkedHashSet<String> roles = new java.util.LinkedHashSet<>();
        ContributorDraft() { roles.add("other"); }
        ContributorDraft(SceneManifest.Contributor value) {
            id.set(value.accountId());
            displayName.set(value.displayName());
            for (String role : value.role().split(",")) if (List.of(ROLE_IDS).contains(role)) roles.add(role);
            if (roles.isEmpty()) roles.add("other");
        }
        String roleValue() {
            return java.util.Arrays.stream(ROLE_IDS).filter(roles::contains)
                    .collect(java.util.stream.Collectors.joining(","));
        }
    }
}
