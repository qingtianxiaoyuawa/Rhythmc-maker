package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImDrawList;
import imgui.ImGui;

/** Semantic icon badges in a common 32-unit grid; drawn at the active UI font size. */
final class EffectLibraryTile {
    private static final int LIGHT = 0xfff1f3eb;

    private EffectLibraryTile() {}

    static boolean draw(String type, String name, boolean available) {
        float x = ImGui.getCursorScreenPosX(),
                y = ImGui.getCursorScreenPosY(),
                w = Math.max(1, ImGui.getContentRegionAvailX());
        float size = Math.max(27, ImGui.getTextLineHeight() * 1.85f), h = size + 8;
        boolean clicked = ImGui.button("##effect-library-tile", w, h);
        if (!ImGui.isItemVisible()) return available && clicked;
        boolean hot = ImGui.isItemHovered() || ImGui.isItemFocused();
        int accent = ClipStyle.accent(type);
        ImDrawList d = ImGui.getWindowDrawList();
        d.pushClipRect(x, y, x + w, y + h, true);
        try {
            d.addRectFilled(x, y, x + w, y + h, hot ? 0xff533a25 : 0xff302319, ImGuiRuntime.PANEL_RADIUS);
            d.addRect(x, y, x + w, y + h, hot ? accent : 0xff473627, ImGuiRuntime.PANEL_RADIUS);
            new Glyph(d, x + 5, y + 4, size / 32f, accent).paint(type);
            float textX = x + size + 14;
            if (x + w - 6 > textX) {
                d.pushClipRect(textX, y, x + w - (!available && w > 100 ? 36 : 6), y + h, true);
                d.addText(
                        textX,
                        y + (h - ImGui.getTextLineHeight()) * .5f,
                        hot ? 0xffffffff : available ? 0xfff7ece2 : 0xffcbb6a4,
                        name);
                d.popClipRect();
            }
        } finally {
            d.popClipRect();
        }
        if (!available && w > 100)
            d.addText(x + w - 30, y + (h - ImGui.getTextLineHeight()) * .5f, accent, "1/1");
        if (ImGui.isItemHovered())
            ImGui.setTooltip(name + ("MAKER_PICTURE".equals(type) ? " · 点击打开画布" : available ? " · 点击新增轨道" : " · 已创建唯一轨道"));
        return available && clicked;
    }

    static void symbol(ImDrawList draw,String type,float x,float y,float size,int accent){
        new Glyph(draw,x,y,size/32f,accent).paint(type);
    }

    private record Glyph(ImDrawList d, float x, float y, float s, int a) {
        float X(float n) {
            return x + n * s;
        }

        float Y(float n) {
            return y + n * s;
        }

        void line(float ax, float ay, float bx, float by, int c, float stroke) {
            d.addLine(X(ax), Y(ay), X(bx), Y(by), c, stroke * s);
        }

        void box(float l, float t, float r, float b, int c, float radius) {
            d.addRectFilled(X(l), Y(t), X(r), Y(b), c, radius * s);
        }

        void ring(float cx, float cy, float r, int c, float stroke) {
            d.addCircle(X(cx), Y(cy), r * s, c, 24, stroke * s);
        }

        void dot(float cx, float cy, float r, int c) {
            d.addCircleFilled(X(cx), Y(cy), r * s, c, 16);
        }

        void tri(float ax, float ay, float bx, float by, float cx, float cy, int c) {
            d.addTriangleFilled(X(ax), Y(ay), X(bx), Y(by), X(cx), Y(cy), c);
        }

        void quad(
                float ax,
                float ay,
                float bx,
                float by,
                float cx,
                float cy,
                float dx,
                float dy,
                int c) {
            d.addQuadFilled(X(ax), Y(ay), X(bx), Y(by), X(cx), Y(cy), X(dx), Y(dy), c);
        }

        void spark(float cx, float cy, float r, int c) {
            for (int i = 0; i < 4; i++) {
                float dx = i == 0 ? r : i == 2 ? -r : 0, dy = i == 1 ? r : i == 3 ? -r : 0;
                tri(
                        cx + dx,
                        cy + dy,
                        cx + dy * .27f - dx * .17f,
                        cy - dx * .27f - dy * .17f,
                        cx - dy * .27f - dx * .17f,
                        cy + dx * .27f - dy * .17f,
                        c);
            }
        }

