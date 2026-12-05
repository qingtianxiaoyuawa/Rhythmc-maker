package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Complete server-side note footprint, independent of every player's view distance. */
public final class TrackNoteFootprint {
    public record ChunkCell(int x, int z) {}

    private final Map<Integer, Map<ChunkCell, List<ChartManifest.Note>>> tracks = new LinkedHashMap<>();

    public TrackNoteFootprint(ChartManifest chart) {
        if (chart.notes == null) return;
        for (var note : chart.notes) {
            if (note == null || note.id == null || !Double.isFinite(note.x) || !Double.isFinite(note.y) || !Double.isFinite(note.z)) continue;
            // Display entities are positioned at the note's center and may cross a chunk edge.
            double shift = NoteEditRules.usesDisplayEntity(note) ? .5 : 0;
            add(note, new ChunkCell((int) Math.floor((note.x + shift) / 16), (int) Math.floor((note.z + shift) / 16)));
        }
    }

    private void add(ChartManifest.Note note, ChunkCell chunk) {
        tracks.computeIfAbsent(note.trackId, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(chunk, ignored -> new ArrayList<>()).add(note);
    }

    public boolean hasOtherTrack(int track) { return tracks.keySet().stream().anyMatch(id -> id != track); }

    public List<ChunkCell> chunks(int from, int to, boolean recovery) {
        var chunks = new LinkedHashSet<ChunkCell>();
        if (recovery) tracks.values().forEach(positions -> chunks.addAll(positions.keySet()));
        else { chunks.addAll(positions(from).keySet()); chunks.addAll(positions(to).keySet()); }
        return List.copyOf(chunks);
    }

    public List<ChartManifest.Note> notes(int track, ChunkCell chunk) { return positions(track).getOrDefault(chunk, List.of()); }

    public List<ChartManifest.Note> recoveryNotes(ChunkCell chunk) {
        return tracks.values().stream().flatMap(positions -> positions.getOrDefault(chunk, List.of()).stream()).toList();
    }

    private Map<ChunkCell, List<ChartManifest.Note>> positions(int track) { return tracks.getOrDefault(track, Map.of()); }
}
