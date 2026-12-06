package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.function.ToDoubleFunction;

public record PlaybackDemandProfile(
        int maxVisibleNotes,
        int maxActiveEffects,
        int recommendedNotePoolCapacity,
        int recommendedTextPoolCapacity) {
    private static final double NOTE_WINDOW_BEATS = 8.0;

    public static PlaybackDemandProfile from(ChartManifest chart) {
        int notes = peak(chart == null ? null : chart.notes, n -> n == null ? Double.NaN : n.beat);
        int effects = peak(chart == null ? null : chart.effects, PlaybackDemandProfile::effectBeat);
        return new PlaybackDemandProfile(notes, effects, Math.max(8, notes), Math.max(4, effects));
    }

    private static double effectBeat(JsonObject effect) {
        JsonElement value = effect == null ? null : effect.get("beat");
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                ? value.getAsDouble()
                : Double.NaN;
    }

    private static <T> int peak(List<T> events, ToDoubleFunction<T> beatOf) {
        if (events == null || events.isEmpty()) return 0;
        Iterator<T> start = events.iterator();
        double first = nextFinite(start, beatOf), previous = Double.NEGATIVE_INFINITY;
        if (!Double.isFinite(first)) return 0;
        int count = 0, max = 0;
        for (T event : events) {
            double beat = beatOf.applyAsDouble(event);
            if (!Double.isFinite(beat)) continue;
            // Live editing and effect groups may not be stored in chronological order.
            if (beat < previous) return unorderedPeak(events, beatOf);
            previous = beat;
            count++;
            while (beat - first > NOTE_WINDOW_BEATS) {
                first = nextFinite(start, beatOf);
                count--;
            }
            max = Math.max(max, count);
        }
        return max;
    }

    private static <T> double nextFinite(Iterator<T> events, ToDoubleFunction<T> beatOf) {
        while (events.hasNext()) {
            double beat = beatOf.applyAsDouble(events.next());
            if (Double.isFinite(beat)) return beat;
        }
        return Double.NaN;
    }

    private static <T> int unorderedPeak(List<T> events, ToDoubleFunction<T> beatOf) {
        double[] beats = new double[events.size()];
        int length = 0;
        for (T event : events) {
            double beat = beatOf.applyAsDouble(event);
            if (Double.isFinite(beat)) beats[length++] = beat;
        }
        Arrays.sort(beats, 0, length);
        int first = 0, max = 0;
        for (int last = 0; last < length; last++) {
            while (beats[last] - beats[first] > NOTE_WINDOW_BEATS) first++;
            max = Math.max(max, last - first + 1);
        }
        return max;
    }
}
