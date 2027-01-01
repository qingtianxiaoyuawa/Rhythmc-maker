// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/MergePasses.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.*;

/**
 * 标准档的合并（设计 §5.1 T2/T3、§5.2 K3）。
 *
 * <p>文字展示几何（原版 {@code TextDisplayEntityRenderer}：先绕 Y 转 180°、缩放 −0.025、再平移
 * {@code (1 − w/2, −(10·行数 − 1))}）：背景框在展示本地坐标里是 X ∈ [−0.025·w/2, 0.025·(w/2+1)]、
 * Y ∈ [0, 0.25·行数]；第 r 行（从上往下）的字形占 Y ∈ [0.025·(10L−9−10r), 0.025·(10L−1−10r)]，
 * 按行居中。下面的格距与锚点都由此推出。</p>
 */
public final class MergePasses {
    static final int SAMPLES = 12;
    static final double LATTICE_EPS = 1e-3;
    static final double RIGID_EPS = 1e-4;

    private MergePasses() {
    }

    // ================================================================ T2 / T3 文字展示合并

    private enum Kind {BACKGROUND, GLYPH}

    /** 一个可合并的展示：只存活一段、文字不变、不带线性变换。 */
    private record Cell(String id, List<ExportIr.IrEffect> fx, double a, double b, boolean removed, Kind kind,
                        String text, String glyph, String color, int background, boolean shadow,
                        List<Matrix4f> matrices, int[] opacities) {
    }

    private record Placed(Cell cell, int i, int j) {
    }

    static void mergeDisplays(ExportIr ir, ExportOptions options, ChartSim sim, List<Msg> log) {
        Map<Integer, Track> tracks = new HashMap<>();
        for (ExportIr.IrTrack t : ir.tracks) tracks.put(t.id, t.toTrack());
        Map<String, List<Cell>> groups = new LinkedHashMap<>();
        for (Map.Entry<String, List<ExportIr.IrEffect>> e : DisplaySim.byId(ir.effects).entrySet()) {
            // Picture planes have their own bottom anchors. Reborn does not
            // support collapsing them into a FRAME event.
            if (cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.part(e.getKey())) continue;
            Cell c = cell(e.getKey(), e.getValue(), ir, tracks, sim);
            if (c == null) continue;
            String key = c.kind() + "|" + c.a() + "|" + c.b() + "|" + c.removed() + "|" + c.shadow() + "|"
                    + (c.kind() == Kind.BACKGROUND ? c.text() : c.glyph()) + "|" + Arrays.toString(c.opacities());
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }
        int before = 0, after = 0;
        int[] counter = {0};
        for (List<Cell> group : groups.values()) {
            if (group.size() < 2) continue;
            List<List<Placed>> rigid = rigidSets(group);
            for (List<Placed> set : rigid) {
                if (set.size() < 2) continue;
                int made = set.getFirst().cell().kind() == Kind.BACKGROUND
                        ? mergeBackgrounds(ir, set, options, sim, tracks, counter)
                        : mergeGlyphs(ir, set, options, sim, tracks, counter);
                if (made > 0) {
                    before += set.size();
                    after += made;
                }
            }
        }
        if (before > 0) {
            ir.effects.sort(Comparator.comparingDouble(x -> x.beat));
            log.add(Msg.of("charter.export.pass.merge.displays", before, after));
        } else if (!GlyphMetrics.available()) {
            log.add(Msg.of("charter.export.pass.merge.noGlyphMetrics"));
        }
    }

