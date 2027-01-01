package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;
import cn.qingtianxiaoyu.rhythmcmaker.client.ClientChartAccess;
import cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;
import net.minecraft.client.MinecraftClient;

public final class SettingsImGuiView {
    private static final int PAGE_EDITOR = 0;
    private static final int PAGE_SOUND = 1;
    private static final int PAGE_DISPLAY = 2;
    private static final int PAGE_HELP = 3;
    private static final double MIN_AUTOSAVE = 0.05;
    private static final double MAX_AUTOSAVE = 86400.0;
    private static final double MIN_REFRESH = 0.05;
    private static final double MAX_REFRESH = 3600.0;
    private static final double MIN_SPEED = 0.1;
    private static final double MAX_SPEED = 5.0;
    private static final double MIN_MUSIC_VOLUME = 0.1;
    private static final double MAX_MUSIC_VOLUME = 2.0;
    private static final double MIN_NOTE_VOLUME = 0.1;
    private static final double MAX_NOTE_VOLUME = 5.0;
    private static final int MIN_BEAT_SCORE = 1;
    private static final int MAX_BEAT_SCORE = 32;

    private final Runnable closeAction;
    private final ImDouble autosave = new ImDouble();
    private final ImDouble refresh = new ImDouble();
    private final ImDouble speed = new ImDouble();
    private final ImInt beatScore = new ImInt();
    private final ImInt appearDistance = new ImInt();
    private final ImDouble musicVolume = new ImDouble();
    private final ImDouble noteVolume = new ImDouble();
    private final ImString lobbyContent;
    private final SettingsHelpPage help = new SettingsHelpPage();
    private int page = PAGE_EDITOR;

    public SettingsImGuiView(Runnable closeAction) {
        this.closeAction = closeAction;
        this.lobbyContent = new ImString(481);
        syncFields();
    }

