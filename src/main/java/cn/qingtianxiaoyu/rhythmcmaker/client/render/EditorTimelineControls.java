package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImDrawListFlags;

/** Transport glyphs are geometry, not font-dependent characters. */
public final class EditorTimelineControls {
    private EditorTimelineControls() {}
    public static final int PLAY = 0, PAUSE = 1, STOP = 2, PREVIOUS = 3, NEXT = 4;

    public static double majorStep(double visibleSpan, float width) {
        double target = visibleSpan / Math.max(3.0, width / 100.0);
        double magnitude = Math.pow(10.0, Math.floor(Math.log10(Math.max(0.0001, target))));
        double normalised = target / magnitude;
        double step = normalised <= 1.0 ? 1.0 : normalised <= 2.0 ? 2.0 : normalised <= 5.0 ? 5.0 : 10.0;
        return Math.max(1.0e-6, step * magnitude);
    }

    static float pixel(float coordinate, float framebufferScale) {
        return Math.round(coordinate * framebufferScale) / framebufferScale;
    }

    private static void rect(ImDrawList draw, float left, float top, float right, float bottom, int color,
                             float scaleX, float scaleY) {
        draw.addRectFilled(pixel(left, scaleX), pixel(top, scaleY), pixel(right, scaleX), pixel(bottom, scaleY), color);
    }

    private static void triangle(ImDrawList draw, float ax, float ay, float bx, float by, float cx, float cy, int color,
                                 float scaleX, float scaleY) {
        draw.addTriangleFilled(pixel(ax, scaleX), pixel(ay, scaleY), pixel(bx, scaleX), pixel(by, scaleY),
                pixel(cx, scaleX), pixel(cy, scaleY), color);
    }

    /** Small timeline markers use snapped, un-antialiased fill; broad curves and note markers remain smooth. */
    public static void sharpTriangle(ImDrawList draw, float ax, float ay, float bx, float by, float cx, float cy, int color) {
        var io = ImGui.getIO();
        float scaleX = Math.max(.01f, io.getDisplayFramebufferScaleX());
        float scaleY = Math.max(.01f, io.getDisplayFramebufferScaleY());
        int flags = draw.getImDrawListFlags();
        draw.setImDrawListFlags(flags & ~ImDrawListFlags.AntiAliasedFill);
        try { triangle(draw, ax, ay, bx, by, cx, cy, color, scaleX, scaleY); }
        finally { draw.setImDrawListFlags(flags); }
    }

    public static void sharpChevron(ImDrawList draw, float centerX, float centerY, int color) {
        var io = ImGui.getIO();
        float scaleX = Math.max(.01f, io.getDisplayFramebufferScaleX());
        float scaleY = Math.max(.01f, io.getDisplayFramebufferScaleY());
        int flags = draw.getImDrawListFlags();
        draw.setImDrawListFlags(flags & ~ImDrawListFlags.AntiAliasedFill);
        try {
            for (int row=0; row<4; row++) {
                float upperX=centerX-2+row, upperY=centerY-4+row;
                rect(draw, upperX, upperY, upperX+1, upperY+1, color, scaleX, scaleY);
                float lowerX=centerX+1-row, lowerY=centerY+row;
                rect(draw, lowerX, lowerY, lowerX+1, lowerY+1, color, scaleX, scaleY);
            }
        } finally { draw.setImDrawListFlags(flags); }
    }

    public static boolean button(String id, String tooltip, int icon) {
        boolean clicked = ImGui.invisibleButton("##" + id, 26, 26);
        var draw = ImGui.getWindowDrawList();
        float left = ImGui.getItemRectMinX(), top = ImGui.getItemRectMinY();
        float right = ImGui.getItemRectMaxX(), bottom = ImGui.getItemRectMaxY();
        boolean hovered = ImGui.isItemHovered(), active = ImGui.isItemActive();
        if (hovered || active) draw.addRectFilled(left, top, right, bottom, active ? 0xFF36475B : 0xFF263443, 3);
        int color = hovered ? 0xFF8EDCFF : 0xFFD5E2EF;
        var io = ImGui.getIO();
        float scaleX = Math.max(.01f, io.getDisplayFramebufferScaleX());
        float scaleY = Math.max(.01f, io.getDisplayFramebufferScaleY());
        float x = pixel((left + right) / 2, scaleX), y = pixel((top + bottom) / 2, scaleY);
        int flags = draw.getImDrawListFlags();
        draw.setImDrawListFlags(flags & ~ImDrawListFlags.AntiAliasedFill);
        try {
            switch (icon) {
                case PLAY -> triangle(draw, x - 3, y - 6, x - 3, y + 6, x + 6, y, color, scaleX, scaleY);
                case PAUSE -> {
                    rect(draw, x - 5, y - 6, x - 1, y + 6, color, scaleX, scaleY);
                    rect(draw, x + 1, y - 6, x + 5, y + 6, color, scaleX, scaleY);
                }
                case STOP -> rect(draw, x - 5, y - 5, x + 5, y + 5, color, scaleX, scaleY);
                case PREVIOUS, NEXT -> {
                    int direction = icon == PREVIOUS ? -1 : 1;
                    rect(draw, x - direction * 5 - 1, y - 6, x - direction * 5 + 1, y + 6, color, scaleX, scaleY);
                    triangle(draw, x - direction * 2, y - 6, x - direction * 2, y + 6,
                            x + direction * 6, y, color, scaleX, scaleY);
                }
                default -> throw new IllegalArgumentException("Unknown transport glyph");
            }
        } finally { draw.setImDrawListFlags(flags); }
        if (hovered) ImGui.setTooltip(tooltip);
        return clicked;
    }
}
