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
    public void render(DrawContext context, int x, int y, float delta) {
        var client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        int choice = 0;
        try {
            float w = Math.max(1, Math.min(350, ImGui.getIO().getDisplaySizeX() - 16));
            ImGui.setNextWindowPos(
                    (ImGui.getIO().getDisplaySizeX() - w) / 2,
                    Math.max(4, (ImGui.getIO().getDisplaySizeY() - 135) / 2),
                    ImGuiCond.Always);
            ImGui.setNextWindowSize(w, 135, ImGuiCond.Always);
            if (ImGui.begin(
                    "特效编辑器##versions", ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoCollapse)) {
                for (int i = 1; i <= 2; i++) {
                    float l = ImGui.getCursorScreenPosX(), m = ImGui.getCursorScreenPosY() + 19;
                    boolean clicked =
                            ImGui.button(
                                    "特效编辑器 " + i + ".0",
                                    Math.max(1, ImGui.getContentRegionAvailX()),
                                    38);
                    var draw = ImGui.getWindowDrawList();
                    if (i == 1) {
                        for (int j = 0; j < 3; j++)
                            draw.addCircleFilled(l + 12 + 8 * j, m, 3, 0xffe6bb6a);
                    } else {
                        draw.addRectFilled(l + 8, m - 4, l + 32, m + 4, 0xffffb751, 3);
                        draw.addLine(l + 16, m - 5, l + 16, m + 5, 0xffffffff, 2);
                    }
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
