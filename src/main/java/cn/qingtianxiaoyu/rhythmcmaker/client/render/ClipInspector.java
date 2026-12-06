package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;

import com.google.gson.*;

import imgui.ImGui;
import imgui.type.*;

import java.util.*;

final class ClipInspector {
    private static final String[] CURVES = {"阶梯", "线性", "缓入", "缓出", "平滑"};
    private static final List<String> IDS = List.of("step", "linear", "in", "out", "smooth");

    private JsonObject owner, selected;

    void focus(JsonObject d, JsonObject k) {
        owner = d;
        selected = k;
    }

    void blur() {
        owner = null;
        selected = null;
    }

    boolean focused(JsonObject d) {
        return d != null && owner == d && selected != null;
    }

    double at() {
        return selected.get("at").getAsDouble();
    }

    static boolean same(double a, double b) {
        return Math.abs(a - b) < 1e-7;
    }

    static JsonObject atBeat(JsonObject d, double at, String channel) {
        for (var value : d.getAsJsonArray("frames")) {
            var k = value.getAsJsonObject();
            if (same(k.get("at").getAsDouble(), at)
                    && (channel == null || k.get("channel").getAsString().equals(channel)))
                return k;
        }
        return null;
    }

    boolean create(JsonObject d, double beat, Runnable before) {
        if (atBeat(d, beat - EffectClips.number(d, "beat", 0), null) != null) return false;
        return insert(d, EffectClipFrames.channels(EffectClips.type(d)).getFirst(), beat, before);
    }

    boolean removeFrame(JsonObject d, Runnable before) {
        if (!focused(d)) return false;
        double t = at();
        before.run();
        d.getAsJsonArray("frames")
                .asList()
                .removeIf(k -> same(k.getAsJsonObject().get("at").getAsDouble(), t));
        blur();
        return true;
    }

    static boolean accepts(JsonObject d, String channel, double absolute, JsonObject except) {
        double at = absolute - EffectClips.number(d, "beat", 0), len = EffectClips.span(d);
        if (!Double.isFinite(at)
                || at <= 1e-8
                || at >= len - 1e-8
                || !EffectClipFrames.channels(EffectClips.type(d)).contains(channel)) return false;
        for (var e : d.getAsJsonArray("frames")) {
            var k = e.getAsJsonObject();
            if (k != except
                    && channel.equals(k.get("channel").getAsString())
                    && Math.abs(k.get("at").getAsDouble() - at) < 1e-7) return false;
        }
        return true;
    }

    boolean insert(JsonObject d, String ch, double absolute, Runnable before) {
        if (!accepts(d, ch, absolute, null)) return false;
        JsonObject k = new JsonObject();
        k.addProperty("at", absolute - EffectClips.number(d, "beat", 0));
        k.addProperty("channel", ch);
        k.addProperty("curve", ch.equals("time") ? "linear" : "step");
        k.add("value", EffectClipFrames.initial(d.getAsJsonObject("properties"), ch));
        before.run();
        d.getAsJsonArray("frames").add(k);
        focus(d, k);
        return true;
    }

    static boolean move(JsonObject d, JsonObject k, double absolute) {
        double origin = k.get("at").getAsDouble(),
                dest = absolute - EffectClips.number(d, "beat", 0);
        if (!accepts(d, k.get("channel").getAsString(), absolute, k)) return false;
        if (!same(origin, dest) && atBeat(d, dest, null) != null) return false;
        for (var value : d.getAsJsonArray("frames")) {
            var entry = value.getAsJsonObject();
            if (same(entry.get("at").getAsDouble(), origin)) entry.addProperty("at", dest);
        }
        return true;
    }

    static double minLength(ChartManifest c, JsonObject d) {
        double step = 1d / Math.max(1, c.divisionsPerBeat), min = step;
        for (var e : d.getAsJsonArray("frames")) {
            double at = e.getAsJsonObject().get("at").getAsDouble();
            min =
                    Math.max(
                            min,
                            at >= EffectClips.span(d)
                                    ? at
                                    : (Math.floor(at / step + 1e-8) + 1) * step);
        }
        return min;
    }

    boolean renderBehaviour(JsonObject d, Runnable before) {
        String type = EffectClips.type(d);
        var p = d.getAsJsonObject("properties");
        if (!type.equals("TIME") && !type.equals("EFFECT")) return false;
        ImGui.spacing();
        if (!ImGui.collapsingHeader(type.equals("TIME") ? "时间过渡" : "药水结束方式")) return false;
        if (type.equals("EFFECT")) {
            ImInt mode = new ImInt(d.has("clearEnd") && d.get("clearEnd").getAsBoolean() ? 1 : 0);
            if (ImGui.combo("结束方式", mode, new String[] {"自然结束", "清除该药水效果"})) {
                before.run();
                d.addProperty("clearEnd", mode.get() == 1);
                return true;
            }
            ImGui.textWrapped(mode.get() == 1 ? "使用默认极大时长，到条尾只清除该种药水。" : "持续时间随长条长度计算，到期自动结束。");
        } else {
            ImInt dir =
                    new ImInt(
                            p.has("direction")
                                            && p.get("direction")
                                                    .getAsString()
                                                    .equals("COUNTERCLOCKWISE")
                                    ? 1
                                    : 0);
            if (ImGui.combo("方向", dir, new String[] {"顺时针", "逆时针"})) {
                before.run();
                p.addProperty("direction", dir.get() == 0 ? "CLOCKWISE" : "COUNTERCLOCKWISE");
                return true;
            }
            ImBoolean fixed = new ImBoolean(d.has("startTime"));
            if (ImGui.checkbox("指定起始时间", fixed)) {
                before.run();
                if (fixed.get()) d.addProperty("startTime", 0);
                else d.remove("startTime");
                return true;
            }
            if (fixed.get()) {
                ImInt n = new ImInt(d.get("startTime").getAsInt());
                if (ImGui.inputInt("起始时刻", n)) {
                    before.run();
                    d.addProperty("startTime", Math.clamp(n.get(), 0, 23999));
                    return true;
                }
            }
        }
        return false;
    }

