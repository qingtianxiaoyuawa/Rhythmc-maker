package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldInterval;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteTargetIndex;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackNoteFootprint;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft;
import com.google.gson.JsonParser;
import java.util.List;

public final class TrackEditingRegression {
    public static void main(String[] args) {
        TrackPointRegression.run();
        var chart = new ChartManifest();
        chart.bpm = 120;
        var primary = new ChartManifest.Track(0);
        var second = new ChartManifest.Track(3);
        chart.tracks.addAll(List.of(primary, second));
        chart.editorActiveTrack = 3;
        chart.editorNextTrackId = 4;
        chart.speedEvents.add(new ChartManifest.SpeedEvent(0, 128, 2, 2, 0));
        var existing = note("existing", 0, -8, 1);
        var replacement = note("replacement", 3, -8, 1);
        var distant = note("distant", 3, -4096, 256);
        var fraction = note("fraction", 3, -16.25, 2);
        chart.notes.addAll(List.of(existing, replacement, distant, fraction));
        var picked = NoteTargetIndex.build(chart);
        require(picked.find(0, null, 0, 66, -8) == existing && picked.find(3, null, 0, 66, -8) == replacement, "shared XYZ must remain track-specific");
        require(picked.find(3, "existing", 0, 66, -8) == null, "hidden-track ID must not resolve");
        var footprint = new TrackNoteFootprint(chart);
        var near = new TrackNoteFootprint.ChunkCell(0, -1);
        var far = new TrackNoteFootprint.ChunkCell(0, -256);
        require(footprint.chunks(0, 3, false).equals(List.of(near, far)), "switch must include far and display-center chunks");
        require(footprint.notes(0, near).equals(List.of(existing)), "old blocks to clear");
        require(footprint.notes(3, near).equals(List.of(replacement, fraction)), "new notes in same chunk must be rematerialized");
        require(footprint.notes(3, far).equals(List.of(distant)), "far note not indexed");
        require(footprint.recoveryNotes(near).size() == 3, "recovery must clear footprints from both tracks");

        second.name = "第二轨道";
        second.entrance = new ChartManifest.TrackEntrance();
        second.xTransformEvents.add(new ChartManifest.NumEvent(2, 4, 0, 2, 0));
        second.xTransformEvents.add(new ChartManifest.NumEvent(4, 5, 2, 3, 0));
        second.yScaleEvents.add(new ChartManifest.NumEvent(3, 5, 1, 2, 0));
        ChartTrackRules.validate(second);
        var copy = ChartTrackRules.copy(second);
        copy.xTransformEvents.add(new ChartManifest.NumEvent(3, 6, 0, 7, 0));
        invalid(() -> ChartTrackRules.validate(copy));
        require(second.xTransformEvents.size() == 2, "copy mutated original track");
        copy.entrance.duration = 5;
        invalid(() -> ChartTrackRules.validate(copy));
        require(ChartTrackRules.entranceProgress(second.entrance, 8, 3) == 0
                && ChartTrackRules.entranceProgress(second.entrance, 8, 4.5) == .5
                && ChartTrackRules.entranceProgress(second.entrance, 8, 8) == 1, "entrance beat timing");
        var effect = JsonParser.parseString("{\"properties\":{\"track-ids\":[3]}}");
        require(ChartTrackRules.referenced(List.of(effect), 3) && !ChartTrackRules.referenced(List.of(effect), 0), "reference pin");
        var snapshot = NoteEditorDraft.snapshot(chart);
        require(ChartTrackRules.active(snapshot) == 3 && snapshot.editorNextTrackId == 4
                && ChartTrackRules.find(snapshot, 3).entrance != null && snapshot.notes.size() == 4, "snapshot lost track data");
        var score = new PlaybackScore(snapshot, 1);
        require(Math.abs(score.position(0, 4) - 80) < 1e-6 && Math.abs(score.position(3, 4) - 40) < 1e-6,
                "new track must have its own baseline speed rather than inheriting Track 0 events");
        for (int track : List.of(0, 3)) for (int beat : List.of(1, 4)) {
            var hold = note("hold-" + track + "-" + beat, track, -beat - 8, beat);
            hold.type = 2; hold.holdGroup = 15; chart.notes.add(hold);
        }
        require(HoldInterval.fromChart(chart).size() == 2, "overlapping Hold IDs across tracks must not merge");
        System.out.println("TrackEditingRegression passed");
    }

    private static ChartManifest.Note note(String id, int track, double z, double beat) {
        var note = new ChartManifest.Note();
        note.id = id; note.trackId = track; note.y = 66; note.z = z; note.beat = beat;
        return note;
    }

    private static void invalid(Runnable check) {
        try { check.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("invalid track accepted");
    }

    private static void require(boolean result, String reason) { if (!result) throw new AssertionError(reason); }
}
