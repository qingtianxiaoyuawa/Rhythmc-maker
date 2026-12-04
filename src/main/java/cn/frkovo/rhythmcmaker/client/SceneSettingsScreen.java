package cn.frkovo.rhythmcmaker.client;

import cn.frkovo.rhythmcmaker.client.render.ImGuiRuntime;
import cn.frkovo.rhythmcmaker.common.scene.SceneManifest;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.function.Consumer;

final class SceneSettingsScreen extends Screen {
    private static final String[] PAGES = {"判定面与初始站位", "判定框", "保存"};
    private static final String[] COLOR_NAMES = {"白色", "橙色", "品红", "淡蓝", "黄色", "黄绿", "粉红", "灰色", "淡灰", "青色", "紫色", "蓝色", "棕色", "绿色", "红色", "黑色"};
    private int page;

    SceneSettingsScreen() { super(Text.literal("场景设置")); }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (!ImGuiRuntime.beginFrame(MinecraftClient.getInstance())) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.max(1, Math.min(displayWidth - 16, displayWidth * .92f));
            float height = Math.max(1, Math.min(displayHeight - 16, displayHeight * .92f));
            ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f, ImGuiCond.Always);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Always);
            if (ImGui.begin("场景设置##scene-settings", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoBackground | ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoDocking)) {
                fill(context, ImGui.getWindowPosX(), ImGui.getWindowPosY(), width, height, 0xF010131A);
                float availableWidth = ImGui.getContentRegionAvailX();
                float side = Math.max(1, Math.min(230, Math.min(Math.max(142, availableWidth * .25f), availableWidth * .45f)));
                float contentHeight = Math.max(1, ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing() - 8);
                boolean nav = ImGui.beginChild("##scene-settings-nav", side, contentHeight, true, ImGuiWindowFlags.NoBackground);
                if (nav) for (int index = 0; index < PAGES.length; index++) {
                    ImGui.pushID(index);
                    if (ImGui.selectable(PAGES[index], page == index, 0, 0, 34)) page = index;
                    ImGui.popID();
                }
                ImGui.endChild();
                ImGui.sameLine();
                if (ImGui.beginChild("##scene-settings-content", Math.max(1, ImGui.getContentRegionAvailX()),
                        contentHeight, true, ImGuiWindowFlags.NoBackground)) {
                    RhythmcMakerClient.SceneSettingSelectionState state = RhythmcMakerClient.sceneSettingSelection();
                    if (state == null) ImGui.text("场景设置会话已结束");
                    else if (state.pending) ImGui.text("正在同步设置…");
                    else if (page == 0) drawStage(state);
                    else if (page == 1) drawFrame(context, state);
                    else drawSave(state);
                }
                ImGui.endChild();
                ImGui.separator();
                if (ImGui.button("关闭##scene-settings-close")) close();
            }
            ImGui.end();
        } finally { ImGuiRuntime.endFrame(); }
    }

    private void drawStage(RhythmcMakerClient.SceneSettingSelectionState state) {
        var stage = state.settings.stage();
        ImGui.text("范围");
        ImGui.text("工作区    256 × 256 × 256");
        ImGui.text("开局站位");
        ImGui.text(String.format(java.util.Locale.ROOT, "位置    %.2f, %.2f, %.2f",
                state.centerX + .5 + stage.spawn().x(), 65 + stage.spawn().y(), .5 + stage.spawn().z()));
        ImGui.sameLine();
        if (ImGui.button("设置站位…##spawn")) RhythmcMakerClient.armSceneSpawnSelection();
        ImGui.textWrapped("右键方块顶面设置站位，固定朝北。手持指南针对空气右键可取消选择。");
        ImGui.separator();
        ImGui.text("判定面");
        ImGui.text("距离    站位前方 " + String.format(java.util.Locale.ROOT, "%.1f", stage.judgeDistance()) + " 格");
        ImGui.sameLine();
        if (ImGui.button("右键方块##judge")) RhythmcMakerClient.armSceneJudgeSelection();
        ImGui.sameLine();
        if (ImGui.button("−##judge-minus") && stage.judgeDistance() > .5) RhythmcMakerClient.changeSceneJudgeDistance(-.5);
        ImGui.sameLine();
        if (ImGui.button("+##judge-plus") && stage.judgeDistance() < 64) RhythmcMakerClient.changeSceneJudgeDistance(.5);
        ImGui.textWrapped("选方块只取准星命中的 Z 轴深度；− / + 每次半格。");
    }

    private void drawFrame(DrawContext context, RhythmcMakerClient.SceneSettingSelectionState state) {
        ImGui.text("判定框方块");
        blockIcon(context, state.settings.colors().border());
        ImGui.sameLine();
        ImGui.text(blockStack(state.settings.colors().border()).getName().getString());
        ImGui.sameLine();
        if (ImGui.button("更换…##scene-border-change")) openBlockPicker(RhythmcMakerClient::setSceneBorder);
        ImGui.textWrapped(state.settings.colors().border() + " · 保存时统计这种方块的位置。");
        ImGui.separator();
        ImGui.text("命名颜色    点击颜色方块可更换为其他方块");
        int columns = Math.max(1, Math.min(8, (int) (ImGui.getContentRegionAvailX()
                / (34 + ImGui.getStyle().getItemSpacingX()))));
        for (int index = 0; index < COLOR_NAMES.length; index++) {
            String name = SceneManifest.COLOR_NAMES.get(index);
            String id = state.settings.colors().frames().get(name);
            if (index > 0 && index % columns != 0) ImGui.sameLine();
            ImGui.pushID("frame-color-" + name);
            if (blockButton(context, "##block", id)) {
                openBlockPicker(value -> RhythmcMakerClient.setSceneFrameColor(name, value));
            } else if (ImGui.isItemClicked(1)) {
                RhythmcMakerClient.setSceneFrameColor(name, SceneManifest.Colors.defaults().frames().get(name));
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(COLOR_NAMES[index] + " · " + id);
            ImGui.popID();
        }
        ImGui.textWrapped("左键更换方块，右键恢复这一色的默认混凝土。");
        if (ImGui.button("全部恢复默认##scene-colors-reset")) RhythmcMakerClient.resetSceneColors();
    }

    private void drawSave(RhythmcMakerClient.SceneSettingSelectionState state) {
        ImGui.text("保存场景");
        ImGui.text("捕获并保存当前场景结构，保存完成后返回制谱器轨道。");
        if (ImGui.button("保存##scene-save", 116, 36)) {
            state.armed = RhythmcMakerClient.SceneSettingSelectionState.NONE;
            state.pending = true;
            MinecraftClient.getInstance().player.networkHandler.sendChatCommand("rhythmc_scene_save");
            RhythmcMakerClient.finishSceneSettings();
            MinecraftClient.getInstance().setScreen(null);
        }
    }

    private boolean blockButton(DrawContext context, String id, String blockId) {
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        boolean pressed = ImGui.invisibleButton(id, 34, 34);
        if (ImGui.isItemVisible()) drawBlock(context, x, y, blockId);
        return pressed;
    }

    private void blockIcon(DrawContext context, String blockId) {
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        ImGui.dummy(34, 34);
        if (ImGui.isItemVisible()) drawBlock(context, x, y, blockId);
    }

    private void drawBlock(DrawContext context, float x, float y, String blockId) {
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        context.getMatrices().pushMatrix();
        context.getMatrices().translate((x + 5) / scale, (y + 5) / scale);
        context.getMatrices().scale(1.5f / scale, 1.5f / scale);
        context.drawItem(blockStack(blockId), 0, 0);
        context.getMatrices().popMatrix();
    }

    private void fill(DrawContext context, float x, float y, float width, float height, int color) {
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        context.fill((int)(x/scale), (int)(y/scale), (int)((x+width)/scale), (int)((y+height)/scale), color);
    }

    private static ItemStack blockStack(String id) {
        return Registries.BLOCK.get(net.minecraft.util.Identifier.of(id)).asItem().getDefaultStack();
    }

    private void openBlockPicker(Consumer<String> selected) {
        MinecraftClient.getInstance().setScreen(new ItemPickerScreen(this, stack -> {
            if (stack.getItem() instanceof BlockItem item) selected.accept(Registries.BLOCK.getId(item.getBlock()).toString());
        }, item -> item instanceof BlockItem block && !block.getBlock().getDefaultState().isAir()));
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) { close(); return true; }
        return super.keyPressed(input);
    }
    @Override public boolean charTyped(CharInput input) { return true; }
    @Override public void close() { RhythmcMakerClient.cancelSceneSelection(); MinecraftClient.getInstance().setScreen(null); }
    @Override public void removed() { ImGuiRuntime.discardPendingDrawData(); }
}
