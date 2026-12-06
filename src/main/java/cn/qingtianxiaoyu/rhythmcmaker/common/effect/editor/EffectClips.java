package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;

import com.google.gson.*;

import java.util.*;

/** Structured authoring is sidecar-only; the player always consumes chart.effects. */
public final class EffectClips {
    private EffectClips() {}

    public record Group(int first, JsonObject draft, List<JsonObject> events) {}

    public static final Set<String> SPANS =
            Set.of("TITLE", "HOLOGRAM", "TIME", "EFFECT", "TEXT_DISPLAY");
    public static final Set<String> CHILDREN =
            Set.of(
                    "REMOVE_HOLOGRAM",
                    "TEXT_DISPLAY_REMOVE",
                    "TEXT_DISPLAY_SYNC_TRACK",
                    "TEXT_DISPLAY_DESYNC_TRACK",
                    "TEXT_DISPLAY_EFFECT");

    public static String type(JsonObject d) {
        return d.get("eventType").getAsString();
    }

    public static double number(JsonObject o, String key, double fallback) {
        return o.has(key) ? o.get(key).getAsDouble() : fallback;
    }

    public static double span(JsonObject d) {
        return number(d, "span", 0);
    }

    public static long millis(ChartManifest c, double start, double beats) {
        return Math.round(
                1000
                        * (ChartTiming.beatToSeconds(c, start + beats)
                                - ChartTiming.beatToSeconds(c, start)));
    }

    public static JsonObject event(String type, double beat, JsonObject p) {
        JsonObject e = new JsonObject();
        e.addProperty("eventType", type);
        e.addProperty("beat", beat);
        e.add("properties", p.deepCopy());
        return e;
    }

    public static void initialize(JsonObject d, ChartManifest chart, List<JsonObject> working) {
        String t = type(d);
        if (!SPANS.contains(t)) return;
        JsonObject p = d.getAsJsonObject("properties");
        d.addProperty("span", 2);
        d.add("frames", new JsonArray());
        if (t.equals("HOLOGRAM") || t.equals("TEXT_DISPLAY")) {
            List<JsonObject> used = new ArrayList<>(chart.effects);
            used.addAll(working);
            p.add("id", EffectParameterCodec.getInstance().createDefaults(t, used).get("id"));
        }
        if (t.equals("TITLE")) {
            long n = Math.min(500, millis(chart, number(d, "beat", 0), 2) / 4);
            p.addProperty("fadeIn", n);
            p.addProperty("fadeOut", n);
        }
    }

    public static JsonObject copy(JsonObject d, ChartManifest chart, List<JsonObject> working) {
        JsonObject c = d.deepCopy();
        if (type(c).equals("HOLOGRAM") || type(c).equals("TEXT_DISPLAY")) {
            List<JsonObject> used = new ArrayList<>(chart.effects);
            used.addAll(working);
            c.getAsJsonObject("properties")
                    .add(
                            "id",
                            EffectParameterCodec.getInstance()
                                    .createDefaults(type(c), used)
                                    .get("id"));
        }
        return c;
    }

    public static List<Group> groups(ChartManifest chart) {
        if (chart.effectEditorLayout == null || chart.effectEditorLayout.groups == null)
            return List.of();
        List<Group> good = new ArrayList<>();
        int end = 0;
        for (Group g : chart.effectEditorLayout.groups) {
            try {
                if (g == null
                        || g.first < end
                        || g.events.isEmpty()
                        || g.first > chart.effects.size() - g.events.size()) continue;
                List<JsonObject> expanded = compile(chart, g.draft);
                if (expanded.size() != g.events.size()) continue;
                boolean matches = true;
                for (int i = 0; i < expanded.size(); i++) {
                    JsonObject expected = g.events.get(i);
                    if (!expected.equals(Rhythmc3EffectCodec.exportEffect(expanded.get(i)))
                            || !expected.equals(
                                    Rhythmc3EffectCodec.exportEffect(
                                            chart.effects.get(g.first + i)))) {
                        matches = false;
                        break;
                    }
                }
                if (matches) {
                    good.add(g);
                    end = g.first + g.events.size();
                }
            } catch (RuntimeException malformed) {
                /* Never reconstruct an edited or unrecognised group from layout alone. */
            }
        }
        return good;
    }

