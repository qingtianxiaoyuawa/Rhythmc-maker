package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImVec2;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;

/** Shared marker geometry for track points and discrete effects (not clip keyframes). */
public final class TimelineDot {
    public static final float HIT = 12, ROW = 34;
    private static final ImVec2 SIZE = new ImVec2();

    private TimelineDot() {}

    // Dense note grids cannot afford three tessellated circles per note on 16-bit draw lists.
    // Rasterize the same radii once at 4x resolution. Each marker is a single quad.
    private static final int[] COLORS = {0xff55d8ff,0xfff0a052,0xff595aef};
    private static int texture;
    static void upload() {
        final int side = 96;
        var pixels = org.lwjgl.BufferUtils.createByteBuffer(6*side*side*4);
        for (int y=0;y<side;y++) for (int slot=0;slot<6;slot++) for (int x=0;x<side;x++) {
            int accent = COLORS[slot/2];
            double r = Math.hypot(x+.5-side/2d,y+.5-side/2d)/4;
            boolean ring = slot%2==1 && r>=10 && r<12;
            int color = ring ? 0xffffffff : r>9 ? accent & 0xffffff : r<=3 || r>=7.4 ? accent : ClipStyle.surface(accent);
            pixels.put((byte)color).put((byte)(color>>8)).put((byte)(color>>16)).put((byte)(color>>>24));
        }
        pixels.flip();
        texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, side*6, side, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
    }
    static void dispose() {
        if (texture != 0) glDeleteTextures(texture);
        texture = 0;
    }
    public static void note(ImDrawList draw,float x,float y,int color,boolean selected,int count) {
        if (texture != 0) {
            int slot = (color == COLORS[0] ? 0 : color == COLORS[1] ? 2 : 4)+(selected ? 1 : 0);
            draw.addImage(texture,x-12,y-12,x+12,y+12,slot/6f,0,(slot+1)/6f,1);
        } else if (count > 220) {
            draw.addCircleFilled(x,y,9,color,12);
            if (selected) draw.addCircle(x,y,11,0xffffffff,16,2);
        } else draw(draw,x,y,color,selected,false);
    }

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
