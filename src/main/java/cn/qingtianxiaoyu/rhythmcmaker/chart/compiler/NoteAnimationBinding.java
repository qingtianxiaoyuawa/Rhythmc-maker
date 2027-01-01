// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/NoteAnimationBinding.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.Map;

/**
 * Track-level entrance animation binding. Every Note on the Track shares the preset and timing;
 * a single Note can only add a start delay or opt out through {@link NoteAnimationOverride}.
 */
public record NoteAnimationBinding(
        String preset,
        Double startOffsetBeats,
        Double durationBeats,
        Boolean hideBeforeStart
) {
    public static final double DEFAULT_START_OFFSET_BEATS = -4d;
    public static final double DEFAULT_DURATION_BEATS = 1d;
    public static final boolean DEFAULT_HIDE_BEFORE_START = true;
    private static final double EPSILON = 1.0E-9d;

    public NoteAnimationBinding {
        if (preset == null || preset.isBlank() || preset.length() > 64) {
            throw new IllegalArgumentException("Animation preset name must contain 1..64 characters");
        }
        requireFinite(startOffsetBeats, "startOffsetBeats");
        requireFinite(durationBeats, "durationBeats");
        if (durationBeats != null && durationBeats <= 0d) {
            throw new IllegalArgumentException("durationBeats must be greater than 0");
        }
        double start = startOffsetBeats == null ? DEFAULT_START_OFFSET_BEATS : startOffsetBeats;
        double duration = durationBeats == null ? DEFAULT_DURATION_BEATS : durationBeats;
        if (start + duration > EPSILON) {
            throw new IllegalArgumentException(
                    "Note animation must finish no later than the Note beat (startOffsetBeats + durationBeats <= 0)");
        }
    }

    public double effectiveStartOffsetBeats() {
        return startOffsetBeats == null ? DEFAULT_START_OFFSET_BEATS : startOffsetBeats;
    }

    public double effectiveDurationBeats() {
        return durationBeats == null ? DEFAULT_DURATION_BEATS : durationBeats;
    }

    public boolean effectiveHideBeforeStart() {
        return hideBeforeStart == null ? DEFAULT_HIDE_BEFORE_START : hideBeforeStart;
    }

    /** Largest Note delay that still finishes by the Note beat; larger delays are truncated to it. */
    public double maxDelayBeats() {
        return Math.max(0d, -(effectiveStartOffsetBeats() + effectiveDurationBeats()));
    }

    /**
     * Resolves the animation one Note plays. Returns {@code null} when the Track has no binding
     * (a Note override alone has no effect) or when the Note opts out.
     *
     * @throws IllegalArgumentException when the Track binding references an unknown preset
     */
    public static Resolved resolve(Map<String, NoteAnimation> definitions,
                                   NoteAnimationBinding trackBinding,
                                   NoteAnimationOverride noteOverride) {
        if (trackBinding == null) return null;
        NoteAnimation definition = definitions == null ? null : definitions.get(trackBinding.preset());
        if (definition == null) {
            throw new IllegalArgumentException("Unknown Note animation preset: " + trackBinding.preset());
        }
        if (noteOverride != null && noteOverride.disabled()) return null;
        double requestedDelay = noteOverride == null ? 0d : noteOverride.delayBeats();
        return new Resolved(trackBinding.preset(), definition,
                trackBinding.effectiveStartOffsetBeats(), trackBinding.effectiveDurationBeats(),
                Math.min(requestedDelay, trackBinding.maxDelayBeats()),
                trackBinding.effectiveHideBeforeStart());
    }

    private static void requireFinite(Double value, String field) {
        if (value != null && !Double.isFinite(value)) throw new IllegalArgumentException(field + " must be finite");
    }

    /** {@code delayBeats} is the effective (already truncated) delay. */
    public record Resolved(String preset, NoteAnimation definition,
                           double startOffsetBeats, double durationBeats, double delayBeats,
                           boolean hideBeforeStart) {
        public double startBeat(double noteBeat) {
            return noteBeat + startOffsetBeats + delayBeats;
        }

        public Frame frame(double noteBeat, double currentBeat) {
            double start = startBeat(noteBeat);
            if (currentBeat < start) return new Frame(!hideBeforeStart, definition.sample(0d));
            return new Frame(true, definition.sample((currentBeat - start) / durationBeats));
        }
    }

    public record Frame(boolean visible, NoteAnimation.Sample sample) {
    }
}
