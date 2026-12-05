package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.ScrollJudgementNotes;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.util.IdentityHashMap;
import java.util.List;

public final class TrackPresentationRegression {
    public static void main(String[] args) throws Exception {
        var chart = new ChartManifest();
        chart.bpm = 120;
        var primary = new ChartManifest.Track(0);
        var selected = new ChartManifest.Track(3);
        chart.tracks.addAll(List.of(primary, selected));
        chart.editorActiveTrack = selected.id;
        for (int id : List.of(0, 3)) {
            chart.notes.add(note(id, 0, -1, 4));
            chart.notes.add(note(id, 2, 1, 8));
            chart.notes.add(note(id, 2, 1, 10));
            chart.notes.add(note(id, 2, 1, 12));
        }
        var boundaries = new IdentityHashMap<ChartManifest.Note, Boolean>();
        var scheduled = ScrollJudgementNotes.schedule(chart, false, boundaries);
        require(scheduled.stream().map(n -> n.beat).toList().equals(List.of(4d, 8d, 12d)) &&
                scheduled.stream().allMatch(n -> n.trackId == 3), "scroll must only play the active track's tap and Hold boundaries");
        require(boundaries.size() == 2 && boundaries.get(scheduled.get(1)) && !boundaries.get(scheduled.getLast()), "Hold start/end");
        require(ScrollJudgementNotes.schedule(chart, true, new IdentityHashMap<>()).size() == 6, "effect preview remains multi-track");

        var entrance = new ChartManifest.TrackEntrance();
        selected.entrance = entrance;
        var animated = chart.notes.get(5);
        for (String preset : NoteEntranceAnimation.PRESETS) {
            entrance.preset = preset;
            var definition = NoteEntranceAnimation.definition(entrance);
            NoteEntranceAnimation.validate(definition);
            require(NoteEntranceAnimation.sample(entrance, definition, animated, 3.99).hidden(), preset + " hidden before start");
            var midway = NoteEntranceAnimation.sample(entrance, definition, animated, 4.5);
            near(midway.position()[1], preset.equals("drop") ? .5 : preset.equals("rise") ? -.5 : 0);
            near(midway.rotation()[1], preset.equals("spin") ? 22.5 : 0);
            near(midway.scale()[0], switch (preset) { case "pop" -> 1.0876975; case "spin" -> .875; default -> .9; });
            require(NoteEntranceAnimation.sample(entrance, definition, animated, 5) == NoteEntranceAnimation.IDENTITY, "animation ended");
        }
        animated.animationDelayBeats = 20;
        var score = new PlaybackScore(chart, 1);
        require(score.entrance(animated, 6.99).hidden(), "clamped delay");
        require(!score.entrance(animated, 7).hidden(), "visible at clamped start");
        require(score.entrance(animated, 8) == NoteEntranceAnimation.IDENTITY, "animation cannot cross judgment");
        animated.animationDisabled = true;
        require(score.entrance(animated, 6.99) == NoteEntranceAnimation.IDENTITY, "per-note opt-out");
        require(ChartStorage.copyNote(animated).animationDisabled && NoteEditorDraft.snapshot(chart).notes.get(5).animationDelayBeats == 20,
                "draft/replica keeps overrides");

        var definitions = JsonParser.parseString("""
                {"noteAnimations":{"custom":{"positionOffset":[{"at":0,"value":[1,0,0],"easingType":0},
                    {"at":0.5,"value":[0.5,0,0],"easingType":5},{"at":1,"value":[0,0,0],"easingType":0}]}}}
                """).getAsJsonObject();
        NoteEntranceAnimation.readDefinitions(chart, definitions);
        entrance.preset = "custom";
        entrance.definition = chart.noteAnimations.get("custom");
        entrance.hideBeforeStart = false;
        entrance.lead = 3.5;
        entrance.duration = 1.25;
        var dir = Files.createTempDirectory("maker-entrance-");
        var file = dir.resolve("world.rmcc");
        try {
            Rhythmc3Exporter.writeChart(dir, chart, "");
            var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            var binding = json.getAsJsonArray("tracks").get(1).getAsJsonObject().getAsJsonObject("noteAnimation");
            require(binding.getAsJsonPrimitive("startOffsetBeats").isNumber(), "RMCC uses numeric beats");
            near(binding.get("startOffsetBeats").getAsDouble(), -3.5);
            var loaded = new ChartManifest();
            ChartStorage.importRhythmc3Document(loaded, json);
            var imported = loaded.tracks.get(1).entrance;
            require("custom".equals(imported.preset) && !imported.hideBeforeStart, "binding round trip");
            near(imported.duration, 1.25);
            var importedNote = loaded.notes.get(5);
            require(importedNote.animationDisabled && importedNote.animationDelayBeats == 20, "override round trip");
            importedNote.animationDisabled = false; importedNote.animationDelayBeats = 0;
            near(new PlaybackScore(loaded, 1).entrance(importedNote, 5.125).position()[0], .5);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
        System.out.println("TrackPresentationRegression passed");
    }

    private static ChartManifest.Note note(int track, int type, int hold, double beat) {
        var note = new ChartManifest.Note();
        note.id = track + "-" + beat; note.trackId = track; note.type = type; note.holdGroup = hold;
        note.beat = beat; note.y = type == 2 ? 65 : 66; note.z = -8 * beat;
        return note;
    }
    private static void near(double actual, double expected) { require(Math.abs(actual - expected) < 1e-8, actual + " != " + expected); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
