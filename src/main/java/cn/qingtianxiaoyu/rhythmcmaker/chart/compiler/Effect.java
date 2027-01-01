// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/Effect.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

public record Effect(
        EffectType eventType,
        double beat,
        JSONObject properties
) {
}