    private static Cell cell(String id, List<ExportIr.IrEffect> fx, ExportIr ir, Map<Integer, Track> tracks, ChartSim sim) {
        List<double[]> lives = DisplaySim.lifetimes(fx, ir.endBeat);
        if (lives.size() != 1) return null;
        String text = null;
        boolean removed = false;
        for (ExportIr.IrEffect e : fx) {
            if (e.type == EffectType.TEXT_DISPLAY) {
                if (text != null) return null;
                text = e.props.getString("text");
            }
            if (e.type == EffectType.TEXT_DISPLAY_REMOVE) removed = true;
            if (e.type == EffectType.TEXT_DISPLAY_EFFECT) {
                String type = e.subType();
                if ("TEXT".equals(type) || "LINEAR_TRANSFORMATION".equals(type)) return null;
            }
        }
        if (text == null) return null;
        double a = lives.getFirst()[0], b = lives.getFirst()[1];
        if (!(b > a)) return null;
        List<Matrix4f> ms = new ArrayList<>();
        int[] ops = new int[SAMPLES];
        Integer bg = null;
        boolean shadow = false;
        for (int k = 0; k < SAMPLES; k++) {
            double beat = a + (b - a) * k / SAMPLES;
            DisplaySim.State s = DisplaySim.at(fx, beat, tracks::get, sim);
            if (!s.alive()) return null;
            // 透视 / 非居中文本的合并要连同静态外观一起搬，成本大于收益：跳过（安全，少合并一点）
            if (s.seeThrough() || (s.alignment() != null && !"CENTER".equals(s.alignment()))) return null;
            ms.add(s.matrix());
            ops[k] = s.opacity();
            if (bg == null) bg = s.background();
            else if (bg != s.background()) return null;
            shadow = s.shadow();
        }
        int blank = GlyphMetrics.blankWidth(text);
        if (blank >= 0 && (bg >>> 24) != 0) {
            return new Cell(id, fx, a, b, removed, Kind.BACKGROUND, text, null, null, bg, shadow, ms, ops);
        }
        if (bg != 0) return null;
        String canon = TextCompaction.canonical(text);
        // 规范形「[颜色]字」：恰好一个可见字形
        if (!canon.startsWith("[") || canon.indexOf(']') < 0) return null;
        String color = canon.substring(1, canon.indexOf(']'));
        String glyph = canon.substring(canon.indexOf(']') + 1);
        if (glyph.codePointCount(0, glyph.length()) != 1 || GlyphMetrics.advance(glyph) <= 0) return null;
        return new Cell(id, fx, a, b, removed, Kind.GLYPH, text, glyph, color, 0, shadow, ms, ops);
    }

    /** 本地格距：背景块 = 背景框大小；字形 = 前进宽度 × 行高。 */
    private static double dx(Cell c) {
        return c.kind() == Kind.BACKGROUND ? 0.025 * (GlyphMetrics.blankWidth(c.text()) + 1) : 0.025 * GlyphMetrics.advance(c.glyph());
    }

    private static final double DY = 0.25;

    /** 以第一个格为参考，找出相对矩阵恒为「本地平面内整数格平移」的成员。 */
    private static List<List<Placed>> rigidSets(List<Cell> group) {
        List<List<Placed>> sets = new ArrayList<>();
        List<Cell> rest = new ArrayList<>(group);
        while (rest.size() >= 2) {
            Cell ref = rest.removeFirst();
            double dx = dx(ref);
            List<Placed> set = new ArrayList<>();
            set.add(new Placed(ref, 0, 0));
            Set<String> used = new HashSet<>();
            used.add("0,0");
            Iterator<Cell> it = rest.iterator();
            while (it.hasNext()) {
                Cell c = it.next();
                Matrix4f rel0 = relative(ref.matrices().getFirst(), c.matrices().getFirst());
                if (rel0 == null || !pureTranslation(rel0)) continue;
                boolean rigid = true;
                for (int k = 1; k < SAMPLES && rigid; k++) {
                    Matrix4f rel = relative(ref.matrices().get(k), c.matrices().get(k));
                    rigid = rel != null && maxDiff(rel, rel0) <= RIGID_EPS;
                }
                if (!rigid) continue;
                Vector3f t = rel0.getTranslation(new Vector3f());
                double fi = t.x / dx, fj = t.y / DY;
                long i = Math.round(fi), j = Math.round(fj);
                if (Math.abs(fi - i) > LATTICE_EPS || Math.abs(fj - j) > LATTICE_EPS || Math.abs(t.z) > LATTICE_EPS) continue;
                if (!used.add(i + "," + j)) continue;
                set.add(new Placed(c, (int) i, (int) j));
                it.remove();
            }
            sets.add(set);
        }
        return sets;
    }

    private static Matrix4f relative(Matrix4f ref, Matrix4f other) {
        Matrix4f inv = new Matrix4f(ref);
        if (Math.abs(inv.determinant()) < 1e-12) return null;
        return inv.invert().mul(other);
    }