        void paint(String type) {
            int bg = ClipStyle.surface(a);
            box(0, 0, 32, 32, bg, 6);
            switch (type) {
                case "HOLOGRAM" -> {
                    quad(4, 23, 16, 19, 28, 23, 16, 27, 0xff9a876a);
                    line(7, 23, 16, 25.5f, LIGHT, 1);
                    quad(8, 8, 24, 6, 24, 17, 8, 19, a);
                    line(11, 11, 21, 9.7f, bg, 1.7f);
                    line(11, 14, 18, 13.2f, bg, 1.4f);
                    line(10, 20, 9, 22, a, 1);
                    line(22, 18, 23, 21, a, 1);
                }
                case "TITLE" -> {
                    box(6, 7, 26, 10, LIGHT, 1);
                    box(14.5f, 9, 17.5f, 21, LIGHT, .7f);
                    box(12, 20, 20, 22, LIGHT, .8f);
                    line(7, 25, 25, 25, a, 1.5f);
                }
                case "FIREWORK" -> {
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4;
                        float dx = (float) Math.cos(ang), dy = (float) Math.sin(ang);
                        line(
                                16 + 5 * dx,
                                14 + 5 * dy,
                                16 + 9 * dx,
                                14 + 9 * dy,
                                i % 2 == 0 ? LIGHT : a,
                                1.7f);
                        dot(16 + 11 * dx, 14 + 11 * dy, .9f, a);
                    }
                    spark(16, 14, 3.8f, LIGHT);
                    line(14, 22, 10, 27, a, 1.2f);
                }
                case "TIME" -> {
                    ring(16, 16, 9.4f, a, 1.8f);
                    line(16, 8, 16, 10, LIGHT, 1);
                    line(23, 16, 21.5f, 16, LIGHT, 1);
                    line(16, 16, 16, 11, LIGHT, 1.9f);
                    line(16, 16, 20, 18.5f, LIGHT, 1.8f);
                    dot(16, 16, 1.4f, LIGHT);
                }
                case "EFFECT" -> {
                    box(12, 5, 20, 8, LIGHT, 1);
                    line(13, 8, 13, 13, a, 1.6f);
                    line(19, 8, 19, 13, a, 1.6f);
                    dot(16, 19, 7.3f, a);
                    box(12, 12, 20, 18, a, 2);
                    dot(13.5f, 18, 1.4f, LIGHT);
                    dot(18, 21.5f, .9f, bg);
                }
                case "CLEAR_EFFECT" -> {
                    quad(6, 20, 17, 8, 25, 15, 14, 26, a);
                    quad(7, 20, 11, 16, 18, 22, 14, 26, LIGHT);
                    line(17, 26, 26, 26, a, 1.6f);
                    spark(24, 7, 3, LIGHT);
                }
                case "WEATHER" -> {
                    dot(10.5f, 16, 4.7f, a);
                    dot(16, 13, 6, LIGHT);
                    dot(22, 16, 4.6f, a);
                    box(10, 16, 23, 20, a, 1.3f);
                    for (int i = 0; i < 3; i++) line(11 + i * 5, 22, 9.5f + i * 5, 25, a, 1.5f);
                }
                case "ARENA" -> {
                    box(5, 7, 27, 25, a, 2);
                    box(7, 9, 25, 23, bg, 1);
                    dot(21, 12, 1.6f, LIGHT);
                    tri(7, 23, 13.5f, 13, 21, 23, a);
                    tri(16, 23, 20.5f, 17, 25, 23, LIGHT);
                }
                case "HIDE_NOTES" -> {
                    line(5, 16, 11, 11, a, 1.7f);
                    line(11, 11, 18, 10, a, 1.7f);
                    line(18, 10, 26, 16, a, 1.7f);
                    line(26, 16, 20, 21, a, 1.7f);
                    line(20, 21, 14, 22, a, 1.7f);
                    line(14, 22, 5, 16, a, 1.7f);
                    ring(16, 16, 3, a, 1.3f);
                    line(7, 25, 25, 7, bg, 4);
                    line(7, 25, 25, 7, LIGHT, 1.8f);
                }
                case "GLOW_COLOR" -> {
                    ring(14, 17, 8, a, 1.2f);
                    spark(14, 17, 8, LIGHT);
                    spark(24, 8, 3.9f, a);
                    dot(23, 24, 1.1f, a);
                }
                case "JUDGE_FRAME_COLOR" -> {
                    for (int i = 0; i < 4; i++) {
                        float l = i % 2 == 0 ? 6 : 26, t = i < 2 ? 6 : 26;
                        line(l, t, l + (i % 2 == 0 ? 6 : -6), t, a, 2.4f);
                        line(l, t, l, t + (i < 2 ? 6 : -6), a, 2.4f);
                    }
                    ring(16, 16, 4.5f, LIGHT, 1.5f);
                    dot(16, 16, 1.4f, a);
                }
                case "MESSAGE" -> {
                    box(5, 8, 26, 21, a, 4);
                    tri(10, 19, 10, 25, 17, 20, a);
                    for (int i = 0; i < 3; i++) dot(10.5f + i * 5, 14.5f, 1.3f, bg);
                }
                case "MAKER_PICTURE" -> {
                    box(4, 6, 28, 26, a, 4);
                    box(6, 8, 26, 24, bg, 3);
                    dot(20, 12, 2.1f, LIGHT);
                    tri(7, 22, 13, 13, 20, 22, a);
                    tri(14, 22, 21, 16, 25, 22, LIGHT);
                }
                case "TEXT_DISPLAY" -> {
                    quad(7, 7, 23, 6, 26, 9, 10, 10, a);
                    quad(7, 8, 10, 11, 10, 21, 7, 19, 0xff8c9a83);
                    quad(10, 11, 26, 9, 26, 19, 10, 22, LIGHT);
                    line(13, 14, 22, 12.8f, bg, 1.5f);
                    line(13, 17, 19, 16.3f, bg, 1.3f);
                    line(16, 22, 16, 25, a, 1.5f);
                    line(11, 26, 21, 25, a, 1.6f);
                }
                default -> spark(16, 16, 9, a);
            }
        }
    }
}
