package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectPayload;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.ToDoubleBiFunction;
import java.util.Map;

public final class TextDisplayBootstrap {
    private TextDisplayBootstrap() {
    }

    public static Map<String, TextDisplayEventFold.State> foldUntil(List<JsonObject> effects, List<Double> effectTimes,
                                                                    double targetTime) {
        return foldUntil(effects, effectTimes, targetTime, (effect, start) -> Double.POSITIVE_INFINITY);
    }

    public static Map<String, TextDisplayEventFold.State> foldUntil(List<JsonObject> effects, List<Double> effectTimes,
                                                                   double targetTime, ToDoubleBiFunction<JsonObject, Double> endAt) {
        List<TextDisplayEventFold.Event> events = new ArrayList<>();
        Map<String, Double> expires = new HashMap<>();
        for (int index = 0; index < effects.size(); index++) {
            JsonObject effect = effects.get(index);
            double effectTime = effectTimes.get(index);
            if (!Double.isFinite(effectTime) || effectTime > targetTime) break;
            String type = effectType(effect);
            TextDisplayEventFold.Kind kind = TextDisplayEventFold.Kind.from(type);
            if (kind == null) continue;
            String id = id(effect, index);
            if (expires.getOrDefault(id, Double.POSITIVE_INFINITY) <= effectTime) {
                events.add(new TextDisplayEventFold.Event(id, TextDisplayEventFold.Kind.REMOVE, index));
                expires.remove(id);
            }
            if (kind == TextDisplayEventFold.Kind.DISPLAY) {
                if (displayText(effect).isBlank()) {
                    kind = TextDisplayEventFold.Kind.BLANK_DISPLAY;
                    expires.remove(id);
                } else {
                    expires.put(id, endAt.applyAsDouble(effect, effectTime));
                }
            } else if (kind == TextDisplayEventFold.Kind.REMOVE) {
                expires.remove(id);
            }
            events.add(new TextDisplayEventFold.Event(id, kind, index));
        }
        expires.forEach((id, expiry) -> {
            if (expiry <= targetTime) events.add(new TextDisplayEventFold.Event(id, TextDisplayEventFold.Kind.REMOVE, -1));
        });
        return TextDisplayEventFold.fold(events);
    }

    public static String id(JsonObject effect, int sourceIndex) {
        return effectString(effect, "id", effectString(effect, "displayId", "rhythmc_effect_" + sourceIndex));
    }

    public static String displayText(JsonObject effect) {
        String value = effectString(effect, "text", effectString(effect, "content", ""));
        if (!value.isBlank()) return value;
        var contents = EffectPayload.value(effect, "contents");
        if (contents == null) return "";
        if (contents.isJsonPrimitive()) return contents.getAsString();
        if (!contents.isJsonArray()) return "";
        StringBuilder result = new StringBuilder();
        for (var line : contents.getAsJsonArray()) if (line.isJsonPrimitive()) {
            if (result.length() > 0) result.append('\n');
            result.append(line.getAsString());
        }
        return result.toString();
    }

    private static String effectType(JsonObject effect) {
        if (effect == null) return "";
        return EffectPayload.string(effect, "effectType",
                EffectPayload.string(effect, "eventType", EffectPayload.string(effect, "effect-type", "")))
                .trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static String effectString(JsonObject effect, String key, String fallback) {
        return EffectPayload.string(effect, key, fallback);
    }
}