    private static boolean pureTranslation(Matrix4f m) {
        return Math.abs(m.m00() - 1) < RIGID_EPS && Math.abs(m.m11() - 1) < RIGID_EPS && Math.abs(m.m22() - 1) < RIGID_EPS
                && Math.abs(m.m01()) < RIGID_EPS && Math.abs(m.m02()) < RIGID_EPS && Math.abs(m.m10()) < RIGID_EPS
                && Math.abs(m.m12()) < RIGID_EPS && Math.abs(m.m20()) < RIGID_EPS && Math.abs(m.m21()) < RIGID_EPS;
    }

    private static double maxDiff(Matrix4f a, Matrix4f b) {
        float[] x = a.get(new float[16]), y = b.get(new float[16]);
        double m = 0;
        for (int i = 0; i < 16; i++) m = Math.max(m, Math.abs(x[i] - y[i]));
        return m;
    }

    /** T3a：每种颜色贪心最大矩形；返回生成的展示数（不划算时返回 0、不改动）。 */
    private static int mergeBackgrounds(ExportIr ir, List<Placed> set, ExportOptions options, ChartSim sim,
                                        Map<Integer, Track> tracks, int[] counter) {
        Map<String, Placed> grid = new HashMap<>();
        for (Placed p : set) grid.put(p.i() + "," + p.j(), p);
        List<Placed> order = new ArrayList<>(set);
        order.sort(Comparator.comparingInt((Placed p) -> -p.j()).thenComparingInt(Placed::i));
        Set<String> done = new HashSet<>();
        record Rect(int i, int j0, int kx, int ky, int color, List<Placed> members) {
        }
        List<Rect> rects = new ArrayList<>();
        for (Placed p : order) {
            if (done.contains(p.i() + "," + p.j())) continue;
            int color = p.cell().background();
            int kx = 1;
            while (sameColor(grid, done, p.i() + kx, p.j(), color)) kx++;
            int ky = 1;
            outer:
            while (true) {
                for (int x = 0; x < kx; x++) if (!sameColor(grid, done, p.i() + x, p.j() - ky, color)) break outer;
                ky++;
            }
            List<Placed> members = new ArrayList<>();
            for (int y = 0; y < ky; y++) for (int x = 0; x < kx; x++) {
                String key = (p.i() + x) + "," + (p.j() - y);
                done.add(key);
                members.add(grid.get(key));
            }
            rects.add(new Rect(p.i(), p.j() - ky + 1, kx, ky, color, members));
        }
        if (rects.size() >= set.size()) return 0;
        Cell ref = set.getFirst().cell();
        double dx = dx(ref);
        float x0 = (float) (-0.025 * GlyphMetrics.blankWidth(ref.text()) / 2);
        for (Rect r : rects) {
            Matrix4f offset = new Matrix4f().translate((float) (r.i() * dx), (float) (r.j0() * DY), 0)
                    .translate(x0, 0, 0).scale(r.kx(), r.ky(), 1).translate(-x0, 0, 0);
            String id = "m" + Integer.toString(counter[0]++, 36);
            emitMerged(ir, id, ref, ref.text(), offset, r.color(), options, sim, tracks, r.members());
        }
        return rects.size();
    }

    private static boolean sameColor(Map<String, Placed> grid, Set<String> done, int i, int j, int color) {
        String key = i + "," + j;
        Placed p = grid.get(key);
        return p != null && !done.contains(key) && p.cell().background() == color;
    }

