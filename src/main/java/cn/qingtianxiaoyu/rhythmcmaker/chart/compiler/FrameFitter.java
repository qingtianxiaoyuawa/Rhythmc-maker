// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/FrameFitter.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import net.minecraft.util.math.AffineTransformation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * 把逐 tick 的目标画面（矩阵 + 透明度 + 背景）切成尽量少的 FRAME 段（设计 §5.1 T1）：
 * 从段起点往后找「按原版插值连到终点、中间每个 tick 都在误差内」的最远终点（倍增 + 二分）。
 * 约束：每段至少 1 tick；段内旋转 &lt; 90°；透明度不跨 127/128（原版按有符号字节插值）、可见时不低于 4。
 */
public final class FrameFitter {
    static final double MAX_ROTATION_DEG = 90;

    private FrameFitter() {
    }

    /** 一个采样点：拍 + 画面。 */
    public record Sample(double beat, Matrix4f matrix, int opacity, int background) {
    }

    /** 一段：采样下标 [from, to]。 */
    public record Segment(int from, int to) {
    }

    public record Tolerance(double position, double angleDeg, double scale, int opacity) {
        static Tolerance of(ExportOptions o) {
            return new Tolerance(o.positionTolerance(), o.angleTolerance(), o.scaleTolerance(), o.opacityTolerance());
        }

        double matrix(Matrix4f m) {
            double s = Math.max(1, m.getScale(new org.joml.Vector3f()).length());
            return position + s * (Math.toRadians(angleDeg) + scale);
        }
    }

    public static List<Segment> fit(List<Sample> samples, Tolerance tol) {
        List<Segment> out = new ArrayList<>();
        int n = samples.size();
        int s = 0;
        while (s < n - 1) {
            int good = s + 1;
            int step = 1;
            int bad = -1;
            while (true) {
                int candidate = Math.min(n - 1, s + step * 2);
                if (candidate <= good) break;
                if (fits(samples, s, candidate, tol)) {
                    good = candidate;
                    step *= 2;
                    if (candidate == n - 1) break;
                } else {
                    bad = candidate;
                    break;
                }
            }
            if (bad > 0) {
                int lo = good, hi = bad;
                while (hi - lo > 1) {
                    int mid = (lo + hi) >>> 1;
                    if (fits(samples, s, mid, tol)) lo = mid;
                    else hi = mid;
                }
                good = lo;
            }
            out.add(new Segment(s, good));
            s = good;
        }
        if (out.isEmpty() && n == 1) out.add(new Segment(0, 0));
        return out;
    }

    /** 从 a 到 b 按原版插值，中间每个采样点都在误差内。 */
    static boolean fits(List<Sample> samples, int a, int b, Tolerance tol) {
        Sample sa = samples.get(a), sb = samples.get(b);
        if (crosses(sa.opacity(), sb.opacity())) return b == a + 1;
        if (rotationDeg(sa.matrix(), sb.matrix()) >= MAX_ROTATION_DEG) return false;
        double span = sb.beat() - sa.beat();
        AffineTransformation ta = new AffineTransformation(sa.matrix()), tb = new AffineTransformation(sb.matrix());
        for (int k = a + 1; k < b; k++) {
            Sample sk = samples.get(k);
            double t = span <= 0 ? 1 : (sk.beat() - sa.beat()) / span;
            Matrix4f m = DisplaySim.interpolate(ta, tb, (float) t);
            if (DisplaySim.deviation(m, sk.matrix()) > tol.matrix(sk.matrix())) return false;
            int op = (int) Math.round(sa.opacity() + (sb.opacity() - sa.opacity()) * t);
            if (Math.abs(op - sk.opacity()) > tol.opacity()) return false;
            if (EquivalenceChecker.channelDiff(DisplaySim.lerpArgb(sa.background(), sb.background(), t), sk.background())
                    > tol.opacity()) return false;
        }
        return true;
    }

    static boolean crosses(int a, int b) {
        return (a <= 127) != (b <= 127);
    }

    /** 两个矩阵旋转部分的夹角（度）。 */
    static double rotationDeg(Matrix4f a, Matrix4f b) {
        Quaternionf qa = rotation(a), qb = rotation(b);
        double dot = Math.abs(qa.x * qb.x + qa.y * qb.y + qa.z * qb.z + qa.w * qb.w);
        return Math.toDegrees(2 * Math.acos(Math.min(1, dot)));
    }

    private static Quaternionf rotation(Matrix4f m) {
        Matrix3f r = new Matrix3f();
        m.get3x3(r);
        try {
            r.normal();
            org.joml.Vector3f c0 = r.getColumn(0, new org.joml.Vector3f()).normalize();
            org.joml.Vector3f c1 = r.getColumn(1, new org.joml.Vector3f()).normalize();
            org.joml.Vector3f c2 = r.getColumn(2, new org.joml.Vector3f()).normalize();
            if (!Float.isFinite(c0.x) || !Float.isFinite(c1.x) || !Float.isFinite(c2.x)) return new Quaternionf();
            return new Quaternionf().setFromNormalized(new Matrix3f(c0, c1, c2));
        } catch (RuntimeException e) {
            return new Quaternionf();
        }
    }

    /** 画面状态 → FRAME 的 from / to 对象。 */
    public static JSONObject state(Matrix4f m, int opacity, int background) {
        JSONArray matrix = new JSONArray();
        float[] f = m.get(new float[16]);
        for (float v : f) matrix.add(Math.round(v * 1e5) / 1e5);
        JSONObject j = new JSONObject();
        j.put("matrix", matrix);
        j.put("opacity", visible(opacity));
        j.put("background", background);
        return j;
    }

    /** 原版 0..3 当作不透明：可见时至少 4。 */
    static int visible(int opacity) {
        return Math.max(4, Math.min(255, opacity));
    }
}
