package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit.Edit;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit.Mode;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;

import com.google.gson.*;

import java.nio.file.*;
import java.util.*;

public final class TrackTempoRegression {
    static void near(double got, double want, String what) {
        if (Math.abs(got - want) > 1e-8 || !Double.isFinite(got))
            throw new AssertionError(what + ": got " + got + ", expected " + want);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static void invalid(Runnable r) {
        try {
            r.run();
            throw new AssertionError("invalid edit succeeded");
        } catch (IllegalArgumentException expected) {
        }
    }

    public static void main(String[] args) throws Exception {
        var c = new ChartManifest();
        c.bpm = 120;
        var t =
                new Gson()
                        .fromJson("{\"id\":1,\"unitSpeedInGaps\":true}", ChartManifest.Track.class);
        t.speedEvents.add(new ChartManifest.NumEvent(2, 4, 2, 2, 0));
        c.tracks = List.of(t);
        var score = new PlaybackScore(c, 1);
        near(score.travel(1, 2, 4), 40, "authored speed");
        near(score.travel(1, 4, 5), 10, "speed after the editor event");
        near(score.travel(1, 0, 2), 20, "initial gap");
        t.speedEvents.add(new ChartManifest.NumEvent(6, 7, 0, 0, 0));
        c.bpms.add(new ChartManifest.BpmEvent(0, 120));
        c.bpms.add(new ChartManifest.BpmEvent(5, 60));
        score = new PlaybackScore(c, 1);
        near(score.travel(1, 4, 6), 30, "multi-BPM gap");
        near(score.travel(1, 6, 7), 0, "explicit stop");
        near(score.travel(1, 7, 8), 20, "stop released to 1x");
        var official = Rhythmc3Exporter.trackJson(c, t, 12);
        var speeds = official.getAsJsonArray("speedEvents");
        check(
                speeds.size() == 5 && t.speedEvents.size() == 2,
                "export gap fill mutated editor list");
        var imported = new ChartManifest();
        imported.bpm = c.bpm;
        imported.bpms = c.bpms;
        ChartStorage.importRhythmc3Track(imported, ChartTiming.prepare(imported), official);
        var officialScore = new PlaybackScore(imported, 1);
        for (double beat = 0; beat <= 12; beat += .25)
            near(
                    officialScore.travel(1, 0, beat),
                    score.travel(1, 0, beat),
                    "official speed round trip");
        c = new ChartManifest();
        c.bpm = 120;
        c.offsetMillis = 250;
        c.durationSeconds = 30;
        c.difficulty = "world";
        c.divisionsPerBeat = 4;
        c.bpms.add(new ChartManifest.BpmEvent(0, 120));
        c.bpms.add(new ChartManifest.BpmEvent(16, 60));
        c.tracks.add(new ChartManifest.Track(0));
        c.tracks.add(new ChartManifest.Track(3));
        c.tracks.get(1).xTransformEvents.add(new ChartManifest.NumEvent(4, 12, 0, 5, 0));
        c.tracks.get(0).speedEvents.add(new ChartManifest.NumEvent(6, 12, 2, 2, 0));
        c.speedEvents.add(new ChartManifest.SpeedEvent(6, 12, 2, 2, 0));
        for (int i = 0; i < 3; i++) {
            var n = new ChartManifest.Note();
            n.id = "n" + i;
            n.trackId = i == 0 ? 0 : 3;
            n.beat = new double[] {4, 12, 18}[i];
            n.z = -3.5 - n.beat * 4;
            n.y = 66;
            n.animationDelayBeats = .25;
            c.notes.add(n);
        }
        var legacy =
                EffectClips.event(
                        "TIME",
                        6,
                        JsonParser.parseString("{\"time\":1000,\"durationBeats\":8}")
                                .getAsJsonObject());
        c.effects.add(legacy);
        var text =
                EffectClips.event(
                        "TEXT_DISPLAY",
                        6,
                        EffectParameterCodec.getInstance().createDefaults("TEXT_DISPLAY"));
        EffectClips.initialize(text, c, List.of());
        text.addProperty("span", 6);
        text.getAsJsonArray("frames")
                .add(
                        JsonParser.parseString(
                                "{\"channel\":\"text\",\"at\":4,\"curve\":\"step\",\"value\":\"lyric\"}"));
        EffectClips.save(c, true, List.of(text), new EffectEditorLayout());
        var previous = ChartTiming.prepare(c);
        {
            var marker=new ChartManifest();
            marker.bpm=120;marker.selectedStartBeat=6;marker.durationSeconds=40;
            var faster=ChartTempoEdit.replace(marker,List.of(new ChartManifest.BpmEvent(0,137)));
            near(ChartTiming.prepare(faster).beatToSeconds(faster.playbackStart(faster.selectedStartBeat)),2.5,"sub-beat playback marker");
            var again=ChartTempoEdit.replace(faster,List.of(new ChartManifest.BpmEvent(0,120)));
            near(again.playbackStart(again.selectedStartBeat),5,"no cumulative start rounding");
        }
        String untouched = new Gson().toJson(c);
        {
        var global = ChartTempoEdit.replace(c,List.of(new ChartManifest.BpmEvent(0,240),new ChartManifest.BpmEvent(16,60)));
        near(global.bpm,240,"base synchronized");
        near(global.bpms.getLast().beat,16,"fixed tempo anchor");
        var after = ChartTiming.prepare(global);
        for(int i=0;i<c.notes.size();i++)near(after.beatToSeconds(global.notes.get(i).beat),
                previous.beatToSeconds(c.notes.get(i).beat),"preserve note seconds");
        near(after.beatToSeconds(global.tracks.get(1).xTransformEvents.getFirst().endBeat),6,"transform end");
        var scene=EffectClips.read(global,true).getFirst();
        near(after.beatToSeconds(EffectClips.number(scene,"beat",0)+scene.getAsJsonArray("frames").get(0).getAsJsonObject().get("at").getAsDouble()),5,"2.0 key time");
        invalid(()->ChartTempoEdit.replace(global,List.of(new ChartManifest.BpmEvent(4,120))));
        }
        var next = ChartTempoEdit.plan(c, new Edit(Mode.ADD, 8.05, 240));
        check(untouched.equals(new Gson().toJson(c)), "BPM plan changed source");
        near(next.bpms.get(1).beat, 8, "snap");
        near(next.bpms.get(2).beat, 24, "later tempo moved");
        near(next.notes.get(1).beat, 16, "all-track note rebeat");
        near(next.notes.get(2).beat, 26, "after next BPM");
        near(next.notes.get(1).z, -67.0, "editor location");
        near(next.notes.get(2).animationDelayBeats, .25, "relative entrance changed");
        var actual = ChartTiming.prepare(next);
        for (int i = 0; i < 3; i++)
            near(
                    previous.beatToSeconds(c.notes.get(i).beat),
                    actual.beatToSeconds(next.notes.get(i).beat),
                    "source seconds");
        near(next.tracks.get(1).xTransformEvents.getFirst().endBeat, 16, "track endpoint");
        near(next.speedEvents.getFirst().endBeat, 16, "primary speed mirror");
        near(
                next.effects
                        .getFirst()
                        .getAsJsonObject("properties")
                        .get("durationBeats")
                        .getAsDouble(),
                14,
                "effect duration across insertion");
        var d = EffectClips.read(next, true).getFirst();
        near(EffectClips.span(d), 10, "2.0 strip end");
        near(
                d.getAsJsonArray("frames").get(0).getAsJsonObject().get("at").getAsDouble(),
                6,
                "2.0 relative key");
        check(EffectClips.read(next, false).size() == 1, "2.0 ownership leaked");
        var changed = ChartTempoEdit.plan(next, new Edit(Mode.SET, 8, 90));
        near(changed.notes.get(1).beat, 16, "overwrite moved note");
        near(changed.notes.get(1).time, 4 + 8 * 60d / 90, "overwrite stale seconds");
        var deleted = ChartTempoEdit.plan(changed, new Edit(Mode.REMOVE, 8, 0));
        near(deleted.notes.get(1).beat, 16, "delete moved note");
        check(deleted.bpms.size() == 2, "delete point");
        var only = ChartTempoEdit.plan(deleted, new Edit(Mode.REMOVE, 24, 0));
        near(ChartTiming.prepare(only).secondsToBeat(0), 0, "hidden time origin");
        near(only.bpm, 120, "metadata base preserved");
        check(
                ChartTempoEdit.points(only).stream()
                        .noneMatch(p -> ChartTempoEdit.visible(p, only.editorBpmAtStart)),
                "default leaked to visible list");
        invalid(() -> ChartTempoEdit.plan(only, new Edit(Mode.REMOVE, 0, 0)));
        var overridden = ChartTempoEdit.plan(only, new Edit(Mode.ADD, 0, 150));
        check(
                overridden.editorBpmAtStart
                        && overridden.bpm == 120
                        && overridden.bpms.getFirst().bpm == 150
                        && overridden.bpms.size() == 1,
                "explicit first-beat override");
        var reverted = ChartTempoEdit.plan(overridden, new Edit(Mode.REMOVE, 0, 0));
        check(
                !reverted.editorBpmAtStart && reverted.bpms.getFirst().bpm == 120,
                "hidden default not restored");
        var src = c;
        invalid(() -> ChartTempoEdit.plan(src, new Edit(Mode.ADD, 16, 150)));
        invalid(() -> ChartTempoEdit.plan(src, new Edit(Mode.SET, -1, 150)));
        invalid(() -> ChartTempoEdit.plan(src, new Edit(Mode.ADD, 9, Double.NaN)));
        invalid(() -> ChartTempoEdit.plan(src, new Edit(Mode.ADD, 9, 0)));
        Path dir = Files.createTempDirectory("maker-tempo-export-");
        Path file = dir.resolve("world.rmcc");
        try {
            Rhythmc3Exporter.writeChart(dir, next, "");
            var raw = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            check(
                    raw.getAsJsonObject("meta").getAsJsonArray("bpms").size() == 3
                            && !raw.getAsJsonArray("tracks").get(0).getAsJsonObject().has("bpms"),
                    "BPM must be global");
            var reload = new ChartManifest();
            ChartStorage.importRhythmc3Document(reload, raw);
            near(
                    ChartTiming.prepare(reload).beatToSeconds(26),
                    previous.beatToSeconds(18),
                    "RMCC tempo import/export");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
        var combo = overridden;
        var speedTrack = combo.tracks.get(1);
        speedTrack.unitSpeedInGaps = true;
        speedTrack.speedEvents =
                new ArrayList<>(
                        List.of(
                                new ChartManifest.NumEvent(2, 4, 0, 2, 0),
                                new ChartManifest.NumEvent(7, 8, 1, 1, 0)));
        var temp = Files.createTempDirectory("maker-hidden-origin-");
        var rmcc = temp.resolve("world.rmcc");
        var layout = temp.resolve("layout.json");
        try {
            Rhythmc3Exporter.writeChart(temp, combo, "");
            var raw = JsonParser.parseString(Files.readString(rmcc)).getAsJsonObject();
            var global = raw.getAsJsonObject("meta").getAsJsonArray("bpms");
            check(
                    global.size() == 1
                            && global.get(0).getAsJsonObject().get("bpm").getAsDouble() == 150,
                    "official beat zero must not be duplicated");
            var loaded = new ChartManifest();
            ChartStorage.importRhythmc3Document(loaded, raw);
            check(
                    !loaded.editorBpmAtStart && loaded.bpm == 150,
                    "bare official chart has no separate hidden override");
            cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayoutFile.write(
                    layout, combo, Rhythmc3Exporter.exportEndBeat(combo));
            cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayoutFile.restoreEffects(
                    layout, loaded);
            check(
                    loaded.editorBpmAtStart
                            && loaded.bpm == 120
                            && loaded.bpms.getFirst().bpm == 150,
                    "layout lost hidden baseline");
            check(
                    loaded.tracks.get(1).unitSpeedInGaps
                            && loaded.tracks.get(1).speedEvents.size() == 2,
                    "generated one-times should not become editable bars");
            var clear = ChartTempoEdit.plan(loaded, new Edit(Mode.REMOVE, 0, 0));
            near(
                    ChartTempoEdit.current(ChartTempoEdit.points(clear), 12),
                    120,
                    "switch/deletion returns to metadata tempo");
            var external = new ChartManifest();
            ChartStorage.importRhythmc3Document(external, raw);
            external.bpms.getFirst().bpm = 99;
            external.bpm = 99;
            external.tracks.get(1).speedEvents.getFirst().startValue = 3;
            cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayoutFile.restoreEffects(
                    layout, external);
            check(
                    !external.editorBpmAtStart
                            && external.bpm == 99
                            && !external.tracks.get(1).unitSpeedInGaps,
                    "stale layout overwrote external tempo/speed");
            var disk = temp.resolve("chart.rmcc");
            var meta = temp.resolve("manifests.json");
            try {
                Files.writeString(disk, ChartStorage.serializeChartDocument(combo));
                Files.writeString(meta, "{}");
                var local = ChartStorage.readChartDirectory(temp);
                check(
                        local.bpm == 120
                                && local.editorBpmAtStart
                                && local.bpms.getFirst().bpm == 150,
                        "local hidden default persistence");
            } finally {
                Files.deleteIfExists(disk);
                Files.deleteIfExists(meta);
            }
        } finally {
            Files.deleteIfExists(layout);
            Files.deleteIfExists(rmcc);
            Files.deleteIfExists(temp);
        }
        cn.qingtianxiaoyu.rhythmcmaker.client.TrackTempoPanelProbe.run();
        System.out.println(
                "Edited speed gap/tail 1x, explicit 0x and native export; global tempo"
                    + " add/set/delete, seconds preservation, all-track retime and 2.0 ownership"
                    + " passed");
    }
}