    /** T3b：整组拼成一段多行文字（同色相邻共用颜色码，空位用空白补齐，行尾零宽保护）。 */
    private static int mergeGlyphs(ExportIr ir, List<Placed> set, ExportOptions options, ChartSim sim,
                                   Map<Integer, Track> tracks, int[] counter) {
        Cell ref = set.getFirst().cell();
        int adv = GlyphMetrics.advance(ref.glyph());
        int imin = Integer.MAX_VALUE, imax = Integer.MIN_VALUE, jmin = Integer.MAX_VALUE, jmax = Integer.MIN_VALUE;
        Map<String, Placed> grid = new HashMap<>();
        for (Placed p : set) {
            grid.put(p.i() + "," + p.j(), p);
            imin = Math.min(imin, p.i());
            imax = Math.max(imax, p.i());
            jmin = Math.min(jmin, p.j());
            jmax = Math.max(jmax, p.j());
        }
        int n = imax - imin + 1, lines = jmax - jmin + 1;
        String pad = GlyphMetrics.pad(adv);
        if (pad == null && set.size() < n * lines) return 0;
        StringBuilder text = new StringBuilder();
        for (int j = jmax; j >= jmin; j--) {
            if (j < jmax) text.append('\n');
            String current = null;
            for (int i = imin; i <= imax; i++) {
                Placed p = grid.get(i + "," + j);
                if (p == null) {
                    text.append(pad);
                    if (pad.contains("§r")) current = null;
                    continue;
                }
                String color = p.cell().color().isEmpty() ? "FFFFFF" : p.cell().color();
                if (!color.equals(current)) {
                    text.append('#').append(color);
                    current = color;
                }
                text.append(p.cell().glyph());
            }
            text.append('‌');
        }
        if (text.length() > DotLimits.MAX_CHARS) return 0;
        double dx = 0.025 * adv;
        Matrix4f offset = new Matrix4f().translate((float) (dx * (imin + (n - 1) / 2.0)), (float) (DY * jmin), 0);
        String id = "m" + Integer.toString(counter[0]++, 36);
        emitMerged(ir, id, ref, text.toString(), offset, 0, options, sim, tracks, set);
        return 1;
    }

    /** 文字展示一段文字的上限（与特效校验一致）。 */
    private static final class DotLimits {
        static final int MAX_CHARS = 4096;
    }

    /**
     * 生成合并后的展示：创建（位姿取首帧分解）+ 阴影 + 覆盖整段存活的 FRAME 链（矩阵 = 参考格 × 偏移，
     * 透明度跟参考格，背景 = 这块的颜色）+ 移除；删掉成员的全部特效并登记映射。
     */
    private static void emitMerged(ExportIr ir, String id, Cell ref, String text, Matrix4f offset, int background,
                                   ExportOptions options, ChartSim sim, Map<Integer, Track> tracks, List<Placed> members) {
        double a = ref.a(), b = ref.b();
        int ticks = sim.ticksBetween(a, b);
        List<FrameFitter.Sample> samples = new ArrayList<>();
        double msA = sim.ms(a);
        for (int k = 0; k <= ticks; k++) {
            double beat = k == ticks ? b - 1e-9 : sim.beat(msA + k * ChartSim.TICK_MS);
            DisplaySim.State s = DisplaySim.at(ref.fx(), beat, tracks::get, sim);
            samples.add(new FrameFitter.Sample(k == ticks ? b : beat, new Matrix4f(s.matrix()).mul(offset), s.opacity(), background));
        }
        List<ExportIr.IrEffect> out = new ArrayList<>();
        Matrix4f first = samples.getFirst().matrix();
        JSONObject create = new JSONObject();
        create.put("id", id);
        create.put("text", text);
        Vector3f t = first.getTranslation(new Vector3f()), s = first.getScale(new Vector3f());
        Vector3f euler = new Matrix4f(first).normalize3x3().getEulerAnglesXYZ(new Vector3f());
        create.put("position", vec(t.x, t.y, t.z));
        create.put("rotation", vec(Math.toDegrees(euler.x), Math.toDegrees(euler.y), Math.toDegrees(euler.z)));
        create.put("scale", vec(s.x, s.y, s.z));
        create.put("lineWidth", 100_000);
        Msg origin = Msg.of("charter.export.origin.merged", ref.fx().getFirst().origin, members.size());
        out.add(new ExportIr.IrEffect(EffectType.TEXT_DISPLAY, a, create, origin));
        if (ref.shadow()) {
            JSONObject shadow = new JSONObject();
            shadow.put("id", id);
            shadow.put("type", "SHADOW");
            shadow.put("shadowed", true);
            out.add(new ExportIr.IrEffect(EffectType.TEXT_DISPLAY_EFFECT, a, shadow, origin));
        }
        List<FrameFitter.Segment> segments = samples.size() < 2 ? List.of(new FrameFitter.Segment(0, 0))
                : FrameFitter.fit(samples, FrameFitter.Tolerance.of(options));
        JSONObject lastStill = null;
        for (int i = 0; i < segments.size(); i++) {
            FrameFitter.Sample sa = samples.get(segments.get(i).from()), sb = samples.get(segments.get(i).to());
            boolean still = DisplaySim.deviation(sa.matrix(), sb.matrix()) <= 1e-6 && sa.opacity() == sb.opacity();
            double span = Math.max(1e-6, sb.beat() - sa.beat());
            if (still && lastStill != null) {
                lastStill.put("spanBeats", DisplayPasses.round(lastStill.getDoubleValue("spanBeats") + span));
                continue;
            }
            JSONObject p = new JSONObject();
            p.put("id", id);
            p.put("type", "FRAME");
            p.put("spanBeats", DisplayPasses.round(span));
            p.put("snap", i == 0);
            p.put("from", FrameFitter.state(sa.matrix(), sa.opacity(), sa.background()));
            if (!still) p.put("to", FrameFitter.state(sb.matrix(), sb.opacity(), sb.background()));
            out.add(new ExportIr.IrEffect(EffectType.TEXT_DISPLAY_EFFECT, sa.beat(), p, origin));
            lastStill = still ? p : null;
        }
        if (ref.removed()) {
            JSONObject remove = new JSONObject();
            remove.put("id", id);
            out.add(new ExportIr.IrEffect(EffectType.TEXT_DISPLAY_REMOVE, b, remove, origin));
        }
        Set<ExportIr.IrEffect> drop = Collections.newSetFromMap(new IdentityHashMap<>());
        Matrix4f inverseOffset = new Matrix4f(offset).invert();
        Matrix4f refInverse = new Matrix4f(ref.matrices().getFirst()).invert();
        for (Placed m : members) {
            drop.addAll(m.cell().fx());
            // 成员 = 合并展示 × cell：cell = offset⁻¹ × 参考⁻¹ × 成员（首帧，刚体保证全程不变）
            Matrix4f cell = new Matrix4f(inverseOffset).mul(refInverse).mul(m.cell().matrices().getFirst());
            ir.displayAliases.put(originalId(ir, m.cell().id()), new ExportIr.DisplayAlias(id, cell.get(new float[16])));
        }
        ir.effects.removeIf(drop::contains);
        ir.effects.addAll(out);
    }

