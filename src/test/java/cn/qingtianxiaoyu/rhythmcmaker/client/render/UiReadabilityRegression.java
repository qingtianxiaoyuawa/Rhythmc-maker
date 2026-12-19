package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.font.EditorFontAtlas;
import com.google.gson.JsonParser;
import imgui.ImGui;
import imgui.ImVec4;
import imgui.flag.ImGuiCol;
import java.awt.Font;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class UiReadabilityRegression {
    private static double linear(double v) { return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); }
    private static double luminance(ImVec4 c) { return .2126 * linear(c.x) + .7152 * linear(c.y) + .0722 * linear(c.z); }
    private static void check(boolean ok, String m) { if (!ok) throw new AssertionError(m); }
    public static void main(String[] args) throws Exception {
        try (var in = Objects.requireNonNull(UiReadabilityRegression.class.getResourceAsStream("/assets/minecraft/font/default.json"))) {
            var providers = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers");
            String file = providers.get(0).getAsJsonObject().get("file").getAsString();
            check(file.equals("misans-bold.ttf") && providers.size() >= 3, "preexisting vanilla font provider or fallback changed");
            try (var binary = Objects.requireNonNull(UiReadabilityRegression.class.getResourceAsStream("/assets/minecraft/font/" + file))) {
                Font font = Font.createFont(Font.TRUETYPE_FONT, binary);
                check(font.canDisplayUpTo("全谱 BPM 已保存／特效 · 轨道 → 撤销") < 0, "preexisting vanilla glyph coverage missing");
            }
            try (var binary = Objects.requireNonNull(UiReadabilityRegression.class.getResourceAsStream("/assets/rhythmc_maker/font/editor.ttf"))) {
                Font font = Font.createFont(Font.TRUETYPE_FONT, binary);
                check(font.canDisplayUpTo("特效编辑器轨道菜单确认") < 0, "preexisting editor font is missing required glyphs");
            }
        }
        if (System.getProperty("os.name").startsWith("Windows")) {
            ImGui.createContext();
            try {
                ImGui.styleColorsDark(); var style = ImGui.getStyle(); float pad = style.getFramePaddingX();
                ImGuiRuntime.configureReadableStyle();
                check(style.getWindowRounding() == style.getPopupRounding() && style.getWindowRounding() > 0,
                        "all floating windows and popups must share rounded corners");
                check(style.getChildRounding() == ImGuiRuntime.PANEL_RADIUS && style.getChildRounding() > 0,
                        "child windows and library cards must match");
                check(style.getFrameRounding() > 0 && style.getFrameRounding() == style.getTabRounding()
                        && style.getFrameRounding() == style.getGrabRounding()
                        && style.getFrameRounding() == style.getScrollbarRounding(), "control corners diverged");
                check(style.getFramePaddingX() == pad, "theme changed hit target metrics");
                var text = style.getColor(ImGuiCol.Text);
                for (int color : new int[]{ImGuiCol.WindowBg, ImGuiCol.PopupBg, ImGuiCol.FrameBg, ImGuiCol.Button, ImGuiCol.ButtonHovered, ImGuiCol.ButtonActive, ImGuiCol.Header, ImGuiCol.HeaderHovered, ImGuiCol.HeaderActive}) {
                    var bg = style.getColor(color);
                    check((luminance(text)+.05)/(luminance(bg)+.05) >= 4.5, "low active text contrast: " + color);
                }
                check(style.getColor(ImGuiCol.PopupBg).w == 1, "world bleeds through context menu");
                check(EditorFontAtlas.getInstance().load(ImGui.getIO().getFonts()).isLoaded(), "atlas not built");
            } finally { ImGui.destroyContext(); EditorFontAtlas.getInstance().release(); }
        }
        System.out.println("Restored font assets, vanilla fallbacks, popup opacity and nine UI contrast pairs passed");
    }
}
