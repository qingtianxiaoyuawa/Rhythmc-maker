// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/DisplaySim.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import net.minecraft.util.math.AffineTransformation;
import org.joml.Matrix4f;

import java.util.*;
import java.util.function.IntFunction;

/**
 * 文字展示时间线模拟：按特效顺序重放某个 id 的创建 / SyncTrack / FRAME / 透明度 / 文字 / 背景 / 移除，
 * 求任意拍的画面状态。FRAME 段内按原版插值模型（{@link AffineTransformation#interpolate}：平移缩放线性、旋转球面插值）。
 * 矩阵与 {@code GpTextDisplay} 相同：{@code translate × rotateXYZ × scale}。
 */
public final class DisplaySim {
    private DisplaySim() {
    }

    /** 某拍的画面状态（{@code seeThrough} / {@code alignment} 只影响合并与等价检查，不参与插值）。 */
    public record State(boolean alive, Matrix4f matrix, int opacity, String text, int background, boolean shadow,
                        boolean seeThrough, String alignment) {
    }

    /** 同 id 的特效（保持全局顺序）。 */
    public static Map<String, List<ExportIr.IrEffect>> byId(List<ExportIr.IrEffect> effects) {
        Map<String, List<ExportIr.IrEffect>> map = new LinkedHashMap<>();
        for (ExportIr.IrEffect e : effects) {
            if (!isDisplayFamily(e.type)) continue;
            String id = e.id();
            if (id != null) map.computeIfAbsent(id, k -> new ArrayList<>()).add(e);
        }
        return map;
    }

    static boolean isDisplayFamily(EffectType type) {
        return type == EffectType.TEXT_DISPLAY || type == EffectType.TEXT_DISPLAY_EFFECT
                || type == EffectType.TEXT_DISPLAY_SYNC_TRACK || type == EffectType.TEXT_DISPLAY_DESYNC_TRACK
                || type == EffectType.TEXT_DISPLAY_REMOVE;
    }

    /** 存活区间 [创建, 移除)；没移除的到 {@code end}。 */
    public static List<double[]> lifetimes(List<ExportIr.IrEffect> fx, double end) {
        List<double[]> list = new ArrayList<>();
        double start = Double.NaN;
        for (ExportIr.IrEffect e : fx) {
            if (e.type == EffectType.TEXT_DISPLAY && Double.isNaN(start)) start = e.beat;
            else if (e.type == EffectType.TEXT_DISPLAY_REMOVE && !Double.isNaN(start)) {
                list.add(new double[]{start, e.beat});
                start = Double.NaN;
            }
        }
        if (!Double.isNaN(start)) list.add(new double[]{start, Math.max(start, end)});
        return list;
    }

