package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import java.util.ArrayList;
import java.util.List;

/**
 * Ordered playback cursor based on the reference PlaybackInstance contract.
 * It separates seek/rebuild from one-shot event consumption and never rescans
 * events that have already been consumed.
 */
public final class PlaybackFrameScheduler {
    private List<Double> effectTimes;

    /** Resample persistent FX at the current source time without consuming any note events. */
    void replaceEffects(List<Double> times, double now) {
        effectTimes = List.copyOf(times);
        nextEffectIndex = upperBound(effectTimes, now);
    }
    private final List<Double> noteTimes;
    private int nextEffectIndex;
    private int nextNoteDemandIndex;
    private int nextNoteDueIndex;

    public PlaybackFrameScheduler(List<Double> effectTimes, List<Double> noteTimes) {
        this.effectTimes = List.copyOf(effectTimes);
        this.noteTimes = List.copyOf(noteTimes);
        reset(Double.NEGATIVE_INFINITY);
    }

    public void reset(double songTime) {
        nextEffectIndex = lowerBound(effectTimes, songTime);
        nextNoteDemandIndex = lowerBound(noteTimes, songTime);
        nextNoteDueIndex = nextNoteDemandIndex;
    }

    public void resetAfterEffectState(double songTime) {
        nextEffectIndex = upperBound(effectTimes, songTime);
        nextNoteDemandIndex = lowerBound(noteTimes, songTime);
        nextNoteDueIndex = nextNoteDemandIndex;
    }

    public Frame advance(double songTime, int maxEvents) {
        return advance(songTime, maxEvents, maxEvents);
    }

    public Frame advance(double songTime, int maxEffects, int maxNotes) {
        int effectBudget = Math.max(1, maxEffects);
        int noteBudget = Math.max(1, maxNotes);
        List<Integer> effects = new ArrayList<>();
        List<Integer> notes = new ArrayList<>();
        while (nextEffectIndex < effectTimes.size()
                && effectTimes.get(nextEffectIndex) <= songTime
                && effects.size() < effectBudget) {
            effects.add(nextEffectIndex++);
        }
        while (nextNoteDueIndex < noteTimes.size()
                && noteTimes.get(nextNoteDueIndex) <= songTime
                && notes.size() < noteBudget) {
            notes.add(nextNoteDueIndex++);
        }
        return new Frame(effects, notes);
    }

    public int nextEffectIndex() {
        return nextEffectIndex;
    }

    public int noteDemandIndex() {
        return nextNoteDemandIndex;
    }

    public int noteDueIndex() {
        return nextNoteDueIndex;
    }

    public int claimNoteDemand() {
        return nextNoteDemandIndex++;
    }

    private static int lowerBound(List<Double> values, double target) {
        int low = 0;
        int high = values.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (values.get(middle) < target) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private static int upperBound(List<Double> values, double target) {
        int low = 0;
        int high = values.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (values.get(middle) <= target) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    public record Frame(List<Integer> effectIndexes, List<Integer> noteIndexes) {}
}