    boolean render(ChartManifest chart, JsonObject d, double playhead, Runnable before) {
        var channels = EffectClipFrames.channels(EffectClips.type(d));
        if (channels.isEmpty()) return false;
        double start = EffectClips.number(d, "beat", 0);
        if (!focused(d)) {
            boolean interior =
                    playhead > start + 1e-8 && playhead < start + EffectClips.span(d) - 1e-8;
            boolean available = interior && atBeat(d, playhead - start, null) == null;
            ImGui.beginDisabled(!available);
            boolean clicked =
                    ImGui.button("在播放头新增关键帧", Math.max(1, ImGui.getContentRegionAvailX()), 0);
            ImGui.endDisabled();
            ImGui.textWrapped(
                    !interior
                            ? "请将播放头移入长条（不含首尾）。"
                            : !available ? "点击长条上的菱形编辑此拍。" : "也可在长条内右键，在鼠标位置新增关键帧。");
            return clicked && create(d, playhead, before);
        }
        double relative = at();
        boolean changed = false;
        ImGui.textDisabled(String.format(Locale.ROOT, "关键帧 · 第 %.3f 拍", 1 + start + relative));
        for (String ch : channels) {
            ImGui.pushID(ch);
            try {
                JsonObject k = atBeat(d, relative, ch);
                ImGui.setNextItemOpen(k != null, imgui.flag.ImGuiCond.Once);
                if (!ImGui.collapsingHeader(EffectClipFrames.label(ch))) continue;
                if (k == null) {
                    if (ImGui.smallButton("在本帧设置此属性")) {
                        changed |= insert(d, ch, start + relative, before);
                    }
                    continue;
                }
                JsonElement value = edit(ch, k.get("value"));
                if (value != null) {
                    before.run();
                    k.add("value", value);
                    changed = true;
                }
                if (EffectClipFrames.numeric(ch)) {
                    ImInt mode = new ImInt(IDS.indexOf(k.get("curve").getAsString()));
                    if (ImGui.combo("到达曲线", mode, CURVES)) {
                        before.run();
                        k.addProperty("curve", IDS.get(mode.get()));
                        changed = true;
                    }
                }
                if (ImGui.smallButton("移除此属性")) {
                    before.run();
                    d.getAsJsonArray("frames").remove(k);
                    var remaining = atBeat(d, relative, null);
                    if (remaining == null) blur();
                    else focus(d, remaining);
                    return true;
                }
            } finally {
                ImGui.popID();
            }
        }
        ImGui.spacing();
        if (ImGui.smallButton("删除此关键帧")) return removeFrame(d, before);
        return changed;
    }

    private JsonElement edit(String k, JsonElement value) {
        if (k.equals("contents") || Set.of("text", "title", "subtitle").contains(k)) {
            String str;
            if (k.equals("contents")) {
                List<String> lines = new ArrayList<>();
                value.getAsJsonArray().forEach(x -> lines.add(x.getAsString()));
                str = String.join("\n", lines);
            } else str = value.getAsString();
            ImString input = new ImString(str, Math.max(4096, str.length() * 4 + 512));
            if (ImGui.inputTextMultiline(
                    "##内容",
                    input,
                    Math.max(1, ImGui.getContentRegionAvailX()),
                    Math.max(48, ImGui.getTextLineHeight() * 3.5f))) {
                if (!k.equals("contents")) return new JsonPrimitive(input.get());
                JsonArray a = new JsonArray();
                for (String line : input.get().split("\n", -1)) a.add(line);
                return a;
            }
            return null;
        }
        if (value.isJsonArray()) {
            JsonArray a = value.getAsJsonArray().deepCopy();
            boolean changed = false;
            for (int j = 0; j < a.size(); j++) {
                ImDouble n = new ImDouble(a.get(j).getAsDouble());
                if (ImGui.inputDouble(
                                (k.equals("color") ? "RGBA" : "XYZ").substring(j, j + 1),
                                n,
                                0,
                                0,
                                "%.4g")
                        && Double.isFinite(n.get())) {
                    a.set(
                            j,
                            k.equals("color")
                                    ? new JsonPrimitive(
                                            Math.max(0, Math.min(255, Math.round(n.get()))))
                                    : new JsonPrimitive(n.get()));
                    changed = true;
                }
            }
            return changed ? a : null;
        }
        if (value.getAsJsonPrimitive().isBoolean()) {
            ImBoolean n = new ImBoolean(value.getAsBoolean());
            return ImGui.checkbox("启用", n) ? new JsonPrimitive(n.get()) : null;
        }
        ImInt n = new ImInt(value.getAsInt());
        if (!ImGui.inputInt("数值", n)) return null;
        return new JsonPrimitive(
                Math.max(
                        k.equals("track") ? -1 : 0,
                        Math.min(
                                k.equals("targetOpacity")
                                        ? 255
                                        : k.equals("time") ? 23999 : Integer.MAX_VALUE,
                                n.get())));
    }
}
