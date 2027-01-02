package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class NoteTargetIndex {
    private record BlockKey(int track, int x, int y, int z) {}

    private final Map<String, ChartManifest.Note> notesById;
    private final Map<BlockKey, ChartManifest.Note> blockNotes;
    // Allocate additional owner lists only for overlapping block notes.
    private final Map<BlockKey, LinkedHashMap<String, ChartManifest.Note>> shared = new HashMap<>();

    private NoteTargetIndex(Map<String, ChartManifest.Note> notesById, Map<BlockKey, ChartManifest.Note> blockNotes) {
        this.notesById = notesById;
        this.blockNotes = blockNotes;
    }

    public static NoteTargetIndex build(ChartManifest chart) {
        int noteCount = chart == null || chart.notes == null ? 0 : chart.notes.size();
        int capacity = Math.max(16, noteCount + noteCount / 3);
        Map<String, ChartManifest.Note> notesById = new HashMap<>(capacity);
        Map<BlockKey, ChartManifest.Note> blockNotes = new HashMap<>(capacity);
        var index = new NoteTargetIndex(notesById, blockNotes);
        if (chart != null && chart.notes != null) for (ChartManifest.Note note : chart.notes) {
            if (note == null || note.id == null || note.id.isBlank()) continue;
            if (!HoldGroupRules.isEndpoint(chart, note)) continue;
            notesById.putIfAbsent(note.id, note);
            if (!NoteEditRules.usesDisplayEntity(note)) {
                index.addBlock(note);
            }
        }
        return index;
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
        // The caller supplies a detached pre-edit copy. The indexed object
        // may already have moved or switched to a display entity.
        var key = blockKey(note);
        var owner = blockNotes.get(key);
        if (owner == null) return;
        var others = shared.get(key);
        if (note.id.equals(owner.id)) {
            if (others == null) blockNotes.remove(key);
            else blockNotes.put(key, others.pollFirstEntry().getValue());
        } else if (others != null) {
            others.remove(note.id);
        }
        if (others != null && others.isEmpty()) shared.remove(key);
    }

    public void add(ChartManifest chart, ChartManifest.Note note) {
        if (chart == null || note == null || note.id == null || note.id.isBlank()) return;
        if (!HoldGroupRules.isEndpoint(chart, note)) return;
        notesById.put(note.id, note);
        if (!NoteEditRules.usesDisplayEntity(note)) {
            addBlock(note);
        }
    }

    private void addBlock(ChartManifest.Note note) {
        var key = blockKey(note);
        var owner = blockNotes.putIfAbsent(key, note);
        if (owner != null && !owner.id.equals(note.id))
            shared.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).put(note.id, note);
    }

    private static BlockKey blockKey(ChartManifest.Note note) {
        return new BlockKey(note.trackId, (int) Math.floor(note.x), (int) Math.floor(note.y), (int) Math.floor(note.z));
    }
}
