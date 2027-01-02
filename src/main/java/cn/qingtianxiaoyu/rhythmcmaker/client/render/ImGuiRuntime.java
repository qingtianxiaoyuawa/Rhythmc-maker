package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.font.EditorFontAtlas;
import cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import imgui.ImGui;
import imgui.ImFont;
import imgui.ImFontAtlas;
import imgui.ImGuiIO;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiCol;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL33;

import imgui.type.ImInt;

/** Owns the native ImGui context used by the editor overlay. */
public final class ImGuiRuntime {
    public static final int WINDOW_RADIUS = 9;
    public static final int PANEL_RADIUS = 7;
    public static final int CONTROL_RADIUS = 5;
    public static final int EDITOR_BG = 0xFF201610;
    private static final String GLSL_VERSION = "#version 150";
    private static final ImGuiImplGlfw PLATFORM = new ImGuiImplGlfw();
    private static final ImGuiImplGl3 RENDERER = new ImGuiImplGl3();
    private static boolean initialized;
    private static boolean frameOpen;
    private static boolean drawDataPending;
    private static boolean layoutWritable;
    private static String lastLayout;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Maker/ImGui");

    private ImGuiRuntime() {
    }

    public static synchronized void initialize(MinecraftClient client) {
        if (initialized) return;
        ImGui.init();
        ImGui.createContext();
        configureReadableStyle();
        ImGuiIO io = ImGui.getIO();
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
        io.setConfigDockingAlwaysTabBar(true);
        // Native file I/O can lose non-ASCII Windows paths. Keep the ImGui
        // format intact but let Java resolve the version directory atomically.
        io.setIniFilename(null);
        loadWindowSettings();
        ImFont editorFont = EditorFontAtlas.getInstance().load(io.getFonts());
        io.setFontDefault(editorFont);
        validateFontTextureSize(io.getFonts());
        if (!PLATFORM.init(client.getWindow().getHandle(), true)) {
            ImGui.destroyContext();
            throw new IllegalStateException("Unable to initialize the ImGui GLFW backend");
        }
        initializeRendererWithIsolatedTextureUpload();
        initialized = true;
    }

    /** Shared by all screens, their context menus, combos and tooltips; sizes and hit targets stay unchanged. */
    static void configureReadableStyle() {
        ImGui.styleColorsDark();
        var style = ImGui.getStyle();
        style.setWindowRounding(WINDOW_RADIUS);
        style.setPopupRounding(WINDOW_RADIUS);
        style.setChildRounding(PANEL_RADIUS);
        style.setFrameRounding(CONTROL_RADIUS);
        style.setGrabRounding(CONTROL_RADIUS);
        style.setTabRounding(CONTROL_RADIUS);
        style.setScrollbarRounding(CONTROL_RADIUS);
        style.setColor(ImGuiCol.Text,         239, 245, 253, 255);
        style.setColor(ImGuiCol.TextDisabled, 163, 180, 202, 255);
        style.setDisabledAlpha(.72f);
        style.setColor(ImGuiCol.WindowBg,      16,  22,  32, 252);
        style.setColor(ImGuiCol.PopupBg,       24,  33,  47, 255);
        style.setColor(ImGuiCol.Border,        57,  73,  95, 235);
        style.setColor(ImGuiCol.Separator,     52,  68,  90, 208);
        style.setColor(ImGuiCol.TitleBg,       23,  31,  44, 255);
        style.setColor(ImGuiCol.TitleBgActive, 30,  46,  67, 255);
        style.setColor(ImGuiCol.MenuBarBg,     22,  30,  44, 255);
        style.setColor(ImGuiCol.FrameBg,       31,  42,  58, 255);
        style.setColor(ImGuiCol.FrameBgHovered,41,  60,  81, 255);
        style.setColor(ImGuiCol.FrameBgActive, 38,  72, 103, 255);
        style.setColor(ImGuiCol.Button,        39,  59,  82, 255);
        style.setColor(ImGuiCol.ButtonHovered, 41,  82, 121, 255);
        style.setColor(ImGuiCol.ButtonActive,  31,  99, 155, 255);
        style.setColor(ImGuiCol.Header,        31,  67, 100, 255);
        style.setColor(ImGuiCol.HeaderHovered, 39,  79, 115, 255);
        style.setColor(ImGuiCol.HeaderActive,  34,  93, 145, 255);
        style.setColor(ImGuiCol.CheckMark,    125, 208, 255, 255);
        style.setColor(ImGuiCol.SliderGrab,    95, 184, 255, 255);
        style.setColor(ImGuiCol.SliderGrabActive,153, 221, 255, 255);
        style.setColor(ImGuiCol.Tab,           26,  36,  51, 255);
        style.setColor(ImGuiCol.TabHovered,    42,  78, 112, 255);
        style.setColor(ImGuiCol.TabActive,     34,  84, 129, 255);
        style.setColor(ImGuiCol.TabUnfocused,  21,  29,  41, 255);
        style.setColor(ImGuiCol.TabUnfocusedActive, 36, 54, 76, 255);
        style.setColor(ImGuiCol.TableHeaderBg, 31,  43,  60, 255);
        style.setColor(ImGuiCol.TableBorderLight, 46, 58, 75, 180);
        style.setColor(ImGuiCol.TableBorderStrong, 63, 78, 97, 220);
        style.setColor(ImGuiCol.ScrollbarBg,   11,  16,  24, 140);
        style.setColor(ImGuiCol.ScrollbarGrab, 64,  83, 106, 255);
        style.setColor(ImGuiCol.ScrollbarGrabHovered, 83, 123, 158, 255);
        style.setColor(ImGuiCol.ScrollbarGrabActive, 99, 170, 223, 255);
        style.setColor(ImGuiCol.ModalWindowDimBg, 4, 9, 17, 175);
    }

