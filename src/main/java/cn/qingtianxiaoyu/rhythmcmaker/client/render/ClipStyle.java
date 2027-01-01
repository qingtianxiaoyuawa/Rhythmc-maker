package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImDrawList;

/**
 * A shared visual language for the 2.0 timeline and the version chooser. ImGui colours are ABGR.
 */
public final class ClipStyle {
    private ClipStyle() {}

    static int accent(String type) {
        return switch (type) {
            case "MAKER_PICTURE" -> PictureEditor.ACCENT;
            case "TITLE", "MESSAGE" -> 0xffffbca6;
            case "HOLOGRAM", "TEXT_DISPLAY" -> 0xffe2d38a;
            case "EFFECT", "CLEAR_EFFECT" -> 0xffa4d5ac;
            case "TIME", "FIREWORK" -> 0xff8dcdf3;
            case "HIDE_NOTES", "GLOW_COLOR", "JUDGE_FRAME_COLOR" -> 0xffdeb0ed;
            default -> 0xffeab88a;
        };
    }

    static int surface(int color) {
        return 0xff000000
                | (((color >> 16 & 255) * 34 / 100 + 24) << 16)
                | (((color >> 8 & 255) * 34 / 100 + 18) << 8)
                | ((color & 255) * 34 / 100 + 15);
    }

    static void diamond(ImDrawList draw, float x, float y, float r, int color) {
        draw.addQuadFilled(x, y - r, x + r, y, x, y + r, x - r, y, color);
    }

    public static void versionIcon(ImDrawList draw, float x, float y, boolean clips) {
        int accent = clips ? 0xffd5de83 : 0xffefb5a3;
        draw.addRectFilled(x, y, x + 32, y + 32, 0xff29241f, 8);
        draw.addRect(x + .5f, y + .5f, x + 31.5f, y + 31.5f, surface(accent), 8, 0, 1.3f);
        if (clips) {
            draw.addRectFilled(x + 6, y + 9, x + 22, y + 14, accent, 2);
            draw.addRectFilled(x + 11, y + 17, x + 26, y + 22, surface(accent), 2);
            draw.addLine(x + 19, y + 6, x + 19, y + 26, 0xfff0eee6, 1.5f);
            diamond(draw, x + 19, y + 6, 2.4f, 0xfff0eee6);
        } else {
            draw.addLine(x + 6, y + 23, x + 14, y + 11, accent, 1.8f);
            draw.addLine(x + 14, y + 11, x + 24, y + 17, accent, 1.8f);
            diamond(draw, x + 7, y + 22, 3, accent);
            diamond(draw, x + 14, y + 11, 3.8f, 0xfff5ede6);
            diamond(draw, x + 24, y + 17, 3, accent);
        }
    }
}