    public void render(MinecraftClient client) {
        float displayWidth = ImGui.getIO().getDisplaySizeX();
        float displayHeight = ImGui.getIO().getDisplaySizeY();
        float width = Math.max(1.0f, Math.min(displayWidth - 24.0f, Math.max(420.0f, displayWidth * 0.86f)));
        float height = Math.max(1.0f, Math.min(displayHeight - 24.0f, Math.max(300.0f, displayHeight * 0.86f)));
        ImGui.setNextWindowPos((displayWidth - width) * 0.5f, (displayHeight - height) * 0.5f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, height, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSizeConstraints(Math.min(360.0f, width), Math.min(260.0f, height),
                Math.max(1.0f, displayWidth - 16.0f), Math.max(1.0f, displayHeight - 16.0f));
        if (ImGui.begin("设置##rhythmc-settings", ImGuiWindowFlags.NoCollapse)) {
            ImGuiRuntime.keepFloatingWindowVisible(displayWidth, displayHeight);
            ImGui.text("RhythMC Maker 设置");
            ImGui.separator();
            float availableWidth = ImGui.getContentRegionAvailX();
            float sidebarWidth = Math.min(190.0f, Math.max(140.0f, availableWidth * 0.25f));
            boolean narrow = availableWidth < 430.0f;
            if (narrow) {
                ImInt selected = new ImInt(page);
                ImGui.setNextItemWidth(-1.0f);
                if (ImGui.combo("##settings-page", selected, new String[]{"制谱器设置", "声音设置", "显示设置", "帮助"})) page = selected.get();
            }
            float contentHeight = Math.max(1.0f, ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing() - 8.0f);
            if (!narrow) {
                boolean sidebarVisible = ImGui.beginChild("settings-sidebar", sidebarWidth, contentHeight, true);
                if (sidebarVisible) {
                    sidebarButton("制谱器设置", PAGE_EDITOR);
                    sidebarButton("声音设置", PAGE_SOUND);
                    sidebarButton("显示设置", PAGE_DISPLAY);
                    sidebarButton("帮助", PAGE_HELP);
                }
                ImGui.endChild();
                ImGui.sameLine();
            }
            boolean contentVisible = ImGui.beginChild("settings-content", 0.0f, contentHeight, true);
            if (contentVisible) renderPage();
            ImGui.endChild();
            ImGui.separator();
            if (ImGui.button("关闭##settings-close")) closeAction.run();
        }
        ImGui.end();
    }

    private void sidebarButton(String label, int targetPage) {
        if (ImGuiRuntime.sidebarItem(label, page == targetPage)) page = targetPage;
    }

    private void renderPage() {
        if (page == PAGE_EDITOR) renderEditorPage();
        else if (page == PAGE_SOUND) renderSoundPage();
        else if (page == PAGE_DISPLAY) renderDisplayPage();
        else renderHelpPage();
    }

    private void renderEditorPage() {
        ImGui.text("制谱器设置");
        ImGui.separator();
        renderDouble("自动保存间隔 (s)", autosave, MIN_AUTOSAVE, MAX_AUTOSAVE, 10.0, "%.2f");
        renderDouble("谱面信息刷新间隔 (s)", refresh, MIN_REFRESH, MAX_REFRESH, 0.05, "%.2f");
        renderDouble("制谱器流速倍率", speed, MIN_SPEED, MAX_SPEED, 0.1, "%.2f");
        ImGui.textWrapped("1.00 按谱面原速显示。倍率只影响音符移动，不改变音乐和判定时间。");
        renderInteger("音符出现距离（格）", appearDistance, PlaybackScore.MIN_APPEAR_DISTANCE,
                PlaybackScore.MAX_APPEAR_DISTANCE, this::saveDistance);
        ImGui.textDisabled("10～50 格，默认 25 格。下次播放生效。");
        renderInteger("默认每 beat 分数", beatScore, MIN_BEAT_SCORE, MAX_BEAT_SCORE,
                value -> save(config -> config.defaultDivisionsPerBeat = value));
    }

    private void renderSoundPage() {
        ImGui.text("声音设置");
        ImGui.separator();
        renderDouble("音乐音量", musicVolume, MIN_MUSIC_VOLUME, MAX_MUSIC_VOLUME, 0.1, "%.2f");
        renderDouble("音符判定音量", noteVolume, MIN_NOTE_VOLUME, MAX_NOTE_VOLUME, 0.1, "%.2f");
        cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.soundControls(noteVolume.get());
    }

    private void renderDisplayPage() {
        ImGui.text("显示设置");
        ImGui.separator();
        cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.styleControls();
        ImGui.text("制谱器大厅正文内容");
        ImGui.setNextItemWidth(-1.0f);
        if (ImGui.inputTextMultiline("##lobby-content", lobbyContent, -1.0f, 120.0f, ImGuiInputTextFlags.CallbackResize)) {
            String value = RhythmcMakerConfig.limitSidebar(lobbyContent.get().replace("\r\n", "\n"));
            lobbyContent.set(value);
            save(config -> config.lobbySidebarContent = value);
        }
        ImGui.text("输入框支持换行，HUD 会按换行显示；文本不会自动折行。");
    }

    private void renderHelpPage() {
        help.render();
    }

    private void renderDouble(String label, ImDouble field, double minimum, double maximum, double step, String format) {
        ImGui.text(label);
        ImGui.setNextItemWidth(Math.max(1.0f, Math.min(190.0f, ImGui.getContentRegionAvailX() - 76.0f)));
        double previous = field.get();
        boolean changed = ImGui.inputDouble("##" + label, field, 0.0, 0.0, format);
        double value = Double.isNaN(field.get()) ? previous : Math.max(minimum, Math.min(maximum, field.get()));
        if (value != field.get()) {
            field.set(value);
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("-##minus-" + label)) {
            field.set(clamp(field.get() - step, minimum, maximum));
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("+##plus-" + label)) {
            field.set(clamp(field.get() + step, minimum, maximum));
            changed = true;
        }
        if (changed) applyDouble(label, field.get());
    }

    private void renderInteger(String label, ImInt field, int minimum, int maximum, java.util.function.IntConsumer apply) {
        ImGui.text(label);
        ImGui.setNextItemWidth(Math.max(1.0f, Math.min(190.0f, ImGui.getContentRegionAvailX() - 76.0f)));
        boolean changed = ImGui.inputInt("##" + label, field, 0, 0);
        int value = Math.max(minimum, Math.min(maximum, field.get()));
        if (value != field.get()) {
            field.set(value);
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("-##minus-" + label)) {
            field.set(Math.max(minimum, field.get() - 1));
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("+##plus-" + label)) {
            field.set(Math.min(maximum, field.get() + 1));
            changed = true;
        }
        if (changed) apply.accept(field.get());
    }

    private void saveDistance(int value) {
        var client = MinecraftClient.getInstance();
        ClientChartAccess.saveNoteDistance(value).whenCompleteAsync((ignored, error) -> {
            if (error != null && appearDistance.get() == value) appearDistance.set(ClientChartAccess.config().noteAppearDistance);
            ClientChartAccess.status(error == null ? "设置已保存" : "设置保存失败");
        }, client);
    }

    private void applyDouble(String label, double value) {
        save(config -> {
            if (label.startsWith("自动保存")) config.autosaveIntervalSeconds = value;
            else if (label.startsWith("谱面信息")) config.sidebarRefreshIntervalSeconds = value;
            else if (label.equals("制谱器流速倍率")) config.playerSpeed = value;
            else if (label.startsWith("音乐音量")) config.musicVolumeMultiplier = value;
            else if (label.startsWith("音符判定")) config.noteJudgementVolumeMultiplier = value;
        });
    }

    private void syncFields() {
        var config = ClientChartAccess.config();
        autosave.set(config.autosaveIntervalSeconds);
        refresh.set(config.sidebarRefreshIntervalSeconds);
        speed.set(config.playerSpeed);
        appearDistance.set(config.noteAppearDistance);
        beatScore.set(config.defaultDivisionsPerBeat);
        musicVolume.set(config.musicVolumeMultiplier);
        noteVolume.set(config.noteJudgementVolumeMultiplier);
        lobbyContent.set(config.lobbySidebarContent);
    }

    private void save(java.util.function.Consumer<RhythmcMakerConfig> change) {
        try {
            ClientChartAccess.editConfig(change);
            ClientChartAccess.status("设置已保存");
        } catch (Exception exception) {
            syncFields();
            ClientChartAccess.status("设置保存失败");
        }
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Double.isFinite(value) ? Math.max(minimum, Math.min(maximum, value)) : minimum;
    }
}
