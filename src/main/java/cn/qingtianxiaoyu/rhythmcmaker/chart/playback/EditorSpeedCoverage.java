package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Unit-rate gaps are generated for Maker-authored speed curves, not inserted into the editable
 * list.
 */
public final class EditorSpeedCoverage {
    private EditorSpeedCoverage() {}

    public static List<NumEvent> through(List<NumEvent> sorted, double endBeat) {
        List<NumEvent> result = new ArrayList<>();
        double covered = 0;
        for (var e : sorted) {
            if (e.startBeat > covered) result.add(new NumEvent(covered, e.startBeat, 1, 1, 0));
            result.add(e);
            covered = Math.max(covered, e.endBeat);
        }
        if (endBeat > covered) result.add(new NumEvent(covered, endBeat, 1, 1, 0));
        return result;
    }

    public static boolean changed(List<NumEvent> a, List<NumEvent> b) {
        if (a == null) a = List.of();
        if (b == null) b = List.of();
        if (a.size() != b.size()) return true;
        for (int i = 0; i < a.size(); i++) {
            var x = a.get(i);
            var y = b.get(i);
            if (x == null || y == null) {
                if (x != y) return true;
            } else if (x.startBeat != y.startBeat
                    || x.endBeat != y.endBeat
                    || x.startValue != y.startValue
                    || x.endValue != y.endValue
                    || x.easingType != y.easingType) return true;
        }
        return false;
    }
}
