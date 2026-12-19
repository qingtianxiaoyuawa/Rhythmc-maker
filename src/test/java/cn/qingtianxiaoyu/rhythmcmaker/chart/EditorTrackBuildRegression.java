package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackBuildPolicy;

public final class EditorTrackBuildRegression {
    public static void main(String[] args) {
        verifyHoldRefresh();
        require(EditorTrackBuildPolicy.estimatedSeconds(30_000, 20.0) <= 5.0, "30k column work quota too small");
        int largeTrackColumns = 150_000;
        double seconds = EditorTrackBuildPolicy.estimatedSeconds(largeTrackColumns, 20.0);
        require(seconds <= 30.0, "large editor track generation exceeds 30 seconds: " + seconds);
        require(EditorTrackBuildPolicy.columnsPerTick(8_000) <= 128, "small tracks should keep a bounded per-tick budget");
        require(EditorTrackBuildPolicy.rebuildProgress(0, 100) == 0, "track rebuild should start at zero");
        require(EditorTrackBuildPolicy.rebuildProgress(100, 100) == 90, "world column rebuild must use first 90 percent");
        require(EditorTrackBuildPolicy.displayRefreshProgress(0, 100) == 90, "display refresh should follow world rebuild");
        require(EditorTrackBuildPolicy.displayRefreshProgress(100, 100) == 99, "refresh completes at 99 before final task completion");
        System.out.println("EditorTrackBuildRegression passed: " + seconds + " seconds");
    }

    private static void verifyHoldRefresh() {
        class CountedNotes extends java.util.ArrayList<ChartManifest.Note> {
            int passes;
            @Override public java.util.Spliterator<ChartManifest.Note> spliterator() { passes++; return super.spliterator(); }
            @Override public java.util.Iterator<ChartManifest.Note> iterator() { passes++; return super.iterator(); }
        }
        var notes = new CountedNotes();
        var chart = new ChartManifest();
        chart.bpm = 120;
        chart.notes = notes;
        for (int track = 0; track < 2; track++) for (int group = 0; group < 160; group++) {
            for (int end = 1; end >= 0; end--) {
                var n = new ChartManifest.Note();
                n.id = track + ":" + group + ":" + end;
                n.type = 2; n.trackId = track; n.holdGroup = group;
                n.z = -group * 4 - end * 3; n.beat = group + end * .75;
                notes.add(n);
            }
        }
        var model = cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel.getInstance();
        model.reconcile(chart);
        require(notes.passes <= 3, "Hold refresh rescanned full chart " + notes.passes + " times");
        require(chart.notes.size() == 1280 && chart.notes.get(640).visualOnly, "Hold fills missing");
        require(chart.notes.get(0).holdRole.name().equals("TAIL") && chart.notes.get(1).holdRole.name().equals("HEAD"),
                "out-of-order endpoints");
        var ids = chart.notes.stream().map(n -> n.id).toList();
        model.reconcile(chart);
        require(ids.equals(chart.notes.stream().map(n -> n.id).toList()), "Hold order or ID drift");
        require(chart.notes.get(960).trackId == 1, "same group number mixed across tracks");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
