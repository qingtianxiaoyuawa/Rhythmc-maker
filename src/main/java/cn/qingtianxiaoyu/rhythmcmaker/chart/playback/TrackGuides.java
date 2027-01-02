package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.Pose;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Integrated playback bridge. Only immutable samples cross the render boundary. */
public final class TrackGuides {
    private static final Map<UUID, TrackGuides> sessions = new ConcurrentHashMap<>();
    private final boolean editor;
    private volatile boolean enabled;
    private volatile Frame frame;
    private PlaybackScore lastScore;
    private double lastBeat;

    public record Span(Pose from, Pose to) {}
    public record Guide(int id, String label, Span span) {}
    public record Frame(Point origin, int width, int height, int length, long nanos, List<Guide> guides) {}

    private TrackGuides(boolean editor) { this.editor = editor; }

    public static void open(UUID owner, boolean editor) { sessions.put(owner, new TrackGuides(editor)); }
    public static void close(UUID owner) { sessions.remove(owner); }
    public static void clear() { sessions.clear(); }
    public static boolean toggle(UUID owner, boolean editor) {
        var session = sessions.get(owner);
        if (session == null || session.editor != editor) return false;
        session.enabled = !session.enabled;
        if (!session.enabled) session.frame = null;
        return true;
    }
    public static Frame frame(UUID owner) {
        var session = sessions.get(owner);
        return session == null || !session.enabled ? null : session.frame;
    }
    public static TrackGuides requested(UUID owner) {
        var session = sessions.get(owner);
        return session != null && session.enabled ? session : null;
    }

    // Travel is independent of the guide pose. Ignore it when merging coincident tracks.
    private static Pose transform(PlaybackScore score, int id, double beat) {
        var p = score.track(id).poseAt(beat);
        return new Pose(0,p.x(),p.y(),p.z(),p.rotationX(),p.rotationY(),p.rotationZ(),p.scaleX(),p.scaleY(),p.scaleZ());
    }
    private static final class Group {
        final int id;
        String label;
        int count;
        Group(int id) { this.id = id; label = "Track " + id; count = 1; }
        void add(int other) { if (++count <= 4) label += " / " + other; }
        String text() { return count > 4 ? label + "  +" + (count - 4) : label; }
    }

    public void sample(ChartManifest chart, PlaybackScore score, Point center, int onlyTrack,
                       double beat, double next, long nanos) {
        Frame previous = frame;
        if (beat == next && lastBeat == beat && score == lastScore && previous != null
                && previous.nanos == 0 && center.equals(previous.origin)) return;
        var groups = new LinkedHashMap<Span,Group>();
        if (onlyTrack >= 0 || chart.tracks == null || chart.tracks.isEmpty()) {
            add(groups,score,Math.max(0,onlyTrack),beat,next);
        } else {
            for (var track : chart.tracks) if (track != null) add(groups,score,track.id,beat,next);
        }
        var guides = new ArrayList<Guide>(groups.size());
        groups.forEach((span, group) -> guides.add(new Guide(group.id,group.text(),span)));
        lastBeat = beat;
        lastScore = score;
        frame = new Frame(center, chart.laneCount, chart.trackHeight, score.appearDistance(),
                beat == next ? 0 : nanos, List.copyOf(guides));
    }
    private static void add(Map<Span,Group> groups, PlaybackScore score, int id, double beat, double next) {
        Pose p = transform(score,id,beat);
        var span = new Span(p, beat == next ? p : transform(score,id,next));
        Group group = groups.get(span);
        if (group == null) groups.put(span,new Group(id));
        else group.add(id);
    }
}
