package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImDrawFlags;
import imgui.flag.ImDrawListFlags;

/** Transport glyphs are geometry, not font-dependent characters. */
public final class EditorTimelineControls {
    private EditorTimelineControls() {}
    public static final int PLAY = 0, PAUSE = 1, STOP = 2, PREVIOUS = 3, NEXT = 4;
    public static final int ACCENT = 0xFFFFC47C, RULE = 0xFF403326, GRID = 0xFF2F251C;

    public static void canvas(ImDrawList draw, float left, float top, float axis, float rowsTop,
                              float right, float bottom) {
        draw.addRectFilled(left, rowsTop, right, bottom, 0xFF1B130D);
        draw.addRectFilled(left, rowsTop, axis, bottom, 0xFF241B13);
        draw.addRectFilled(left, top, right, rowsTop, 0xFF302319, ImGuiRuntime.PANEL_RADIUS, ImDrawFlags.RoundCornersTop);
        draw.addLine(left, rowsTop, right, rowsTop, RULE);
        draw.addLine(axis, top, axis, bottom, RULE);
    }

    public static void group(ImDrawList draw, float left, float top, float axis, float right, float height,
                             String label, int accent) {
        draw.addRectFilled(left, top, right, top + height, 0xFF382A1D, ImGuiRuntime.CONTROL_RADIUS);
        draw.addRectFilled(left + 3, top + 4, left + 6, top + height - 4, accent, 1);
        draw.pushClipRect(left, top, axis, top + height, true);
        draw.addText(left + 11, top + Math.max(0, (height - ImGui.getTextLineHeight()) * .5f), 0xFFF9E6D4, label);
        draw.popClipRect();
    }

    public static void playhead(ImDrawList draw, float x, float top, float bottom) {
        var io = ImGui.getIO();
        float sx = Math.max(.01f, io.getDisplayFramebufferScaleX());
        float center = pixel(x, sx);
        float thickness = Math.max(1, Math.round(sx)) / sx;
        draw.addRectFilled(center - 1, top + 7, center + thickness + 1, bottom, 0x700C0805);
        draw.addRectFilled(center, top + 7, center + thickness, bottom, 0xFFFFFFFF);
        draw.addRectFilled(center - 5, top + 1, center + 6, top + 7, 0xFFFFFFFF, 2);
        sharpTriangle(draw, center - 5, top + 6, center + 6, top + 6, center, top + 12, 0xFFFFFFFF);
    }

    public static void rangeBar(ImDrawList draw, float left, float axis, float right, float top, float bottom,
                                float start, float end) {
        draw.addRectFilled(left, top, right, bottom, 0xFF281D15, ImGuiRuntime.PANEL_RADIUS, ImDrawFlags.RoundCornersBottom);
        draw.addRectFilled(axis, top + 7, right, top + 13, RULE, 3);
        draw.addRectFilled(start, top + 4, end, top + 16, 0xFF946235, 5);
        if (end - start > 18) {
            draw.addRectFilled(start + 5, top + 7, start + 7, top + 13, 0xFFFFDCAD, 1);
            draw.addRectFilled(end - 7, top + 7, end - 5, top + 13, 0xFFFFDCAD, 1);
        }
    }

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
                rect(draw, upperX, upperY, upperX+2, upperY+1, color, scaleX, scaleY);
                float lowerX=centerX+1-row, lowerY=centerY+row;
                rect(draw, lowerX, lowerY, lowerX+2, lowerY+1, color, scaleX, scaleY);
            }
        } finally { draw.setImDrawListFlags(flags); }
    }

    public static boolean button(String id, String tooltip, int icon) {
        boolean clicked = ImGui.invisibleButton("##" + id, 26, 26);
        var draw = ImGui.getWindowDrawList();
        float left = ImGui.getItemRectMinX(), top = ImGui.getItemRectMinY();
        float right = ImGui.getItemRectMaxX(), bottom = ImGui.getItemRectMaxY();
        boolean hovered = ImGui.isItemHovered(), active = ImGui.isItemActive();
        boolean primary = icon == PLAY || icon == PAUSE;
        draw.addRectFilled(left + 1, top + 1, right - 1, bottom - 1,
                active ? 0xFF995C28 : hovered ? 0xFF634127 : 0xFF1B120B, ImGuiRuntime.CONTROL_RADIUS);
        if (hovered || active) draw.addRect(left + 1, top + 1, right - 1, bottom - 1, ACCENT, ImGuiRuntime.CONTROL_RADIUS);
        int color = hovered || active ? 0xFFFFFFFF : primary ? 0xFFFFD38A : 0xFFF4E9DE;
        var io = ImGui.getIO();
        float scaleX = Math.max(.01f, io.getDisplayFramebufferScaleX());
        float scaleY = Math.max(.01f, io.getDisplayFramebufferScaleY());
        float x = pixel((left + right) / 2, scaleX), y = pixel((top + bottom) / 2, scaleY);
        int flags = draw.getImDrawListFlags();
        draw.setImDrawListFlags(flags & ~ImDrawListFlags.AntiAliasedFill);
        try {
            switch (icon) {
                case PLAY -> {
                    triangle(draw, x - 3, y - 6, x - 3, y + 6, x + 7, y, color, scaleX, scaleY);
                    rect(draw, x - 4, y - 5, x - 3, y + 5, color, scaleX, scaleY);
                }
                case PAUSE -> {
                    rect(draw, x - 5, y - 6, x - 1, y + 6, color, scaleX, scaleY);
                    rect(draw, x + 1, y - 6, x + 5, y + 6, color, scaleX, scaleY);
                }
                case STOP -> {
                    rect(draw, x - 5, y - 4, x + 5, y + 4, color, scaleX, scaleY);
                    rect(draw, x - 4, y - 5, x + 4, y + 5, color, scaleX, scaleY);
                }
                case PREVIOUS, NEXT -> {
                    int direction = icon == PREVIOUS ? -1 : 1;
                    rect(draw, x + direction * 5 - 1, y - 5, x + direction * 5 + 1, y + 5, color, scaleX, scaleY);
                    triangle(draw, x - direction * 5, y - 5, x - direction * 5, y + 5,
                            x + direction * 3, y, color, scaleX, scaleY);
                }
                default -> throw new IllegalArgumentException("Unknown transport glyph");
            }
        } finally { draw.setImDrawListFlags(flags); }
        if (hovered) ImGui.setTooltip(tooltip);
        return clicked;
    }
}
