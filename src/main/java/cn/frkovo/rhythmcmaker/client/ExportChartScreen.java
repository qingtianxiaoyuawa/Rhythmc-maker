package cn.frkovo.rhythmcmaker.client;

import cn.frkovo.rhythmcmaker.chart.ChartManifest;
import cn.frkovo.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.io.IOException;

final class ExportChartScreen extends Screen {
    private final ChartManifest chart;

    ExportChartScreen() {
        super(Text.literal("导出"));
        chart = ClientChartAccess.resolveActiveChart();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.min(Math.max(520.0f, displayWidth * 0.5f), displayWidth - 24.0f);
            float height = Math.min(Math.max(360.0f, displayHeight * 0.7f), displayHeight - 24.0f);
            ImGui.setNextWindowPos((displayWidth - width) * 0.5f, (displayHeight - height) * 0.5f, ImGuiCond.Appearing);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Appearing);
            if (ImGui.begin("导出##export-menu", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize)) {
                if (chart == null) {
                    ImGui.textColored(1.0f, 0.35f, 0.35f, 1.0f, "当前没有可导出的谱面");
                } else {
                    ImGui.beginChild("##export-info", 0.0f, -52.0f, true);
                    ImGui.textWrapped("除了注释，开场设置之外的谱面信息");
                    ImGui.separator();
                    readOnly("曲名", chart.title);
                    readOnly("曲师", chart.artist);
                    readOnly("谱师", chart.charter);
                    readOnly("难度", chart.difficulty + "    定数：" + number(chart.level));
                    readOnly("BPM", number(chart.bpm));
                    readOnly("偏移值", chart.offsetMillis + " ms");
                    readOnly("曲绘 / 3.0 icon", ClientChartAccess.itemName(chart.coverItemId));
                    ImGui.endChild();
                }
                if (chart != null && ImGui.button("确认导出##export-confirm", -1.0f, 34.0f)) runExport();
                if (ImGui.button("关闭##export-close", -1.0f, 30.0f)) client.setScreen(null);
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
        }
    }

    private static void readOnly(String label, String value) {
        ImGui.text(label);
        ImGui.sameLine(150.0f);
        ImGui.textWrapped(value == null || value.isBlank() ? "未设置" : value);
    }

    private void runExport() {
        MinecraftClient client = MinecraftClient.getInstance();
        try {
            ClientChartAccess.setActiveChart(chart);
            boolean exportWarnings = ClientChartAccess.hasRhythmc3ExportWarnings(chart);
            if (client.getServer() == null) throw new IOException("当前版本仅支持单人制谱器世界");
            client.getServer().execute(() -> {
                try {
                    java.nio.file.Path exportFolder = ClientChartAccess.exportRhythmc3(chart);
                    client.execute(() -> exportSucceeded(exportFolder, exportWarnings));
                } catch (IOException | RuntimeException exception) {
                    client.execute(() -> ClientChartAccess.status("导出失败，请查看 latest.log"));
                }
            });
        } catch (IOException exception) {
            ClientChartAccess.status("保存导出信息失败，请查看 latest.log");
        }
    }

    private void exportSucceeded(java.nio.file.Path exportFolder, boolean exportWarnings) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        MutableText message = Text.literal("导出成功").formatted(Formatting.YELLOW);
        message.append(Text.literal("【点击打开】").formatted(Formatting.GREEN, Formatting.UNDERLINE).styled(style -> style
                .withClickEvent(new ClickEvent.OpenFile(exportFolder.toAbsolutePath().normalize()))
                .withHoverEvent(new HoverEvent.ShowText(Text.literal("点击打开导出文件夹")))));
        if (exportWarnings) message.append(Text.literal("（已忽略 Maker 本地预览属性）").formatted(Formatting.YELLOW));
        client.player.sendMessage(message, false);
        client.setScreen(null);
    }

    private static String number(double value) {
        return value == Math.rint(value) ? Integer.toString((int) value) : Double.toString(value);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }
}
