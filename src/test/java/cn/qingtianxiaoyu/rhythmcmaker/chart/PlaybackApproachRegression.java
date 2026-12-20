package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;

import java.util.List;

public final class PlaybackApproachRegression {
    public static void main(String[] args) {
        officialDistances();
        appearanceWindow();
        changingDirection();
        entrancePreview();
    }

    private static void officialDistances() {
        var chart = new ChartManifest();
        chart.offsetMillis = 125;
        for (int bpm : new int[]{60, 120, 240}) {
            chart.bpm = bpm;
            var score = new PlaybackScore(chart, 1);
            near(score.travel(0, 0, bpm / 60.0), 20);
            near(score.travel(0, -1, 0), 1200.0 / bpm);
            near(score.secondsAt(bpm / 60.0), 1.125);
        }
        chart.bpms = List.of(new ChartManifest.BpmEvent(0, 120), new ChartManifest.BpmEvent(4, 240));
        var plain = new PlaybackScore(chart, 1);
        near(plain.position(0, 4), 40);
        near(plain.position(0, 8), 60);
        var track = new ChartManifest.Track(0);
        chart.tracks.add(track);
        track.speedEvents.add(new ChartManifest.NumEvent(0, 8, 1, 2, 0));
        var original = new PlaybackScore(chart, 1);
        var faster = new PlaybackScore(chart, 1.5);
        near(original.position(0, 4), 50);
        near(original.position(0, 8), 85);
        near(faster.position(0, 8), 127.5);
        near(faster.travel(0, 4, 8), 52.5);
        near(faster.secondsAt(8), original.secondsAt(8));
        near(faster.beatAt(3.125), 8);
        near(new PlaybackScore(chart, Double.NaN).position(0, 8), 85);
        var profile = PlaybackCoordinates.prepareDefaultTrack(chart);
        near(PlaybackCoordinates.distanceBetweenBeats(chart, profile, 4, 8, 1.5), 52.5);
        double worldZ = PlaybackCoordinates.worldZAtBeat(chart, profile, 6, 1.5);
        near(PlaybackCoordinates.beatAtWorldZ(chart, profile, worldZ, 1.5), 6);
    }

    private static void appearanceWindow() {
        var chart = new ChartManifest();
        chart.bpm = 120;
        var slow = new ChartManifest.Track(1);
        slow.speedEvents.add(new ChartManifest.NumEvent(0, 100, .5, .5, 0));
        slow.zScaleEvents.add(new ChartManifest.NumEvent(0, 100, 2, 2, 0));
        chart.tracks.add(slow);
        var score = new PlaybackScore(chart, .1);
        var head = note(1, 40);
        head.type = 2;
        var edge = note(1, 50);
        var shifted = note(1, 60);
        shifted.sourceZ = -3.0;
        var index = new PlaybackApproach(score, List.of(note(0, 35), head, edge, shifted, note(1, 80)));
        near(index.lastBeat(score, 0, false), 60);
        near(score.secondsAt(head.beat), 20);
        check(visible(score, head, 0), "slow HOLD beyond 15 seconds");
        check(!visible(score, edge, 0) && visible(score, edge, .01), "strict 25-block boundary");
        check(visible(score, shifted, 0), "source Z uses track scale but not player multiplier");
        check(score.playbackVisible(head, 0, 1) && !score.playbackVisible(head, 0, .99), "HOLD near");
        check(score.playbackVisible(edge, 0, 0) && !score.playbackVisible(edge, 0, -.01), "TAP near");
        edge.type = 3;
        check(score.playbackVisible(edge, 0, -2) && !score.playbackVisible(edge, 0, -2.01), "DODGE near");
        check(!score.playbackVisible(edge, score.secondsAt(edge.beat) + .221, 0), "expired");
    }

    private static void changingDirection() {
        var chart = new ChartManifest();
        chart.bpm = 60;
        var track = new ChartManifest.Track(0);
        chart.tracks.add(track);
        track.speedEvents.add(new ChartManifest.NumEvent(0, 4, 1, 1, 0));
        track.speedEvents.add(new ChartManifest.NumEvent(4, 7, -1, -1, 0));
        track.speedEvents.add(new ChartManifest.NumEvent(7, 50, 0, 0, 0));
        var score = new PlaybackScore(chart, 1);
        var later = note(0, 45);
        var index = new PlaybackApproach(score, List.of(note(0, 4), note(0, 7), later));
        near(index.lastBeat(score, 0, false), 45);
        check(visible(score, later, 0), "reverse then stop");
        near(score.travel(0, 7, 45), 0);
    }

    private static void entrancePreview() {
        var chart = new ChartManifest();
        chart.bpm = 120;
        var track = new ChartManifest.Track(0);
        chart.tracks.add(track);
        track.entrance = new ChartManifest.TrackEntrance();
        track.entrance.preset = "rise";
        var score = new PlaybackScore(chart, 1);
        var note = note(0, 5);
        var index = new PlaybackApproach(score, List.of(note));
        check(index.lastBeat(score, 2, false) < 5 && !visible(score, note, 2), "normal playback far");
        near(index.lastBeat(score, 2, true), 5);
        check(score.stageVisible(note, score.secondsAt(2), 30, 25), "stage entrance preview");
        check(!score.playbackVisible(note, 0, 20) && visible(score, note, 3), "entrance start");
    }

    private static ChartManifest.Note note(int track, double beat) {
        var n = new ChartManifest.Note();
        n.trackId = track;
        n.beat = beat;
        return n;
    }

    private static boolean visible(PlaybackScore score, ChartManifest.Note note, double beat) {
        return score.playbackVisible(note, score.secondsAt(beat), score.travel(note.trackId, beat, note.beat));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void near(double actual, double expected) {
        check(Math.abs(actual - expected) < 1e-7, actual + " != " + expected);
    }
}
