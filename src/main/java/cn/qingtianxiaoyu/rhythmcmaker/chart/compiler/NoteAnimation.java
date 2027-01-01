// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/NoteAnimation.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;

/**
 * A reusable, visual-only Note animation. Every channel is sampled in normalized time [0, 1].
 * Missing channels use their identity value.
 */
public record NoteAnimation(
        List<Keyframe> positionOffset,
        List<Keyframe> rotationOffset,
        List<Keyframe> scaleMultiplier
) {
    public static final Vec3 ZERO = new Vec3(0d, 0d, 0d);
    public static final Vec3 ONE = new Vec3(1d, 1d, 1d);
    public static final Sample IDENTITY = new Sample(ZERO, ZERO, ONE);

    public NoteAnimation {
        positionOffset = validated(positionOffset, "positionOffset", false);
        rotationOffset = validated(rotationOffset, "rotationOffset", false);
        scaleMultiplier = validated(scaleMultiplier, "scaleMultiplier", true);
        if (positionOffset.isEmpty() && rotationOffset.isEmpty() && scaleMultiplier.isEmpty()) {
            throw new IllegalArgumentException("Note animation must define at least one channel");
        }
        requireEndpoint(positionOffset, ZERO, "positionOffset");
        requireEndpoint(rotationOffset, ZERO, "rotationOffset");
        requireEndpoint(scaleMultiplier, ONE, "scaleMultiplier");
    }

    public Sample sample(double progress) {
        double clamped = Math.max(0d, Math.min(1d, progress));
        return new Sample(
                sampleChannel(positionOffset, clamped, ZERO),
                sampleChannel(rotationOffset, clamped, ZERO),
                sampleChannel(scaleMultiplier, clamped, ONE));
    }

    private static List<Keyframe> validated(List<Keyframe> source, String channel, boolean scale) {
        if (source == null || source.isEmpty()) return List.of();
        List<Keyframe> copy = List.copyOf(source);
        double previous = -1d;
        for (int i = 0; i < copy.size(); i++) {
            Keyframe key = copy.get(i);
            if (key == null || key.value() == null || key.easingType() == null) {
                throw new IllegalArgumentException(channel + " keyframe " + i + " is incomplete");
            }
            if (!Double.isFinite(key.at()) || key.at() < 0d || key.at() > 1d || key.at() <= previous) {
                throw new IllegalArgumentException(channel + " keyframe times must be finite and strictly increasing in [0,1]");
            }
            if (!key.value().isFinite()) throw new IllegalArgumentException(channel + " values must be finite");
            if (scale && (key.value().x() < 0d || key.value().y() < 0d || key.value().z() < 0d)) {
                throw new IllegalArgumentException(channel + " values must be non-negative");
            }
            previous = key.at();
        }
        if (copy.getFirst().at() != 0d || copy.getLast().at() != 1d) {
            throw new IllegalArgumentException(channel + " must start at 0 and end at 1");
        }
        return copy;
    }

    private static void requireEndpoint(List<Keyframe> keys, Vec3 expected, String channel) {
        if (!keys.isEmpty() && !keys.getLast().value().equals(expected)) {
            throw new IllegalArgumentException(channel + " must end at " + expected);
        }
    }

    private static Vec3 sampleChannel(List<Keyframe> keys, double progress, Vec3 identity) {
        if (keys.isEmpty()) return identity;
        if (progress <= keys.getFirst().at()) return keys.getFirst().value();
        for (int i = 1; i < keys.size(); i++) {
            Keyframe right = keys.get(i);
            if (progress <= right.at()) {
                Keyframe left = keys.get(i - 1);
                double local = (progress - left.at()) / (right.at() - left.at());
                double eased = EasingUtils.getEase(local, right.easingType());
                return left.value().lerp(right.value(), eased);
            }
        }
        return keys.getLast().value();
    }

    public record Keyframe(double at, Vec3 value, Easings easingType) {
    }

    public record Vec3(double x, double y, double z) {
        public boolean isFinite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }

        public Vec3 lerp(Vec3 target, double progress) {
            return new Vec3(x + (target.x - x) * progress,
                    y + (target.y - y) * progress,
                    z + (target.z - z) * progress);
        }
    }

    public record Sample(Vec3 positionOffset, Vec3 rotationOffset, Vec3 scaleMultiplier) {
    }
}
