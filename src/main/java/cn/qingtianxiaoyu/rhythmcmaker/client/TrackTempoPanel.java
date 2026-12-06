package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.BpmEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit;

import imgui.ImGui;
import imgui.type.ImDouble;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Maker shows beat 1 for the official beat-zero origin. */
final class TrackTempoPanel {
    private final ImDouble beat = new ImDouble(1), value = new ImDouble(120);
    private double selected = Double.NaN;

    void pick(double at, double bpm) {
        selected = at;
        beat.set(at + 1);
        value.set(bpm);
    }

    void draw(
            List<BpmEvent> points,
            boolean startOverride,
            double playhead,
            int divisions,
            boolean canApply,
            Consumer<ChartTempoEdit.Edit> submit) {
        ImGui.textColored(0xffa4ddde, "全谱 BPM");
        ImGui.textWrapped("BPM 改变每拍的时间，对所有轨道生效；轨道速度只改变音符流速。");
        if (points.isEmpty()) {
            ImGui.textDisabled("尚未收到服务端 BPM 表");
            return;
        }
        if (ImGui.smallButton("取播放头拍点")) pick(playhead, ChartTempoEdit.current(points, playhead));
        ImGui.text("生效拍（第 1 拍为起点）");
        ImGui.setNextItemWidth(Math.max(1, ImGui.getContentRegionAvailX()));
        ImGui.inputDouble("##tempo-beat", beat, 1d / divisions, 1, "%.8g");
        ImGui.text("BPM");
        ImGui.setNextItemWidth(Math.max(1, ImGui.getContentRegionAvailX()));
        ImGui.inputDouble("##tempo-value", value, 1, 10, "%.8g");
        double at = beat.get() - 1;
        boolean valid =
                Double.isFinite(at)
                        && at >= 0
                        && at <= 1_000_000
                        && Double.isFinite(value.get())
                        && value.get() > 0;
        double snapped = Math.round(at * divisions) / (double) divisions;
        boolean exists =
                points.stream()
                        .anyMatch(
                                p ->
                                        ChartTempoEdit.visible(p, startOverride)
                                                && Math.abs(p.beat - snapped) <= 1e-6);
        if (valid && Math.abs(snapped - at) > 1e-6)
            ImGui.textDisabled(String.format(Locale.ROOT, "吸附目标：第 %.8g 拍", snapped + 1));
        if (!canApply) ImGui.textWrapped("请先保存轨道草稿并等待同步，再修改全谱节奏。");
        ImGui.beginDisabled(!canApply || !valid || exists);
        if (ImGui.button("新增 BPM 点"))
            submit.accept(new ChartTempoEdit.Edit(ChartTempoEdit.Mode.ADD, at, value.get()));
        ImGui.endDisabled();
        if (ImGui.getContentRegionAvailX() > 230) ImGui.sameLine();
        ImGui.beginDisabled(!canApply || !valid);
        if (ImGui.button("覆盖 / 设置"))
            submit.accept(new ChartTempoEdit.Edit(ChartTempoEdit.Mode.SET, at, value.get()));
        ImGui.endDisabled();
        ImGui.textWrapped(
                "新增按网格吸附，保留后续内容的歌曲时间并换算拍位；覆盖已有点或删除点保留拍位、改变歌曲时间。可删除所有可见事件；首拍覆盖不会改写谱面的默认"
                    + " BPM。点击操作即保存。");
        ImGui.separator();
        if (points.size() == 1 && !startOverride) ImGui.textWrapped("尚无 BPM 事件，整曲使用谱面信息中的默认 BPM。");
        for (int i = 0; i < points.size(); i++) {
            var p = points.get(i);
            if (!ChartTempoEdit.visible(p, startOverride)) continue;
            ImGui.pushID(i);
            try {
                float w = Math.max(1, ImGui.getContentRegionAvailX() - 60);
                if (ImGui.selectable(
                        String.format(Locale.ROOT, "第 %.6g 拍 · %.6g BPM", p.beat + 1, p.bpm),
                        p.beat == selected,
                        0,
                        w,
                        0)) pick(p.beat, p.bpm);
                ImGui.sameLine();
                ImGui.beginDisabled(!canApply);
                if (ImGui.smallButton("删除"))
                    submit.accept(
                            new ChartTempoEdit.Edit(ChartTempoEdit.Mode.REMOVE, p.beat, p.bpm));
                ImGui.endDisabled();
            } finally {
                ImGui.popID();
            }
        }
    }
}
