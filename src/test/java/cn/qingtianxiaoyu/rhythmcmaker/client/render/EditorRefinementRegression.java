package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackEventBatch;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import java.util.List;
import java.util.Set;

public final class EditorRefinementRegression {
    public static void main(String[] args) {
        var first = event(1, 3);
        var last = event(5, 7);
        var occupied = List.of(first, last);
        require(ChartTrackRules.fits(occupied, null, 3, 5), "touching endpoints are legal");
        require(!ChartTrackRules.fits(occupied, null, 2, 5), "can't insert across an active event");
        require(!ChartTrackRules.fits(occupied, null, 1, 1), "can't insert a point at the same start");
        require(!ChartTrackRules.fits(occupied, null, 2, 2), "can't insert a point inside an event");
        require(ChartTrackRules.fits(occupied, first, 1, 5), "editing excludes the original event");
        require(!ChartTrackRules.fits(occupied, first, 1, 5.01), "resizing must stop before next event");
        require(!ChartTrackRules.fits(occupied, last, 7, 6), "inverted intervals are invalid");
        require(!ChartTrackRules.fits(occupied, null, 8, Double.NaN), "invalid beat is rejected");
        require(ChartTrackRules.validValue(20) && ChartTrackRules.validValue(-350), "exact values may exceed the sliders");
        require(!ChartTrackRules.validValue(Double.POSITIVE_INFINITY) && !ChartTrackRules.validValue(10_001),
                "exact inputs keep the finite data bounds");

        var track = new ChartManifest.Track(0);
        var y = event(1, 3);
        track.xTransformEvents.addAll(occupied);
        track.yTransformEvents.addAll(List.of(y, event(4, 5)));
        try {
            TrackEventBatch.plan(track, Set.of(first, y), 2, true);
            throw new AssertionError("second channel must reject the entire batch");
        } catch (IllegalArgumentException expected) {
            require(track.xTransformEvents.equals(occupied) && track.yTransformEvents.size() == 2,
                    "failure must not change earlier channels or selection");
        }
        var copy = TrackEventBatch.plan(track, Set.of(first), 2, true);
        require(track.xTransformEvents.size() == 2, "planning is read-only");
        copy.apply(track);
        require(track.xTransformEvents.size() == 3 && copy.selection().getFirst().startBeat == 3, "legal adjacent copy");
        var move = TrackEventBatch.plan(track, Set.of(y), 1, false);
        move.apply(track);
        require(track.yTransformEvents.getFirst().startBeat == 2 && y.startBeat == 1, "legal move leaves original untouched");
        ChartTrackRules.validate(track); // X and Y can overlap.

        for (int easing = 0; easing <= 33; easing++) {
            var value = event(0, 2);
            value.easingType = easing;
            track.xTransformEvents = List.of(value);
            var playback = TrackPlayback.prepare(track, List.of());
            for (int i = 0; i < 64; i++) {
                double t = i / 64.0;
                double graph = TrackPlayback.easingProgress(t, easing);
                close(playback.poseAt(2 * t).x(), value.startValue + (value.endValue - value.startValue) * graph);
            }
            close(playback.poseAt(2).x(), value.endValue);
        }
        close(TrackPlayback.easingProgress(.25, 0), .25);
        close(TrackPlayback.easingProgress(.5, 3), .5);
        require(TrackPlayback.easingProgress(.25, 22) < 0, "overshoot remains visible");

        crop(1116, 373, 1920, 1080); // Tall timeline: short, wide preview.
        crop(581, 692, 1920, 1080);  // Narrow center and smaller timeline.
        crop(1920, 1080, 1920, 1080);
        crop(2325, 740, 2880, 1620); // High DPI, physical dimensions.
        System.out.println("Track event placement, atomic batches, easing and aspect-preserving editor crop passed");
    }

    private static NumEvent event(double start, double end) { return new NumEvent(start, end, 20, 27, 0); }

    private static void crop(float width, float height, int sourceWidth, int sourceHeight) {
        var crop = PreviewCrop.cover(width, height, sourceWidth, sourceHeight);
        require(crop.minU() >= 0 && crop.minV() >= 0 && Math.min(crop.minU(), crop.minV()) == 0,
                "centered cover crops only one axis without empty regions");
        close(width / ((1 - 2 * crop.minU()) * sourceWidth), height / ((1 - 2 * crop.minV()) * sourceHeight));
    }

    private static void close(double a, double b) { require(Math.abs(a - b) < 1e-6, a + " != " + b); }
    private static void require(boolean passed, String message) { if (!passed) throw new AssertionError(message); }
}
