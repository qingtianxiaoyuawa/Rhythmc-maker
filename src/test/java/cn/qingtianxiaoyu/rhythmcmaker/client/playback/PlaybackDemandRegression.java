package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Work in from(chart) only: this does not time loading a world or creating display entities. */
public final class PlaybackDemandRegression {
    private static volatile PlaybackDemandProfile result;

    public static void main(String[] args) {
        verifyResults();
        ChartManifest large = new ChartManifest();
        for (int i = 0; i < 100_000; i++) large.notes.add(note(i * .25));
        for (int i = 0; i < 20_000; i++) large.effects.add(effect(i * .5));
        long ordered = measure("sorted", large);
        Random seed = new Random(52816);
        Collections.shuffle(large.notes, seed);
        Collections.shuffle(large.effects, seed);
        long unordered = measure("shuffled", large);
        if (ordered > 65_536)
            throw new AssertionError(
                    "Ordered preloading allocated chart-sized temporaries: " + ordered);
        if (unordered > 1_500_000)
            throw new AssertionError(
                    "Shuffled preloading boxed chart-sized beat lists: " + unordered);
    }

    private static ChartManifest.Note note(double beat) {
        var n = new ChartManifest.Note();
        n.beat = beat;
        return n;
    }

    private static JsonObject effect(double beat) {
        var e = new JsonObject();
        e.addProperty("beat", beat);
        return e;
    }

    private static int expected(List<Double> beats) {
        int max = 0;
        for (double start : beats)
            if (Double.isFinite(start)) {
                int count = 0;
                for (double beat : beats)
                    if (Double.isFinite(beat) && beat >= start && beat - start <= 8) count++;
                max = Math.max(max, count);
            }
        return max;
    }

    private static void verifyResults() {
        var empty = new PlaybackDemandProfile(0, 0, 8, 4);
        if (!empty.equals(PlaybackDemandProfile.from(null))) throw new AssertionError("null chart");
        var c = new ChartManifest();
        c.notes = null;
        c.effects = null;
        if (!empty.equals(PlaybackDemandProfile.from(c))) throw new AssertionError("null lists");
        c.notes = Arrays.asList(null, note(Double.NaN), note(Double.NEGATIVE_INFINITY));
        c.effects = Arrays.asList(null, effect(Double.NaN), effect(Double.POSITIVE_INFINITY));
        if (!empty.equals(PlaybackDemandProfile.from(c)))
            throw new AssertionError("only invalid beats");
        c.notes = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) c.notes.add(note(i));
        c.notes.add(note(4));
        if (PlaybackDemandProfile.from(c).maxVisibleNotes() != 10)
            throw new AssertionError(
                    "an out-of-order tail must include the previously scanned prefix");
        Random random = new Random(64312);
        for (int run = 0; run < 150; run++) {
            c.notes = run % 2 == 0 ? new ArrayList<>() : new LinkedList<>();
            c.effects = run % 2 == 0 ? new LinkedList<>() : new ArrayList<>();
            var notes =
                    new ArrayList<>(
                            List.of(
                                    -8d,
                                    -0d,
                                    0d,
                                    8d,
                                    8d,
                                    Math.nextUp(8d),
                                    Double.POSITIVE_INFINITY));
            var effects =
                    new ArrayList<>(
                            List.of(-10d, -2d, -2d, 6d, Double.NaN, Double.NEGATIVE_INFINITY));
            for (int i = 0; i < 60; i++) {
                notes.add(random.nextInt(50) * .5);
                effects.add(random.nextInt(15) * 1.25 - 6);
            }
            if (run % 3 == 0) {
                notes.sort(Double::compare);
                effects.sort(Double::compare);
            } else {
                Collections.shuffle(notes, random);
                Collections.shuffle(effects, random);
            }
            for (double beat : notes) {
                c.notes.add(note(beat));
                if (random.nextBoolean()) c.notes.add(null);
            }
            for (double beat : effects) {
                c.effects.add(effect(beat));
                if (random.nextBoolean()) c.effects.add(null);
            }
            c.effects.add(new JsonObject());
            var invalid = new JsonObject();
            invalid.addProperty("beat", "4");
            c.effects.add(invalid);
            invalid = new JsonObject();
            invalid.add("beat", JsonNull.INSTANCE);
            c.effects.add(invalid);
            var oldNotes = new ArrayList<>(c.notes);
            var oldEffects = new ArrayList<>(c.effects);
            int n = expected(notes), e = expected(effects);
            if (!new PlaybackDemandProfile(n, e, Math.max(8, n), Math.max(4, e))
                    .equals(PlaybackDemandProfile.from(c)))
                throw new AssertionError("density mismatch " + run);
            if (!oldNotes.equals(c.notes) || !oldEffects.equals(c.effects))
                throw new AssertionError("input reordered");
        }
    }

    private static long measure(String name, ChartManifest chart) {
        ThreadMXBean bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        boolean meter = bean != null && bean.isThreadAllocatedMemorySupported();
        if (meter && !bean.isThreadAllocatedMemoryEnabled())
            bean.setThreadAllocatedMemoryEnabled(true);
        for (int i = 0; i < 5; i++) result = PlaybackDemandProfile.from(chart);
        long[] times = new long[9], allocations = new long[9];
        for (int i = 0; i < times.length; i++) {
            long alloc = meter ? bean.getCurrentThreadAllocatedBytes() : 0, t = System.nanoTime();
            result = PlaybackDemandProfile.from(chart);
            times[i] = System.nanoTime() - t;
            allocations[i] = meter ? bean.getCurrentThreadAllocatedBytes() - alloc : -1;
            if (!result.equals(new PlaybackDemandProfile(33, 17, 33, 17)))
                throw new AssertionError("incorrect peak");
        }
        Arrays.sort(times);
        Arrays.sort(allocations);
        System.out.printf(
                Locale.ROOT,
                "PRELOAD-DEMAND %s 100000 notes + 20000 effects median_ms=%.3f median_bytes=%d%n",
                name,
                times[4] / 1_000_000d,
                allocations[4]);
        return allocations[4];
    }
}