    public static void pushEditorStyle() {
        ImGui.pushStyleColor(ImGuiCol.WindowBg, EDITOR_BG);
        ImGui.pushStyleColor(ImGuiCol.ChildBg, EDITOR_BG);
        ImGui.pushStyleColor(ImGuiCol.DockingEmptyBg, EDITOR_BG);
    }

    public static void popEditorStyle() { ImGui.popStyleColor(3); }

    /** Measure a single-line prefix in the current font without cutting a surrogate pair. */
    public static String fitLabel(imgui.ImVec2 size, String text, float width, String suffix, boolean keepSuffix) {
        ImGui.calcTextSize(size, text);
        if (size.x <= width) return text;
        if (!keepSuffix) {
            ImGui.calcTextSize(size, suffix);
            if (size.x > width) return "";
        }
        int high = text.codePointCount(0, text.length()), low = 0;
        // A line break can move the suffix to a shorter line. Only single lines have monotone widths.
        if (text.indexOf('\n') >= 0) {
            for (int end = text.length(); end > 0;) {
                end = text.offsetByCodePoints(end, -1);
                String clipped = text.substring(0, end) + suffix;
                ImGui.calcTextSize(size, clipped);
                if (size.x <= width) return clipped;
            }
            return suffix;
        }
        while (low + 1 < high) {
            int mid = (low + high) >>> 1;
            ImGui.calcTextSize(size, text.substring(0, text.offsetByCodePoints(0, mid)) + suffix);
            if (size.x <= width) low = mid;
            else high = mid;
        }
        return text.substring(0, text.offsetByCodePoints(0, low)) + suffix;
    }

    public static boolean sidebarItem(String label, boolean selected) {
        return listItem(label, selected, 38);
    }

