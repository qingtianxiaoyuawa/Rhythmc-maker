package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;

import com.google.gson.*;

import java.util.*;

/** Plan shared official playback targets independently of editor track assignment. */
final class SharedEffectClips {
    record Part(String bundle, List<JsonObject> events) {}

    private static double start(JsonObject d) {
        return number(d, "beat", 0);
    }

    private static double end(JsonObject d) {
        return start(d) + span(d);
    }

    static int id(JsonObject d) {
        return d.getAsJsonObject("properties").get("effectId").getAsInt();
    }

    static Map<JsonObject, Part> plan(ChartManifest c, List<JsonObject> drafts) {
        Map<JsonObject, Part> plan = new IdentityHashMap<>();
        Map<String, List<JsonObject>> kinds = new LinkedHashMap<>();
        for (var d : drafts) {
            String t = type(d);
            if (t.equals("TEXT_DISPLAY")) {
                var follow = followPlan(c, d);
                if (follow != null)
                    plan.put(
                            d,
                            new Part(
                                    "follow:"
                                            + d.getAsJsonObject("properties")
                                                    .get("id")
                                                    .getAsString(),
                                    follow));
            }
            if (t.equals("EFFECT") || t.equals("TITLE") || t.equals("TIME"))
                kinds.computeIfAbsent(
                                t.equals("EFFECT") ? t + ":" + id(d) : t, k -> new ArrayList<>())
                        .add(d);
        }
        int serial = 0;
        for (var lane : kinds.values()) {
            lane.sort(Comparator.comparingDouble(SharedEffectClips::start));
            for (int i = 0; i < lane.size(); ) {
                int j = i + 1;
                double release = end(lane.get(i));
                while (j < lane.size() && start(lane.get(j)) <= release)
                    release = Math.max(release, end(lane.get(j++)));
                if (j - i > 1) {
                    var clips = lane.subList(i, j);
                    String t = type(clips.getFirst()), bundle = t + ":" + (serial++);
                    switch (t) {
                        case "TITLE" -> titles(c, clips, bundle, plan);
                        case "TIME" -> times(c, clips, bundle, plan);
                        default -> potions(c, clips, release, bundle, plan);
                    }
                }
                i = j;
            }
        }
        HideNoteRows.plan(drafts, plan);
        return plan;
    }

    // TIME is a hand-over, not a held layer: no old key is allowed to retake the clock afterwards.
    private static void times(
            ChartManifest c, List<JsonObject> clips, String bundle, Map<JsonObject, Part> result) {
        for (int i = 0; i < clips.size(); ) {
            int j = i + 1;
            while (j < clips.size() && start(clips.get(j)) == start(clips.get(i))) j++;
            double takeover = j < clips.size() ? start(clips.get(j)) : Double.POSITIVE_INFINITY;
            JsonObject winner = clips.get(j - 1);
            List<JsonObject> sequence =
                    EffectClips.compile(c, winner).stream()
                            .filter(e -> start(e) < takeover)
                            .toList();
            // Instant step keys can leave the initial interval empty. Do not invent a clock value.
            if (sequence.isEmpty())
                throw conflict("世界时间", start(winner), takeover, "接替前没有可导出的时间事件，请移动起点或设置起始时刻");
            for (int k = i; k < j; k++) {
                var events = k == j - 1 ? sequence : List.of(sequence.getFirst());
                result.put(clips.get(k), new Part(bundle, events));
            }
            i = j;
        }
    }

    private record Display(
            int order,
            JsonObject draft,
            NavigableMap<Double, JsonObject> keys,
            List<JsonObject> out) {}

    private static final class DisplayChange {
        List<Display> starts = new ArrayList<>(), ends = new ArrayList<>();
        Set<Integer> keys = new HashSet<>();
    }

    private record Segment(double from, Display winner, List<Display> owners) {}