    /** 成员 id 若本身是改名后的结果，登记到它的原始 id 上。 */
    private static String originalId(ExportIr ir, String current) {
        for (Map.Entry<String, ExportIr.DisplayAlias> e : ir.displayAliases.entrySet()) {
            if (e.getValue().id().equals(current) && e.getValue().cell() == null) return e.getKey();
        }
        return current;
    }

    private static JSONArray vec(double x, double y, double z) {
        return new JSONArray(List.of(DisplayPasses.round(x), DisplayPasses.round(y), DisplayPasses.round(z)));
    }

    // ================================================================ K3 相同 Track 合并

    /** 事件完全相同、入场动画相同的玩家 Track 合并（前提见设计 §5.2）；返回合并掉的 Track 数。 */
    static int mergeTracks(ExportIr ir, ExportOptions options, ChartSim sim, Diagnostic.Sink sink, List<Msg> log) {
        List<ExportIr.IrTrack> players = new ArrayList<>();
        for (ExportIr.IrTrack t : ir.tracks) if (!t.internal && !t.notes.isEmpty()) players.add(t);
        players.sort(Comparator.comparingInt(t -> t.id));
        Set<ExportIr.IrTrack> merged = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<Integer, Integer> remap = new HashMap<>();
        int count = 0;
        for (int x = 0; x < players.size(); x++) {
            ExportIr.IrTrack keep = players.get(x);
            if (merged.contains(keep)) continue;
            for (int y = x + 1; y < players.size(); y++) {
                ExportIr.IrTrack other = players.get(y);
                if (merged.contains(other) || !keep.sameMotion(other)) continue;
                Msg reason = blocker(ir, keep, other, options);
                if (reason != null) {
                    sink.info("TRACK_MERGE_SKIPPED", other.origin, Double.NaN,
                            Msg.of("charter.export.pass.merge.skipped", keep.origin, reason));
                    continue;
                }
                absorb(keep, other);
                merged.add(other);
                remap.put(other.id, keep.id);
                count++;
            }
        }
        if (count == 0) return 0;
        ir.tracks.removeIf(merged::contains);
        for (ExportIr.IrEffect e : ir.effects) {
            if (e.type == EffectType.TEXT_DISPLAY_SYNC_TRACK && e.props.get("track") instanceof Number n
                    && remap.containsKey(n.intValue())) {
                e.props.put("track", remap.get(n.intValue()));
            } else if (e.type == EffectType.HIDE_NOTES) {
                JSONArray ids = e.props.getJSONArray("tracks");
                if (ids != null) ids.removeIf(v -> v instanceof Number n && remap.containsKey(n.intValue()));
            }
        }
        log.add(Msg.of("charter.export.pass.merge.tracks", count));
        return count;
    }