    /** Keep native navigation, IDs and context menus; Selectable itself ignores FrameRounding. */
    public static boolean listItem(String label, boolean selected, float height) {
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        float width = Math.max(1, ImGui.getContentRegionAvailX());
        ImGui.pushStyleColor(ImGuiCol.Header, 0);
        ImGui.pushStyleColor(ImGuiCol.HeaderHovered, 0);
        ImGui.pushStyleColor(ImGuiCol.HeaderActive, 0);
        ImGui.pushStyleColor(ImGuiCol.Text, 0);
        boolean clicked;
        try {
            clicked = ImGui.selectable(label, selected, 0, width, height);
        } finally {
            ImGui.popStyleColor(4);
        }
        if (!ImGui.isItemVisible()) return clicked;
        var draw = ImGui.getWindowDrawList();
        boolean hot = ImGui.isItemHovered() || ImGui.isItemFocused();
        if (selected || hot || ImGui.isItemActive()) {
            int color = ImGui.isItemActive() ? ImGuiCol.HeaderActive : hot ? ImGuiCol.HeaderHovered : ImGuiCol.Header;
            draw.addRectFilled(x, y, x + width, y + height, ImGui.getColorU32(color), CONTROL_RADIUS);
            if (selected && width >= 10) draw.addRectFilled(x + 3, y + 4, x + 6, y + height - 4,
                    ImGui.getColorU32(ImGuiCol.CheckMark), 1.5f);
        }
        int suffix = label.indexOf("##");
        draw.pushClipRect(x, y, x + width, y + height, true);
        draw.addText(x + Math.min(11, width * .08f), y + (height - ImGui.getTextLineHeight()) * .5f,
                ImGui.getColorU32(ImGuiCol.Text), suffix < 0 ? label : label.substring(0, suffix));
        draw.popClipRect();
        return clicked;
    }

    /** The cover item is drawn by Minecraft under ImGui; keep that part of the card transparent. */
    public static void libraryCard(float x, float y, float width, float height, boolean selected) {
        var draw = ImGui.getWindowDrawList();
        boolean hot = ImGui.isItemHovered() || ImGui.isItemFocused();
        draw.addRect(x, y, x + width, y + height, selected ? 0xFFFFBB6C : hot ? 0xFFAD8258 : 0xFF433325, PANEL_RADIUS);
        if (selected || hot) draw.addRectFilled(x, y + 9, x + 3, y + height - 9,
                selected ? 0xFFFFCA80 : 0xFFBF9062, 2);
    }

