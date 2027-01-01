// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/EquivalenceChecker.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import org.joml.Matrix4f;

import java.util.*;

/**
 * 等价验证（设计 §7）：拿「Studio 展开后、优化前」的 IR 当参考，与优化后的 IR 同用一套仿真逐个比对。
 * 音符：类型 / 拍 / 几何、可见窗口内抽样的世界位姿（标准流速，极限档再加最低流速）、HOLD 组成员关系。
 * 文字展示：每个原始展示经 {@link ExportIr#displayAliases} 映射到现在的展示，抽样比对矩阵、透明度、文字、背景。
 */
public final class EquivalenceChecker {
    /** 每个音符可见窗口里抽样的点数。 */
    static final int NOTE_SAMPLES = 6;
    /** 每段文字展示存活区间里抽样的点数。 */
    static final int DISPLAY_SAMPLES = 24;

    private EquivalenceChecker() {
    }

    /** 一处不一致：{@code kind}、{@code origin}、{@code detail} 都是翻译键（origin 里是 RMCD 位置与标签）。 */
    public record Mismatch(Msg kind, Msg origin, double beat, Msg detail) {
        public Msg line() {
            if (!Double.isFinite(beat)) {
                return Msg.of("charter.export.equiv.line.bare", kind, origin, detail);
            }
            return Msg.of("charter.export.equiv.line.beat", kind, origin,
                    Numbers.format(Math.round(beat * 1000) / 1000.0), detail);
        }
    }

    public static List<Mismatch> check(ExportIr ref, ExportIr opt, ExportOptions options, int limit) {
        List<Mismatch> out = new ArrayList<>();
        ChartSim sim = new ChartSim(ref.bpms);
        notes(ref, opt, options, sim, out, limit);
        if (out.size() < limit) displays(ref, opt, options, sim, out, limit);
        return out;
    }

    private record Located(ExportIr.IrTrack track, Track runtime, ExportIr.IrNote note) {
    }

