package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldFillPlanner;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldInterval;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime;
import java.util.List;

public final class CharterScoreRegression {
    public static void run() {
        ChartManifest chart = new ChartManifest();
        chart.offsetMillis = 125;
        chart.bpms = List.of(new ChartManifest.BpmEvent(0, 120), new ChartManifest.BpmEvent(2, 60));
        var t = new ChartManifest.Track(1);
        t.speedEvents.add(new ChartManifest.NumEvent(0, 4, 0, 4, 0));
        t.xTransformEvents.add(new ChartManifest.NumEvent(0, 4, 0, 4, 0));
        t.xTransformEvents.add(new ChartManifest.NumEvent(1, 5, 10, 14, 0));
        chart.tracks = List.of(t);
        var score = new PlaybackScore(chart, 1);
        near(score.secondsAt(3), 2.125);
        near(score.beatAt(2.125), 3);
        near(score.endSeconds(score.secondsAt(1), 2, 0), 2.125);
        near(score.endSeconds(score.secondsAt(1), 0, 1000), 1.625);
        // Speed = beat; from 0..2 the area is 1 second, from 2..4 another 6 seconds.
        near(score.position(1, 4), 140);
        near(score.travel(1, 4, 2), -120);
        near(score.position(1, 8), 140);
        near(score.track(1).poseAt(3).x(), 3);
        near(score.track(1).poseAt(4).x(), 13);
        var rotated = new TrackPlayback.Pose(0, 3, 0, 0, 0, 90, 0, 1, 1, 2).noteOffset(0, 0, 1, 5);
        if (Math.abs(rotated.x() - 10) > 1e-5 || Math.abs(rotated.z()) > 1e-5)
            throw new AssertionError("rotation must include travel, but Z scale only affects local Z");
        var a = new ChartManifest.Note(); a.type = 2; a.trackId = 1; a.beat = 0;
        var b = new ChartManifest.Note(); b.type = 2; b.trackId = 1; b.beat = 4;
        var fills = HoldFillPlanner.samples(new HoldInterval("hold", 1, 0, 0, 4, List.of(a,b)), score);
        near(fills.get(70).distance(), 70); // Midpoint of the geometry, not distance at beat 2.
        b.type = 0; b.beat = 3; b.time = 99; // persisted seconds are not authoritative
        double due = score.secondsAt(b.beat);
        var runtime = PlaybackRuntime.running(due - 0.05, 1_000_000_000L, 2,
                List.of(due), List.of(due), 1);
        var early = runtime.advance(1_000_000_000L, 8, 8);
        if (early.displaySeconds() <= due || !early.frame().effectIndexes().isEmpty()
                || !early.frame().noteIndexes().isEmpty() || !score.visible(b, early.sourceSeconds(),
                score.travel(1, score.beatAt(early.sourceSeconds()), b.beat), 25)) throw new AssertionError("render lead became judgment time");
        var hit = runtime.advance(1_026_000_000L, 8, 8).frame();
        if (!hit.effectIndexes().equals(List.of(0)) || !hit.noteIndexes().equals(List.of(0))) throw new AssertionError("same-beat effect and note split");
        if (score.visible(b, due + .221, 0, 25)) throw new AssertionError("stationary note outlived judgment window");
    }

    private static void near(double actual, double expected) {
        if (!(Math.abs(actual - expected) < 1e-8)) throw new AssertionError(actual + " != " + expected);
    }
}
