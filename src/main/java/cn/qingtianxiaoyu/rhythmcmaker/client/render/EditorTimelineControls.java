package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImGui;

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

    public static boolean button(String id, String tooltip, int icon) {
        boolean clicked = ImGui.invisibleButton("##" + id, 24, 24);
        var draw = ImGui.getWindowDrawList();
        float left = ImGui.getItemRectMinX(), top = ImGui.getItemRectMinY();
        float right = ImGui.getItemRectMaxX(), bottom = ImGui.getItemRectMaxY();
        boolean hovered = ImGui.isItemHovered(), active = ImGui.isItemActive();
        if (hovered || active) draw.addRectFilled(left, top, right, bottom, active ? 0xFF36475B : 0xFF263443, 3);
        int color = hovered ? 0xFF8EDCFF : 0xFFD5E2EF;
        float x = (left + right) / 2, y = (top + bottom) / 2;
        switch (icon) {
            case PLAY -> draw.addTriangleFilled(x - 4, y - 6, x - 4, y + 6, x + 6, y, color);
            case PAUSE -> {
                draw.addRectFilled(x - 5, y - 6, x - 1, y + 6, color);
                draw.addRectFilled(x + 1, y - 6, x + 5, y + 6, color);
            }
            case STOP -> draw.addRectFilled(x - 5, y - 5, x + 5, y + 5, color);
            case PREVIOUS, NEXT -> {
                int direction = icon == PREVIOUS ? -1 : 1;
                draw.addRectFilled(x - direction * 5 - 1, y - 6, x - direction * 5 + 1, y + 6, color);
                draw.addTriangleFilled(x - direction * 2, y - 6, x - direction * 2, y + 6, x + direction * 6, y, color);
            }
            default -> throw new IllegalArgumentException("Unknown transport glyph");
        }
        if (hovered) ImGui.setTooltip(tooltip);
        return clicked;
    }
}
