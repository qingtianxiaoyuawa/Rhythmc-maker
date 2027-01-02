package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Track;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import java.util.*;

import static cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel.SPEED;

/** A point owns the outgoing curve. The original segments stay untouched until that lane is edited. */
public final class TrackPoints {
    public static final int LIMIT = 4097;
    private static final double EPS = 1e-9;
    private static final Comparator<Point> ORDER = Comparator.comparingDouble(p -> p.beat);
    private final Track track;
    private final EnumMap<TrackEventChannel, List<Point>> rows = new EnumMap<>(TrackEventChannel.class);
    private final EnumSet<TrackEventChannel> locked = EnumSet.noneOf(TrackEventChannel.class);

    public static final class Point {
        public final TrackEventChannel channel;
        public double beat, in, out;
        public boolean jump;
        public int curve;
        public EditorBeat position;

        Point(TrackEventChannel channel, double beat, double value, int curve, int division) {
            this.channel = channel;
            this.in = this.out = value;
            this.curve = curve;
            positionAt(beat, division);
        }

        public boolean fixed() { return beat == 0; }
        public void moveTo(double time, int division) {
            if (fixed() || time < EPS) throw new IllegalArgumentException("起点时间固定，不可移动或覆盖");
            positionAt(time, division);
        }
        private void positionAt(double time, int division) {
            if (!ChartTrackRules.validBeats(time, time)) throw new IllegalArgumentException("拍点超出范围");
            beat = time;
            if (division == 0) { position = null; return; }
            var fraction = EditorBeat.fromValue(time, division);
            position = fraction.represents(time) ? fraction : null;
        }
        public void setJump(boolean enabled) {
            jump = enabled && !fixed();
            if (!jump) in = out;
        }
        public void reset() { in = out = channel.defaultValue(); jump = false; }
        private Point copy(double time, int div) {
            var p = new Point(channel, time, out, curve, div);
            p.in = in;
            p.jump = jump;
            return p;
        }
    }

    public TrackPoints(Track track, int division) {
        this.track = track;
        for (var ch : TrackEventChannel.values()) {
            var events = ch.events(track);
            try {
                var sorted = ChartTrackRules.validatedEvents(ch, events);
                rows.put(ch, decode(ch, sorted, track.unitSpeedInGaps, division));
            } catch (IllegalArgumentException invalid) {
                locked.add(ch);
                rows.put(ch, new ArrayList<>());
            }
        }
    }

    public List<Point> row(TrackEventChannel ch) { return rows.get(ch); }
    public boolean locked(TrackEventChannel ch) { return locked.contains(ch); }

    private static List<Point> decode(TrackEventChannel ch, List<NumEvent> events, boolean unit, int division) {
        List<Point> result = new ArrayList<>();
        boolean authored = hasPointMetadata(events);
        if (authored) {
            for (var e : events) {
                var p = new Point(ch, e.startBeat, e.startValue, e.easingType, e.pointDivision);
                if (!result.isEmpty()) p.in = events.get(result.size()-1).endValue;
                p.jump = p.in != p.out || Boolean.TRUE.equals(e.pointJump);
                result.add(p);
            }
            return result;
        }
        double initial = ch == SPEED && !unit && !events.isEmpty() ? events.getFirst().startValue : ch.defaultValue();
        result.add(new Point(ch, 0, initial, 0, division));
        for (var e : events) {
            var prev = result.getLast();
            if (e.startBeat > prev.beat) {
                prev = new Point(ch, e.startBeat, prev.out, 0, division);
                result.add(prev);
            }
            boolean span = e.endBeat > e.startBeat;
            prev.out = span ? e.startValue : ch == SPEED ? (unit ? 1 : 0) : e.endValue;
            if (prev.fixed()) prev.in = prev.out;
            prev.jump = prev.in != prev.out;
            prev.curve = span ? e.easingType : 0;
            if (span) {
                var end = new Point(ch, e.endBeat, e.endValue, 0, division);
                if (ch == SPEED) {
                    end.out = unit ? 1 : 0;
                    end.jump = end.in != end.out;
                }
                result.add(end);
            }
        }
        if (result.size() > LIMIT) throw new IllegalArgumentException("通道点数过多");
        return result;
    }

