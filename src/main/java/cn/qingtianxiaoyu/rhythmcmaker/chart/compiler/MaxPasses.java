// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/MaxPasses.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.*;

/**
 * 极限档（设计 §5.2 K4/K5、§5.3 N4）。每一步做完都与参考 IR 比对，不一致就撤销这一步（不影响前面的优化）。
 */
final class MaxPasses {
    /** 区间两端的保护间隔（毫秒）：渲染提前量 + 1 tick。 */
    static final double GUARD_MS = 100;
    static final int FIT_RUN_LIMIT = 256;
    /** 缓动拟合时每段原折线内的检查点数。 */
    static final int EASE_SUBSAMPLES = 8;

    private MaxPasses() {
    }

    static void run(ExportIr ir, ExportIr reference, ExportOptions options, ChartSim sim, Diagnostic.Sink sink, List<Msg> log) {
        guarded(ir, reference, options, log, Msg.of("charter.export.pass.max.step.multiplex"),
                () -> multiplexTracks(ir, options, sim, log));
        guarded(ir, reference, options, log, Msg.of("charter.export.pass.max.step.fitCurves"),
                () -> fitCurves(ir, options, log));
        guarded(ir, reference, options, log, Msg.of("charter.export.pass.max.step.quantize"),
                () -> quantizeNotes(ir, log));
        sink.info("MAX_ASSUMPTION", "", Double.NaN, Msg.of("charter.export.pass.max.assumption",
                String.format(Locale.ROOT, "%.0f", options.minPlayerSpeed())));
    }

    /** 做一步；与参考比对不一致就把 Track 恢复成这一步之前的样子。{@code name} 是步骤名（翻译键）。 */
    private static void guarded(ExportIr ir, ExportIr reference, ExportOptions options, List<Msg> log, Msg name,
                                Runnable step) {
        List<ExportIr.IrTrack> snapshot = new ArrayList<>();
        for (ExportIr.IrTrack t : ir.tracks) snapshot.add(t.copy());
        List<ExportIr.IrEffect> effects = new ArrayList<>();
        for (ExportIr.IrEffect e : ir.effects) effects.add(e.copy());
        int logSize = log.size();
        step.run();
        List<EquivalenceChecker.Mismatch> mismatches = EquivalenceChecker.check(reference, ir, options, 1);
        if (!mismatches.isEmpty()) {
            ir.tracks.clear();
            ir.tracks.addAll(snapshot);
            ir.effects.clear();
            ir.effects.addAll(effects);
            while (log.size() > logSize) log.removeLast();
            log.add(Msg.of("charter.export.pass.max.undone", name, mismatches.getFirst().line()));
        }
    }

    // ================================================================ K4 Track 时间复用

    private record Occupant(ExportIr.IrTrack track, double from, double to) {
    }

    static void multiplexTracks(ExportIr ir, ExportOptions options, ChartSim sim, List<Msg> log) {
        Set<Integer> pinned = new HashSet<>();
        for (ExportIr.IrEffect e : ir.effects) {
            if (e.type == EffectType.HIDE_NOTES) {
                JSONArray ids = e.props.getJSONArray("tracks");
                if (ids != null) for (Object o : ids) if (o instanceof Number n) pinned.add(n.intValue());
            }
            if (e.type == EffectType.TEXT_DISPLAY_SYNC_TRACK && e.props.get("track") instanceof Number n) pinned.add(n.intValue());
        }
        Map<String, List<Occupant>> byBinding = new LinkedHashMap<>();
        for (ExportIr.IrTrack t : ir.tracks) {
            if (t.internal || t.notes.isEmpty() || pinned.contains(t.id)) continue;
            Occupant o = occupancy(t, options, sim);
            byBinding.computeIfAbsent(String.valueOf(t.animation), k -> new ArrayList<>()).add(o);
        }
        int before = 0, after = 0;
        Set<ExportIr.IrTrack> absorbed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (List<Occupant> list : byBinding.values()) {
            if (list.size() < 2) continue;
            list.sort(Comparator.comparingDouble(Occupant::from));
            // 区间图着色：贪心按起点分配，结果 = 最大同时存活数（最优）
            PriorityQueue<List<Occupant>> slots = new PriorityQueue<>(Comparator.comparingDouble(s -> s.getLast().to()));
            List<List<Occupant>> all = new ArrayList<>();
            for (Occupant o : list) {
                List<Occupant> slot = slots.peek();
                if (slot != null && slot.getLast().to() < o.from()) {
                    slots.poll();
                    slot.add(o);
                    slots.add(slot);
                } else {
                    List<Occupant> fresh = new ArrayList<>();
                    fresh.add(o);
                    slots.add(fresh);
                    all.add(fresh);
                }
            }
            before += list.size();
            after += all.size();
            for (List<Occupant> slot : all) {
                if (slot.size() < 2) continue;
                splice(slot, sim);
                for (int i = 1; i < slot.size(); i++) absorbed.add(slot.get(i).track());
            }
        }
        if (absorbed.isEmpty()) return;
        ir.tracks.removeIf(absorbed::contains);
        log.add(Msg.of("charter.export.pass.max.multiplexed", before, after));
    }

