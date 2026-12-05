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