    public static double sample(List<Point> points, double beat) {
        var prev = points.getFirst();
        for (int i = 1; i < points.size(); i++) {
            var next = points.get(i);
            if (beat < next.beat) {
                double t = (beat - prev.beat) / (next.beat - prev.beat);
                return prev.out + (next.in - prev.out) * TrackPlayback.easingProgress(t, prev.curve);
            }
            prev = next;
        }
        return prev.out;
    }

    public Point insertion(TrackEventChannel ch, double beat, int div) {
        requireEditable(ch);
        var list = row(ch);
        if (list.size() >= LIMIT) throw new IllegalArgumentException("通道事件数量已达上限");
        int curve = 0;
        for (var p : list) {
            if (Math.abs(p.beat - beat) < EPS) throw new IllegalArgumentException("该拍已有事件");
            if (p.beat < beat) curve = p.curve;
        }
        double value = sample(list, beat);
        if (!ChartTrackRules.validValue(value)) throw new IllegalArgumentException("曲线采样数值超出范围");
        return new Point(ch, beat, value, curve, div);
    }

    private void requireEditable(TrackEventChannel ch) {
        if (locked(ch)) throw new IllegalArgumentException(ch.label() + "包含不兼容事件，请先确认转换");
    }

    /** Validate a whole edit before touching any point; moving points never change lanes. */
    public void checkPlacement(Collection<Point> points, double delta, boolean copy) {
        checkPlacement(points, delta, copy, Map.of());
    }

    private void checkPlacement(Collection<Point> points, double delta, boolean copy, Map<Point, Double> starts) {
        var selected = new HashSet<>(points);
        var times = new EnumMap<TrackEventChannel, TreeSet<Double>>(TrackEventChannel.class);
        for (var p : points) {
            if (!copy && p.fixed()) continue;
            requireEditable(p.channel);
            var occupied = times.computeIfAbsent(p.channel, ch -> {
                var set = new TreeSet<Double>();
                for (var existing : row(ch))
                    if (copy || existing.fixed() || !selected.contains(existing)) set.add(existing.beat);
                return set;
            });
            double t = starts.getOrDefault(p, p.beat) + delta;
            if (!ChartTrackRules.validBeats(t, t) || t < EPS)
                throw new IllegalArgumentException("不能移至起点、负拍或超出范围");
            if (occupied.size() >= LIMIT) throw new IllegalArgumentException("通道事件数量已达上限");
            var near = occupied.ceiling(t - EPS);
            if (near != null && near - t < EPS) throw new IllegalArgumentException(p.channel.label() + "该拍已有事件，未覆盖");
            occupied.add(t);
        }
    }

    public static List<Point> copyOf(Collection<Point> points) {
        double base = points.stream().mapToDouble(p -> p.beat).min().orElse(0);
        List<Point> result = new ArrayList<>();
        for (var p : points) result.add(p.copy(p.beat - base, p.position == null ? 0 : p.position.denominator()));
        return result;
    }

    public void commit(TrackEventChannel ch) {
        requireEditable(ch);
        var points = row(ch);
        points.sort(ORDER);
        ch.setEvents(track, segments(points));
        if (ch == SPEED) track.unitSpeedInGaps = true;
    }

    public void commit(Collection<Point> points) {
        var channels = EnumSet.noneOf(TrackEventChannel.class);
        for (var p : points) channels.add(p.channel);
        channels.forEach(this::commit);
    }

    /** Snapshot the gesture once: each frame is relative to the original beats, never the previous frame. */
    public final class Drag {
        private final Map<Point, Double> starts = new LinkedHashMap<>();
        private final Map<Point, Integer> divisions = new HashMap<>();

        public Drag(Collection<Point> selection) {
            for (var p : selection) if (!p.fixed()) {
                starts.put(p, p.beat);
                divisions.put(p, p.position == null ? 0 : p.position.denominator());
            }
        }

        public void move(double delta, int div, Runnable beforeChange) {
            checkPlacement(starts.keySet(), delta, false, starts);
            beforeChange.run();
            starts.forEach((p, start) -> p.moveTo(start + delta, delta == 0 ? divisions.get(p) : div));
            commit(starts.keySet());
        }
    }

    public List<Point> paste(Collection<Point> clipboard, double beat, int div, Runnable beforeChange) {
        checkPlacement(clipboard, beat, true);
        beforeChange.run();
        var changed = new ArrayList<Point>();
        for (var p : clipboard) {
            var added = p.copy(p.beat + beat, p.position == null ? div : p.position.denominator());
            row(p.channel).add(added);
            changed.add(added);
        }
        commit(changed);
        return changed;
    }

