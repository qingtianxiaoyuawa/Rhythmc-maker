package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.font.EditorFontAtlas;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;

import imgui.ImGui;
import imgui.flag.ImGuiConfigFlags;
import imgui.gl3.ImGuiImplGl3;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Optional real draw-list capture for visual reviews. No game window, world, or saved layout is
 * used.
 */
final class ClipStyleCapture {
    static void ifRequested() throws Exception {
        String folder = System.getenv("RHYTHMC_EFFECT_SNAPSHOT_DIR");
        if (folder == null || folder.isBlank()) return;
        int w = 1400, h = 1024;
        if (!GLFW.glfwInit()) throw new IllegalStateException("GLFW init");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(w, h, "probe", 0, 0);
        if (window == 0) throw new IllegalStateException("GLFW window");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        ImGui.createContext();
        var renderer = new ImGuiImplGl3();
        try {
            ImGui.styleColorsDark();
            var io = ImGui.getIO();
            io.setIniFilename(null);
            io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
            io.setConfigDockingAlwaysTabBar(true);
            io.setDisplaySize(w, h);
            io.setDeltaTime(1f / 60f);
            io.setFontDefault(EditorFontAtlas.getInstance().load(io.getFonts()));
            renderer.init("#version 150");
            var c = EffectClipsRegression.chart();
            c.title = "时间轴显示示例";
            c.totalBeats = 12;
            var title = EffectClipsRegression.clip(c, "TITLE", 2);
            title.addProperty("span", 6);
            EffectClipsRegression.key(title, "title", 2.5, "\"下一句\"", "step");
            EffectClipsRegression.key(title, "subtitle", 2.5, "\"桥段\"", "step");
            EffectClipsRegression.p(title).addProperty("title", "第一段 · 夏夜");
            EffectClipsRegression.p(title).addProperty("subtitle", "节奏开始");
            var holo = EffectClipsRegression.clip(c, "HOLOGRAM", .5);
            holo.addProperty("span", 3);
            var time = EffectClipsRegression.clip(c, "TIME", 5);
            time.addProperty("span", 4);
            EffectClips.save(c, true, List.of(title, holo, time), new EffectEditorLayout());
            var view =
                    new EffectEditorImGuiView(
                            c, () -> {}, () -> {}, () -> {}, () -> {}, x -> {}, x -> {}, x -> {},
                            x -> {}, true);
            var select = EffectEditorImGuiView.class.getDeclaredMethod("select", int.class);
            select.setAccessible(true);
            select.invoke(view, 0);
            for (int i = 0; i < 9; i++) {
                if (i == 4) {
                    float
                            left =
                                    EffectClipsRegression.field(view, "timelineBoundsLeft")
                                            .floatValue(),
                            right =
                                    EffectClipsRegression.field(view, "timelineBoundsRight")
                                            .floatValue(),
                            top =
                                    EffectClipsRegression.field(view, "timelineBoundsTop")
                                            .floatValue();
                    float axis = left + Math.min(240, Math.max(96, (right - left) * .26f));
                    io.setMousePos(
                            axis + (right - axis) * 4.5f / 12, top + 34 + 21 + 34 + 21 + 17 + 6);
                }
                if (i == 5) io.setMouseDown(0, true);
                if (i == 6) io.setMouseDown(0, false);
                ImGui.newFrame();
                view.render(null);
                ImGui.render();
                GL11.glViewport(0, 0, w, h);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                renderer.renderDrawData(ImGui.getDrawData());
                if (i == 3) writeFrame(w, h, Path.of(folder), "clip-basic-properties.png");
            }
            BufferedImage img = writeFrame(w, h, Path.of(folder), "effect-editor-2.0.png");
            // Crop the actual library panel rather than generating a mock-up.
            ImageIO.write(
                    img.getSubimage(0, 46, Math.round(w * .18f), Math.min(630, h - 46)),
                    "PNG",
                    Path.of(folder).resolve("effect-library.png").toFile());
            view.dispose();
        } finally {
            renderer.dispose();
            ImGui.destroyContext();
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static BufferedImage writeFrame(int w, int h, Path dir, String name) throws Exception {
            var pixels = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int pos = ((h - 1 - y) * w + x) * 4;
                    img.setRGB(
                            x,
                            y,
                            ((pixels.get(pos) & 255) << 16)
                                    | ((pixels.get(pos + 1) & 255) << 8)
                                    | (pixels.get(pos + 2) & 255));
                }
        Files.createDirectories(dir);
        ImageIO.write(img, "PNG", dir.resolve(name).toFile());
        return img;
    }
}
