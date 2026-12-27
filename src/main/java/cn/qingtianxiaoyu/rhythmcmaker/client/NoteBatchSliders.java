package cn.qingtianxiaoyu.rhythmcmaker.client;

import imgui.ImGui;
import imgui.flag.ImGuiDataType;
import imgui.flag.ImGuiSliderFlags;
import imgui.type.ImDouble;
import java.util.function.IntConsumer;

final class NoteBatchSliders {
    private static final String[] AXES = {"X", "Y", "Z"};
    private NoteBatchSliders() {}

    /** The release callback invalidates bounds. Defer it until all nine controls have finished drawing. */
    static void draw(double[][] bounds, ImDouble[] offsets, ImDouble[] factors, Runnable preview, IntConsumer release) {
        int released = -1;
        for (int i = 0; i < 9; i++) {
            if (i % 3 == 0) ImGui.textColored(0xFF66CCFF, i == 0 ? "相对位移（格）" : i == 3 ? "缩放（增加倍率）" : "旋转（增加角度）");
            String label = AXES[i % 3] + (i == 2 ? "（播放深度）" : "") + "##relative" + i;
            var value = i < 3 ? offsets[i] : factors[i - 3];
            int steps = i>=6 ? 1 : 10;
            double lo = Math.min(0, Math.ceil(bounds[i][0] * steps - 1e-8) / steps);
            double hi = Math.max(0, Math.floor(bounds[i][1] * steps + 1e-8) / steps);
            boolean changed, finished;
            ImGui.beginDisabled(hi <= lo);
            try {
                changed = ImGui.sliderScalar(label, ImGuiDataType.Double, value, lo, hi, i>=6 ? "%.0f°" : "%.1f", ImGuiSliderFlags.AlwaysClamp);
                finished = ImGui.isItemDeactivatedAfterEdit();
            } finally { ImGui.endDisabled(); }
            if (changed) { value.set(Math.rint(value.get() * steps) / steps); preview.run(); }
            if (finished) released = i;
        }
        if (released >= 0) release.accept(released);
    }
}
