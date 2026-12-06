package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;

import com.google.gson.*;
import com.sun.management.ThreadMXBean;

import imgui.ImGui;
import imgui.flag.ImGuiConfigFlags;
import imgui.type.ImInt;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.*;

/**
 * Warmed CPU timings (not FPS); allocation/work bounds rather than timing are the regression gates.
 */
final class MakerHotPathRegression {
    private static volatile long sink;

    record Stats(double us, long bytes) {}

    static Stats measure(String name, int count, Runnable work) {
        var bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        boolean bytes = bean != null && bean.isThreadAllocatedMemorySupported();
        if (bytes && !bean.isThreadAllocatedMemoryEnabled())
            bean.setThreadAllocatedMemoryEnabled(true);
        for (int i = 0; i < count * 2; i++) work.run();
        long[] ns = new long[7], alloc = new long[7];
        for (int j = 0; j < 7; j++) {
            long m = bytes ? bean.getCurrentThreadAllocatedBytes() : 0;
            long t = System.nanoTime();
            for (int i = 0; i < count; i++) work.run();
            ns[j] = (System.nanoTime() - t) / count;
            alloc[j] = bytes ? (bean.getCurrentThreadAllocatedBytes() - m) / count : -1;
        }
        Arrays.sort(ns);
        Arrays.sort(alloc);
        System.out.printf(
                Locale.ROOT,
                "MAKER-PERF %s median_us=%.2f median_bytes=%d%n",
                name,
                ns[3] / 1000d,
                alloc[3]);
        return new Stats(ns[3] / 1000d, alloc[3]);
    }

    static Field field(String n) throws Exception {
        var f = EffectEditorImGuiView.class.getDeclaredField(n);
        f.setAccessible(true);
        return f;
    }

    static void timingChanges() {
        var c = new ChartManifest();
        c.bpm = 120;
        c.bpms.add(new ChartManifest.BpmEvent(0, 120));
        c.bpms.add(new ChartManifest.BpmEvent(4, 60));
        for (int variant = 0; variant < 5; variant++) {
            var reference = ChartTiming.prepare(c.bpms, c.bpm);
            for (double beat : new double[] {0, 3.999, 4, 4.125, 7.5, 35}) {
                double sec = reference.beatToSeconds(beat);
                if (ChartTiming.beatToSeconds(c, beat) != sec
                        || ChartTiming.secondsToBeat(c, sec) != reference.secondsToBeat(sec))
                    throw new AssertionError("stale timing variant " + variant);
            }
            switch (variant) {
                case 0 -> c.bpms.get(1).bpm = 75;
                case 1 -> c.bpms.get(1).beat = 6;
                case 2 -> c.bpms.clear();
                case 3 -> c.bpm = 90;
                default -> {}
            }
        }
    }

    static void intervalCoverage() {
        var random = new Random(781);
        int size = 8193;
        double[] ends = new double[size];
        for (int i = 0; i < size; i++) ends[i] = i * .5 + (i % 29 == 0 ? random.nextInt(7) : 0);
        ends[0] = 8000;
        ends[3072] = 3800;
        var index = new EffectIntervalIndex(size, i -> ends[i]);
        for (double min : new double[] {0, 16, 1536, 2051.5, 3799.9999, 3800, 4096, 8000, 8001}) {
            double max = min + 5;
            var found = new BitSet(size);
            int work = 0;
            for (int i = index.nextCandidate(0, min);
                    i < size && i * .5 <= max;
                    i = index.nextCandidate(i + 1, min)) {
                work++;
                if (ends[i] >= min) found.set(i);
            }
            for (int i = 0; i < size; i++)
                if (found.get(i) != (i * .5 <= max && ends[i] >= min))
                    throw new AssertionError("strip/point lost at " + min + ", " + i);
            if (work > 150) throw new AssertionError("offscreen history still scanned: " + work);
        }
    }