    private static void titles(
            ChartManifest c, List<JsonObject> clips, String bundle, Map<JsonObject, Part> result) {
        TreeMap<Double, DisplayChange> changes = new TreeMap<>();
        int order = 0;
        for (var d : clips) {
            var keys = new TreeMap<Double, JsonObject>();
            for (var e : EffectClips.compile(c, d)) keys.put(start(e), e);
            var display = new Display(order++, d, keys, new ArrayList<>());
            result.put(d, new Part(bundle, display.out));
            changes.computeIfAbsent(start(d), k -> new DisplayChange()).starts.add(display);
            changes.computeIfAbsent(end(d), k -> new DisplayChange()).ends.add(display);
            for (double beat : keys.keySet())
                changes.computeIfAbsent(beat, k -> new DisplayChange()).keys.add(display.order);
        }
        var active = new TreeSet<Display>(Comparator.comparingInt(Display::order));
        Display prev = null;
        var segments = new ArrayList<Segment>();
        for (var e : changes.entrySet()) {
            double at = e.getKey();
            var ch = e.getValue();
            active.removeAll(ch.ends);
            active.addAll(ch.starts);
            Display visible = active.isEmpty() ? null : active.last();
            if (visible != null && (visible != prev || ch.keys.contains(visible.order)))
                segments.add(
                        new Segment(
                                at, visible, ch.starts.isEmpty() ? List.of(visible) : ch.starts));
            prev = visible;
        }
        double last = clips.stream().mapToDouble(SharedEffectClips::end).max().orElseThrow();
        for (int i = 0; i < segments.size(); i++) {
            var seg = segments.get(i);
            double stop = i + 1 < segments.size() ? segments.get(i + 1).from : last;
            var entry = seg.winner.keys.floorEntry(seg.from);
            var p = entry.getValue().getAsJsonObject("properties").deepCopy();
            long elapsed = millis(c, entry.getKey(), seg.from - entry.getKey()),
                    total = millis(c, seg.from, stop - seg.from),
                    fade = (long) number(p, "fadeIn", 0),
                    hold = (long) number(p, "stay", 0);
            long in = Math.clamp(fade - elapsed, 0, total),
                    stay = Math.clamp(fade + hold - elapsed - in, 0, total - in);
            p.addProperty("fadeIn", in);
            p.addProperty("stay", stay);
            p.addProperty("fadeOut", total - in - stay);
            for (var owner : seg.owners) owner.out.add(event("TITLE", seg.from, p));
        }
    }

    // The upstream sync object keeps updating until explicitly unbound. Never leave an old binding
    // behind.
    static List<JsonObject> followPlan(ChartManifest c, JsonObject d) {
        if(TextCompound.is(d))return null;
        if (!d.has("frames")
                || number(d.getAsJsonObject("properties"),"track",-1)<0 && d.getAsJsonArray("frames").asList().stream()
                        .noneMatch(
                                f ->
                                        f.getAsJsonObject()
                                                .get("channel")
                                                .getAsString()
                                                .equals("track"))) return null;
        boolean bound = false, changed = false;
        List<JsonObject> out = new ArrayList<>();
        for (var part : EffectClips.compile(c, d)) {
            String t = type(part);
            if (bound && (t.equals("TEXT_DISPLAY_SYNC_TRACK") || t.equals("TEXT_DISPLAY_REMOVE"))) {
                out.add(
                        event(
                                "TEXT_DISPLAY_DESYNC_TRACK",
                                start(part),
                                withId(d.getAsJsonObject("properties"))));
                changed = true;
            }
            out.add(part);
            if (t.equals("TEXT_DISPLAY_SYNC_TRACK")) bound = true;
            if (t.equals("TEXT_DISPLAY_DESYNC_TRACK")) bound = false;
        }
        return changed ? out : null;
    }

    static IllegalArgumentException conflict(String type, double a, double b, String detail) {
        return new IllegalArgumentException(
                type + "：第 " + (a + 1) + " 至 " + (b + 1) + " 拍，" + detail);
    }

