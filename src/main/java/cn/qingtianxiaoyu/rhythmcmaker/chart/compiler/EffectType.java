// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/EffectType.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

public enum EffectType {
    HOLOGRAM,
    REMOVE_HOLOGRAM,
    TITLE,
    FIREWORK,
    TIME,
    EFFECT,
    CLEAR_EFFECT,
    WEATHER,
    ARENA,
    TEXT_DISPLAY,
    TEXT_DISPLAY_EFFECT,
    TEXT_DISPLAY_SYNC_TRACK,
    TEXT_DISPLAY_DESYNC_TRACK,
    HIDE_NOTES,
    GLOW_COLOR,
    MESSAGE,
    TEXT_DISPLAY_REMOVE,
    /** 判定框换色：color = 场地调色板里的名字（`arena.json` 的 colors.frames，另有保留名 border / success）。 */
    JUDGE_FRAME_COLOR,

}