    private static void notes(ExportIr ref, ExportIr opt, ExportOptions o, ChartSim sim, List<Mismatch> out, int limit) {
        Map<Msg, Located> optIndex = new HashMap<>();
        for (ExportIr.IrTrack t : opt.tracks) {
            Track rt = t.toTrack();
            for (ExportIr.IrNote n : t.notes) optIndex.put(n.origin(), new Located(t, rt, n));
        }
        double posTol = o.positionTolerance() * 2 + 1e-6;
        double geomTol = o.tier().atLeast(ExportOptions.Tier.MAX) ? 2e-4 : 1e-6;
        double angTol = o.angleTolerance() * 2 + 1e-3;
        double scaleTol = o.scaleTolerance() * 2 + 1e-6;
        Map<String, String> holdMap = new HashMap<>(), holdBack = new HashMap<>();
        for (ExportIr.IrTrack rtTrack : ref.tracks) {
            Track refRuntime = rtTrack.toTrack();
            for (ExportIr.IrNote rn : rtTrack.notes) {
                if (out.size() >= limit) return;
                Located opt1 = optIndex.get(rn.origin());
                Note a = rn.note();
                if (opt1 == null) {
                    if (!opt.removedNoteOrigins.contains(rn.origin())) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.noteMissing"), rn.origin(), a.beat(),
                                Msg.of("charter.export.equiv.detail.noteNotFound")));
                    }
                    continue;
                }
                Note b = opt1.note().note();
                if (a.noteType() != b.noteType() || Math.abs(a.beat() - b.beat()) > 1e-9) {
                    out.add(new Mismatch(Msg.of("charter.export.equiv.kind.noteChanged"), rn.origin(), a.beat(),
                            Msg.of("charter.export.equiv.detail.typeOrBeat")));
                    continue;
                }
                double geom = Math.max(Math.max(Math.abs(a.posX() - b.posX()), Math.abs(a.posY() - b.posY())),
                        Math.abs(a.posZ() - b.posZ()));
                geom = Math.max(geom, Math.max(Math.abs(a.scaleX() - b.scaleX()), Math.abs(a.scaleY() - b.scaleY())));
                geom = Math.max(geom, Math.abs(a.scaleZ() - b.scaleZ()) + 0 * Math.abs(a.rotationX() - b.rotationX()) / 10);
                if (geom > geomTol || rotDiff(a, b) > (geomTol > 1e-6 ? 2e-3 : 1e-6)) {
                    out.add(new Mismatch(Msg.of("charter.export.equiv.kind.noteChanged"), rn.origin(), a.beat(),
                            Msg.of("charter.export.equiv.detail.geometry")));
                    continue;
                }
                if (a.noteType() == NoteType.HOLD && a.holdGroup() >= 0) {
                    String rk = rtTrack.id + ":" + a.holdGroup(), ok = opt1.track().id + ":" + b.holdGroup();
                    String prev = holdMap.putIfAbsent(rk, ok);
                    String back = holdBack.putIfAbsent(ok, rk);
                    if ((prev != null && !prev.equals(ok)) || (back != null && !back.equals(rk)) || b.holdGroup() < 0) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.holdGroup"), rn.origin(), a.beat(),
                                Msg.of("charter.export.equiv.detail.holdGroup")));
                    }
                }
                if (rtTrack.sameMotion(opt1.track()) && a.equals(b)) continue;
                List<Double> speeds = o.tier().atLeast(ExportOptions.Tier.MAX)
                        ? List.of(ChartSim.DEFAULT_SPEED, o.minPlayerSpeed()) : List.of(ChartSim.DEFAULT_SPEED);
                for (double speed : speeds) {
                    ChartSim.Window w = sim.visible(refRuntime, a, speed);
                    if (w.empty()) continue;
                    double da = sim.distance(refRuntime, a.beat(), speed), db = sim.distance(opt1.runtime(), b.beat(), speed);
                    for (double beat : ChartSim.samples(w, NOTE_SAMPLES)) {
                        PoseMath.NotePose pa = sim.pose(refRuntime, a, da, beat, speed);
                        PoseMath.NotePose pb = sim.pose(opt1.runtime(), b, db, beat, speed);
                        double d = Math.sqrt(sq(pa.x() - pb.x()) + sq(pa.y() - pb.y()) + sq(pa.z() - pb.z()));
                        double ang = quatAngle(pa, pb);
                        double sc = Math.max(rel(pa.sx(), pb.sx()), Math.max(rel(pa.sy(), pb.sy()), rel(pa.sz(), pb.sz())));
                        if (d > posTol || ang > angTol || sc > scaleTol) {
                            out.add(new Mismatch(Msg.of("charter.export.equiv.kind.notePath"), rn.origin(), beat,
                                    Msg.of("charter.export.equiv.detail.trackDeviation",
                                            String.format(Locale.ROOT, "%.0f", speed), String.format(Locale.ROOT, "%.4f", d),
                                            String.format(Locale.ROOT, "%.3f", ang), String.format(Locale.ROOT, "%.4f", sc))));
                            break;
                        }
                    }
                }
            }
        }
    }

    private static boolean identicalUnbound(List<ExportIr.IrEffect> a, List<ExportIr.IrEffect> b) {
        if (a.size() != b.size()) return false;
        for (int i=0; i<a.size(); i++) {
            var left = a.get(i);
            var right = b.get(i);
            if (left.type == EffectType.TEXT_DISPLAY_SYNC_TRACK || left.type != right.type
                    || left.beat != right.beat || !left.props.equals(right.props)) return false;
        }
        return true;
    }

    private static void displays(ExportIr ref, ExportIr opt, ExportOptions o, ChartSim sim, List<Mismatch> out, int limit) {
        Map<String, List<ExportIr.IrEffect>> refById = DisplaySim.byId(ref.effects);
        Map<String, List<ExportIr.IrEffect>> optById = DisplaySim.byId(opt.effects);
        Map<Integer, Track> refTracks = new HashMap<>(), optTracks = new HashMap<>();
        for (ExportIr.IrTrack t : ref.tracks) refTracks.put(t.id, t.toTrack());
        for (ExportIr.IrTrack t : opt.tracks) optTracks.put(t.id, t.toTrack());
        int opTol = o.opacityTolerance() * 2 + 2;
        for (Map.Entry<String, List<ExportIr.IrEffect>> entry : refById.entrySet()) {
            if (out.size() >= limit) return;
            String id = entry.getKey();
            ExportIr.DisplayAlias alias = opt.displayAliases.get(id);
            String optId = alias == null ? id : alias.id();
            Matrix4f cell = alias == null || alias.cell() == null ? null : new Matrix4f().set(alias.cell());
            List<ExportIr.IrEffect> rfx = entry.getValue();
            List<ExportIr.IrEffect> ofx = optById.getOrDefault(optId, List.of());
            // Exact structural equality is stronger than sampled poses. Bound
            // displays still need simulation against both sets of track data.
            if (alias == null && identicalUnbound(rfx, ofx)) continue;
            Msg origin = Msg.of("charter.export.origin.display", rfx.getFirst().origin, id);
            for (double[] life : DisplaySim.lifetimes(rfx, ref.endBeat)) {
                double a = life[0], b = life[1];
                for (int i = 0; i < DISPLAY_SAMPLES; i++) {
                    double beat = a + (b - a) * i / DISPLAY_SAMPLES;
                    DisplaySim.State rs = DisplaySim.at(rfx, beat, refTracks::get, sim);
                    DisplaySim.State os = DisplaySim.at(ofx, beat, optTracks::get, sim);
                    if (!rs.alive()) continue;
                    // 完全看不见的展示（空文字、无背景）被删掉是允许的
                    if (!os.alive()) {
                        if (rs.text().isBlank() && (rs.background() >>> 24) == 0) continue;
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.displayMissing"), origin, beat,
                                Msg.of("charter.export.equiv.detail.displayAbsent")));
                        break;
                    }
                    Matrix4f om = cell == null ? os.matrix() : new Matrix4f(os.matrix()).mul(cell);
                    double scale = Math.max(1, rs.matrix().getScale(new org.joml.Vector3f()).length());
                    double tol = 2 * o.positionTolerance() + scale * (Math.toRadians(o.angleTolerance()) * 2 + o.scaleTolerance() * 2) + 1e-4;
                    double dev = DisplaySim.deviation(rs.matrix(), om);
                    if (dev > tol) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.displayPos"), origin, beat,
                                Msg.of("charter.export.equiv.detail.displayDeviation",
                                        String.format(Locale.ROOT, "%.4f", dev), String.format(Locale.ROOT, "%.4f", tol))));
                        break;
                    }
                    if (Math.abs(rs.opacity() - os.opacity()) > opTol) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.displayOpacity"), origin, beat,
                                Msg.of("charter.export.equiv.detail.arrow", rs.opacity(), os.opacity())));
                        break;
                    }
                    if (cell == null && !TextCompaction.canonical(rs.text()).equals(TextCompaction.canonical(os.text()))) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.displayText"), origin, beat,
                                Msg.of("charter.export.equiv.detail.textDiff")));
                        break;
                    }
                    if (cell == null && channelDiff(rs.background(), os.background()) > opTol) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.displayBackground"), origin, beat,
                                Msg.of("charter.export.equiv.detail.arrow", Integer.toHexString(rs.background()),
                                        Integer.toHexString(os.background()))));
                        break;
                    }
                }
            }
            // 反过来：优化后的展示在原谱已经不存在的时刻仍然可见（例如移除被删掉）
            for (double[] life : DisplaySim.lifetimes(ofx, opt.endBeat)) {
                double a = life[0], b = life[1];
                for (int i = 0; i < DISPLAY_SAMPLES; i++) {
                    double beat = a + (b - a) * i / DISPLAY_SAMPLES;
                    DisplaySim.State os = DisplaySim.at(ofx, beat, optTracks::get, sim);
                    if (!os.alive() || (os.text().isBlank() && (os.background() >>> 24) == 0)) continue;
                    if (!DisplaySim.at(rfx, beat, refTracks::get, sim).alive()) {
                        out.add(new Mismatch(Msg.of("charter.export.equiv.kind.displayExtra"), origin, beat,
                                Msg.of("charter.export.equiv.detail.refGone")));
                        break;
                    }
                }
            }
        }
    }

    static int channelDiff(int a, int b) {
        int max = 0;
        for (int shift = 0; shift <= 24; shift += 8) max = Math.max(max, Math.abs(((a >>> shift) & 0xff) - ((b >>> shift) & 0xff)));
        return max;
    }

    private static double rotDiff(Note a, Note b) {
        return Math.max(Math.abs(a.rotationX() - b.rotationX()), Math.max(Math.abs(a.rotationY() - b.rotationY()),
                Math.abs(a.rotationZ() - b.rotationZ())));
    }

    private static double quatAngle(PoseMath.NotePose a, PoseMath.NotePose b) {
        double dot = Math.abs(a.qx() * b.qx() + a.qy() * b.qy() + a.qz() * b.qz() + a.qw() * b.qw());
        return Math.toDegrees(2 * Math.acos(Math.min(1, dot)));
    }

    private static double rel(double a, double b) {
        return Math.abs(a - b) / Math.max(1e-6, Math.max(Math.abs(a), Math.abs(b)));
    }

    private static double sq(double v) {
        return v * v;
    }
}