    /** {@code beat} 时的状态（重放所有拍 ≤ beat 的特效）。 */
    public static State at(List<ExportIr.IrEffect> fx, double beat, IntFunction<Track> tracks, ChartSim sim) {
        boolean alive = false;
        Matrix4f base = new Matrix4f();
        int opacity = 255, background = 0;
        String text = "";
        boolean shadow = false, seeThrough = false;
        String alignment = "CENTER";
        Track syncTrack = null;
        double syncUntil = 0;
        JSONObject frame = null;
        double frameStart = 0;
        // FRAME 设的透明度 / 背景一直有效，直到之后的 OPACITY / BACKGROUND_COLOR 覆盖（与运行时一致）
        boolean frameOpacity = false, frameBackground = false;
        for (ExportIr.IrEffect e : fx) {
            if (e.beat > beat + 1e-9) break;
            JSONObject p = e.props;
            if (!alive && e.type != EffectType.TEXT_DISPLAY_REMOVE) {
                // Reborn：acquire 一个池里的实体（已 reset 成默认值）
                alive = true;
                base = new Matrix4f();
                opacity = 255;
                background = 0;
                text = "";
                shadow = false;
                seeThrough = false;
                alignment = "CENTER";
                syncTrack = null;
                frame = null;
            }
            if (frame != null && supersedesFrame(e)) {
                // 被接替的 FRAME 留下它在这一刻的透明度 / 背景
                int[] colors = frameColors(frame, frameStart, e.beat);
                if (frameOpacity) opacity = colors[0];
                if (frameBackground) background = colors[1];
                frameOpacity = frameBackground = false;
            }
            switch (e.type) {
                case TEXT_DISPLAY -> {
                    base = trs(p.getJSONArray("position"), p.getJSONArray("rotation"), p.getJSONArray("scale"));
                    text = p.getString("text") == null ? "" : p.getString("text");
                    // 创建效果的可选外观（旧谱面没有这些键 → 运行时默认值）
                    opacity = p.containsKey("opacity") ? p.getIntValue("opacity") : 255;
                    background = p.containsKey("background") ? p.getIntValue("background") : 0;
                    shadow = p.getBooleanValue("shadowed");
                    seeThrough = p.getBooleanValue("seeThrough");
                    alignment = p.getString("alignment") == null ? "CENTER" : p.getString("alignment");
                    frame = null;
                    syncTrack = null;
                }
                case TEXT_DISPLAY_REMOVE -> {
                    alive = false;
                    syncTrack = null;
                    frame = null;
                }
                case TEXT_DISPLAY_SYNC_TRACK -> {
                    syncTrack = p.get("track") instanceof Number n ? tracks.apply(n.intValue()) : null;
                    syncUntil = p.containsKey("durationBeats") ? e.beat + p.getDoubleValue("durationBeats") : Double.POSITIVE_INFINITY;
                    frame = null;
                }
                case TEXT_DISPLAY_DESYNC_TRACK -> {
                    if (syncTrack != null) base = syncMatrix(syncTrack, Math.min(e.beat, syncUntil), sim);
                    syncTrack = null;
                }
                case TEXT_DISPLAY_EFFECT -> {
                    String type = p.getString("type");
                    if (type == null) break;
                    switch (type) {
                        case "TEXT" -> text = p.getString("text") == null ? "" : p.getString("text");
                        case "SHADOW" -> shadow = p.getBooleanValue("shadowed");
                        case "OPACITY" -> {
                            opacity = p.getFloatValue("targetOpacity") >= 0
                                    ? ((int) p.getFloatValue("targetOpacity")) & 0xff : 0;
                            frameOpacity = false;
                        }
                        case "BACKGROUND_COLOR" -> {
                            JSONArray c = p.getJSONArray("color");
                            background = (c.getIntValue(3) & 0xff) << 24 | (c.getIntValue(0) & 0xff) << 16
                                    | (c.getIntValue(1) & 0xff) << 8 | (c.getIntValue(2) & 0xff);
                            frameBackground = false;
                        }
                        case "LINEAR_TRANSFORMATION" -> {
                            base = trs(p.getJSONArray("position"), p.getJSONArray("rotation"), p.getJSONArray("scale"));
                            frame = null;
                        }
                        case "FRAME" -> {
                            if (syncTrack != null) {
                                base = syncMatrix(syncTrack, Math.min(e.beat, syncUntil), sim);
                                syncTrack = null;
                            }
                            frame = p;
                            frameStart = e.beat;
                            frameOpacity = frameBackground = true;
                        }
                        default -> {
                        }
                    }
                }
                default -> {
                }
            }
        }
        if (!alive) return new State(false, new Matrix4f(), 0, "", 0, false, false, "CENTER");
        Matrix4f matrix = base;
        if (syncTrack != null) {
            matrix = syncMatrix(syncTrack, Math.min(beat, syncUntil), sim);
        } else if (frame != null) {
            double t = frameT(frame, frameStart, beat);
            JSONObject from = frame.getJSONObject("from"), to = frame.getJSONObject("to");
            Matrix4f a = matrix(from.getJSONArray("matrix"));
            matrix = to == null ? a : interpolate(a, matrix(to.getJSONArray("matrix")), (float) t);
        }
        if (frame != null) {
            int[] colors = frameColors(frame, frameStart, beat);
            if (frameOpacity) opacity = colors[0];
            if (frameBackground) background = colors[1];
        }
        return new State(true, matrix, opacity, text, background, shadow, seeThrough, alignment);
    }

