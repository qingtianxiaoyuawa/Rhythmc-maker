package cn.qingtianxiaoyu.rhythmcmaker.common.note;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteChanges;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.List;

public final class NoteEditorDraft {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Gson METADATA = new GsonBuilder().serializeNulls().addSerializationExclusionStrategy(new com.google.gson.ExclusionStrategy() {
        public boolean shouldSkipClass(Class<?> c) { return false; }
        public boolean shouldSkipField(com.google.gson.FieldAttributes f) {
            return f.getDeclaringClass() == ChartManifest.class && switch (f.getName()) {
                case "notes", "effects", "effectEditorLayout" -> true;
                default -> false;
            };
        }
    }).create();

    private NoteEditorDraft() {}

    public static ChartManifest liveSnapshot(ChartManifest chart) {
        return snapshot(chart);
    }

    /** Freeze the large collections directly, including transient fractional beats.
     * The same snapshot is used by autosave, editing and track completion. */
    public static ChartManifest snapshot(ChartManifest chart) {
        var result = GSON.fromJson(METADATA.toJsonTree(chart), ChartManifest.class);
        result.partialSnapshot = chart.partialSnapshot;
        result.notes = chart.notes == null ? null : new java.util.ArrayList<>(chart.notes.size());
        if (chart.notes != null) for (var note : chart.notes) {
            var copy = note == null ? null : NoteChanges.copy(note);
            if (copy != null && copy.editorBeat != null && !copy.editorBeat.represents(copy.beat))
                copy.editorBeat = null;
            result.notes.add(copy);
        }
        if (chart.effects == null) result.effects = null;
        else {
            result.effects = new java.util.ArrayList<>(chart.effects.size());
            for (var effect : chart.effects) result.effects.add(effect == null ? null : effect.deepCopy());
        }
        if (chart.effectEditorLayout != null) result.effectEditorLayout = chart.effectEditorLayout.copy();
        return result;
    }

    public static String serialize(ChartManifest chart) {
        return GSON.toJson(fractions(chart));
    }

    public static com.google.gson.JsonObject fractions(ChartManifest chart) {
        List<Entry> entries = chart.notes.stream().filter(note -> note != null && note.editorBeat != null
                && note.editorBeat.represents(note.beat)).map(note -> new Entry(note.id, note.beat, note.editorBeat)).toList();
        return GSON.toJsonTree(new Draft(entries)).getAsJsonObject();
    }

    public static void apply(String json, ChartManifest chart) {
        apply(GSON.fromJson(json, Draft.class), chart);
    }

    public static void applyFractions(com.google.gson.JsonObject data, ChartManifest chart) {
        apply(GSON.fromJson(data, Draft.class), chart);
    }

    private static void apply(Draft draft, ChartManifest chart) {
        if (draft == null || draft.notes() == null) throw new IllegalArgumentException("Invalid note editor draft");
        if (draft.notes().isEmpty()) return;
        java.util.Map<String, ChartManifest.Note> notesById = java.util.HashMap.newHashMap(chart.notes.size());
        for (ChartManifest.Note note : chart.notes) if (note != null) notesById.put(note.id, note);
        for (Entry entry : draft.notes()) {
            if (entry == null || entry.fraction() == null || !entry.fraction().represents(entry.beat())) continue;
            ChartManifest.Note note = notesById.get(entry.noteId());
            if (note != null && Math.abs(note.beat - entry.beat()) < 1.0e-9) note.editorBeat = entry.fraction();
        }
    }

    private record Draft(List<Entry> notes) {}
    private record Entry(String noteId, double beat, EditorBeat fraction) {}
}
