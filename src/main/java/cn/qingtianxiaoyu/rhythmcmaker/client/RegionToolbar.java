package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;

/** The same surface is read-only during aiming and interactive while the R screen owns the cursor. */
final class RegionToolbar {
    static final int FLAGS = ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings
            | ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoNav | ImGuiWindowFlags.NoFocusOnAppearing;
    static final float HEIGHT = 48;
    private static final int[] TRACK_TOOLS = {1, 2}, TRACK_SETTINGS = {0, 3};
    private static final int[] SCENE_TOOLS = {1, 2, 3, 4, 5, 6}, SCENE_SETTINGS = {0, 7};
    private static final int INK = 0xfffdf6ef, SOFT = 0xffcebba7;
    private static final int CYAN = 0xffffdf79, LILAC = 0xffffb9d1;
    private RegionToolbar() {}

    static float margin(float width) {
        return Math.clamp(Math.round(width * .012f), 9, 20);
    }

    static int draw(boolean scene, String[] labels, int tool, int page, boolean interactive) {
        float screen = ImGui.getIO().getDisplaySizeX(), margin = margin(screen);
        float width = Math.min(screen - margin * 2, Math.clamp(Math.round(screen * .19f), 218, 260));
        int accent = scene ? LILAC : CYAN;
        int selected = -1;
        ImGui.setNextWindowPos(margin, margin, imgui.flag.ImGuiCond.Always);
        ImGui.setNextWindowSize(width, HEIGHT, imgui.flag.ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 6, 6);
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 6, 4);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, 0xf824190f);
        int flags = FLAGS | ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse;
        if (!interactive) flags |= ImGuiWindowFlags.NoInputs;
        if (ImGui.begin("##region-toolbar", flags)) {
            var pen = ImGui.getWindowDrawList();
            float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
            float control = width - 54;
            boolean pick = ImGui.invisibleButton("##tool", control, 36);
            boolean hover = interactive && ImGui.isItemHovered();
            pen.addRectFilled(x, y, x + control, y + 36, hover ? 0xff584334 : scene ? 0xff473329 : 0xff423224, 6);
            glyph(pen, x + 18, y + 18, !scene && tool == 2, accent);
            pen.addText(x + 36, y + 18 - ImGui.getFontSize() / 2, INK, labels[tool]);
            chevron(pen, x + control - 17, y + 18, false, accent);
            if (interactive && pick) ImGui.openPopup("##tools");
            if (hover) ImGui.setTooltip("编辑类型");
            ImGui.sameLine();
            x = ImGui.getCursorScreenPosX();
            boolean settings = ImGui.invisibleButton("##settings", 36, 36);
            hover = interactive && ImGui.isItemHovered();
            boolean active = interactive && (page == 0 || page == labels.length - 1);
            if (hover || active) pen.addRectFilled(x, y, x + 36, y + 36, 0xff49392c, 6);
            gear(pen, x + 18, y + 18, hover || active ? accent : SOFT);
            if (interactive && settings) ImGui.openPopup("##options");
            if (hover) ImGui.setTooltip(scene ? "选区设置与建筑预设" : "多选设置与预设管理");
            if (interactive) {
                selected = popup("##tools", scene ? SCENE_TOOLS : TRACK_TOOLS, labels, tool, margin, width);
                int option = popup("##options", scene ? SCENE_SETTINGS : TRACK_SETTINGS, labels, page, margin, width);
                if (option >= 0) selected = option;
            }
        }
        ImGui.end();
        ImGui.popStyleColor();
        ImGui.popStyleVar(2);
        return selected;
    }

    private static int popup(String id, int[] items, String[] labels, int active, float margin, float width) {
        if (!ImGui.isPopupOpen(id)) return -1;
        ImGui.setNextWindowPos(margin, margin + HEIGHT + 5);
        ImGui.setNextWindowSize(width, 0);
        int chosen = -1;
        if (ImGui.beginPopup(id)) {
            for (int i : items) {
                if (ImGuiRuntime.listItem(labels[i], i == active, 30)) {
                    chosen = i;
                    ImGui.closeCurrentPopup();
                }
            }
            ImGui.endPopup();
        }
        return chosen;
    }

    static void chevron(ImDrawList pen, float x, float y, boolean up, int color) {
        int d = up ? -2 : 2;
        pen.addLine(x - 5, y - d, x, y + d, color, 1.8f);
        pen.addLine(x, y + d, x + 5, y - d, color, 1.8f);
    }

    private static void glyph(ImDrawList p, float x, float y, boolean generate, int color) {
        if (generate) {
            p.addLine(x - 4, y + 5, x - 4, y - 5, color, 2);
            p.addLine(x - 4, y - 5, x + 6, y - 7, color, 2.5f);
            p.addLine(x + 6, y - 7, x + 6, y + 3, color, 2);
            p.addCircleFilled(x - 6, y + 5, 3.4f, color);
            p.addCircleFilled(x + 4, y + 3, 3.4f, color);
        } else {
            for (int i = 0; i < 4; i++) {
                float left = x - 8 + (i % 2) * 9, top = y - 8 + (i / 2) * 9;
                if (i == 3) p.addRectFilled(left, top, left + 7, top + 7, color, 1.5f);
                else p.addRect(left, top, left + 7, top + 7, color, 1.5f, 0, 1.6f);
            }
        }
    }

    private static void gear(ImDrawList pen, float x, float y, int color) {
        for (int tooth = 0; tooth < 8; tooth++) {
            for (int i = 0; i < 4; i++) {
                double angle = (tooth + i * .25 - .375) * Math.PI / 4;
                double radius = i == 1 || i == 2 ? 10 : 7.6;
                pen.pathLineTo(x + (float)(radius * Math.cos(angle)), y + (float)(radius * Math.sin(angle)));
            }
        }
        pen.pathStroke(color, 1, 1.7f);
        pen.addCircle(x, y, 3.2f, color, 18, 1.7f);
    }
}
