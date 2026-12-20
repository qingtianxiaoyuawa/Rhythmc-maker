package cn.qingtianxiaoyu.rhythmcmaker.chart;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import java.util.List;

public final class RegionPatternRegression {
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    public static void main(String[] args) {
        var box = new Bounds(new Point(-1,65,-578), new Point(1,68,-3), 12, 48, 0, "test");
        var s = new Settings();
        s.target = new Point(0,67,-15);
        s.length = 4;
        for (var pattern : List.of(Pattern.HOLD_TAP, Pattern.HOLD_LOOK)) {
            s.pattern = pattern;
            int type = pattern == Pattern.HOLD_TAP ? 0 : 1;
            var notes = RegionGenerator.generate(s, box, 3);
            check(notes.size() == 15, pattern + " needs 3 pairs and 9 inner notes");
            for (int i = 0; i < 3; i++) {
                double start = 1 + 1.25 * i;
                var head = notes.get(i * 5);
                var tail = notes.get(i * 5 + 1);
                check(head.type == 2 && tail.type == 2 && head.holdGroup == 3 + i &&
                    head.holdGroup == tail.holdGroup && head.beat == start && tail.beat == start + 1,
                    "missing or shortened HOLD");
                for (int k = 1; k < 4; k++) {
                    var inner = notes.get(i * 5 + 1 + k);
                    check(inner.type == type && inner.x == 1 && inner.holdGroup < 0 &&
                        inner.beat == start + k * .25, "incorrect inner subdivision");
                }
            }
        }
        s.pattern = Pattern.GAP;
        var gap = RegionGenerator.generate(s, box, 0);
        check(gap.size() == 8 && gap.get(1).beat == 1.5, "gap must differ from continuous notes");
        s.pattern = Pattern.HOLD_TAP;
        s.division = 12;
        s.hold = 2.0 / 3;
        s.length = 1;
        var triplet = RegionGenerator.generate(s, box, 0);
        check(triplet.size() == 3 && triplet.getLast().beat < triplet.get(1).beat, "no tail duplicates");
        System.out.println("RegionPatternRegression OK");
    }
}
