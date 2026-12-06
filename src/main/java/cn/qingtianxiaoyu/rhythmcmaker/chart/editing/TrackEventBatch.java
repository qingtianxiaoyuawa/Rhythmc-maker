package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;

/** Stages and validates every affected channel before applying any part of a batch. */
public final class TrackEventBatch {
    private final EnumMap<TrackEventChannel, List<NumEvent>> changes = new EnumMap<>(TrackEventChannel.class);
    private final List<NumEvent> selection = new ArrayList<>();

    private TrackEventBatch() {}

    /** Batch moves replace channel lists, so each drag candidate can use the original lists and identities. */
    public static final class Drag {
        private final ChartManifest.Track origin = new ChartManifest.Track();
        private final Set<NumEvent> selection;
        public Drag(ChartManifest.Track track, Set<NumEvent> selected) {
            selection = Set.copyOf(selected);
            for (var channel : TrackEventChannel.values()) channel.setEvents(origin, channel.events(track));
        }
        public TrackEventBatch at(double delta) { return plan(origin, selection, delta, false); }
    }

    public static double adjacentCopyOffset(Set<NumEvent> selected, int divisions) {
        double first = Double.POSITIVE_INFINITY, after = Double.NEGATIVE_INFINITY;
        for (var e : selected) {
            first = Math.min(first, e.startBeat);
            after = Math.max(after, e.endBeat == e.startBeat ? e.endBeat + 1.0 / divisions : e.endBeat);
        }
        return selected.isEmpty() ? 0 : Math.max(1, Math.ceil((after - first) * divisions)) / divisions;
    }

    public static TrackEventBatch plan(ChartManifest.Track draft, Set<NumEvent> selected, double offset, boolean copy) {
        if (!Double.isFinite(offset)) throw new IllegalArgumentException("偏移必须为有限数值");
        var plan = new TrackEventBatch();
        for (var channel : TrackEventChannel.values()) {
            var events = channel.events(draft);
            if (events.stream().noneMatch(selected::contains)) continue;
            var edited = new ArrayList<NumEvent>();
            for (var event : events) {
                boolean move = selected.contains(event);
                if (copy || !move) edited.add(event);
                if (move) {
                    var shifted = new NumEvent(event.startBeat + offset, event.endBeat + offset,
                            event.startValue, event.endValue, event.easingType);
                    edited.add(shifted);
                    plan.selection.add(shifted);
                }
            }
            plan.changes.put(channel, ChartTrackRules.validatedEvents(channel, edited));
        }
        return plan;
    }

    public List<NumEvent> selection() { return List.copyOf(selection); }

    public void apply(ChartManifest.Track draft) {
        changes.forEach((channel, events) -> channel.setEvents(draft, events));
    }
}