    private static final String SLOT = "_effectEditorSlot";

    public static List<JsonObject> read(ChartManifest chart, boolean second) {
        return read(chart, second, false);
    }

    public static List<JsonObject> read(ChartManifest chart, boolean second, boolean editing) {
        List<Group> groups = groups(chart);
        List<JsonObject> result = new ArrayList<>();
        int n = 0;
        for (int i = 0; i < chart.effects.size(); ) {
            Group g = n < groups.size() && groups.get(n).first == i ? groups.get(n++) : null;
            if ((g != null) == second) {
                JsonObject d = (g == null ? chart.effects.get(i) : g.draft).deepCopy();
                if (editing) d.addProperty(SLOT, i);
                result.add(d);
            }
            i += g == null ? 1 : g.events.size();
        }
        return result;
    }

    public static void detachCopy(JsonObject d) {
        d.addProperty(SLOT, -1);
    }

    private record Packet(int slot, JsonObject draft, List<JsonObject> parts) {}

    public static void save(
            ChartManifest chart,
            boolean second,
            List<JsonObject> edits,
            EffectEditorLayout layout) {
        List<Group> existing = groups(chart);
        List<Packet> packets = new ArrayList<>();
        Set<Integer> editableSlots = new HashSet<>();
        int n = 0;
        for (int i = 0; i < chart.effects.size(); ) {
            Group g = n < existing.size() && existing.get(n).first == i ? existing.get(n++) : null;
            if ((g != null) == second) editableSlots.add(i);
            else if (g == null) packets.add(new Packet(i, null, List.of(chart.effects.get(i))));
            else packets.add(new Packet(i, g.draft, chart.effects.subList(i, i + g.events.size())));
            i += g == null ? 1 : g.events.size();
        }
        List<JsonObject> editedCopies = new ArrayList<>();
        for (JsonObject edit : edits) {
            JsonObject d = edit.deepCopy();
            editedCopies.add(d);
            JsonElement original = d.remove(SLOT);
            int slot = original == null ? Integer.MAX_VALUE : original.getAsInt();
            if (original == null) { // Non-UI callers can submit an unchanged detached copy.
                for (int old : editableSlots.stream().sorted().toList()) {
                    JsonObject candidate =
                            second
                                    ? existing.stream()
                                            .filter(g -> g.first == old)
                                            .findFirst()
                                            .orElseThrow()
                                            .draft
                                    : chart.effects.get(old);
                    if (candidate.equals(d)) {
                        slot = old;
                        break;
                    }
                }
            }
            if (!editableSlots.remove(slot)) slot = Integer.MAX_VALUE;
            packets.add(
                    new Packet(slot, second ? d : null, second ? compile(chart, d) : List.of(d)));
        }
        packets.sort(Comparator.comparingInt(Packet::slot));
        List<Group> next = new ArrayList<>();
        List<JsonObject> flat = new ArrayList<>();
        Set<String> reserved = new HashSet<>();
        for (Packet packet : packets)
            if (packet.draft != null
                    && Set.of("HOLOGRAM", "TEXT_DISPLAY").contains(type(packet.draft))) {
                String id = packet.draft.getAsJsonObject("properties").get("id").getAsString();
                if (!reserved.add(id)) throw new IllegalArgumentException("对象编号冲突：" + id);
            }
        IdentityHashMap<JsonObject, Integer> newSlots = new IdentityHashMap<>();
        for (Packet packet : packets) {
            newSlots.put(
                    packet.draft == null ? packet.parts.getFirst() : packet.draft, flat.size());
            if (packet.draft != null)
                next.add(
                        new Group(
                                flat.size(),
                                packet.draft.deepCopy(),
                                packet.parts.stream()
                                        .map(Rhythmc3EffectCodec::exportEffect)
                                        .toList()));
            else {
                var e = packet.parts.getFirst();
                String t = EffectParameterCodec.getInstance().type(e);
                var id = EffectParameterCodec.getInstance().read(e, "id");
                if (id != null
                        && (t.contains("HOLOGRAM") || t.startsWith("TEXT_DISPLAY"))
                        && reserved.contains(id.getAsString()))
                    throw new IllegalArgumentException("1.0 事件与 2.0 对象引用了相同编号：" + id.getAsString());
            }
            flat.addAll(packet.parts);
        }
        EffectEditorLayout outer =
                second
                        ? (chart.effectEditorLayout == null
                                ? new EffectEditorLayout()
                                : chart.effectEditorLayout)
                        : layout;
        outer.second =
                second
                        ? layout
                        : (chart.effectEditorLayout == null
                                ? null
                                : chart.effectEditorLayout.second);
        outer.groups = next;
        chart.effects = flat;
        chart.effectEditorLayout = outer;
        for (int i = 0; i < edits.size(); i++)
            if (edits.get(i).has(SLOT))
                edits.get(i).addProperty(SLOT, newSlots.get(editedCopies.get(i)));
    }

