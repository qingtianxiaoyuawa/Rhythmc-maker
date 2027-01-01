// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/NumEvent.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

public record NumEvent(
        double startBeat,
        double endBeat,
        double startValue,
        double endValue,
        Easings easing
) {
}
