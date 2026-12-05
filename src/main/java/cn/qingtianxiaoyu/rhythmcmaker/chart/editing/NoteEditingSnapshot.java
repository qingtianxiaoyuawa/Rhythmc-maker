package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartStorage;

public final class NoteEditingSnapshot {
    public record Target(ChartManifest chart, ChartManifest.Note note) {}

    private NoteEditingSnapshot() {
    }

    public static Target resolve(ChartManifest source, String noteId, int x, int y, int z) {
        return resolve(source, NoteTargetIndex.build(source), noteId, x, y, z);
    }

    public static Target resolve(ChartManifest source, NoteTargetIndex index, String noteId, int x, int y, int z) {
        if (source == null || source.notes == null) return null;
        ChartManifest.Note note = index.find(noteId, x, y, z);
        if (note == null) return null;
        ChartManifest snapshot = ChartStorage.noteEditingSnapshot(source, note);
        ChartManifest.Note selected = snapshot.notes.stream()
                .filter(candidate -> note.id.equals(candidate.id))
                .findFirst().orElseThrow();
        return new Target(snapshot, selected);
    }

}
