// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/NoteAnimationOverride.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

/**
 * Per-Note adjustment of the Track entrance animation: an extra start delay, or opting out
 * ({@code disabled} = this Note plays no animation and renders normally). It has no effect while
 * the Track has no binding, but stays in the data so a later rebind restores it.
 */
public record NoteAnimationOverride(double delayBeats, boolean disabled) {

    public NoteAnimationOverride {
        if (!Double.isFinite(delayBeats) || delayBeats < 0d) {
            throw new IllegalArgumentException("delayBeats must be finite and >= 0");
        }
        if (delayBeats == 0d) delayBeats = 0d; // normalize -0.0
    }

    /** True when this override changes nothing (same as no override); writers omit it. */
    public boolean isEmpty() {
        return delayBeats == 0d && !disabled;
    }
}
