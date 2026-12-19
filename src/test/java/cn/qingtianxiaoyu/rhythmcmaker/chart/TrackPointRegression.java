package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Track;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayoutFile;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackPoints;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel.*;

final class TrackPointRegression {
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > 1e-8 || !Double.isFinite(actual))
            throw new AssertionError(actual + " != " + expected);
    }

    private static void blocked(Runnable operation) {
        try { operation.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("expected rejected operation");
    }

    static void run() {
        var track = new Track(0);
        var model = new TrackPoints(track, 4);
        for (var ch : TrackEventChannel.values()) {
            var row = model.row(ch);
            check(row.size() == 1 && row.getFirst().fixed(), "one initial point " + ch);
            near(row.getFirst().out, ch.defaultValue());
            check(ch.events(track).isEmpty(), "opening must not rewrite empty lanes");
        }
        var origin = model.row(X_TRANSFORM).getFirst();
        origin.curve = 4;
        var end = model.insertion(X_TRANSFORM, 4, 4);
        end.in = end.out = 8;
        model.row(X_TRANSFORM).add(end);
        model.commit(X_TRANSFORM);
        var middle = model.insertion(X_TRANSFORM, 2, 4);
        near(middle.out, 2);
        check(middle.curve == 4, "inherit outgoing curve");
        model.row(X_TRANSFORM).add(middle);
        model.commit(X_TRANSFORM);
        var drag = model.new Drag(List.of(origin, middle));
        blocked(() -> origin.moveTo(2, 4));
        blocked(() -> drag.move(-2, 4, () -> { throw new AssertionError(); }));
        blocked(() -> drag.move(2, 4, () -> { throw new AssertionError(); }));
        near(middle.beat, 2);
        drag.move(1d/3, 3, () -> {});
        drag.move(0, 3, () -> {});
        check(middle.beat == 2 && middle.position.denominator() == 4, "no accumulated drag drift");
        drag.move(3, 4, () -> {});
        check(origin.fixed() && model.row(X_TRANSFORM).getLast() == middle, "crossing changes order but not lanes");
        var batch = TrackPoints.copyOf(List.of(end, middle, model.row(Y_SCALE).getFirst()));
        var other = new Track(1);
        var destination = new TrackPoints(other, 4);
        destination.paste(batch, 1, 4, () -> {});
        check(destination.row(Y_SCALE).size() == 2, "copy anchor as ordinary point");
        blocked(() -> destination.paste(batch, 2, 4, () -> { throw new AssertionError(); }));
        check(destination.row(Y_SCALE).size() == 2 && destination.row(X_TRANSFORM).size() == 3, "atomic paste");
        var moved = List.of(destination.row(Y_SCALE).getLast(), destination.row(X_TRANSFORM).getLast());
        var group = destination.new Drag(moved);
        group.move(.5, 4, () -> {});
        check(moved.getFirst().channel == Y_SCALE && moved.getLast().channel == X_TRANSFORM, "no channel reassignment");
        near(moved.getLast().beat - moved.getFirst().beat, 5);
        model.row(X_TRANSFORM).remove(end);
        model.commit(X_TRANSFORM);
        check(origin.curve == 4, "previous curve survives deletion");
        for (int curve = 0; curve <= 33; curve++) {
            origin.curve = curve;
            model.commit(X_TRANSFORM);
            var playback = TrackPlayback.prepare(track, List.of());
            for (double t : new double[]{0, .5, 2.5, 4.9, 5, 11})
                near(playback.poseAt(t).x(), TrackPoints.sample(model.row(X_TRANSFORM), t));
        }
        legacy();
        try { roundTrip(); } catch (IOException failure) { throw new AssertionError(failure); }
        System.out.println("TrackPointRegression passed");
    }

    private static void legacy() {
        var track = new Track(0);
        track.xRotateEvents.addAll(List.of(new NumEvent(1, 2, 4, 5, 1), new NumEvent(2, 3, 8, 9, 2),
                new NumEvent(4, 5, 10, 11, 3)));
        track.speedEvents.add(new NumEvent(1, 3, 2, 3, 0));
        track.zScaleEvents.addAll(List.of(new NumEvent(0, 3, 1, 4, 0), new NumEvent(2, 4, 6, 8, 0)));
        var original = ChartTrackRules.copy(track);
        var model = new TrackPoints(track, 4);
        check(model.locked(Z_SCALE), "protect overlapping lanes");
        check(model.row(X_ROTATE).size() == 6, "shared endpoint and gap");
        var jump = model.row(X_ROTATE).get(2);
        check(jump.jump && jump.in == 5 && jump.out == 8 && jump.curve == 2, "boundary jump");
        var playback = TrackPlayback.prepare(original, List.of());
        model.commit(X_ROTATE);
        model.commit(SPEED);
        ChartTrackRules.validate(track, original);
        check(track.zScaleEvents.size() == 2 && model.locked(Z_SCALE), "unrelated edit passes through");
        var edited = TrackPlayback.prepare(track, List.of());
        for (double beat : new double[]{0, .5, 1, 1.5, 2, 2.5, 3.5, 4, 4.5, 7}) {
            near(edited.poseAt(beat).rotationX(), playback.poseAt(beat).rotationX());
            near(edited.distanceAt(beat) - edited.distanceAt(0), playback.distanceAt(beat) - playback.distanceAt(0));
        }
        var unit = ChartTrackRules.copy(original);
        unit.unitSpeedInGaps = true;
        var unitModel = new TrackPoints(unit, 4);
        near(TrackPoints.sample(unitModel.row(SPEED), 5), 1);
        near(TrackPoints.sample(model.row(SPEED), 5), 0);
        var corrupted = ChartTrackRules.copy(track);
        corrupted.zScaleEvents.getLast().startValue += 1;
        blocked(() -> ChartTrackRules.validate(corrupted, original));
        model.convert(Z_SCALE, 4, () -> {});
        check(!model.locked(Z_SCALE), "explicit conversion");
        ChartTrackRules.validate(track);
        jump.setJump(false);
        near(jump.in, 8);
    }

    private static void roundTrip() throws IOException {
        var chart = new ChartManifest();
        chart.bpm = 120;
        var track = new Track(0);
        chart.tracks.add(track);
        var model = new TrackPoints(track, 8);
        var p = model.insertion(SPEED, 1.5, 12);
        p.out = 3; p.curve = 31; p.setJump(true);
        model.row(SPEED).add(p);
        model.commit(SPEED);
        var q = model.insertion(X_TRANSFORM, 1.23456789123, 8);
        q.out = q.in = 3; q.setJump(true);
        model.row(X_TRANSFORM).add(q);
        model.commit(X_TRANSFORM);
        var raw = Rhythmc3Exporter.trackJson(chart, track, 40);
        check(!raw.toString().contains("point") && !raw.toString().contains("curve"), "official segments only");
        var root = new JsonObject();
        var tracks = new JsonArray();
        tracks.add(raw); root.add("tracks", tracks); root.add("meta", new JsonObject());
        var layout = Files.createTempFile("maker-track-points-", ".json");
        try {
            EditorTrackLayoutFile.write(layout, chart, 40);
            var imported = new ChartManifest();
            ChartStorage.importRhythmc3Document(imported, root);
            var target = imported.tracks.getFirst();
            near(TrackPlayback.prepare(target, List.of()).distanceAt(8), 21);
            EditorTrackLayoutFile.restoreEffects(layout, imported);
            check(imported.speedEvents.getLast().endBeat == 1.5, "legacy speed mirror follows sidecar restore");
            var loaded = new TrackPoints(target, 4);
            var speed = loaded.row(SPEED).getLast();
            check(speed.jump && speed.position.denominator() == 12 && speed.curve == 31, "last curve, jump, fraction");
            near(TrackPlayback.prepare(target, List.of()).distanceAt(60), 177);
            var exact = loaded.row(X_TRANSFORM).getLast();
            check(exact.jump && exact.position == null && exact.beat == q.beat, "raw decimal and explicit equal jump");
            var stale = new ChartManifest();
            ChartStorage.importRhythmc3Document(stale, root);
            var external = stale.tracks.getFirst();
            external.xTransformEvents.getFirst().endValue = 77;
            EditorTrackLayoutFile.restoreEffects(layout, stale);
            near(external.xTransformEvents.getFirst().endValue, 77);
            check(external.xTransformEvents.getLast().pointDivision == null && external.speedEvents.getLast().pointDivision == 12,
                    "stale layout ignored per lane");
        } finally { Files.deleteIfExists(layout); }
    }
}
