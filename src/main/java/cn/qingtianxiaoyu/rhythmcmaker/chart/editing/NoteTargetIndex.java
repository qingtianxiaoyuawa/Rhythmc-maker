package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;

import java.util.HashMap;
import java.util.Map;

public final class NoteTargetIndex {
    private record BlockKey(int track, int x, int y, int z) {}

    private final Map<String, ChartManifest.Note> notesById;
    private final Map<BlockKey, ChartManifest.Note> blockNotes;

    private NoteTargetIndex(Map<String, ChartManifest.Note> notesById, Map<BlockKey, ChartManifest.Note> blockNotes) {
        this.notesById = notesById;
        this.blockNotes = blockNotes;
    }

    public static NoteTargetIndex build(ChartManifest chart) {
        int noteCount = chart == null || chart.notes == null ? 0 : chart.notes.size();
        int capacity = Math.max(16, noteCount + noteCount / 3);
        Map<String, ChartManifest.Note> notesById = new HashMap<>(capacity);
        Map<BlockKey, ChartManifest.Note> blockNotes = new HashMap<>(capacity);
        if (chart != null && chart.notes != null) for (ChartManifest.Note note : chart.notes) {
            if (note == null || note.id == null || note.id.isBlank()) continue;
            if (!HoldGroupRules.isEndpoint(chart, note)) continue;
            notesById.putIfAbsent(note.id, note);
            if (!NoteEditRules.usesDisplayEntity(note)) {
                blockNotes.putIfAbsent(blockKey(note), note);
            }
        }
        return new NoteTargetIndex(notesById, blockNotes);
    }

    public ChartManifest.Note find(String noteId, int x, int y, int z) {
        if (noteId != null) return notesById.get(noteId);
        var primary = blockNotes.get(new BlockKey(0, x, y, z));
        if (primary != null) return primary;
        return blockNotes.entrySet().stream().filter(entry -> entry.getKey().x == x && entry.getKey().y == y && entry.getKey().z == z)
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    public ChartManifest.Note find(int track, String noteId, int x, int y, int z) {
        var note = noteId != null ? notesById.get(noteId) : blockNotes.get(new BlockKey(track, x, y, z));
        return note != null && note.trackId == track ? note : null;
    }

    public ChartManifest.Note findById(String noteId) {
        return noteId == null ? null : notesById.get(noteId);
    }

    public void remove(ChartManifest.Note note) {
        if (note == null || note.id == null) return;
        notesById.remove(note.id);
        blockNotes.remove(blockKey(note), note);
    }

    public void add(ChartManifest chart, ChartManifest.Note note) {
        if (chart == null || note == null || note.id == null || note.id.isBlank()) return;
        if (!HoldGroupRules.isEndpoint(chart, note)) return;
        notesById.put(note.id, note);
        if (!NoteEditRules.usesDisplayEntity(note)) {
            blockNotes.putIfAbsent(blockKey(note), note);
        }
    }

    private static BlockKey blockKey(ChartManifest.Note note) {
        return new BlockKey(note.trackId, (int) Math.floor(note.x), (int) Math.floor(note.y), (int) Math.floor(note.z));
    }
}
