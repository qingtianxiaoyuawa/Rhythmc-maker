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
    // Official TIME_DOMAIN playback. Track distance is the speed curve integrated over song seconds.
    public static final double BASE_BLOCKS_PER_SECOND = 20.0;
    public static final int DEFAULT_APPEAR_DISTANCE = 25;
    public static final int MIN_APPEAR_DISTANCE = 10;
    public static final int MAX_APPEAR_DISTANCE = 50;
    public static final double APPEAR_DISTANCE = DEFAULT_APPEAR_DISTANCE;
    public static final double LATE_SECONDS = 0.220;
    static final double ENTRANCE_PREVIEW_DISTANCE = 128.0;
    private final int appearDistance;
    private final double speedMultiplier;
    private double longestEntranceLead;

    public PlaybackScore(ChartManifest chart, double speedMultiplier) {
        this(chart, speedMultiplier, DEFAULT_APPEAR_DISTANCE);
    }

    public PlaybackScore(ChartManifest chart, double speedMultiplier, int appearDistance) {
        this(chart, speedMultiplier, chart.tracks, appearDistance);
    }

    /** Evaluate an editor draft without changing the saved chart. */
    public PlaybackScore(ChartManifest chart, double speedMultiplier, java.util.List<ChartManifest.Track> profiles) {
        this(chart, speedMultiplier, profiles, DEFAULT_APPEAR_DISTANCE);
    }

    private PlaybackScore(ChartManifest chart, double speedMultiplier, java.util.List<ChartManifest.Track> profiles, int appearDistance) {
        this.appearDistance = clampDistance(appearDistance);
        timing = ChartTiming.prepare(chart);
        offset = chart.offsetMillis / 1000.0;
        this.speedMultiplier = normalizeMultiplier(speedMultiplier);
        if (profiles != null) for (var t : profiles) {
            if (t != null) {
                tracks.put(t.id, new TrackPlayback.Prepared(t, t.id == 0 ? chart.speedEvents : null, timing));
                if (t.entrance != null) {
                    longestEntranceLead = Math.max(longestEntranceLead, t.entrance.lead);
                    entrances.put(t.id, t.entrance);
                    animations.put(t.id, NoteEntranceAnimation.definition(t.entrance));
                }
            }
        }
        tracks.computeIfAbsent(0, id -> new TrackPlayback.Prepared(new ChartManifest.Track(0), chart.speedEvents, timing));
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

    public static double normalizeMultiplier(double value) {
        return Double.isFinite(value) ? Math.max(0.1, Math.min(5.0, value)) : 1.0;
    }

    public static int clampDistance(int blocks) {
        return Math.clamp(blocks, MIN_APPEAR_DISTANCE, MAX_APPEAR_DISTANCE);
    }

    public int appearDistance() { return appearDistance; }
    public double speedMultiplier() { return speedMultiplier; }

    public double position(int trackId, double beat) {
        return track(trackId).distanceAt(beat) * BASE_BLOCKS_PER_SECOND * speedMultiplier;
    }

    public double travel(int trackId, double fromBeat, double toBeat) {
        var track = track(trackId);
        return (track.distanceAt(toBeat) - track.distanceAt(fromBeat)) * BASE_BLOCKS_PER_SECOND * speedMultiplier;
    }

    public double depth(ChartManifest.Note note, double seconds, double travel) {
        if (note.sourceZ == null || note.sourceZ == 0) return travel;
        return travel + note.sourceZ * track(note.trackId).scaleZAt(beatAt(seconds));
    }

    /** Only snap an actual crossing. A seek or an unhidden note already inside stays in place. */
    public double entryTravel(ChartManifest.Note note, double previousBeat, double beat, double travel) {
        if (!Double.isFinite(previousBeat) || previousBeat >= beat) return travel;
        var binding = entrances.get(note.trackId);
        if (binding != null && binding.hideBeforeStart && !note.animationDisabled
                && animations.get(note.trackId) != null && previousBeat < NoteEntranceAnimation.startBeat(binding, note))
            return travel;
        double z = note.sourceZ == null ? 0 : note.sourceZ;
        var track = track(note.trackId);
        double movement = travel(note.trackId, previousBeat, beat);
        double previousDepth = travel + movement + z * track.scaleZAt(previousBeat);
        return previousDepth >= appearDistance ? appearDistance - z * track.scaleZAt(beat) : travel;
    }

    public double lastDemandBeat(double seconds, double preloadSeconds) {
        return Math.max(beatAt(seconds + preloadSeconds), beatAt(seconds) + longestEntranceLead);
    }

    public boolean inDemandWindow(ChartManifest.Note note, double beat, double ordinaryLastBeat) {
        if (note.beat <= ordinaryLastBeat) return true;
        var binding = entrances.get(note.trackId);
        return binding != null && !note.animationDisabled && animations.get(note.trackId) != null
                && beat + 1e-9 >= NoteEntranceAnimation.startBeat(binding, note);
    }

    /** Ordinary visibility is distance-based. An authored entrance owns its visual window through approach. */
    public boolean stageVisible(ChartManifest.Note note, double seconds, double travel, double normalFar) {
        return visibleWithEntrance(note, seconds, travel, normalFar, Math.max(normalFar, ENTRANCE_PREVIEW_DISTANCE));
    }

    double approachDistance(int trackId, boolean preview) {
        return preview && animations.get(trackId) != null ? ENTRANCE_PREVIEW_DISTANCE : appearDistance;
    }

    public boolean playbackVisible(ChartManifest.Note note, double seconds, double travel) {
        return visibleWithEntrance(note, seconds, travel, appearDistance, appearDistance);
    }

    private boolean visibleWithEntrance(ChartManifest.Note note, double seconds, double travel,
                                        double normalFar, double entranceFar) {
        var binding = entrances.get(note.trackId);
        if (binding == null || note.animationDisabled || animations.get(note.trackId) == null)
            return visible(note, seconds, travel, normalFar);
        double beat = beatAt(seconds);
        if (beat + 1e-9 < NoteEntranceAnimation.startBeat(binding, note))
            return !binding.hideBeforeStart && visible(note, seconds, travel, normalFar);
        // Never spawn arbitrarily distant entities for a long lead/high speed.
        return visible(note, seconds, travel, entranceFar);
    }

    public boolean visible(ChartManifest.Note note, double seconds, double travel, double far) {
        if (seconds - secondsAt(note.beat) > LATE_SECONDS) return false;
        double near = switch (note.type) { case 2 -> 1; case 3 -> -2; default -> 0; };
        double depth = depth(note, seconds, travel);
        return depth >= near && depth < far;
    }
}
