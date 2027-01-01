package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;

import imgui.ImGui;
import imgui.type.ImInt;
import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ExportOptions;
import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.GlyphMetrics;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.io.IOException;

final class ChartExportPage {
    private static final String EXPORT_PROGRESS = "chart-export";
    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger(ChartExportPage.class);
    private static boolean exportRunning;

    private static final String[] TIERS = {"安全", "标准（推荐）", "极限"};
    private static final String[] DETAILS = {
            "整理冗余事件、空轨道和未使用的动画，保留原始精度。",
            "在安全档基础上合并等价轨道和兼容的文本展示实体。",
            "进一步复用轨道、拟合曲线和量化坐标，可能产生细微视觉差异。"
    };
    private static final ImInt tier = new ImInt(1);
    private static final float[] position = {0.01f}, rotation = {0.5f}, scale = {0.5f};
    private static final int[] opacity = {2};
    private static boolean deduplicate, choosing, loaded;
    private static Path root;

    private ChartExportPage() {}

    private static Path pathSetting() {
        return cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths.root().resolve("export-directory.txt");
    }

    private static void remember(Path path) {
        root = path;
        choosing = false;
        try {
            Path file = pathSetting();
            if (path == null) Files.deleteIfExists(file);
            else {
                Files.createDirectories(file.getParent());
                cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths.write(file, path.toAbsolutePath().toString());
            }
        } catch (IOException failure) { ClientChartAccess.status("无法保存导出路径，本次仍可使用"); }
    }

    private static void settings() {
        ImGui.separator();
        ImGui.spacing();
        ImGui.text("导出优化");
        ImGui.setNextItemWidth(-1);
        ImGui.combo("##optimization", tier, TIERS);
        ImGui.textWrapped(DETAILS[tier.get()]);
        ImGui.spacing();
        if (ImGui.checkbox("移除相同音符", deduplicate)) deduplicate = !deduplicate;
        ImGui.textWrapped("仅处理游玩谱面，Maker 工程保留全部原始数据。");
        ImGui.spacing();
        if (ImGui.treeNode("高级设置")) {
            if (tier.get() != 2) ImGui.textDisabled("仅在极限档生效");
            ImGui.beginDisabled(tier.get() != 2);
            try {
                var labelSize = new imgui.ImVec2();
                ImGui.calcTextSize(labelSize, "不透明度误差");
                ImGui.pushItemWidth(Math.max(1, ImGui.getContentRegionAvailX() - labelSize.x - 16));
                ImGui.sliderFloat("位置误差", position, .001f, .1f, "%.3f 格");
                ImGui.sliderFloat("旋转误差", rotation, .1f, 5f, "%.1f°");
                ImGui.sliderFloat("缩放误差", scale, .1f, 5f, "%.1f%%");
                ImGui.sliderInt("不透明度误差", opacity, 1, 32, "%d / 255");
                ImGui.popItemWidth();
                if (ImGui.button("恢复默认误差")) {
                    position[0] = .01f;
                    rotation[0] = scale[0] = .5f;
                    opacity[0] = 2;
                }
            } finally { ImGui.endDisabled(); ImGui.treePop(); }
        }
        if (!loaded && MinecraftClient.getInstance() != null) {
            loaded = true;
            try {
                if (Files.isRegularFile(pathSetting())) {
                    Path configured = Path.of(Files.readString(pathSetting()));
                    if (configured.isAbsolute()) root = configured;
                }
            } catch (IOException | java.nio.file.InvalidPathException bad) { LOGGER.warn("Invalid export directory setting", bad); }
        }
        ImGui.spacing();
        ImGui.separator();
        ImGui.spacing();
        ImGui.text("导出路径");
        ImGui.textWrapped(root == null ? "当前工程的 exports 文件夹" : root.toString());
        if (ImGui.button("选择文件夹") && !choosing) {
            choosing = true;
            GenericFileChooser.chooseFolder("选择导出目录", root, ChartExportPage::remember, () -> choosing = false);
        }
        if (root != null) {
            if (ImGui.getContentRegionAvailX() >= 250) ImGui.sameLine();
            if (ImGui.button("恢复默认路径")) remember(null);
        }
        ImGui.spacing();
    }

    private static ExportOptions options() {
        return new ExportOptions(ExportOptions.Tier.values()[tier.get()],
                Math.round(position[0] * 1000) / 1000d, Math.round(rotation[0] * 10) / 10d,
                Math.round(scale[0] * 10) / 1000d, opacity[0], deduplicate);
    }

    static void render(ChartManifest summary, boolean pendingMetadata) {
        ImGui.text("导出谱面");
        ImGui.separator();
        if (summary == null) {
            ImGui.textColored(1.0f, 0.35f, 0.35f, 1.0f, "当前没有可导出的谱面");
            return;
        }
        ImGui.textWrapped("导出完成后，可在聊天栏打开导出目录。");
        ImGui.spacing();
        boolean wide = ImGui.getContentRegionAvailX() >= ImGui.getFontSize() * 34;
        if (wide && ImGui.beginTable("##export-layout", 2, imgui.flag.ImGuiTableFlags.PadOuterX)) {
            try {
                ImGui.tableNextColumn();
                summaryFields(summary);
                ImGui.tableNextColumn();
                exportControls(summary, pendingMetadata);
            } finally { ImGui.endTable(); }
        } else {
            if (ImGui.treeNode("谱面信息")) {
                try { summaryFields(summary); } finally { ImGui.treePop(); }
            }
            exportControls(summary, pendingMetadata);
        }
    }

