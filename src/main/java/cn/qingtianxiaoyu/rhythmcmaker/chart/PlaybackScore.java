package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.HashMap;
import java.util.Map;

/** Per-session score: beats locate events, source seconds drive playback, tracks locate displays. */
public final class PlaybackScore {
    private final ChartTiming.Prepared timing;
    private final double offset;
    private final Map<Integer, TrackPlayback.Prepared> tracks = new HashMap<>();
    private final Map<Integer, ChartManifest.TrackEntrance> entrances = new HashMap<>();
    private final Map<Integer, NoteEntranceAnimation.Definition> animations = new HashMap<>();
    private final double blocksPerSecond;

    public PlaybackScore(ChartManifest chart, double speedMultiplier) {
        this(chart, speedMultiplier, chart.tracks);
    }

    /** Evaluate an editor draft without changing the saved chart. */
    public PlaybackScore(ChartManifest chart, double speedMultiplier, java.util.List<ChartManifest.Track> profiles) {
        timing = ChartTiming.prepare(chart);
        offset = chart.offsetMillis / 1000.0;
        blocksPerSecond = 20.0 * speedMultiplier;
        if (profiles != null) for (var t : profiles) {
            if (t != null) {
                tracks.put(t.id, new TrackPlayback.Prepared(t, t.id == 0 ? chart.speedEvents : null, timing));
                if (t.entrance != null) {
                    entrances.put(t.id, t.entrance);
                    animations.put(t.id, NoteEntranceAnimation.definition(t.entrance));
                }
            }
        }
        tracks.computeIfAbsent(0, id -> new TrackPlayback.Prepared(null, chart.speedEvents, timing));
    }

    public NoteEntranceAnimation.Pose entrance(ChartManifest.Note note, double beat) {
        return NoteEntranceAnimation.sample(entrances.get(note.trackId), animations.get(note.trackId), note, beat);
    }

    public double secondsAt(double beat) { return timing.beatToSeconds(beat) + offset; }
    public double beatAt(double seconds) { return timing.secondsToBeat(seconds - offset); }
    public double endSeconds(double start, double durationBeats, double durationMillis) {
        if (durationBeats > 0) return secondsAt(beatAt(start) + durationBeats);
        return durationMillis > 0 ? start + durationMillis / 1000.0 : Double.POSITIVE_INFINITY;
    }
    public TrackPlayback.Prepared track(int id) { return tracks.getOrDefault(id, tracks.get(0)); }

    public double position(int trackId, double beat) { return track(trackId).distanceAt(beat) * blocksPerSecond; }

    public double travel(int trackId, double fromBeat, double toBeat) {
        var track = track(trackId);
        return (track.distanceAt(toBeat) - track.distanceAt(fromBeat)) * blocksPerSecond;
    }

    public double depth(ChartManifest.Note note, double seconds, double travel) {
        if (note.sourceZ == null || note.sourceZ == 0) return travel;
        return travel + note.sourceZ * track(note.trackId).scaleZAt(beatAt(seconds));
    }

    public boolean visible(ChartManifest.Note note, double seconds, double travel, double far) {
        if (seconds - secondsAt(note.beat) > 0.220) return false;
        double near = switch (note.type) { case 2 -> 1; case 3 -> -2; default -> 0; };
        double depth = depth(note, seconds, travel);
        return depth >= near && depth < far;
    }
}
