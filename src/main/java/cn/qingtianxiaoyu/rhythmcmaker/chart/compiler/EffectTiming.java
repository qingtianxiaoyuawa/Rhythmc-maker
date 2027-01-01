// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/EffectTiming.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.Set;

/** Beat-only effect timing contract. No legacy time-unit fields are accepted. */
public final class EffectTiming {
    public static final double MAX_BEATS = 1_000_000d;
    private static final Set<EffectType> TIMED = Set.of(EffectType.EFFECT, EffectType.HOLOGRAM,
            EffectType.TIME, EffectType.TEXT_DISPLAY_SYNC_TRACK);
    private EffectTiming() {}

    public static Msg validate(EffectType type, JSONObject p) {
        if (p == null) return Msg.of("charter.effect.rules.notObject", "properties");
        for (String key : new String[] {"duration", "fadeIn", "stay", "fadeOut"}) {
            if (p.containsKey(key)) return Msg.of("charter.runtime.timing.removed", key);
        }
        if (p.containsKey("durationBeats")) {
            if (!TIMED.contains(type)) return Msg.of("charter.runtime.timing.durationUnsupported");
            Msg error = number(p, "durationBeats", false);
            if (error != null) return error;
        }
        for (String key : new String[] {"fadeInBeats", "stayBeats", "fadeOutBeats"}) {
            if (type == EffectType.TITLE) {
                Msg error = number(p, key, true);
                if (error != null) return error;
            } else if (p.containsKey(key)) return Msg.of("charter.runtime.timing.titleOnly", key);
        }
        return null;
    }

    private static Msg number(JSONObject p, String key, boolean zeroAllowed) {
        Object raw = p.get(key);
        if (raw instanceof Number n) {
            double value = n.doubleValue();
            if (Double.isFinite(value) && value <= MAX_BEATS
                    && (zeroAllowed ? value >= 0d : value > 0d)) return null;
        }
        return zeroAllowed
                ? Msg.of("charter.runtime.timing.beatsZero", key, (long) MAX_BEATS)
                : Msg.of("charter.runtime.timing.beatsPositive", key, (long) MAX_BEATS);
    }

    /** 不合法时抛出 IllegalArgumentException，消息已按当前语言本地化（经 Lang 在抛出处解析）。 */
    public static void requireValid(EffectType type, JSONObject p) {
        Msg error = validate(type, p);
        if (error != null) throw new IllegalArgumentException(error.toString());
    }

    /** Missing duration means persistent until removed; infinity is internal only. */
    public static double durationBeats(JSONObject p) {
        if (p.containsKey("fadeInBeats")) {
            return p.getDoubleValue("fadeInBeats") + p.getDoubleValue("stayBeats")
                    + p.getDoubleValue("fadeOutBeats");
        }
        return p.containsKey("durationBeats") ? p.getDoubleValue("durationBeats") : Double.POSITIVE_INFINITY;
    }
}
