package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImVec2;

/** Shared marker geometry for track points and discrete effects (not clip keyframes). */
public final class TimelineDot {
    public static final float HIT = 12, ROW = 34;
    private static final ImVec2 SIZE = new ImVec2();

    private TimelineDot() {}

    public static void draw(ImDrawList draw, float x, float y, int color, boolean selected, boolean fixed) {
        draw.addCircleFilled(x, y, 9, ClipStyle.surface(color), 28);
        draw.addCircle(x, y, 9, color, 28, 1.7f);
        if (fixed) {
            draw.addRect(x - 2.5f, y - 5, x + 2.5f, y + 1, color, 2, 0, 1.5f);
            draw.addRectFilled(x - 4, y - 1, x + 4, y + 5, color, 1);
        } else draw.addCircleFilled(x, y, 3, color, 16);
        if (selected) draw.addCircle(x, y, 11, 0xffffffff, 32, 2);
    }

    private static float width(String text) {
        ImGui.calcTextSize(SIZE, text);
        return SIZE.x;
    }

    public static void label(ImDrawList draw, float x, float y, float next, String text) {
        float available = next - x - 28;
        if (available < 10) return;
        if (width(text) > available) {
            if (width("…") > available) return;
            int lo = 0, hi = text.codePointCount(0, text.length());
            while (lo + 1 < hi) {
                int mid = (lo + hi) >>> 1;
                if (width(text.substring(0, text.offsetByCodePoints(0, mid)) + "…") <= available) lo = mid;
                else hi = mid;
            }
            text = text.substring(0, text.offsetByCodePoints(0, lo)) + "…";
        }
        draw.addText(x + 14, y - ImGui.getTextLineHeight() * .5f, 0xffded8d2, text);
    }
}