    private static boolean hasPointMetadata(List<NumEvent> events) {
        return events != null && !events.isEmpty() && events.getFirst() != null
                && events.getFirst().pointDivision != null;
    }

    /** Older RMCD files can omit the gap flag even on a complete editor point lane.
     * Use the same validity rules as the editor. Never infer coverage from a lone
     * zero-length raw segment, an incomplete lane or an overlapping legacy track. */
    public static boolean continuesSpeed(Track track) {
        if (track == null) return false;
        if (track.unitSpeedInGaps) return true;
        if (!hasPointMetadata(track.speedEvents)) return false;
        try {
            ChartTrackRules.validatedEvents(SPEED, track.speedEvents);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public static List<NumEvent> through(List<NumEvent> events, double horizon) {
        if (events == null || events.isEmpty()) return events;
        var last = events.getLast();
        if (last == null || last.pointDivision == null || last.endBeat >= horizon) return events;
        var result = new ArrayList<>(events);
        result.set(result.size()-1, new NumEvent(last.startBeat, horizon, last.startValue, last.startValue, last.easingType));
        return result;
    }

    static List<NumEvent> segments(List<Point> points) {
        if (points.isEmpty() || !points.getFirst().fixed() || points.size() > LIMIT)
            throw new IllegalArgumentException("缺少固定起点或点数过多");
        var events = new ArrayList<NumEvent>(points.size());
        for (int i = 0; i < points.size(); i++) {
            var p = points.get(i);
            Point next = i+1 < points.size() ? points.get(i+1) : null;
            var e = new NumEvent(p.beat, next == null ? p.beat : next.beat,
                    p.out, next == null ? p.out : next.in, p.curve);
            e.pointDivision = p.position == null ? 0 : p.position.denominator();
            e.pointJump = p.jump ? Boolean.TRUE : null;
            events.add(e);
        }
        return events;
    }

    /** Explicit, potentially lossy fallback for overlapping legacy intervals. Sample both sides of each boundary. */
    public void convert(TrackEventChannel ch, int division, Runnable beforeChange) {
        if (!locked(ch)) return;
        if (ch.events(track) == null) throw new IllegalArgumentException("原通道数据缺失，已保留原数据");
        var events = new ArrayList<>(ch.events(track));
        if (events.isEmpty() || events.size() > LIMIT) throw new IllegalArgumentException("原始段数超出可转换范围");
        var beats = new TreeSet<Double>();
        beats.add(0d);
        for (var e : events) {
            if (e == null || !ChartTrackRules.validBeats(e.startBeat, e.endBeat))
                throw new IllegalArgumentException("存在无效拍点，已保留原数据");
            beats.add(e.startBeat); beats.add(e.endBeat);
        }
        if (beats.size() > LIMIT) throw new IllegalArgumentException("转换后点数过多，已保留原数据");
        events.sort(Comparator.comparingDouble(e -> e.startBeat));
        var converted = new ArrayList<Point>();
        for (double beat : beats) {
            double out = legacyValue(events, ch, beat);
            var p = new Point(ch, beat, out, 0, division);
            if (beat > 0) p.in = legacyValue(events, ch, Math.nextDown(beat));
            p.jump = Math.abs(p.in - out) > EPS;
            if (!p.jump) p.in = p.out;
            converted.add(p);
        }
        ChartTrackRules.validatedEvents(ch, segments(converted));
        beforeChange.run();
        rows.put(ch, converted);
        locked.remove(ch);
        commit(ch);
    }

    private double legacyValue(List<NumEvent> events, TrackEventChannel ch, double beat) {
        double value = ch.defaultValue();
        boolean active = false;
        for (var e : events) {
            if (e.startBeat > beat) break;
            if (beat >= e.endBeat) {
                if (ch != SPEED) value = e.endValue;
                continue;
            }
            double t = (beat - e.startBeat) / (e.endBeat - e.startBeat);
            double v = e.startValue + (e.endValue - e.startValue) * TrackPlayback.easingProgress(t, e.easingType);
            if (ch != SPEED) return v;
            value = active ? value + v : v;
            active = true;
        }
        if (ch == SPEED && !active && !track.unitSpeedInGaps) return beat < events.getFirst().startBeat ? events.getFirst().startValue : 0;
        return value;
    }
}