    /** 不能合并的原因（翻译键）；可以合并返回 null。 */
    private static Msg blocker(ExportIr ir, ExportIr.IrTrack a, ExportIr.IrTrack b, ExportOptions options) {
        for (ExportIr.IrEffect e : ir.effects) {
            if (e.type != EffectType.HIDE_NOTES) continue;
            JSONArray ids = e.props.getJSONArray("tracks");
            boolean ha = ids != null && ids.contains(a.id), hb = ids != null && ids.contains(b.id);
            if (ha != hb) return Msg.of("charter.export.pass.merge.blocker.hideNotes");
        }
        boolean clusters = false;
        for (ExportIr.IrNote x : a.notes) {
            for (ExportIr.IrNote y : b.notes) {
                Note p = x.note(), q = y.note();
                double dt = Math.abs(p.beat() - q.beat());
                boolean close = Math.abs(p.posX() - q.posX()) < half(p.scaleX()) + half(q.scaleX())
                        && Math.abs(p.posY() - q.posY()) < half(p.scaleY()) + half(q.scaleY());
                if (close && dt < 1.0 && (tapLike(p) || tapLike(q))) return Msg.of("charter.export.pass.merge.blocker.clickOverlap");
                if (dt < 1e-6 && tapLike(p) && tapLike(q) && touches(p, q)) clusters = true;
            }
        }
        if (clusters && !options.tier().atLeast(ExportOptions.Tier.MAX)) return Msg.of("charter.export.pass.merge.blocker.cluster");
        return null;
    }

    private static boolean tapLike(Note n) {
        return n.noteType() == NoteType.TAP || n.noteType() == NoteType.LOOK;
    }

    private static double half(float scale) {
        return Math.max(0.5 * Math.abs(scale), 0.5) + 0.15;
    }

    private static boolean touches(Note a, Note b) {
        return Math.abs(a.posX() - b.posX()) <= (Math.abs(a.scaleX()) + Math.abs(b.scaleX())) * 0.5 + 1e-6
                && Math.abs(a.posY() - b.posY()) <= (Math.abs(a.scaleY()) + Math.abs(b.scaleY())) * 0.5 + 1e-6
                && Math.abs(a.posZ() - b.posZ()) <= (Math.abs(a.scaleZ()) + Math.abs(b.scaleZ())) * 0.5 + 1e-6;
    }

    /** 把 other 的音符并进 keep：holdGroup 加偏移避免撞号，按拍稳定归并。 */
    private static void absorb(ExportIr.IrTrack keep, ExportIr.IrTrack other) {
        int offset = 0;
        for (ExportIr.IrNote n : keep.notes) offset = Math.max(offset, n.note().holdGroup() + 1);
        List<ExportIr.IrNote> all = new ArrayList<>(keep.notes);
        for (ExportIr.IrNote n : other.notes) {
            Note x = n.note();
            if (x.holdGroup() >= 0) {
                x = new Note(x.noteType(), x.beat(), x.posX(), x.posY(), x.posZ(), x.scaleX(), x.scaleY(), x.scaleZ(),
                        x.rotationX(), x.rotationY(), x.rotationZ(), x.holdGroup() + offset, x.animation());
            }
            all.add(n.withNote(x));
        }
        all.sort(Comparator.comparingDouble(n -> n.note().beat()));
        keep.notes.clear();
        keep.notes.addAll(all);
    }
}
