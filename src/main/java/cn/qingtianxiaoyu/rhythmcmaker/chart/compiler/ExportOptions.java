// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/ExportOptions.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

/** Maker exposes only the three optimizer tiers, exact deduplication and MAX tolerances. */
public record ExportOptions(Tier tier, double positionTolerance, double angleTolerance,
                            double scaleTolerance, int opacityTolerance, boolean removeDuplicateNotes) {
    public enum Tier {
        SAFE, STANDARD, MAX;

        boolean atLeast(Tier other) { return ordinal() >= other.ordinal(); }
    }

    double minPlayerSpeed() { return 5; }

    public ExportOptions {
        tier = tier == null ? Tier.STANDARD : tier;
        positionTolerance = tier == Tier.MAX ? Math.clamp(positive(positionTolerance, 0.01), 0.001, 0.1) : 0.01;
        angleTolerance = tier == Tier.MAX ? Math.clamp(positive(angleTolerance, 0.5), 0.1, 5) : 0.5;
        scaleTolerance = tier == Tier.MAX ? Math.clamp(positive(scaleTolerance, 0.005), 0.001, 0.05) : 0.005;
        opacityTolerance = tier == Tier.MAX ? Math.clamp(opacityTolerance, 1, 32) : 2;
    }

    public static ExportOptions defaults() {
        return of(Tier.STANDARD);
    }

    public static ExportOptions of(Tier tier) {
        return new ExportOptions(tier, 0.01, 0.5, 0.005, 2, false);
    }

    public ExportOptions withTier(Tier value) {
        return new ExportOptions(value, positionTolerance, angleTolerance, scaleTolerance,
                opacityTolerance, removeDuplicateNotes);
    }

    public ExportOptions withRemoveDuplicateNotes(boolean value) {
        return new ExportOptions(tier, positionTolerance, angleTolerance, scaleTolerance, opacityTolerance, value);
    }

    private static double positive(double value, double fallback) {
        return Double.isFinite(value) && value > 0 ? value : fallback;
    }
}