    /** 一个 Track 的占用区间：最早可见（最低流速）到最后判定完，再扩到区间两端正在进行的事件的端点，两端加保护。 */
    private static Occupant occupancy(ExportIr.IrTrack t, ExportOptions options, ChartSim sim) {
        Track rt = t.toTrack();
        double from = Double.POSITIVE_INFINITY, to = Double.NEGATIVE_INFINITY;
        for (ExportIr.IrNote n : t.notes) {
            for (double speed : new double[]{options.minPlayerSpeed(), ChartSim.DEFAULT_SPEED, 40}) {
                ChartSim.Window w = sim.visible(rt, n.note(), speed);
                from = Math.min(from, w.empty() ? n.note().beat() : w.from());
            }
            to = Math.max(to, sim.beatAfterMs(n.note().beat(), ChartSim.JUDGE_GREAT_MS));
        }
        from = sim.beatAfterMs(from, -GUARD_MS);
        to = sim.beatAfterMs(to, GUARD_MS);
        for (int c = 0; c < ExportIr.CHANNELS; c++) {
            for (NumEvent e : t.channel(c)) {
                // 常量事件可以在任意处精确切开（拼接时裁剪），只有正在变化的事件需要整段带上
                if (e.startValue() == e.endValue()) continue;
                if (e.startBeat() < from && e.endBeat() > from) from = e.startBeat();
                if (e.startBeat() < to && e.endBeat() > to) to = e.endBeat();
            }
        }
        return new Occupant(t, from, to);
    }

