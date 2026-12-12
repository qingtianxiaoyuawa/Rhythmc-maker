package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex;

import java.util.ArrayList;
import java.util.List;

public final class EditorNoteIndexRegression {
    public static void main(String[] args) {
        List<ChartManifest.Note> notes = new ArrayList<>();
        for (int i = 0; i < 120_000; i++) {
            ChartManifest.Note note = new ChartManifest.Note();
            note.id = "note-" + i;
            note.trackId = i % 3;
            note.x = i % 5;
            note.y = 64 + i % 4;
            note.z = i;
            notes.add(note);
        }
        ChartManifest.Note fractional = new ChartManifest.Note();
        fractional.id = "fractional";
        fractional.trackId = 1;
        fractional.x = 0.5;
        fractional.y = 65;
        fractional.z = 1;
        notes.add(fractional);
        ChartManifest.Note transformed = new ChartManifest.Note();
        transformed.id = "transformed";
        transformed.trackId = 1;
        transformed.x = 2;
        transformed.y = 65;
        transformed.z = 2;
        transformed.scaleX = 1.5;
        notes.add(transformed);

        long started = System.nanoTime();
        var positions = EditorNoteIndex.blockPositions(notes, 1);
        var ids = EditorNoteIndex.noteIds(notes);
        var tags = EditorNoteIndex.noteTags(notes, 1, "fixture");
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        require(ids.size() == notes.size(), "all non-null note IDs must be indexed");
        require(ids.contains("fractional") && ids.contains("transformed"), "display notes must remain refreshable");
        require(tags.size() == 40_002 && tags.contains("rhythmc_note:fixture:fractional"), "active-track cleanup tags must include all active notes");
        require(!tags.contains("rhythmc_note:fixture:note-0"), "inactive-track notes must not be retained during cleanup");
        require(!positions.contains(new EditorNoteIndex.BlockPosition(0, 65, 1)), "fractional notes must not claim blocks");
        require(!positions.contains(new EditorNoteIndex.BlockPosition(2, 65, 2)), "transformed notes must not claim blocks");
        require(positions.stream().allMatch(position -> position.z() % 3 == 1), "only the requested track may claim blocks");
        require(positions.size() == 40_000, "unique integral block-note positions must be retained");
        var owners = EditorNoteIndex.blockOwners(notes, 1);
        require(owners.keySet().equals(positions), "refresh ownership must match block positions exactly");
        var shared = new ChartManifest.Note();
        shared.id = "shared"; shared.trackId = 1; shared.x = 1; shared.y = 65; shared.z = 1;
        var original = notes.get(1);
        var key = new EditorNoteIndex.BlockPosition(1, 65, 1);
        require(EditorNoteIndex.blockOwners(List.of(original, original, shared, fractional), 1).get(key)
                .equals(java.util.Set.of(original.id, shared.id)), "multiple block owners must remain distinct by note ID");
        require(elapsedMillis < 5_000, "120k-note indexes should build in linear time, took " + elapsedMillis + "ms");
        System.out.println("EditorNoteIndexRegression passed: 120k notes indexed in " + elapsedMillis + "ms");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
