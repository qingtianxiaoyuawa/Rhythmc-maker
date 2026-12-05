package cn.qingtianxiaoyu.rhythmcmaker.chart;

import com.google.gson.*;
import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.animation.EffectAnimationEasing;

/** Charter's RMCC note animation channels; all values affect rendering only. */
public final class NoteEntranceAnimation {
    public static final List<String> PRESETS = List.of("pop", "drop", "rise", "spin");
    public static final List<String> LABELS = List.of("弹出", "落下", "升起", "旋入");
    private static final Gson JSON = new Gson();
    private static final double[] ZERO = {0, 0, 0}, ONE = {1, 1, 1};
    private NoteEntranceAnimation() {}

    public record Key(double at, double[] value, int easingType) {}
    public record Definition(List<Key> positionOffset, List<Key> rotationOffset, List<Key> scaleMultiplier) {}
    public record Pose(double[] position, double[] rotation, double[] scale, boolean hidden) {}
    public static final Pose IDENTITY = new Pose(ZERO, ZERO, ONE, false);

    public static Definition builtin(String name) {
        var small = new double[]{.6, .6, .6};
        return switch (name == null ? "" : name) {
            case "pop" -> new Definition(null, null, keys(ZERO, ONE, 23));
            case "drop" -> new Definition(keys(new double[]{0, 2, 0}, ZERO, 5), null, keys(small, ONE, 5));
            case "rise" -> new Definition(keys(new double[]{0, -2, 0}, ZERO, 5), null, keys(small, ONE, 5));
            case "spin" -> new Definition(null, keys(new double[]{0, 180, 0}, ZERO, 8), keys(ZERO, ONE, 8));
            case "grow" -> new Definition(null, null, keys(new double[]{.2, .2, .2}, ONE, 0)); // Maker 2.4.124 legacy
            default -> null;
        };
    }

    private static List<Key> keys(double[] start, double[] end, int easing) { return List.of(new Key(0, start, 0), new Key(1, end, easing)); }

    public static Definition definition(ChartManifest.TrackEntrance entrance) {
        return entrance == null ? null : entrance.definition == null ? builtin(entrance.preset) : entrance.definition;
    }

    public static void validate(Definition value) {
        if (value == null || !channel(value.positionOffset, ZERO) || !channel(value.rotationOffset, ZERO) || !channel(value.scaleMultiplier, ONE)) {
            throw new IllegalArgumentException("无效的音符入场关键帧");
        }
        if (empty(value.positionOffset) && empty(value.rotationOffset) && empty(value.scaleMultiplier)) throw new IllegalArgumentException("入场预设至少需要一个通道");
    }

    private static boolean empty(List<Key> keys) { return keys == null || keys.isEmpty(); }
    private static boolean channel(List<Key> keys, double[] identity) {
        if (empty(keys)) return true;
        if (keys.size() < 2 || keys.size() > 64 || keys.getFirst() == null || keys.getFirst().at != 0) return false;
        double previous = -1;
        for (var key : keys) {
            if (key == null || !Double.isFinite(key.at) || key.at <= previous || key.at > 1 || key.easingType < 0 || key.easingType > 33 || key.value == null || key.value.length != 3) return false;
            for (double component : key.value) if (!Double.isFinite(component) || identity == ONE && component < 0) return false;
            previous = key.at;
        }
        return previous == 1 && Arrays.equals(keys.getLast().value, identity);
    }

    static double startBeat(ChartManifest.TrackEntrance entrance, ChartManifest.Note note) {
        return note.beat - entrance.lead + Math.clamp(note.animationDelayBeats, 0, Math.max(0, entrance.lead - entrance.duration));
    }

    public static Pose sample(ChartManifest.TrackEntrance entrance, Definition definition, ChartManifest.Note note, double beat) {
        if (entrance == null || definition == null || note.animationDisabled || entrance.duration <= 0) return IDENTITY;
        double start = startBeat(entrance, note);
        if (beat >= start + entrance.duration) return IDENTITY;
        double p = Math.clamp((beat - start) / entrance.duration, 0, 1);
        return new Pose(sample(definition.positionOffset, ZERO, p), sample(definition.rotationOffset, ZERO, p),
                sample(definition.scaleMultiplier, ONE, p), entrance.hideBeforeStart && beat < start);
    }

