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

    boolean render(ChartManifest chart, JsonObject d, double playhead, Runnable before) {
        boolean changed = false;
        JsonObject props = d.getAsJsonObject("properties");
        String type = EffectClips.type(d);
        double len = EffectClips.span(d), start = EffectClips.number(d, "beat", 0);
        JsonArray keys = d.getAsJsonArray("frames");
        if (ImGui.collapsingHeader("长条设置")) {
            ImDouble size = new ImDouble(len);
            if (ImGui.inputDouble(
                            "长度（拍）", size, 1.0 / Math.max(1, chart.divisionsPerBeat), 1, "%.4g")
                    && Double.isFinite(size.get())
                    && size.get() >= minLength(chart, d)) {
                before.run();
                d.addProperty("span", size.get());
                changed = true;
                len = size.get();
            }
            if (type.equals("TITLE")) ImGui.textDisabled("停留时长由条长减去淡入和淡出得到");
            if (type.equals("EFFECT")) {
                ImInt mode =
                        new ImInt(d.has("clearEnd") && d.get("clearEnd").getAsBoolean() ? 1 : 0);
                if (ImGui.combo("结束方式", mode, new String[] {"自然结束", "删除该种药水"})) {
                    before.run();
                    d.addProperty("clearEnd", mode.get() == 1);
                    changed = true;
                }
            }
            if (type.equals("TIME")) {
                ImInt dir =
                        new ImInt(
                                props.has("direction")
                                                && props.get("direction")
                                                        .getAsString()
                                                        .equals("COUNTERCLOCKWISE")
                                        ? 1
                                        : 0);
                if (ImGui.combo("渐变方向", dir, new String[] {"顺时针", "逆时针"})) {
                    before.run();
                    props.addProperty(
                            "direction", dir.get() == 0 ? "CLOCKWISE" : "COUNTERCLOCKWISE");
                    changed = true;
                }
            }
        }
        for (String channel : EffectClipFrames.channels(type)) {
            ImGui.pushID(channel);
            try {
                if (!ImGui.collapsingHeader(EffectClipFrames.label(channel) + " · 关键帧")) continue;
                if (EffectClipFrames.numeric(channel))
                    ImGui.textDisabled("曲线作用于到达本帧的区间；非原生曲线按 1/16 拍展开");
                else if (type.equals("HOLOGRAM")) ImGui.textDisabled("改变全息文字时替换同编号的文字对象");
                double at =
                        Math.round((playhead - start) * chart.divisionsPerBeat)
                                / (double) Math.max(1, chart.divisionsPerBeat);
                boolean duplicate = false;
                for (var item : keys) {
                    var k = item.getAsJsonObject();
                    if (k.get("channel").getAsString().equals(channel)
                            && Double.compare(k.get("at").getAsDouble(), at) == 0) duplicate = true;
                }
                ImGui.beginDisabled(at < 0 || at > len || duplicate);
                if (ImGui.smallButton("在播放头添加关键帧")) {
                    before.run();
                    JsonObject k = new JsonObject();
                    k.addProperty("at", at);
                    k.addProperty("channel", channel);
                    k.addProperty("curve", channel.equals("time") ? "linear" : "step");
                    k.add("value", EffectClipFrames.initial(props, channel));
                    keys.add(k);
                    changed = true;
                }
                ImGui.endDisabled();
                for (int i = 0; i < keys.size(); i++) {
                    JsonObject k = keys.get(i).getAsJsonObject();
                    if (!channel.equals(k.get("channel").getAsString())) continue;
                    ImGui.pushID(i);
                    try {
                        ImGui.separator();
                        ImDouble pos = new ImDouble(k.get("at").getAsDouble());
                        if (ImGui.inputDouble("相对拍点", pos, 1d / chart.divisionsPerBeat, 1, "%.4g")
                                && Double.isFinite(pos.get())
                                && pos.get() >= 0
                                && pos.get() <= len) {
                            before.run();
                            k.addProperty("at", pos.get());
                            changed = true;
                        }
                        JsonElement edited = edit(channel, k.get("value"));
                        if (edited != null) {
                            before.run();
                            k.add("value", edited);
                            changed = true;
                        }
                        if (EffectClipFrames.numeric(channel)) {
                            ImInt mode = new ImInt(IDS.indexOf(k.get("curve").getAsString()));
                            if (ImGui.combo("到达曲线", mode, CURVES)) {
                                before.run();
                                k.addProperty("curve", IDS.get(mode.get()));
                                changed = true;
                            }
                        }
                        if (ImGui.smallButton("删除关键帧")) {
                            before.run();
                            keys.remove(i--);
                            changed = true;
                        }
                    } finally {
                        ImGui.popID();
                    }
                }
            } finally {
                ImGui.popID();
            }
        }
        return changed;
    }

    static double minLength(ChartManifest c, JsonObject d) {
        double m = 1d / Math.max(1, c.divisionsPerBeat);
        for (var k : d.getAsJsonArray("frames"))
            m = Math.max(m, k.getAsJsonObject().get("at").getAsDouble());
        return m;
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
            if (ImGui.inputTextMultiline("内容", input)) {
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