    private static final Set<String> SWITCHES =
            Set.of("WEATHER", "ARENA", "GLOW_COLOR", "JUDGE_FRAME_COLOR");

    private record Switch(String type, double beat) {}

    static void protectManualTargets(
            ChartManifest c, List<JsonObject> drafts, List<JsonObject> manual) {
        HideNoteRows.protectManual(drafts, manual);
        Map<String, List<JsonObject>> lanes = new HashMap<>();
        Map<Switch, JsonObject> switches = new HashMap<>();
        for (var d : drafts) {
            String t = type(d);
            if (t.equals("TITLE") || t.equals("TIME") || t.equals("EFFECT"))
                lanes.computeIfAbsent(t, k -> new ArrayList<>()).add(d);
            else if (SWITCHES.contains(t)) {
                var key = new Switch(t, start(d));
                var p = d.getAsJsonObject("properties");
                var previous = switches.putIfAbsent(key, p);
                if (previous != null && !previous.equals(p))
                    throw conflict(t, start(d), start(d), "同一拍不能写入两个不同的全局设置");
            }
        }
        if (lanes.isEmpty() && switches.isEmpty()) return;
        var codec =
                cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec
                        .getInstance();
        var timing = cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(c);
        var clearAll = new TreeSet<Double>();
        Map<Integer, TreeSet<Double>> clears = new HashMap<>();
        for (var raw : manual) {
            if (!codec.type(raw).equals("CLEAR_EFFECT")) continue;
            double at = start(raw);
            var ids = codec.read(raw, "effects");
            if (ids == null || !ids.isJsonArray() || ids.getAsJsonArray().isEmpty())
                clearAll.add(at);
            else
                for (var value : ids.getAsJsonArray())
                    if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber())
                        clears.computeIfAbsent(value.getAsInt(), x -> new TreeSet<>()).add(at);
        }
        for (var raw : manual) {
            String t = codec.type(raw);
            double a = start(raw);
            if (SWITCHES.contains(t)) {
                var other = switches.get(new Switch(t, a));
                if (other != null
                        && !other.equals(
                                cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec
                                        .exportEffect(raw)
                                        .getAsJsonObject("properties")))
                    throw conflict(t, a, a, "1.0 与 2.0 在同一拍写入不同设置");
                continue;
            }
            String lane = t.equals("CLEAR_EFFECT") ? "EFFECT" : t;
            var active = lanes.get(lane);
            if (active == null) continue;
            var p =
                    cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec.exportEffect(
                                    raw)
                            .getAsJsonObject("properties");
            double stop = a;
            if (t.equals("TIME")) stop = a + number(p, "durationBeats", 0);
            if (t.equals("TITLE")) {
                double ms =
                        number(p, "fadeIn", 500)
                                + number(p, "stay", 2000)
                                + number(p, "fadeOut", 500);
                stop = timing.secondsToBeat(timing.beatToSeconds(a) + ms / 1000);
            }
            if (t.equals("EFFECT")) {
                stop =
                        p.has("durationBeats")
                                ? a + number(p, "durationBeats", 0)
                                : timing.secondsToBeat(
                                        timing.beatToSeconds(a)
                                                + number(p, "duration", 31536000000L) / 1000d);
                Double clear = clearAll.higher(a);
                if (clear != null) stop = Math.min(stop, clear);
                var targeted = clears.get(p.get("effectId").getAsInt());
                if (targeted != null && targeted.higher(a) != null)
                    stop = Math.min(stop, targeted.higher(a));
            }
            for (var d : active) {
                if (t.equals("EFFECT") && p.get("effectId").getAsInt() != id(d)) continue;
                if (t.equals("CLEAR_EFFECT")) {
                    var ids = p.getAsJsonArray("effects");
                    if (ids != null
                            && !ids.isEmpty()
                            && ids.asList().stream().noneMatch(v -> v.getAsInt() == id(d)))
                        continue;
                }
                boolean collision =
                        stop > a ? a < end(d) && start(d) < stop : a >= start(d) && a < end(d);
                // A manual potion head at the exact automatic release could otherwise be wiped
                // depending on file order.
                if (t.equals("EFFECT") && a == end(d) && explicitPotionClear(d)) collision = true;
                if (collision)
                    throw conflict(
                            lane,
                            Math.max(a, start(d)),
                            Math.min(stop, end(d)),
                            "1.0 手写事件与 2.0 长条作用于同一目标；请错开或统一在一个编辑器编排");
            }
        }
    }

    private static final class State {
        final JsonObject draft;
        final int order;
        int amp;
        final List<JsonObject> out = new ArrayList<>();

        State(JsonObject d, int i) {
            draft = d;
            order = i;
            amp = d.getAsJsonObject("properties").get("amplifier").getAsInt();
        }
    }

    private static final class Change {
        final List<State> starts = new ArrayList<>(), ends = new ArrayList<>();
        final Map<State, Integer> levels = new LinkedHashMap<>();
    }

    private static void potions(
            ChartManifest c,
            List<JsonObject> clips,
            double until,
            String bundle,
            Map<JsonObject, Part> result) {
        TreeMap<Double, Change> beats = new TreeMap<>();
        State clearer = null;
        for (int i = 0; i < clips.size(); i++) {
            JsonObject d = clips.get(i);
            State state = new State(d, i);
            result.put(d, new Part(bundle, state.out));
            if (explicitPotionClear(d)) clearer = state;
            beats.computeIfAbsent(start(d), k -> new Change()).starts.add(state);
            beats.computeIfAbsent(end(d), k -> new Change()).ends.add(state);
            for (var item : d.getAsJsonArray("frames")) {
                var f = item.getAsJsonObject();
                beats.computeIfAbsent(start(d) + number(f, "at", 0), k -> new Change())
                        .levels
                        .put(state, f.get("value").getAsInt());
            }
        }
        var active =
                new TreeSet<State>(
                        Comparator.<State>comparingInt(s -> s.amp).thenComparingInt(s -> s.order));
        int previous = -1;
        for (var entry : beats.entrySet()) {
            double beat = entry.getKey();
            Change ch = entry.getValue();
            for (var s : ch.ends) active.remove(s);
            for (var level : ch.levels.entrySet()) {
                State s = level.getKey();
                boolean live = active.remove(s);
                s.amp = level.getValue();
                if (live) active.add(s);
            }
            active.addAll(ch.starts);
            if (active.isEmpty()) {
                if (clearer != null) clearer.out.add(clear(clearer, beat));
                continue;
            }
            State winner = active.last();
            int amp = winner.amp;
            // Every authored head owns a real event, even when two heads share a beat. Their values
            // agree.
            List<State> owners =
                    ch.starts.isEmpty()
                            ? (amp == previous ? List.of() : List.of(winner))
                            : ch.starts;
            for (int i = 0; i < owners.size(); i++) {
                State owner = owners.get(i);
                // Vanilla cannot replace a stronger active effect with a weaker one. Reset and
                // reapply at the SAME beat.
                if (i == 0 && amp < previous) owner.out.add(clear(winner, beat));
                JsonObject p = winner.draft.getAsJsonObject("properties").deepCopy();
                p.addProperty("amplifier", amp);
                // No scheduled natural expiry is allowed to remove another live clip. Explicit
                // tails release the union once.
                p.addProperty(
                        "duration", potionDuration(owner.draft, millis(c, beat, until - beat)));
                owner.out.add(event("EFFECT", beat, p));
            }
            previous = amp;
        }
    }

    private static JsonObject clear(State s, double beat) {
        JsonObject p = new JsonObject();
        JsonArray ids = new JsonArray();
        ids.add(id(s.draft));
        p.add("effects", ids);
        return event("CLEAR_EFFECT", beat, p);
    }
}