    @SuppressWarnings("unchecked")
    static void undoProbe() throws Exception {
        var c = EffectClipsRegression.chart();
        var draft = EffectClipsRegression.clip(c, "TITLE", 2);
        EffectClipsRegression.key(draft, "title", .5, "\"held\"", "step");
        EffectClips.save(
                c,
                true,
                List.of(draft),
                new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout());
        var v =
                new EffectEditorImGuiView(
                        c, () -> {}, () -> {}, () -> {}, () -> {}, x -> {}, x -> {}, x -> {},
                        x -> {}, true);
        try {
            var select = EffectEditorImGuiView.class.getDeclaredMethod("select", int.class);
            select.setAccessible(true);
            select.invoke(v, 0);
            var edits = (List<JsonObject>) field("workingEffects").get(v);
            var event = edits.getFirst();
            JsonObject original = event.deepCopy();
            var editor = (EffectParameterEditor) field("parameterEditor").get(v);
            var write =
                    EffectParameterEditor.class.getDeclaredMethod(
                            "writeParameter", JsonObject.class, String.class, JsonElement.class);
            write.setAccessible(true);
            write.invoke(editor, event, "title", new JsonPrimitive("intermediate"));
            write.invoke(editor, event, "title", new JsonPrimitive("final"));
            var after = event.deepCopy();
            if (((Deque<?>) field("undoHistory").get(v)).size() != 1)
                throw new AssertionError("multi-update gesture created multiple snapshots");
            var undo = EffectEditorImGuiView.class.getDeclaredMethod("undo");
            undo.setAccessible(true);
            undo.invoke(v);
            if (!original.equals(edits.getFirst()))
                throw new AssertionError("undo captured post-write properties");
            var redo = EffectEditorImGuiView.class.getDeclaredMethod("redo");
            redo.setAccessible(true);
            redo.invoke(v);
            if (!after.equals(edits.getFirst()))
                throw new AssertionError("redo lost properties or keys");
        } finally {
            v.dispose();
        }
    }

    @SuppressWarnings("unchecked")
    static void run() throws Exception {
        timingChanges();
        intervalCoverage();
        var c = new ChartManifest();
        c.bpm = 120;
        for (int i = 0; i < 256; i++) c.bpms.add(new ChartManifest.BpmEvent(4 * i, 80 + i % 111));
        int[] seq = {0};
        var duration =
                measure(
                        "duration-256-bpm",
                        500,
                        () -> {
                            double b = (seq[0]++ % 1024) + .1875;
                            sink += EffectClips.millis(c, b, 2.75);
                        });
        if (System.getProperty("os.name").startsWith("Windows")) {
            ImGui.createContext();
            try {
                var io = ImGui.getIO();
                io.setIniFilename(null);
                io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
                io.setDisplaySize(1280, 720);
                io.setDeltaTime(1f / 60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
                undoProbe();
                var chart = EffectClipsRegression.chart();
                chart.totalBeats = 20000;
                var view =
                        new EffectEditorImGuiView(
                                chart, () -> {}, () -> {}, () -> {}, () -> {}, x -> {}, x -> {},
                                x -> {}, x -> {}, true);
                var working = (List<JsonObject>) field("workingEffects").get(view);
                var layout = (EffectTrackLayoutModel) field("layoutModel").get(view);
                var track = layout.addTrack("TITLE");
                var sample = EffectClipsRegression.clip(chart, "TITLE", 0);
                for (int i = 0; i < 20000; i++) {
                    var d = sample.deepCopy();
                    d.addProperty("beat", i);
                    d.addProperty("span", i == 0 ? 20000 : .75);
                    working.add(d);
                    layout.addEvent("TITLE", i, 4, track.id);
                }
                field("timelineZoomMin").setDouble(view, .955);
                field("timelineZoomMax").setDouble(view, .9554);
                Runnable frame =
                        () -> {
                            ImGui.newFrame();
                            view.render(null);
                            ImGui.render();
                            sink += ImGui.getDrawData().getTotalVtxCount();
                        };
                measure("late-viewport-20000-clips", 20, frame);
                var select = EffectEditorImGuiView.class.getDeclaredMethod("select", int.class);
                select.setAccessible(true);
                select.invoke(view, 100);
                Stats empty = measure("idle-inspector-0-keys", 12, frame);
                var selected = working.get(100);
                for (int i = 0; i < 2048; i++)
                    EffectClipsRegression.key(
                            selected, "title", (i + 1) * .75 / 2049, "\"A\"", "step");
                Stats filled = measure("idle-inspector-2048-keys", 12, frame);
                view.dispose();
                if (filled.bytes >= 0 && filled.bytes - empty.bytes > 65536)
                    throw new AssertionError(
                            "Idle inspector allocation grows with untouched keyframes: "
                                    + (filled.bytes - empty.bytes));
            } finally {
                ImGui.destroyContext();
            }
        }
        if (duration.bytes > 1024)
            throw new AssertionError(
                    "BPM table allocated on each duration query: " + duration.bytes);
    }
}
