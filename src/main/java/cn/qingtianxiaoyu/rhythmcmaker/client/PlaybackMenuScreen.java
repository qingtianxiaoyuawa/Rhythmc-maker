package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackSpeedPresets;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

final class PlaybackMenuScreen extends Screen {
    private static final String[] MODES = {"滚动播放", "正式播放", "轨道播放"};
    private final ImInt mode = new ImInt();
    private final ImDouble speed = new ImDouble();

    PlaybackMenuScreen() {
        super(Text.literal("播放"));
        syncFields();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.min(Math.max(420.0f, displayWidth * 0.42f), displayWidth - 24.0f);
            float height = Math.min(Math.max(250.0f, displayHeight * 0.42f), displayHeight - 24.0f);
            ImGui.setNextWindowPos((displayWidth - width) * 0.5f, (displayHeight - height) * 0.5f, ImGuiCond.Appearing);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Appearing);
            if (ImGui.begin("播放##playback-menu", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize)) {
                ImGui.text("播放方式");
                ImGui.setNextItemWidth(-1.0f);
                int previousMode = mode.get();
                if (ImGui.combo("##playback-mode", mode, MODES)) {
                    if (mode.get() != previousMode) saveMode();
                }
                ImGui.spacing();
                ImGui.text("播放倍速");
                ImGui.setNextItemWidth(-1.0f);
                double previousSpeed = speed.get();
                if (ImGui.sliderScalar("##playback-speed", imgui.flag.ImGuiDataType.Double, speed,
                        PlaybackSpeedPresets.MINIMUM, PlaybackSpeedPresets.MAXIMUM, "%.0f%%")) {
                    setSpeed(speed.get(), previousSpeed);
                }
                renderSpeedShortcuts();
                ImGui.spacing();
                ImGui.separator();
                if (ImGui.button("关闭##playback-close", -1.0f, 32.0f)) client.setScreen(null);
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
        }
    }

    private void syncFields() {
        var config = ClientChartAccess.config();
        mode.set("scroll".equals(config.playbackMode) ? 0 : "track".equals(config.playbackMode) ? 2 : 1);
        speed.set(PlaybackSpeedPresets.normalize(config.playbackPitchPercent));
    }

    private void saveMode() {
        String value = mode.get() == 0 ? "scroll" : mode.get() == 2 ? "track" : "formal";
        var config = ClientChartAccess.config();
        if (value.equals(config.playbackMode)) return;
        try {
            ClientChartAccess.editConfig(next -> next.playbackMode = value);
            ClientChartAccess.status("播放方式已保存");
        } catch (java.io.IOException exception) {
            syncFields();
            ClientChartAccess.status("播放方式保存失败");
        }
    }

    private void renderSpeedShortcuts() {
        float spacing = ImGui.getStyle().getItemSpacingX();
        float width = Math.max(1.0f, (ImGui.getContentRegionAvailX()
                - spacing * (PlaybackSpeedPresets.VALUES.size() - 1)) / PlaybackSpeedPresets.VALUES.size());
        for (int index = 0; index < PlaybackSpeedPresets.VALUES.size(); index++) {
            if (index > 0) ImGui.sameLine();
            double preset = PlaybackSpeedPresets.VALUES.get(index);
            String label = (int) preset + "%##playback-speed-preset-" + (int) preset;
            if (ImGui.button(label, width, 28.0f)) setSpeed(preset, speed.get());
        }
    }

    private void setSpeed(double requested, double previous) {
        double normalized = PlaybackSpeedPresets.normalize(requested);
        speed.set(normalized);
        if (Double.compare(previous, normalized) != 0) {
            RhythmcMakerClient.setPlaybackPitchPercent(normalized);
            speed.set(RhythmcMakerClient.getPlaybackPitchPercent());
        }
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    }
}
