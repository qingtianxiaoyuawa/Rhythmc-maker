package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Action;
import imgui.ImDrawList;
import imgui.ImGui;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

final class TrackWheelScreen extends Screen {
    private static final int PAGE_SIZE = 8;
    private static KeyBinding binding;
    private static boolean wasHeld;
    private final int revision = TrackEditorClient.state.revision();
    private final String chart = TrackEditorClient.state.chart();
    private int page;

    private TrackWheelScreen() { super(Text.literal("选择轨道")); }

    static void register(KeyBinding.Category category) {
        binding = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.track_wheel",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, category));
    }

    private static boolean held(MinecraftClient client) {
        var key = KeyBindingHelper.getBoundKeyOf(binding);
        return !binding.isUnbound() && (key.getCategory() == InputUtil.Type.MOUSE
                ? GLFW.glfwGetMouseButton(client.getWindow().getHandle(), key.getCode()) == GLFW.GLFW_PRESS
                : InputUtil.isKeyPressed(client.getWindow(), key.getCode()));
    }

    static void tickBinding(MinecraftClient client) {
        boolean down = held(client);
        if (down && !wasHeld && client.isWindowFocused() && client.currentScreen == null && RhythmcMakerClient.canEditTracks(client)
                && TrackEditorClient.state != null && !TrackEditorClient.busy() && TrackEditorClient.tracks.size() > 1) {
            client.setScreen(new TrackWheelScreen());
        }
        wasHeld = down;
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client == null || !client.isWindowFocused() || !RhythmcMakerClient.canEditTracks(client) || !TrackEditorClient.matches(client, chart)
                || TrackEditorClient.state == null || TrackEditorClient.state.revision() != revision || TrackEditorClient.busy()) {
            close();
            return;
        }
        if (!ImGuiRuntime.beginFrame(client)) return;
        int target = -1;
        boolean release = !held(client);
        try {
            var tracks = TrackEditorClient.tracks;
            int first = page * PAGE_SIZE;
            int count = Math.min(PAGE_SIZE, tracks.size() - first);
            var io = ImGui.getIO();
            float cx = io.getDisplaySizeX() / 2, cy = io.getDisplaySizeY() / 2;
            float radius = Math.min(235, Math.min(cx, cy) * 0.77f), inner = radius * 0.32f;
            double x = ImGui.getMousePosX() - cx, y = ImGui.getMousePosY() - cy;
            int hovered = Math.hypot(x, y) < inner || Math.hypot(x, y) > radius * 1.30 ? -1 : sector(x, y, count);
            var draw = ImGui.getForegroundDrawList();
            if (!release) {
                draw.addRectFilled(0, 0, cx * 2, cy * 2, 0x66090602);
                draw.addCircleFilled(cx, cy, radius + 4, 0xF0181310, 80);
                draw.addCircle(cx, cy, radius + 4, 0xFF665445, 80);
            }
            double step = Math.PI * 2 / count;
            for (int i = 0; i < count; i++) {
                var track = tracks.get(first + i);
                if (i == hovered) target = track.id;
                if (release) continue;
                double angle = i * step - Math.PI / 2;
                int color = i == hovered ? 0xFFBF7953 : track.id == TrackEditorClient.state.active() ? 0xFF735133 : 0xFF36291F;
                for (int slice = 0; slice < 16; slice++) {
                    double a = angle + step * ((slice / 16.0) - .5) + 0.012;
                    double b = angle + step * (((slice + 1) / 16.0) - .5) + 0.012;
                    draw.addQuadFilled(cx + inner * (float)Math.cos(a), cy + inner * (float)Math.sin(a),
                            cx + radius * (float)Math.cos(a), cy + radius * (float)Math.sin(a),
                            cx + radius * (float)Math.cos(b), cy + radius * (float)Math.sin(b),
                            cx + inner * (float)Math.cos(b), cy + inner * (float)Math.sin(b), color);
                }
                String label = ChartTrackRules.label(track);
                float tx = cx + radius * .69f * (float)Math.cos(angle), ty = cy + radius * .69f * (float)Math.sin(angle);
                while (label.length() > 1 && measure(label).x > radius * .46f) {
                    label = label.substring(0, label.offsetByCodePoints(label.length(), -1));
                }
                centerText(draw, tx, ty, label.equals(ChartTrackRules.label(track)) ? label : label + "…");
            }
            if (!release) {
                centerText(draw, cx, cy, hovered < 0 ? "松开取消" : "松开切换");
                centerText(draw, cx, cy + radius + 24, "Esc 取消  ·  滚轮翻页  " + (page + 1) + "/" + pages());
            }
        } finally {
            ImGuiRuntime.endFrame();
        }
        if (release) {
            close();
            if (target >= 0 && target != TrackEditorClient.state.active()) TrackEditorClient.send(Action.SELECT, target, null);
        }
    }

    static int sector(double x, double y, int count) {
        double step = Math.PI * 2 / count;
        return Math.floorMod((int)Math.floor((Math.atan2(y, x) + Math.PI / 2) / step + .5), count);
    }

    private static void centerText(ImDrawList draw, float x, float y, String text) {
        var size = measure(text);
        draw.addText(x - size.x / 2, y - size.y / 2, 0xFFF6F1EB, text);
    }

    private static imgui.ImVec2 measure(String text) {
        var size = new imgui.ImVec2();
        ImGui.calcTextSize(size, text);
        return size;
    }

    private static int pages() { return Math.max(1, (TrackEditorClient.tracks.size() + PAGE_SIZE - 1) / PAGE_SIZE); }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0) page = Math.floorMod(page + (vertical < 0 ? 1 : -1), pages());
        return true;
    }
    @Override public boolean keyPressed(KeyInput input) { if (input.isEscape()) close(); return true; }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
}
