package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayBootstrap;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayEventFold;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class TextDisplayPlaybackRegression {
    public static void main(String[] args) {
        JsonObject base = effect("TEXT_DISPLAY", 1.0, "T", "");
        JsonObject modified = effect("TEXT_DISPLAY_EFFECT", 2.0, "T", "Modified text");
        modified.addProperty("type", "TEXT");
        List<JsonObject> effects = List.of(base, modified);
        List<Double> times = List.of(1.0, 2.0);

        Map<String, TextDisplayEventFold.State> states = TextDisplayBootstrap.foldUntil(effects, times, 3.0);
        TextDisplayEventFold.State state = states.get("T");
        require(state != null, "persistent display created before seek was not restored");
        require(state.displayIndex() == 0, "persistent display base event is incorrect");
        require(state.transformIndexes().equals(List.of(1)), "modified text event was not retained");
        verifyLifecycle();
        verifyLargeTimeline();
        System.out.println("TextDisplayPlaybackRegression passed");
    }

    private static void verifyLifecycle() {
        JsonObject base = effect("TEXT_DISPLAY", 1.0, "T", "Temporary");
        JsonObject early = effect("TEXT_DISPLAY_EFFECT", 2.0, "T", "Still temporary");
        JsonObject later = effect("TEXT_DISPLAY_EFFECT", 4.0, "T", "Recreated");
        JsonObject removed = effect("TEXT_DISPLAY_REMOVE", 5.0, "T", "");
        JsonObject sync = effect("TEXT_DISPLAY_SYNC_TRACK", 5.0, "T", "");
        JsonObject recreated = effect("TEXT_DISPLAY_EFFECT", 5.0, "T", "Same beat");
        var events = List.of(base, early, later, removed, sync, recreated);
        var times = List.of(1.0, 2.0, 4.0, 5.0, 5.0, 5.0);
        java.util.function.ToDoubleBiFunction<JsonObject, Double> endAt = (event, start) -> 3.0;
        require(TextDisplayBootstrap.foldUntil(events, times, 2.5, endAt).get("T").displayIndex() == 0,
                "live display did not survive a seek within its duration");
        require(!TextDisplayBootstrap.foldUntil(events, times, 3.0, endAt).containsKey("T"),
                "expired display was recreated on seek");
        var afterExpiry = TextDisplayBootstrap.foldUntil(events, times, 4.5, endAt).get("T");
        require(afterExpiry.displayIndex() == -1 && afterExpiry.transformIndexes().equals(List.of(2)),
                "standalone transformation did not recreate the expired display");
        var sameBeat = TextDisplayBootstrap.foldUntil(events, times, 5.0, endAt).get("T");
        require(sameBeat.transformIndexes().equals(List.of(5)) && sameBeat.synchronizationIndex() == 4,
                "same-beat remove, sync and recreate did not keep source order");
    }

    private static void verifyLargeTimeline() {
        List<JsonObject> effects = new ArrayList<>(50_000);
        List<Double> times = new ArrayList<>(50_000);
        effects.add(effect("TEXT_DISPLAY", 0.0, "persistent", ""));
        effects.add(effect("TEXT_DISPLAY_EFFECT", 1.0, "persistent", "Updated"));
        effects.get(1).addProperty("type", "TEXT");
        times.add(0.0);
        times.add(1.0);
        for (int index = 2; index < 50_000; index++) {
            double time = 2.0 + (index - 2) / 10.0;
            effects.add(effect("TIME", time, "time-" + index, ""));
            times.add(time);
        }
        long started = System.nanoTime();
        Map<String, TextDisplayEventFold.State> states = TextDisplayBootstrap.foldUntil(effects, times, 4_000.0);
        long elapsed = System.nanoTime() - started;
        require(states.containsKey("persistent"), "large timeline lost persistent display state");
        require(elapsed < 1_000_000_000L, "large timeline reconstruction exceeded 1 second");
    }

    private static JsonObject effect(String type, double beat, String id, String text) {
        JsonObject effect = new JsonObject();
        effect.addProperty("effectType", type);
        effect.addProperty("beat", beat);
        effect.addProperty("id", id);
        effect.addProperty("text", text);
        return effect;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
