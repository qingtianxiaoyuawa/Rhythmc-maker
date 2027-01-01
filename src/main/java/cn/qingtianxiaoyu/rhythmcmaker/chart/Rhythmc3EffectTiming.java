package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterSchema;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.Set;

/** Converts only at the RMCC boundary. Maker clip drafts and playback use integer milliseconds. */
final class Rhythmc3EffectTiming {
    private static final Set<String> TIMED = Set.of("EFFECT", "HOLOGRAM", "TEXT_DISPLAY_SYNC_TRACK");
    private static final List<String> TITLE = List.of("fadeIn", "stay", "fadeOut");

    private Rhythmc3EffectTiming() {}

    static JsonObject write(JsonObject event, ChartTiming.Prepared timing) throws IOException {
        var result = Rhythmc3EffectCodec.exportEffect(event);
        var p = result.getAsJsonObject("properties");
        String type = result.get("effectType").getAsString();
        if (!result.has("beat")) throw new IOException("特效缺少拍点 " + type);
        double beat = result.get("beat").getAsDouble();
        if (TIMED.contains(type) && p.has("duration")) {
            long ms = p.remove("duration").getAsLong();
            if (ms != EffectParameterSchema.DEFAULT_DURATION_MILLIS) {
                double duration = beats(timing, beat, ms);
                check(duration, false);
                p.addProperty("durationBeats", duration);
            }
        }
        if (type.equals("TIME") && p.has("durationBeats") && p.get("durationBeats").getAsDouble() == 0)
            p.remove("durationBeats");
        if (type.equals("TITLE")) {
            for (String part : TITLE) {
                if (!p.has(part)) throw new IOException("标题缺少时间字段 " + part);
                double span = beats(timing, beat, p.remove(part).getAsLong());
                check(span, true);
                p.addProperty(part + "Beats", span);
                beat += span;
            }
        }
        if (type.equals("WEATHER") && p.has("weather") && "RAIN".equals(p.get("weather").getAsString()))
            p.addProperty("weather", "DOWNFALL");
        // Older Maker display operations carried a zero millisecond placeholder.
        // These instantaneous events have no duration field in the runtime schema.
        if ((type.equals("TEXT_DISPLAY_EFFECT") || type.equals("TEXT_DISPLAY_REMOVE"))
                && p.has("duration") && p.get("duration").getAsDouble() == 0) p.remove("duration");
        validate(type, p);
        return result;
    }

    static void read(ChartManifest chart) throws IOException {
        var timing = ChartTiming.prepare(chart);
        for (var event : chart.effects) {
            var p = event.getAsJsonObject("properties");
            String type = event.get("eventType").getAsString();
            double beat = event.get("beat").getAsDouble();
            validate(type, p);
            if (type.equals("EFFECT") && !p.has("durationBeats")) {
                // Official omission means persistent until cleared. Maker playback expects milliseconds.
                p.addProperty("duration", EffectParameterSchema.DEFAULT_DURATION_MILLIS);
            } else if (TIMED.contains(type) && p.has("durationBeats")) {
                double duration = p.remove("durationBeats").getAsDouble();
                p.addProperty("duration", Math.max(1, millis(timing, beat, duration)));
            }
            if (type.equals("TITLE")) {
                for (String part : TITLE) {
                    double span = p.remove(part + "Beats").getAsDouble();
                    long ms = millis(timing, beat, span);
                    if (ms > Integer.MAX_VALUE) throw new IOException("标题时间超出编辑器范围");
                    p.addProperty(part, ms);
                    beat += span;
                }
            }
            if (type.equals("WEATHER") && "DOWNFALL".equals(p.get("weather").getAsString()))
                p.addProperty("weather", "RAIN");
        }
    }

    private static void validate(String type, JsonObject p) throws IOException {
        if (p.has("duration") || p.has("fadeIn") || p.has("stay") || p.has("fadeOut"))
            throw new IOException("不支持旧版毫秒特效字段，请使用 3.0 拍长字段");
        if (p.has("durationBeats")) {
            if (!TIMED.contains(type) && !type.equals("TIME")) throw new IOException(type + " 不支持持续拍长");
            check(p.get("durationBeats").getAsDouble(), false);
        }
        for (String part : TITLE) {
            String key = part + "Beats";
            if (p.has(key) != type.equals("TITLE")) throw new IOException("标题拍长字段无效 " + key);
            if (p.has(key)) check(p.get(key).getAsDouble(), true);
        }
    }

    private static void check(double beats, boolean zeroAllowed) throws IOException {
        if (!Double.isFinite(beats) || beats > 1_000_000 || (zeroAllowed ? beats < 0 : beats <= 0))
            throw new IOException("特效拍长超出 3.0 允许范围");
    }

    private static long millis(ChartTiming.Prepared timing, double start, double span) {
        return Math.round((timing.beatToSeconds(start + span) - timing.beatToSeconds(start)) * 1000);
    }

    private static double beats(ChartTiming.Prepared timing, double start, long millis) {
        if (millis == 0) return 0;
        double end = timing.secondsToBeat(timing.beatToSeconds(start) + millis / 1000.0);
        // Reconstruct a grid endpoint only if it produces the exact same millisecond value.
        double grid = timing.quantizeBeat(end);
        return (grid > start && millis(timing, start, grid - start) == millis ? grid : end) - start;
    }
}
