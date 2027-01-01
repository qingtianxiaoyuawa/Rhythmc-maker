// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, persistence/Fraction.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.math.BigDecimal;

/**
 * RMCD 精确有理数（num/den，始终约分、den &gt; 0）。
 *
 * <p>写入规则（见 {@code .agent/RMCD-FORMAT.md} §7）：
 * 音乐网格值（拍）用 {@link #ofBeat(double)}（较宽容差，吸收编辑累加误差）；
 * 普通数值（事件值 / BPM）用 {@link #ofDouble(double)}（严格容差）；
 * 两者都通过连分数重建，失败时回落到最短十进制表示。</p>
 */
public record Fraction(long num, long den) {

    /** 分母上限（JS 工具安全）。 */
    public static final long MAX_DEN = 1_000_000_000L;
    /** 分子上限（2^53）。 */
    public static final long MAX_NUM = 1L << 53;

    public static final Fraction ZERO = new Fraction(0L, 1L);

    public Fraction {
        if (den == 0L) {
            throw new IllegalArgumentException("charter.persist.denominatorZero");
        }
        if (den < 0L) {
            num = -num;
            den = -den;
        }
        long gcd = gcd(Math.abs(num), den);
        if (gcd > 1L) {
            num /= gcd;
            den /= gcd;
        }
        if (den > MAX_DEN || Math.abs(num) > MAX_NUM) {
            throw new IllegalArgumentException("charter.persist.fraction.outOfRange");
        }
    }

    public static Fraction of(long num, long den) {
        return new Fraction(num, den);
    }

    /** 拍（音乐网格）：容差 |v| × 1e-9 + 1e-12，吸收编辑期的浮点累加误差。 */
    public static Fraction ofBeat(double beat) {
        return ofDouble(beat, 1.0E-9);
    }

    /** 普通数值（BPM / 事件值）：严格容差，保证往返稳定。 */
    public static Fraction ofDouble(double value) {
        return ofDouble(value, 1.0E-12);
    }

    /** 连分数重建；在给定相对容差内取最小分母解。 */
    public static Fraction ofDouble(double value, double relTolerance) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("charter.persist.fraction.nonFinite");
        }
        boolean negative = value < 0d;
        double abs = Math.abs(value);
        if (abs == 0d) {
            return ZERO;
        }
        double integer = Math.rint(abs);
        if (Math.abs(abs - integer) < 1.0E-15 && integer <= (double) MAX_NUM) {
            return negative ? new Fraction(-(long) integer, 1L) : new Fraction((long) integer, 1L);
        }
        double tolerance = abs * relTolerance + 1.0E-15;
        long n0 = 0L;
        long d0 = 1L;
        long n1 = 1L;
        long d1 = 0L;
        double x = abs;
        for (int i = 0; i < 64; i++) {
            long a = (long) Math.floor(x);
            long n2;
            long d2;
            try {
                n2 = Math.addExact(Math.multiplyExact(a, n1), n0);
                d2 = Math.addExact(Math.multiplyExact(a, d1), d0);
            } catch (ArithmeticException overflow) {
                break;
            }
            if (d2 <= 0L || d2 > MAX_DEN || Math.abs(n2) > MAX_NUM) {
                break;
            }
            double candidate = (double) n2 / (double) d2;
            if (Math.abs(candidate - abs) <= tolerance) {
                return negative ? new Fraction(-n2, d2) : new Fraction(n2, d2);
            }
            n0 = n1;
            d0 = d1;
            n1 = n2;
            d1 = d2;
            double frac = x - (double) a;
            if (frac < 1.0E-15) {
                break;
            }
            x = 1.0d / frac;
        }
        return ofDecimal(value, negative);
    }

    /** 回落路径：最短十进制表示 → 分数（任意有限 double 都可表达，但可能超限）。 */
    private static Fraction ofDecimal(double value, boolean negative) {
        BigDecimal decimal = new BigDecimal(Double.toString(Math.abs(value))).stripTrailingZeros();
        long num = decimal.unscaledValue().longValueExact();
        int scale = decimal.scale();
        long den = 1L;
        if (scale > 0) {
            den = pow10(scale);
        } else if (scale < 0) {
            num = Math.multiplyExact(num, pow10(-scale));
        }
        return negative ? new Fraction(-num, den) : new Fraction(num, den);
    }

    private static long pow10(int exponent) {
        long value = 1L;
        for (int i = 0; i < exponent; i++) {
            value = Math.multiplyExact(value, 10L);
        }
        return value;
    }

    public double toDouble() {
        return (double) num / (double) den;
    }

    private static long gcd(long a, long b) {
        while (b != 0L) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a == 0L ? 1L : a;
    }
}