    /** 把同一槽里的后续占用者拼进第一个 Track：每个占用者只保留区间内的事件，区间起点补「设值」事件。 */
    private static void splice(List<Occupant> slot, ChartSim sim) {
        ExportIr.IrTrack host = slot.getFirst().track();
        List<List<NumEvent>> channels = new ArrayList<>();
        for (int c = 0; c < ExportIr.CHANNELS; c++) channels.add(new ArrayList<>());
        for (int i = 0; i < slot.size(); i++) {
            Occupant o = slot.get(i);
            boolean first = i == 0;
            double lo = first ? Double.NEGATIVE_INFINITY : o.from();
            double hi = i + 1 < slot.size() ? o.to() : Double.POSITIVE_INFINITY;
            for (int c = 0; c < ExportIr.CHANNELS; c++) {
                List<NumEvent> src = o.track().channel(c);
                List<NumEvent> dst = channels.get(c);
                List<NumEvent> inside = new ArrayList<>();
                for (NumEvent e : src) {
                    if (e.endBeat() < lo || e.startBeat() > hi) continue;
                    if (e.startValue() == e.endValue()) {
                        double a = Math.max(e.startBeat(), lo), b = Math.min(e.endBeat(), hi);
                        if (b > a || (e.startBeat() == e.endBeat() && a == b)) {
                            inside.add(new NumEvent(a, b, e.startValue(), e.endValue(), Easings.LINEAR));
                        }
                    } else if (e.startBeat() >= lo - 1e-9 && e.endBeat() <= hi + 1e-9) {
                        inside.add(e);
                    }
                }
                if (!first) {
                    double start = o.from();
                    if (c == ExportIr.SPEED) {
                        // 首个速度事件之前按首值外推：显式写一段，空档速度为 0 的规则不能套到别的占用者头上
                        NumEvent head = src.isEmpty() ? null : src.getFirst();
                        if (head != null && head.startBeat() > start) {
                            inside.addFirst(new NumEvent(start, head.startBeat(), head.startValue(), head.startValue(), Easings.LINEAR));
                        }
                    } else if (inside.isEmpty() || inside.getFirst().startBeat() > start) {
                        double held = ChartUtils.getTransformation(src, start, ExportIr.neutral(c));
                        inside.addFirst(new NumEvent(start, start, held, held, Easings.LINEAR));
                    }
                }
                dst.addAll(inside);
            }
        }
        for (int c = 0; c < ExportIr.CHANNELS; c++) {
            host.channel(c).clear();
            host.channel(c).addAll(channels.get(c));
        }
        int offset = 0;
        for (ExportIr.IrNote n : host.notes) offset = Math.max(offset, n.note().holdGroup() + 1);
        for (int i = 1; i < slot.size(); i++) {
            int shift = offset, maxGroup = -1;
            for (ExportIr.IrNote n : slot.get(i).track().notes) {
                Note x = n.note();
                if (x.holdGroup() >= 0) {
                    maxGroup = Math.max(maxGroup, x.holdGroup());
                    x = new Note(x.noteType(), x.beat(), x.posX(), x.posY(), x.posZ(), x.scaleX(), x.scaleY(), x.scaleZ(),
                            x.rotationX(), x.rotationY(), x.rotationZ(), x.holdGroup() + shift, x.animation());
                }
                host.notes.add(n.withNote(x));
            }
            offset += maxGroup + 1;
        }
    }

    // ================================================================ K5 曲线拟合

    static void fitCurves(ExportIr ir, ExportOptions options, List<Msg> log) {
        int before = 0, after = 0;
        for (ExportIr.IrTrack t : ir.tracks) {
            for (int c = 1; c < ExportIr.CHANNELS; c++) {
                double tol = c <= 3 ? options.positionTolerance() : c <= 6 ? options.angleTolerance() : options.scaleTolerance();
                List<NumEvent> events = t.channel(c);
                int n0 = events.size();
                List<NumEvent> fitted = fitChannel(events, tol);
                before += n0;
                after += fitted.size();
                events.clear();
                events.addAll(fitted);
            }
        }
        if (after < before) log.add(Msg.of("charter.export.pass.max.fitted", before, after));
    }

    /** 首尾相接的线性段连成折线：先道格拉斯–普克化简，再尝试用一条缓动事件盖住多段。 */
    static List<NumEvent> fitChannel(List<NumEvent> events, double tol) {
        List<NumEvent> out = new ArrayList<>();
        int i = 0;
        while (i < events.size()) {
            int j = i;
            while (j + 1 < events.size() && j - i < FIT_RUN_LIMIT && chained(events.get(j), events.get(j + 1))) j++;
            if (j - i < 1) {
                out.add(events.get(i++));
                continue;
            }
            List<double[]> pts = new ArrayList<>();
            pts.add(new double[]{events.get(i).startBeat(), events.get(i).startValue()});
            for (int k = i; k <= j; k++) pts.add(new double[]{events.get(k).endBeat(), events.get(k).endValue()});
            out.addAll(easeCover(pts, douglasPeucker(pts, tol), tol));
            i = j + 1;
        }
        return out;
    }

    private static boolean chained(NumEvent a, NumEvent b) {
        return a.easing() == Easings.LINEAR && b.easing() == Easings.LINEAR && a.endBeat() > a.startBeat()
                && b.endBeat() > b.startBeat() && Math.abs(a.endBeat() - b.startBeat()) < 1e-9 && a.endValue() == b.startValue();
    }

