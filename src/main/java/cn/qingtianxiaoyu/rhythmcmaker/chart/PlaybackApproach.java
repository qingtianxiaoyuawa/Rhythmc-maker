package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Per-track upper bound for the beat-ordered note and HOLD scans. */
public final class PlaybackApproach {
    private final List<TrackWindow> windows = new ArrayList<>();

    /** Runtime notes are already ordered by beat, including the heads of grouped holds. */
    public PlaybackApproach(PlaybackScore score, List<ChartManifest.Note> notes) {
        var byTrack = new HashMap<Integer, List<ChartManifest.Note>>();
        for (var note : notes)
            byTrack.computeIfAbsent(note.trackId, ignored -> new ArrayList<>()).add(note);
        byTrack.forEach((id, group) -> windows.add(new TrackWindow(id, group, score)));
    }

    public double lastBeat(PlaybackScore score, double beat, boolean preview) {
        double last = Double.NEGATIVE_INFINITY;
        for (var window : windows) {
            double far = score.approachDistance(window.id, preview);
            last = Math.max(last, window.lastBeat(score, beat, far));
        }
        return last;
    }

    private static final class TrackWindow {
        private final int id;
        private final double[] beats;
        private final double[] minimumAhead;
        private double maxAbsZ;

        TrackWindow(int id, List<ChartManifest.Note> notes, PlaybackScore score) {
            this.id = id;
            beats = new double[notes.size()];
            minimumAhead = new double[notes.size()];
            // Positions can decrease or stay fixed. Suffix minima remain monotone even on reversed tracks.
            double minimum = Double.POSITIVE_INFINITY;
            for (int i = notes.size() - 1; i >= 0; i--) {
                var note = notes.get(i);
                beats[i] = note.beat;
                minimum = Math.min(minimum, score.position(id, note.beat));
                minimumAhead[i] = minimum;
                if (note.sourceZ != null) maxAbsZ = Math.max(maxAbsZ, Math.abs(note.sourceZ));
            }
        }

        double lastBeat(PlaybackScore score, double beat, double far) {
            // Expand conservatively for animated local Z. Per-note culling uses the exact signed offset.
            double limit = score.position(id, beat) + far;
            if (maxAbsZ > 0) limit += maxAbsZ * Math.abs(score.track(id).scaleZAt(beat));
            int low = 0, high = beats.length;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (minimumAhead[mid] <= limit) low = mid + 1;
                else high = mid;
            }
            return low == 0 ? Double.NEGATIVE_INFINITY : beats[low - 1];
        }
    }
}
