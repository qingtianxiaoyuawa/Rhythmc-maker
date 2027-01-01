// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/utils/EasingUtils.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;
import java.util.function.Function;

import static java.lang.Math.*;

/*
    LINEAR,
    IN_SINE, OUT_SINE, IN_OUT_SINE,
    IN_QUAD, OUT_QUAD, IN_OUT_QUAD,
    IN_CUBIC, OUT_CUBIC, IN_OUT_CUBIC,
    IN_QUART, OUT_QUART, IN_OUT_QUART,
    IN_QUINT, OUT_QUINT, IN_OUT_QUINT,
    IN_EXPO, OUT_EXPO, IN_OUT_EXPO,
    IN_CIRC, OUT_CIRC, IN_OUT_CIRC,
    IN_BACK, OUT_BACK, IN_OUT_BACK,
    IN_ELASTIC, OUT_ELASTIC, IN_OUT_ELASTIC,
    IN_BOUNCE, OUT_BOUNCE, IN_OUT_BOUNCE,
    IN_SQUARE, OUT_SQUARE, IN_OUT_SQUARE
 */

public class EasingUtils {
    private static final int INTEGRAL_STEPS = 2048;

    private static final List<Function<Double, Number>> EASING_FUNCTIONS = List.of(
            x -> x,
            x -> 1 - cos(x * PI / 2),
            x -> sin(x * PI / 2),
            x -> -(cos(PI * x) - 1) / 2,
            x -> x * x,
            x -> 1 - (1 - x) * (1 - x),
            x -> x < 0.5 ? 2 * x * x : 1 - pow(-2 * x + 2, 2) / 2,
            x -> x * x * x,
            x -> 1 - pow(1 - x, 3),
            x -> x < 0.5 ? 4 * x * x * x : 1 - pow(-2 * x + 2, 3) / 2,
            x -> x * x * x * x,
            x -> 1 - pow(1 - x, 4),
            x -> x < 0.5 ? 8 * x * x * x * x : 1 - pow(-2 * x + 2, 4) / 2,
            x -> x * x * x * x * x,
            x -> 1 - pow(1 - x, 5),
            x -> x < 0.5 ? 16 * x * x * x * x * x : 1 - pow(-2 * x + 2, 5) / 2,
            x -> x == 0 ? 0 : pow(2, 10 * x - 10),
            x -> x == 1 ? 1 : 1 - pow(2, -10 * x),
            x -> x == 0 ? 0 : x == 1 ? 1 : x < 0.5 ? pow(2, 20 * x - 10) / 2 : (2 - pow(2, -20 * x + 10)) / 2,
            x -> 1 - sqrt(1 - pow(x, 2)),
            x -> sqrt(1 - pow(x - 1, 2)),
            x -> x < 0.5 ? (1 - sqrt(1 - pow(2 * x, 2))) / 2 : (sqrt(1 - pow(-2 * x + 2, 2)) + 1) / 2,
            x -> 2.70158 * x * x * x - 1.70158 * x * x,
            x -> 1 + 2.70158 * pow(x - 1, 3) + 1.70158 * pow(x - 1, 2),
            x -> x < 0.5 ? (pow(2 * x, 2) * ((1.70158 * 1.525 + 1) * 2 * x - 1.70158 * 1.525)) / 2 : (pow(2 * x - 2, 2) * ((1.70158 * 1.525 + 1) * (x * 2 - 2) + 1.70158 * 1.525) + 2) / 2,
            x -> x == 0 ? 0 : x == 1 ? 1 : -pow(2, 10 * x - 10) * sin((x * 10 - 10.75) * ((2 * PI) / 3)),
            x -> x == 0 ? 0 : x == 1 ? 1 : pow(2, -10 * x) * sin((x * 10 - 0.75) * ((2 * PI) / 3)) + 1,
            x -> x == 0 ? 0 : x == 1 ? 1 : x < 0.5 ? -(pow(2, 20 * x - 10) * sin((20 * x - 11.125) * ((2 * PI) / 4.5))) / 2 : (pow(2, -20 * x + 10) * sin((20 * x - 11.125) * ((2 * PI) / 4.5))) / 2 + 1,
            x -> 1 - easeOutBounce(1 - x),
            EasingUtils::easeOutBounce,
            x -> x < 0.5 ? (1 - easeOutBounce(1 - 2 * x)) / 2 : (1 + easeOutBounce(2 * x - 1)) / 2,
            x -> x < 1 ? 0 : 1,
            x -> x <= 0 ? 0 : 1,
            x -> x < 0.5 ? 0 : 1
    );
    private static final double[][] EASING_INTEGRALS = buildIntegralTables();

    // t: 0.0 ~ 1.0
    public static double getEase(double t, Easings easing) {
        if (t < 0) return 0;
        if (t > 1) return 1;
        return EASING_FUNCTIONS.get(easing.ordinal()).apply(t).doubleValue();
    }

    // a -> b, t: 0.0 ~ 1.0
    public static double getEase(double a, double b, double t, Easings easing) {
        if (t < 0) return a;
        if (t > 1) return b;
        return a + (b - a) * getEase(t, easing);
    }

    public static double getEaseIntegral(double t, Easings easing) {
        if (t <= 0d) return 0d;
        if (easing == Easings.IN_SQUARE) return 0d;
        if (easing == Easings.OUT_SQUARE) return min(t, 1d);
        if (easing == Easings.IN_OUT_SQUARE) return max(0d, min(t, 1d) - 0.5d);
        if (t >= 1d) return EASING_INTEGRALS[easing.ordinal()][INTEGRAL_STEPS];
        double scaled = t * INTEGRAL_STEPS;
        int lower = (int) scaled;
        double fraction = scaled - lower;
        double[] table = EASING_INTEGRALS[easing.ordinal()];
        return table[lower] + (table[lower + 1] - table[lower]) * fraction;
    }

    // a -> b, c: a ~ b
    public static double getEaseAt(double a, double b, double c, Easings easing) {
        if (a == b) return a;
        if (c <= a) return a;
        if (c >= b) return b;
        double t = (c - a) / (b - a);
        return getEase(a, b, t, easing);
    }

    private static double easeOutBounce(double x) {
        final double n1 = 7.5625;
        final double d1 = 2.75;
        if (x < 1 / d1) {
            return n1 * x * x;
        } else if (x < 2 / d1) {
            return n1 * (x -= 1.5 / d1) * x + 0.75;
        } else if (x < 2.5 / d1) {
            return n1 * (x -= 2.25 / d1) * x + 0.9375;
        } else {
            return n1 * (x -= 2.625 / d1) * x + 0.984375;
        }
    }

    private static double[][] buildIntegralTables() {
        Easings[] easings = Easings.values();
        double[][] tables = new double[easings.length][INTEGRAL_STEPS + 1];
        double step = 1d / INTEGRAL_STEPS;
        for (Easings easing : easings) {
            double previous = getEase(0d, easing);
            for (int i = 1; i <= INTEGRAL_STEPS; i++) {
                double current = getEase(i * step, easing);
                tables[easing.ordinal()][i] = tables[easing.ordinal()][i - 1]
                        + (previous + current) * 0.5d * step;
                previous = current;
            }
        }
        return tables;
    }
}