    /** 会结束当前 FRAME 的特效（之后不再由它决定画面）。 */
    private static boolean supersedesFrame(ExportIr.IrEffect e) {
        if (e.type == EffectType.TEXT_DISPLAY || e.type == EffectType.TEXT_DISPLAY_SYNC_TRACK) return true;
        if (e.type != EffectType.TEXT_DISPLAY_EFFECT) return false;
        String type = e.props.getString("type");
        return "FRAME".equals(type) || "LINEAR_TRANSFORMATION".equals(type);
    }

    private static double frameT(JSONObject frame, double frameStart, double beat) {
        double span = frame.getDoubleValue("spanBeats");
        return span <= 0 ? 1 : Math.max(0, Math.min(1, (beat - frameStart) / span));
    }

    /** FRAME 在 {@code beat} 时的 {透明度, 背景}。 */
    private static int[] frameColors(JSONObject frame, double frameStart, double beat) {
        JSONObject from = frame.getJSONObject("from"), to = frame.getJSONObject("to");
        if (to == null) return new int[]{from.getIntValue("opacity"), from.getIntValue("background")};
        double t = frameT(frame, frameStart, beat);
        return new int[]{
                (int) Math.round(from.getIntValue("opacity") + (to.getIntValue("opacity") - from.getIntValue("opacity")) * t),
                lerpArgb(from.getIntValue("background"), to.getIntValue("background"), t)};
    }

    /** 原版插值：分解成平移 / 左旋 / 缩放 / 右旋后逐项插值。 */
    public static Matrix4f interpolate(Matrix4f a, Matrix4f b, float t) {
        if (t <= 0) return new Matrix4f(a);
        if (t >= 1) return new Matrix4f(b);
        return new AffineTransformation(a).interpolate(new AffineTransformation(b), t).copyMatrix();
    }

    /** 同上，端点已构造好（分解结果缓存在实例里，批量插值时复用）。 */
    static Matrix4f interpolate(AffineTransformation a, AffineTransformation b, float t) {
        if (t <= 0) return a.copyMatrix();
        if (t >= 1) return b.copyMatrix();
        return a.interpolate(b, t).copyMatrix();
    }

    static Matrix4f syncMatrix(Track track, double beat, ChartSim sim) {
        PoseMath.TrackPose s = sim.trackPose(track, beat);
        return new Matrix4f().translate((float) s.tx(), (float) s.ty(), (float) s.tz())
                .rotateXYZ((float) Math.toRadians(s.rx()), (float) Math.toRadians(s.ry()), (float) Math.toRadians(s.rz()))
                .scale(s.sx(), s.sy(), s.sz());
    }

    static Matrix4f trs(JSONArray pos, JSONArray rot, JSONArray scale) {
        Matrix4f m = new Matrix4f();
        if (pos != null) m.translate(pos.getFloatValue(0), pos.getFloatValue(1), pos.getFloatValue(2));
        if (rot != null) m.rotateXYZ((float) Math.toRadians(rot.getFloatValue(0)), (float) Math.toRadians(rot.getFloatValue(1)),
                (float) Math.toRadians(rot.getFloatValue(2)));
        if (scale != null) m.scale(scale.getFloatValue(0), scale.getFloatValue(1), scale.getFloatValue(2));
        return m;
    }

    static Matrix4f matrix(JSONArray values) {
        float[] f = new float[16];
        for (int i = 0; i < 16; i++) f[i] = values.getFloatValue(i);
        return new Matrix4f().set(f);
    }

    static int lerpArgb(int a, int b, double t) {
        int r = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int x = (a >>> shift) & 0xff, y = (b >>> shift) & 0xff;
            r |= ((int) Math.round(x + (y - x) * t) & 0xff) << shift;
        }
        return r;
    }

    /** 两个矩阵画面上的最大偏差（格）：比较原点与三个单位轴端点的世界坐标。 */
    public static double deviation(Matrix4f a, Matrix4f b) {
        double max = 0;
        float[][] points = {{0, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        org.joml.Vector3f pa = new org.joml.Vector3f(), pb = new org.joml.Vector3f();
        for (float[] p : points) {
            a.transformPosition(p[0], p[1], p[2], pa);
            b.transformPosition(p[0], p[1], p[2], pb);
            max = Math.max(max, pa.distance(pb));
        }
        return max;
    }
}