    private static double[] sample(List<Key> keys, double[] identity, double p) {
        if (empty(keys)) return identity;
        if (p <= 0) return keys.getFirst().value;
        for (int i = 1; i < keys.size(); i++) {
            var right = keys.get(i);
            if (p > right.at) continue;
            var left = keys.get(i - 1);
            double phase = (p - left.at) / (right.at - left.at);
            double e = switch (right.easingType) {
                case 1 -> 1 - Math.cos(phase * Math.PI / 2);
                case 2 -> Math.sin(phase * Math.PI / 2);
                case 31 -> phase < 1 ? 0 : 1;
                case 32 -> phase <= 0 ? 0 : 1;
                default -> EffectAnimationEasing.apply(phase, right.easingType);
            };
            return new double[]{left.value[0] + (right.value[0] - left.value[0]) * e,
                    left.value[1] + (right.value[1] - left.value[1]) * e, left.value[2] + (right.value[2] - left.value[2]) * e};
        }
        return identity;
    }

    static void readDefinitions(ChartManifest chart, JsonObject root) {
        if (!root.has("noteAnimations")) return;
        var data = root.getAsJsonObject("noteAnimations");
        if (data.size() > 128) throw new IllegalArgumentException("入场预设超过 128 个");
        for (var entry : data.entrySet()) {
            if (!entry.getKey().matches("[A-Za-z0-9._-]{1,64}")) throw new IllegalArgumentException("无效的入场预设名称");
            var def = JSON.fromJson(entry.getValue(), Definition.class);
            validate(def);
            chart.noteAnimations.put(entry.getKey(), def);
        }
    }

    static void readBinding(ChartManifest chart, ChartManifest.Track track, JsonObject source) {
        if (!source.has("noteAnimation")) return;
        var value = source.getAsJsonObject("noteAnimation");
        var binding = new ChartManifest.TrackEntrance();
        binding.preset = value.get("preset").getAsString();
        binding.definition = chart.noteAnimations.get(binding.preset);
        if (binding.definition == null) throw new IllegalArgumentException("缺少入场预设：" + binding.preset);
        binding.lead = -beat(value.get("startOffsetBeats"), -4);
        binding.duration = beat(value.get("durationBeats"), 1);
        binding.hideBeforeStart = !value.has("hideBeforeStart") || value.get("hideBeforeStart").getAsBoolean();
        if (!(binding.duration > 0 && binding.lead >= binding.duration)) throw new IllegalArgumentException("入场动画必须在判定拍前完成");
        track.entrance = binding;
    }

    static void readOverride(ChartManifest.Note note, JsonObject source) {
        if (!source.has("animation")) return;
        var value = source.getAsJsonObject("animation");
        note.animationDelayBeats = beat(value.get("delayBeats"), 0);
        if (note.animationDelayBeats < 0) throw new IllegalArgumentException("音符入场延迟不得为负数");
        note.animationDisabled = value.has("disabled") && value.get("disabled").getAsBoolean();
    }

    static double beat(JsonElement value, double fallback) {
        if (value == null) return fallback;
        double beat = value.isJsonObject() ? value.getAsJsonObject().get("num").getAsDouble() / value.getAsJsonObject().get("den").getAsDouble() : value.getAsDouble();
        if (!Double.isFinite(beat)) throw new IllegalArgumentException("拍点必须为有限数值");
        return beat;
    }

    static JsonObject binding(ChartManifest.TrackEntrance entrance, String preset) {
        var value = new JsonObject();
        value.addProperty("preset", preset); value.addProperty("startOffsetBeats", -entrance.lead);
        value.addProperty("durationBeats", entrance.duration); value.addProperty("hideBeforeStart", entrance.hideBeforeStart);
        return value;
    }
}
