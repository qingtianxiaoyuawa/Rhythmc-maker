package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;

import imgui.ImGui;
import imgui.flag.*;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

final class EffectVersionScreen extends Screen {
    EffectVersionScreen() {
        super(Text.literal("特效编辑器"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        var client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        int choice = 0;
        try {
            float w = Math.max(1, Math.min(350, ImGui.getIO().getDisplaySizeX() - 16));
            ImGui.setNextWindowPos(
                    (ImGui.getIO().getDisplaySizeX() - w) / 2,
                    Math.max(4, (ImGui.getIO().getDisplaySizeY() - 150) / 2),
                    ImGuiCond.Always);
            ImGui.setNextWindowSize(w, 150, ImGuiCond.Always);
            if (ImGui.begin(
                    "特效编辑器##versions", ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoCollapse)) {
                for (int i = 1; i <= 2; i++) {
                    float x = ImGui.getCursorScreenPosX(),
                            y = ImGui.getCursorScreenPosY(),
                            width = Math.max(1, ImGui.getContentRegionAvailX());
                    boolean clicked = ImGui.button("##effect-version-" + i, width, 45);
                    var draw = ImGui.getWindowDrawList();
                    boolean hot = ImGui.isItemHovered() || ImGui.isItemFocused();
                    draw.addRectFilled(x, y, x + width, y + 45, hot ? 0xff533a25 : 0xff302319, ImGuiRuntime.PANEL_RADIUS);
                    draw.addRect(x, y, x + width, y + 45, hot ? 0xffffc47c : 0xff473627, ImGuiRuntime.PANEL_RADIUS);
                    cn.qingtianxiaoyu.rhythmcmaker.client.render.ClipStyle.versionIcon(
                            draw, x + 8, y + 6, i == 2);
                    draw.addText(x + 50, y + 5, 0xfff2eeea, "特效编辑器 " + i + ".0");
                    draw.addText(x + 50, y + 23, 0xffd0c8be, i == 1 ? "按拍点编辑事件" : "按片段编辑关键帧");
                    cn.qingtianxiaoyu.rhythmcmaker.client.render.EditorTimelineControls.sharpChevron(
                            draw, x + width - 15, y + 22, 0xffc7baac);
                    if (clicked) choice = i;
                }
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
        }
        if (choice != 0) {
            ImGuiRuntime.discardPendingDrawData();
            client.setScreen(new EffectTrackScreen(choice == 2));
        }
    }

    @Override
    public void removed() {
        ImGuiRuntime.discardPendingDrawData();
        super.removed();
    }
}