    private static void summaryFields(ChartManifest summary) {
        ImGui.separator();
        ImGui.spacing();
        readOnly("曲名", summary.title);
        readOnly("曲师", summary.artist);
        readOnly("谱师", summary.charter);
        readOnly("难度", summary.difficulty);
        readOnly("定数", number(summary.level));
        readOnly("BPM", number(summary.bpm));
        readOnly("偏移值", summary.offsetMillis + " ms");
        readOnly("曲绘 / 3.0 icon", ClientChartAccess.itemName(summary.coverItemId));
        ImGui.spacing();
    }

    private static void exportControls(ChartManifest summary, boolean pendingMetadata) {
        ImGui.beginDisabled(exportRunning || pendingMetadata || choosing);
        try {
            settings();
            ImGui.spacing();
            String label = exportRunning ? "正在导出…" : pendingMetadata ? "等待谱面信息保存…" : "确认导出";
            if (ImGui.button(
                    label + "##export-confirm",
                    Math.max(1.0f, ImGui.getContentRegionAvailX()),
                    34.0f)) runExport(summary.id);
        } finally {
            ImGui.endDisabled();
        }
    }

    private static void readOnly(String label, String value) {
        ImGui.textDisabled(label);
        ImGui.textWrapped(value == null || value.isBlank() ? "未设置" : value);
        ImGui.spacing();
    }

    private static void runExport(String chartId) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (exportRunning || client.player == null) return;
        HudEventOverlay overlay = HudEventOverlay.getInstance();
        if (client.getServer() == null) {
            overlay.showToast("导出失败", "当前版本仅支持单人制谱器世界");
            return;
        }
        var connection = client.getNetworkHandler();
        overlay.updateTrackedProgress(EXPORT_PROGRESS, "正在导出谱面", "准备导出", 0);
        exportRunning = true;
        try {
            GlyphMetrics.set(text -> client.submit(() -> client.textRenderer.getWidth(text))
                    .completeOnTimeout(-1, 2, java.util.concurrent.TimeUnit.SECONDS).join());
            ClientChartAccess.exportRhythmc3Async(
                            chartId, options(), root,
                            (detail, percent) ->
                                    client.execute(
                                            () -> {
                                                if (client.getNetworkHandler() == connection)
                                                    overlay.updateTrackedProgress(
                                                            EXPORT_PROGRESS,
                                                            "正在导出谱面",
                                                            detail,
                                                            percent);
                                            }))
                    .whenComplete(
                            (result, failure) ->
                                    client.execute(
                                            () -> {
                                                exportRunning = false;
                                                if (failure != null)
                                                    LOGGER.warn(
                                                            "Chart export failed for {}",
                                                            chartId,
                                                            failure);
                                                if (client.getNetworkHandler() != connection)
                                                    return;
                                                if (failure == null) {
                                                    overlay.finishTrackedProgress(
                                                            EXPORT_PROGRESS,
                                                            "导出成功",
                                                            "可在聊天栏点击打开导出目录",
                                                            true);
                                                    if (!result.changes().isBlank()) ClientChartAccess.status(result.changes());
                                                    exportSucceeded(
                                                            result.folder(),
                                                            result.ignoredPreviewProperties());
                                                } else {
                                                    overlay.finishTrackedProgress(
                                                            EXPORT_PROGRESS,
                                                            "导出失败",
                                                            "请查看 latest.log",
                                                            false);
                                                    ClientChartAccess.status("导出失败，请查看 latest.log");
                                                }
                                            }));
        } catch (IOException | RuntimeException failure) {
            exportRunning = false;
            LOGGER.warn("Chart export failed for {}", chartId, failure);
            overlay.finishTrackedProgress(EXPORT_PROGRESS, "导出失败", "请查看 latest.log", false);
        }
    }

    private static void exportSucceeded(java.nio.file.Path exportFolder, boolean exportWarnings) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        MutableText message = Text.literal("导出成功").formatted(Formatting.YELLOW);
        message.append(
                Text.literal("【点击打开】")
                        .formatted(Formatting.GREEN, Formatting.UNDERLINE)
                        .styled(
                                style ->
                                        style.withClickEvent(
                                                        new ClickEvent.OpenFile(
                                                                exportFolder
                                                                        .toAbsolutePath()
                                                                        .normalize()))
                                                .withHoverEvent(
                                                        new HoverEvent.ShowText(
                                                                Text.literal("点击打开导出文件夹")))));
        if (exportWarnings)
            message.append(Text.literal("（已忽略 Maker 本地预览属性）").formatted(Formatting.YELLOW));
        client.player.sendMessage(message, false);
    }

    private static String number(double value) {
        return value == Math.rint(value) ? Integer.toString((int) value) : Double.toString(value);
    }
}