    private static void initializeRendererWithIsolatedTextureUpload() {
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
        int previousPixelUnpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int previousUnpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int previousUnpackRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int previousUnpackSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        int previousUnpackSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        GL33.glBindSampler(0, 0);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        try {
            RENDERER.init(GLSL_VERSION);
            configureFontTexture();
            TimelineDot.upload();
        } finally {
            GL33.glBindSampler(0, previousSampler);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, previousPixelUnpackBuffer);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, previousUnpackAlignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, previousUnpackRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, previousUnpackSkipPixels);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, previousUnpackSkipRows);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousActiveTexture);
        }
    }

    private static void configureFontTexture() {
        int texture = ImGui.getIO().getFonts().getTexID();
        if (texture == 0) {
            throw new IllegalStateException("ImGui font atlas did not produce a texture");
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    private static void validateFontTextureSize(ImFontAtlas fonts) {
        ImInt width = new ImInt();
        ImInt height = new ImInt();
        fonts.getTexDataAsAlpha8(width, height);
        int maximum = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (width.get() > maximum || height.get() > maximum) {
            throw new IllegalStateException("编辑器字体图集尺寸 " + width.get() + "x" + height.get() + " 超过显卡纹理上限 " + maximum);
        }
    }

    public static boolean beginFrame(MinecraftClient client) {
        return beginFrame(client,null);
    }

    public static synchronized boolean beginFrame(MinecraftClient client,Runnable beforeInput) {
        initialize(client);
        if (frameOpen) return false;
        // GLFW supplies logical window size and the actual per-axis framebuffer ratios.
        if(!client.isWindowFocused()||org.lwjgl.glfw.GLFW.glfwGetKey(client.getWindow().getHandle(),org.lwjgl.glfw.GLFW.GLFW_KEY_B)==0)
            cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight.resetToggle();
        PLATFORM.newFrame();
        if(beforeInput!=null)beforeInput.run();
        cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight.routeWheel();
        ImGui.newFrame();
        frameOpen = true;
        return true;
    }

    public static synchronized void endFrame() {
        if (!frameOpen) return;
        HudEventOverlay.getInstance().timelineNotice();
        ImGui.render();
        frameOpen = false;
        drawDataPending = true;
        if (ImGui.getIO().getWantSaveIniSettings()) saveWindowSettings();
    }

    /** Submits the prepared draw data after Minecraft's deferred GUI pass. */
    public static synchronized void renderPendingDrawData() {
        if (!initialized || frameOpen || !drawDataPending) return;
        try {
            renderWithIsolatedTextureSampler(ImGui.getDrawData());
        } finally {
            drawDataPending = false;
        }
    }

    public static synchronized void discardPendingDrawData() {
        drawDataPending = false;
    }

    public static synchronized void markRenderCallback() {
        // The mixin calls this at the presentation boundary; no per-frame work is needed here.
    }

    public static synchronized void dispose() {
        if (!initialized) return;
        if (frameOpen) {
            ImGui.endFrame();
            frameOpen = false;
        }
        saveWindowSettings();
        TimelineDot.dispose();
        RENDERER.dispose();
        PLATFORM.dispose();
        ImGui.destroyContext();
        EditorFontAtlas.getInstance().release();
        initialized = false;
        drawDataPending = false;
    }

    /** A saved standalone tab has its own dock node, which ignores ordinary size constraints. */
    public static void keepFloatingWindowVisible(float width, float height) {
        if (width < 64 || height < 64 || ImGui.isMouseDown(0)) return;
        int dock = ImGui.getWindowDockID();
        if (dock != 0) {
            var node = imgui.internal.ImGui.dockBuilderGetNode(dock);
            if (!ImGuiDockNodeAccess.getInstance().exists(node) || !node.isFloatingNode()) return;
        }
        float w = ImGui.getWindowSizeX(), h = ImGui.getWindowSizeY();
        float x = ImGui.getWindowPosX(), y = ImGui.getWindowPosY();
        float fitW = Math.min(w, width - 16), fitH = Math.min(h, height - 16);
        float fitX = w > fitW ? 8 : Math.clamp(x, 0, width - fitW);
        float fitY = h > fitH ? 8 : Math.clamp(y, 0, height - fitH);
        if (fitW != w || fitH != h) {
            if (dock != 0) imgui.internal.ImGui.dockBuilderSetNodeSize(dock, fitW, fitH);
            else ImGui.setWindowSize(fitW, fitH);
        }
        if (fitX != x || fitY != y) {
            if (dock != 0) imgui.internal.ImGui.dockBuilderSetNodePos(dock, fitX, fitY);
            else ImGui.setWindowPos(fitX, fitY);
        }
    }

    public static synchronized boolean isInitialized() {
        return initialized;
    }

    private static void loadWindowSettings() {
        var file = MakerPaths.root().resolve("imgui.ini");
        lastLayout = null;
        layoutWritable = true;
        try {
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 8L * 1024 * 1024)
                throw new IOException("Invalid editor layout");
            String data = Files.readString(file);
            if (data.isBlank()) return;
            if (data.indexOf('\0') >= 0 || !data.stripLeading().startsWith("["))
                throw new IOException("Invalid editor layout");
            ImGui.loadIniSettingsFromMemory(data);
            lastLayout = data;
        } catch (IOException | RuntimeException failure) {
            layoutWritable = false;
            LOG.warn("Editor layout unreadable. Original retained.");
        }
    }

    public static synchronized void saveWindowSettings() {
        if (!initialized) return;
        ImGui.getIO().setWantSaveIniSettings(false);
        if (!layoutWritable) return;
        try {
            String data = ImGui.saveIniSettingsToMemory();
            if (data == null || data.isBlank() || data.equals(lastLayout)) return;
            MakerPaths.write(MakerPaths.root().resolve("imgui.ini"), data);
            lastLayout = data;
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Could not save editor layout. Previous file retained.");
        }
    }

    /**
     * Minecraft 1.21.11 uses sampler objects for its modern render pipeline.
     * ImGuiImplGl3 binds its texture but does not clear a sampler object already
     * attached to texture unit zero. Isolate that unit so the ImGui atlas uses
     * its own texture filtering, then restore Minecraft's state.
     */
    private static void renderWithIsolatedTextureSampler(imgui.ImDrawData drawData) {
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
        GL33.glBindSampler(0, 0);
        try {
            RENDERER.renderDrawData(drawData);
        } finally {
            GL33.glBindSampler(0, previousSampler);
            GL13.glActiveTexture(previousActiveTexture);
        }
    }
}
