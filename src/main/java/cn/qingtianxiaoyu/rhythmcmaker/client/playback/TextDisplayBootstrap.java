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
                if (displayText(effect).isBlank()) kind = TextDisplayEventFold.Kind.BLANK_DISPLAY;
                expires.put(id, endAt.applyAsDouble(effect, effectTime));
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

    /**
     * An editor can visit any frame in either direction. Index each caption independently.
     * A transform writes an absolute channel, so a frozen sample needs only the last write
     * per channel, in source order. Playback itself still consumes every original event.
     */
    public static final class ScrubIndex {
        private record Sample(double time, double expiry, TextDisplayEventFold.State state) {}
        private static final class History {
            final List<Sample> samples = new ArrayList<>();
            final Map<String,Integer> channels = new HashMap<>();
            int base=-1, sync=-1;
            double expiry=Double.POSITIVE_INFINITY;
            void reset() {
                base=sync=-1;
                expiry=Double.POSITIVE_INFINITY;
                channels.clear();
            }
        }
        private final Map<String,History> histories = new java.util.LinkedHashMap<>();

        public ScrubIndex(List<JsonObject> effects,List<Double> times,ToDoubleBiFunction<JsonObject,Double> endAt) {
            for(int i=0;i<effects.size();i++) {
                JsonObject effect=effects.get(i);
                var kind=TextDisplayEventFold.Kind.from(effectType(effect));
                if(kind==null)continue;
                double time=times.get(i);
                if(!Double.isFinite(time))break;
                History h=histories.computeIfAbsent(id(effect,i),k->new History());
                if(h.expiry<=time)h.reset();
                switch(kind) {
                    case DISPLAY, BLANK_DISPLAY -> {
                        h.base=i;
                        h.channels.clear();
                        if(displayText(effect).isBlank())h.sync=-1;
                        h.expiry=endAt.applyAsDouble(effect,time);
                    }
                    case REMOVE -> h.reset();
                    case TRANSFORM -> {
                        String channel=effectString(effect,"type","").toUpperCase(java.util.Locale.ROOT);
                        switch(channel) {
                            case "TEXT","SHADOW","OPACITY","BACKGROUND_COLOR","GLOWING","LINEAR_TRANSFORMATION" ->
                                    h.channels.put(channel,i);
                        }
                    }
                    case SYNCHRONIZATION -> h.sync=i;
                }
                var state=h.base<0 && h.sync<0 && h.channels.isEmpty()?null:
                        new TextDisplayEventFold.State(h.base,h.channels.values().stream().sorted().toList(),h.sync,h.base);
                h.samples.add(new Sample(time,h.expiry,state));
            }
        }
        public Map<String,TextDisplayEventFold.State> at(double seconds) {
            var result=new java.util.LinkedHashMap<String,TextDisplayEventFold.State>();
            histories.forEach((id,h)->{
                int lo=0,hi=h.samples.size();
                while(lo<hi){
                    int mid=(lo+hi)>>>1;
                    if(h.samples.get(mid).time<=seconds)lo=mid+1;else hi=mid;
                }
                if(lo==0)return;
                Sample s=h.samples.get(lo-1);
                if(s.state!=null && seconds<s.expiry)result.put(id,s.state);
            });
            return result;
        }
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
