// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/Numbers.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

/** 导出用的数字写法：最短且能原样读回；整数不带小数点。 */
public final class Numbers {
    private Numbers() {
    }

    /** 最短表示（Java 19+ 的 {@link Double#toString} 已是最短往返表示）；整数写成 {@code 4}，{@code -0} 写成 {@code 0}。 */
    public static String format(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("非有限数值: " + value);
        if (value == 0) return "0";
        if (value == Math.rint(value) && Math.abs(value) < 1e15) return Long.toString((long) value);
        String s = Double.toString(value);
        // JSON 允许 1.0E-5；把 "E" 统一成小写更常见，但两者都合法，这里保持 Java 写法即可
        return s;
    }

    /** 拍：先还原成最简分数再转回 double，抹掉 {@code += step} 累积的尾差。 */
    public static double beat(double value) {
        return Fraction.ofBeat(value).toDouble();
    }

    /** 量化到 {@code step} 的整数倍（step ≤ 0 原样返回）。 */
    public static double quantize(double value, double step) {
        if (!(step > 0)) return value;
        double q = Math.rint(value / step) * step;
        // 消掉 0.30000000000000004 这类尾差
        return Double.parseDouble(String.format(java.util.Locale.ROOT, "%.10g", q));
    }

    public static boolean near(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }
}
