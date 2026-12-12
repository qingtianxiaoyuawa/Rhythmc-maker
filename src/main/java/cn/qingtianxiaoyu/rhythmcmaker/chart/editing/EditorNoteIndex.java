package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Snapshot indexes used to avoid rescanning the complete chart for each note. */
public final class EditorNoteIndex {
    private EditorNoteIndex() {
    }

    public static Set<BlockPosition> blockPositions(List<ChartManifest.Note> notes, int trackId) {
        Set<BlockPosition> positions = new HashSet<>();
        if (notes != null) for (ChartManifest.Note note : notes) {
            BlockPosition position = blockPosition(note, trackId);
            if (position != null) positions.add(position);
        }
        return positions;
    }

    public static Map<BlockPosition, Set<String>> blockOwners(List<ChartManifest.Note> notes, int trackId) {
        Map<BlockPosition, Set<String>> owners = new HashMap<>();
        if (notes != null) for (ChartManifest.Note note : notes) {
            BlockPosition position = blockPosition(note, trackId);
            if (position != null) owners.computeIfAbsent(position, ignored -> new HashSet<>()).add(note.id);
        }
        return owners;
    }

    private static BlockPosition blockPosition(ChartManifest.Note note, int trackId) {
        if (note == null || note.trackId != trackId || NoteEditRules.usesDisplayEntity(note)
                || note.x != Math.floor(note.x) || note.y != Math.floor(note.y) || note.z != Math.floor(note.z)) return null;
        return new BlockPosition((int) note.x, (int) note.y, (int) note.z);
    }

    public static Set<String> noteTags(List<ChartManifest.Note> notes, int trackId, String chartId) {
        Set<String> tags = new HashSet<>();
        if (notes == null || chartId == null) return tags;
        String prefix = "rhythmc_note:" + chartId + ":";
        for (ChartManifest.Note note : notes) {
            if (note != null && note.trackId == trackId && note.id != null && !note.id.isBlank()) {
                tags.add(prefix + note.id);
            }
        }
        return tags;
    }

    public static Set<String> noteIds(List<ChartManifest.Note> notes) {
        Set<String> ids = new HashSet<>();
        if (notes == null) return ids;
        for (ChartManifest.Note note : notes) {
            if (note != null && note.id != null) ids.add(note.id);
        }
        return ids;
    }

    public record BlockPosition(int x, int y, int z) {
    }
}
