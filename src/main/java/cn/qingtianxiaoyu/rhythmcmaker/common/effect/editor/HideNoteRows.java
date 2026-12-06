package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

import com.google.gson.*;

import java.util.*;

/** A hide point replaces its authoring row. The official command has only one global AND filter. */
final class HideNoteRows {
    private static final List<String> TYPES = List.of("TAP", "LOOK", "HOLD", "DODGE");

    private record Mask(Set<String> types, Set<Integer> tracks) {
        boolean reset() {
            return types.isEmpty() && tracks.isEmpty();
        }
    }

    private static Mask read(JsonObject p) {
        Set<String> types = new LinkedHashSet<>();
        Set<Integer> tracks = new TreeSet<>();
        if (p.has("noteTypes"))
            for (var v : p.getAsJsonArray("noteTypes")) types.add(v.getAsString());
        if (!TYPES.containsAll(types)) throw new IllegalArgumentException("隐藏音符类型无效");
        if (p.has("tracks")) for (var v : p.getAsJsonArray("tracks")) tracks.add(v.getAsInt());
        return new Mask(types, tracks);
    }

    private static String lane(JsonObject d) {
        return d.has("hideLane") ? d.get("hideLane").getAsString() : "default";
    }

    static void plan(List<JsonObject> drafts, Map<JsonObject, SharedEffectClips.Part> out) {
        var points = drafts.stream().filter(d -> type(d).equals("HIDE_NOTES")).toList();
        if (points.stream().map(HideNoteRows::lane).distinct().limit(2).count() < 2) return;
        var timeline = new TreeMap<Double, List<JsonObject>>();
        for (var d : points)
            timeline.computeIfAbsent(number(d, "beat", 0), k -> new ArrayList<>()).add(d);
        Map<String, Mask> active = new LinkedHashMap<>();
        for (var entry : timeline.entrySet()) {
            for (var d : entry.getValue()) {
                var mask = read(d.getAsJsonObject("properties"));
                if (mask.reset()) active.remove(lane(d));
                else active.put(lane(d), mask);
            }
            var p = merge(active, entry.getKey());
            for (var d : entry.getValue())
                out.put(
                        d,
                        new SharedEffectClips.Part(
                                "hide-notes", List.of(event("HIDE_NOTES", entry.getKey(), p))));
        }
    }

    private static JsonObject merge(Map<String, Mask> active, double beat) {
        JsonArray types = new JsonArray(), tracks = new JsonArray();
        Set<Integer> common = null;
        boolean wild = false, first = true;
        for (String type : TYPES) {
            Set<Integer> row = new TreeSet<>();
            boolean all = false;
            for (var mask : active.values()) {
                if (!mask.types.isEmpty() && !mask.types.contains(type)) continue;
                if (mask.tracks.isEmpty()) all = true;
                else row.addAll(mask.tracks);
            }
            if (!all && row.isEmpty()) continue;
            if (first) {
                first = false;
                wild = all;
                common = row;
            } else if (all != wild || !wild && !common.equals(row))
                throw SharedEffectClips.conflict(
                        "隐藏音符", beat, beat, "多行隐藏范围的并集不是单一的「音符类型 × 轨道」；请错开复位点或统一类型/轨道范围");
            types.add(type);
        }
        if (!first && !wild) for (int t : common) tracks.add(t);
        if (!wild && types.size() == TYPES.size())
            types =
                    new JsonArray(); // both empty means show all, never use that representation for
                                     // hide all
        var p = new JsonObject();
        p.add("noteTypes", types);
        p.add("tracks", tracks);
        return p;
    }

    static void protectManual(List<JsonObject> drafts, List<JsonObject> manual) {
        record Point(boolean legacy, String lane, Mask mask) {}
        TreeMap<Double, List<Point>> timeline = new TreeMap<>();
        boolean any = false, raw = false;
        for (var d : drafts)
            if (type(d).equals("HIDE_NOTES")) {
                any = true;
                timeline.computeIfAbsent(number(d, "beat", 0), k -> new ArrayList<>())
                        .add(new Point(false, lane(d), read(d.getAsJsonObject("properties"))));
            }
        if (!any) return;
        for (var e : manual)
            if (cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec
                    .getInstance()
                    .type(e)
                    .equals("HIDE_NOTES")) {
                raw = true;
                var normalized =
                        cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec
                                .exportEffect(e);
                timeline.computeIfAbsent(number(e, "beat", 0), k -> new ArrayList<>())
                        .add(new Point(true, "", read(normalized.getAsJsonObject("properties"))));
            }
        if (!raw) return;
        Set<String> active = new HashSet<>();
        boolean legacy = false;
        for (var entry : timeline.entrySet()) {
            boolean one = false, two = false;
            for (var point : entry.getValue()) {
                if (point.legacy) {
                    one = true;
                    legacy = !point.mask.reset();
                } else {
                    two = true;
                    if (point.mask.reset()) active.remove(point.lane);
                    else active.add(point.lane);
                }
            }
            if (one && !active.isEmpty() || two && legacy)
                throw SharedEffectClips.conflict(
                        "隐藏音符",
                        entry.getKey(),
                        entry.getKey(),
                        "1.0 全局隐藏设置会覆盖 2.0 的隐藏范围；请先复位再切换编辑器");
        }
    }
}