    static JsonObject withId(JsonObject p) {
        JsonObject x = new JsonObject();
        x.add("id", p.get("id"));
        return x;
    }

    public static List<JsonObject> compile(ChartManifest chart, JsonObject d) {
        String t = type(d);
        double start = number(d, "beat", 0), length = span(d);
        JsonObject p = d.getAsJsonObject("properties").deepCopy();
        List<JsonObject> out = new ArrayList<>();
        if (!Double.isFinite(start) || start < 0 || !Double.isFinite(length) || length < 0)
            throw new IllegalArgumentException("拍点或长度无效");
        if (CHILDREN.contains(t)) throw new IllegalArgumentException("子事件不能独立成为 2.0 对象");
        if (!SPANS.contains(t)) {
            out.add(event(t, start, p));
            return out;
        }
        if (!d.has("frames") || !d.get("frames").isJsonArray())
            throw new IllegalArgumentException("缺少关键帧列表");
        if (length <= 0) throw new IllegalArgumentException("长条必须有正长度");
        long ms = millis(chart, start, length);
        if (t.equals("TITLE")) {
            long stay = ms - (long) number(p, "fadeIn", 0) - (long) number(p, "fadeOut", 0);
            if (stay < 0) throw new IllegalArgumentException("标题长度小于淡入和淡出之和");
            p.addProperty("stay", stay);
        }
        if (t.equals("EFFECT")) p.addProperty("duration", ms);
        if (t.equals("HOLOGRAM")) p.remove("duration");
        if (t.equals("TIME")) p.addProperty("durationBeats", length);
        out.add(event(t, start, p));
        EffectClipFrames.expand(chart, d, p, out);
        if (t.equals("HOLOGRAM") || t.equals("TEXT_DISPLAY"))
            out.add(
                    event(
                            t.equals("HOLOGRAM") ? "REMOVE_HOLOGRAM" : "TEXT_DISPLAY_REMOVE",
                            start + length,
                            withId(p)));
        if (t.equals("EFFECT") && d.has("clearEnd") && d.get("clearEnd").getAsBoolean()) {
            JsonObject x = new JsonObject();
            JsonArray ids = new JsonArray();
            ids.add(p.get("effectId"));
            x.add("effects", ids);
            out.add(event("CLEAR_EFFECT", start + length, x));
        }
        if (out.size() > 8192) throw new IllegalArgumentException("长条生成事件过多");
        return out;
    }
}
