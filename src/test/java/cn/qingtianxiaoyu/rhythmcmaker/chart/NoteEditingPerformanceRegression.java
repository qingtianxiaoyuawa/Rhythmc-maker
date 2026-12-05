package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditingSnapshot;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteTargetIndex;

import java.util.UUID;

public final class NoteEditingPerformanceRegression {
    private static final int NOTE_COUNT = 155_145;
    private static final long MAX_INDEX_BUILD_NANOS = 1_500_000_000L;
    private static final long MAX_RESOLVE_NANOS = 250_000_000L;
    private static final long MAX_SINGLE_NOTE_EDIT_NANOS = 250_000_000L;

    public static void main(String[] args) {
        ChartManifest chart = largeChart();
        java.util.List<ChartManifest.Note> originalNotes = chart.notes;
        java.util.List<ChartManifest.Track> originalTracks = chart.tracks;
        java.util.List<com.google.gson.JsonObject> originalEffects = chart.effects;
        ChartManifest metadata = new ChartManifest();
        metadata.title = "Updated large chart";
        metadata.comments = java.util.List.of("[WARN] metadata-only edit");
        ChartStorage.applyMetadata(metadata, chart);
        require("Updated large chart".equals(chart.title) && chart.comments.size() == 1,
                "metadata-only update was not applied");
        require(chart.notes == originalNotes && chart.tracks == originalTracks && chart.effects == originalEffects,
                "metadata-only update replaced large chart content");
        long buildStarted = System.nanoTime();
        NoteTargetIndex index = NoteTargetIndex.build(chart);
        long buildElapsed = System.nanoTime() - buildStarted;
        NoteEditingSnapshot.Target byBlock = NoteEditingSnapshot.resolve(chart, index, null, 1, 66, 2);
        String latestNoteId = chart.notes.get(NOTE_COUNT - 1).id;
        long resolveStarted = System.nanoTime();
        NoteEditingSnapshot.Target byId = null;
        for (int iteration = 0; iteration < 100; iteration++) {
            byId = NoteEditingSnapshot.resolve(chart, index, latestNoteId, 0, 0, 0);
        }
        long resolveElapsed = System.nanoTime() - resolveStarted;

        require(byBlock != null && byBlock.note().id.equals("block-target"), "block note target was not resolved");
        require(byId != null && byId.note().id.equals(latestNoteId), "latest modified display note was not resolved");
        require(byBlock.chart().notes.size() < NOTE_COUNT / 10, "note editor copied the full chart");

        ChartManifest.Note latest = chart.notes.get(NOTE_COUNT - 1);
        latest.x = -2;
        latest.scaleY = 1.4;
        NoteEditingSnapshot.Target modified = NoteEditingSnapshot.resolve(chart, index, latestNoteId, 0, 0, 0);
        require(modified != null && modified.note().x == -2 && modified.note().scaleY == 1.4,
                "modified display note was not resolved from the live index");
        ChartManifest.Note added = new ChartManifest.Note();
        added.id = "newly-placed";
        added.type = 1;
        added.trackId = 0;
        added.x = 2;
        added.y = 67;
        added.z = 42;
        added.beat = 10.5;
        chart.notes.add(added);
        index.add(chart, added);
        NoteEditingSnapshot.Target newTarget = NoteEditingSnapshot.resolve(chart, index, null, 2, 67, 42);
        require(newTarget != null && newTarget.note().id.equals("newly-placed"), "newly placed block note was not resolved");
        long editStarted = System.nanoTime();
        for (int iteration = 0; iteration < 240; iteration++) {
            double value = 1.0 + (iteration % 20) * 0.1;
            require(cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel.getInstance().setTransform(
                            chart, latest, cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteTransformField.SCALE_Y, value),
                    "single-note realtime edit was rejected");
            require(Math.abs(latest.scaleY - value) < 1.0e-9,
                    "single-note realtime edit did not apply immediately");
        }
        long editElapsed = System.nanoTime() - editStarted;
        require(buildElapsed < MAX_INDEX_BUILD_NANOS, "note target index build exceeded 1500 ms");
        require(resolveElapsed < MAX_RESOLVE_NANOS, "large-chart note target resolution exceeded 50 ms: " + resolveElapsed / 1_000_000 + " ms");
        require(editElapsed < MAX_SINGLE_NOTE_EDIT_NANOS,
                "240 single-note realtime edits exceeded 250 ms: " + editElapsed / 1_000_000 + " ms");
        System.out.println("NoteEditingPerformanceRegression passed: build=" + buildElapsed / 1_000_000
                + " ms, 100 lookups=" + resolveElapsed / 1_000_000
                + " ms, 240 edits=" + editElapsed / 1_000_000 + " ms");
    }

    private static ChartManifest largeChart() {
        ChartManifest chart = new ChartManifest();
        chart.id = "large-chart";
        chart.title = "Large Chart";
        chart.bpm = 180.0;
        chart.divisionsPerBeat = 4;
        chart.laneCount = 5;
        chart.trackHeight = 5;
        for (int index = 0; index < NOTE_COUNT; index++) {
            ChartManifest.Note note = new ChartManifest.Note();
            note.id = "note-" + index;
            note.type = index % 4;
            note.trackId = 0;
            note.x = index % 5 - 2;
            note.y = 66;
            note.z = index % 100_000;
            note.beat = index / 4.0;
            chart.notes.add(note);
        }
        ChartManifest.Note blockTarget = chart.notes.get(10);
        blockTarget.id = "block-target";
        blockTarget.type = 0;
        blockTarget.x = 1;
        blockTarget.y = 66;
        blockTarget.z = 2;
        ChartManifest.Note latest = chart.notes.get(NOTE_COUNT - 1);
        latest.x = 2;
        latest.y = 66;
        latest.z = 99_999;
        latest.scaleX = 1.2;
        return chart;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