    /** 道格拉斯–普克：返回保留的点下标（按竖直误差）。 */
    static List<Integer> douglasPeucker(List<double[]> pts, double tol) {
        boolean[] keep = new boolean[pts.size()];
        keep[0] = keep[pts.size() - 1] = true;
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{0, pts.size() - 1});
        while (!stack.isEmpty()) {
            int[] r = stack.pop();
            double[] a = pts.get(r[0]), b = pts.get(r[1]);
            int worst = -1;
            double max = tol;
            for (int k = r[0] + 1; k < r[1]; k++) {
                double[] p = pts.get(k);
                double t = (p[0] - a[0]) / (b[0] - a[0]);
                double err = Math.abs(a[1] + (b[1] - a[1]) * t - p[1]);
                if (err > max) {
                    max = err;
                    worst = k;
                }
            }
            if (worst >= 0) {
                keep[worst] = true;
                stack.push(new int[]{r[0], worst});
                stack.push(new int[]{worst, r[1]});
            }
        }
        List<Integer> idx = new ArrayList<>();
        for (int k = 0; k < keep.length; k++) if (keep[k]) idx.add(k);
        return idx;
    }

    /** 在保留点之间，贪心用一条缓动事件盖住尽量多的段（所有原始点误差都在阈值内）。 */
    private static List<NumEvent> easeCover(List<double[]> pts, List<Integer> kept, double tol) {
        List<NumEvent> out = new ArrayList<>();
        int s = 0;
        while (s < kept.size() - 1) {
            int best = s + 1;
            Easings bestEase = Easings.LINEAR;
            for (int e = kept.size() - 1; e > s + 1; e--) {
                Easings ease = fitsEase(pts, kept.get(s), kept.get(e), tol);
                if (ease != null) {
                    best = e;
                    bestEase = ease;
                    break;
                }
            }
            double[] a = pts.get(kept.get(s)), b = pts.get(kept.get(best));
            out.add(new NumEvent(a[0], b[0], a[1], b[1], bestEase));
            s = best;
        }
        return out;
    }

    private static Easings fitsEase(List<double[]> pts, int from, int to, double tol) {
        double[] a = pts.get(from), b = pts.get(to);
        for (Easings ease : Easings.values()) {
            boolean ok = true;
            // 原折线在相邻点之间是直线：顶点和每段内的等分点都要在误差内（缓动曲线会在顶点之间越界）
            for (int k = from; k < to && ok; k++) {
                double[] p = pts.get(k), q = pts.get(k + 1);
                for (int s = k == from ? 1 : 0; s < EASE_SUBSAMPLES && ok; s++) {
                    double x = p[0] + (q[0] - p[0]) * s / EASE_SUBSAMPLES;
                    double y = p[1] + (q[1] - p[1]) * s / EASE_SUBSAMPLES;
                    double t = (x - a[0]) / (b[0] - a[0]);
                    ok = Math.abs(EasingUtils.getEase(a[1], b[1], t, ease) - y) <= tol;
                }
            }
            if (ok) return ease;
        }
        return null;
    }

    // ================================================================ N4 坐标量化

    static void quantizeNotes(ExportIr ir, List<Msg> log) {
        int changed = 0;
        for (ExportIr.IrTrack t : ir.tracks) {
            for (int i = 0; i < t.notes.size(); i++) {
                Note n = t.notes.get(i).note();
                Note q = new Note(n.noteType(), n.beat(),
                        Numbers.quantize(n.posX(), 1e-4), Numbers.quantize(n.posY(), 1e-4), Numbers.quantize(n.posZ(), 1e-4),
                        (float) Numbers.quantize(n.scaleX(), 1e-4), (float) Numbers.quantize(n.scaleY(), 1e-4),
                        (float) Numbers.quantize(n.scaleZ(), 1e-4),
                        (float) Numbers.quantize(n.rotationX(), 1e-3), (float) Numbers.quantize(n.rotationY(), 1e-3),
                        (float) Numbers.quantize(n.rotationZ(), 1e-3), n.holdGroup(), n.animation());
                if (!q.equals(n)) {
                    t.notes.set(i, t.notes.get(i).withNote(q));
                    changed++;
                }
            }
        }
        if (changed > 0) log.add(Msg.of("charter.export.pass.max.quantized", changed));
    }
}
