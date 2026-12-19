package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/** Draw below vanilla item icons; an ImGui fill would be submitted after them and hide them. */
final class PanelBackdrop {
    private PanelBackdrop() {}

    static void window(DrawContext context, boolean child) {
        int abgr = ImGui.getColorU32(ImGuiCol.WindowBg);
        int argb = (abgr & 0xFF00FF00) | ((abgr & 255) << 16) | ((abgr >>> 16) & 255);
        fill(context, ImGui.getWindowPosX(), ImGui.getWindowPosY(), ImGui.getWindowSizeX(), ImGui.getWindowSizeY(),
                child ? ImGuiRuntime.PANEL_RADIUS : ImGuiRuntime.WINDOW_RADIUS, child ? 0xFF17212F : argb);
    }

    static void card(DrawContext context, float x, float y, float w, float h, int color) {
        if (ImGui.isRectVisible(x, y, x + w, y + h)) fill(context, x, y, w, h, ImGuiRuntime.PANEL_RADIUS, color);
    }

    private static void fill(DrawContext context, float x, float y, float w, float h, int radius, int color) {
        if (context == null) return;
        float scale = MinecraftClient.getInstance().getWindow().getScaleFactor();
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(x / scale, y / scale);
            matrices.scale(1f / scale, 1f / scale);
            rounded(context, 0, 0, Math.round(w), Math.round(h), radius, color);
        } finally {
            matrices.popMatrix();
        }
    }

    // Merge equal scanlines and never overlap translucent bands.
    static void rounded(DrawContext context, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) return;
        int r = Math.min(radius, Math.min(w, h) / 2);
        int start = 0;
        for (int row = 0; row < r; ) {
            int inset = inset(r, row++);
            while (row < r && inset(r, row) == inset) row++;
            if (inset == 0) break;
            context.fill(x + inset, y + start, x + w - inset, y + row, color);
            context.fill(x + inset, y + h - row, x + w - inset, y + h - start, color);
            start = row;
        }
        if (h > start * 2) context.fill(x, y + start, x + w, y + h - start, color);
    }

    static int inset(int radius, int row) {
        double dy = radius - row - .5;
        return (int) Math.round(radius - Math.sqrt(radius * radius - dy * dy));
    }
}
