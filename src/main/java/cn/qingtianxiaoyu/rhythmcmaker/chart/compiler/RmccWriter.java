// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/RmccWriter.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 写出 RMCC（字段名按 Reborn 读取端：{@code effectType} / {@code easingType} / {@code meta.uid}）。
 * 先组装 FastJSON2 树，再紧凑输出（键顺序即插入顺序）。不写编辑器专有字段。
 *
 * <p>数字规则与 {@link Numbers#format(double)} 一致：整数写成不带小数点的整数，其余按最短往返写法。</p>
 */
public final class RmccWriter {

    private RmccWriter() {
    }

    public static String write(ExportIr ir) {
        JSONObject root = new JSONObject();
        root.put("meta", meta(ir));
        JSONArray tracks = new JSONArray();
        for (ExportIr.IrTrack track : ir.tracks) {
            tracks.add(track(track));
        }
        root.put("tracks", tracks);
        JSONArray effects = new JSONArray();
        for (ExportIr.IrEffect effect : ir.effects) {
            JSONObject entry = new JSONObject();
            entry.put("effectType", effect.type.name());
            entry.put("beat", num(effect.beat));
            Object canonicalProps = canonical(effect.props);
            // Maker 已将场景引用和药水编号转换到游玩端格式。
            entry.put("properties", canonicalProps);
            effects.add(entry);
        }
        root.put("effects", effects);
        if (!ir.noteAnimations.isEmpty()) {
            JSONObject definitions = new JSONObject();
            for (Map.Entry<String, NoteAnimation> entry : ir.noteAnimations.entrySet()) {
                definitions.put(entry.getKey(), animation(entry.getValue()));
            }
            root.put("noteAnimations", definitions);
        }
        root.put("i18n", new JSONObject());
        // WriteNulls：特效属性里的 null 原样保留（旧写出器即如此）。
        return root.toJSONString();
    }

    private static JSONObject meta(ExportIr ir) {
        return (JSONObject) canonical(ir.meta);
    }

    private static JSONObject track(ExportIr.IrTrack t) {
        JSONObject out = new JSONObject();
        out.put("id", t.id);
        for (int c = 0; c < ExportIr.CHANNELS; c++) {
            JSONArray events = new JSONArray();
            for (NumEvent e : t.channel(c)) {
                JSONObject entry = new JSONObject();
                entry.put("startBeat", num(Numbers.beat(e.startBeat())));
                entry.put("endBeat", num(Numbers.beat(e.endBeat())));
                entry.put("startValue", num(e.startValue()));
                entry.put("endValue", num(e.endValue()));
                entry.put("easingType", e.easing() == null ? 0 : e.easing().ordinal());
                events.add(entry);
            }
            out.put(ExportIr.CHANNEL_KEYS[c], events);
        }
        JSONArray notes = new JSONArray();
        for (int i = 0; i < t.notes.size(); i++) {
            notes.add(note(t.notes.get(i).note()));
        }
        out.put("notes", notes);
        if (t.animation != null) {
            NoteAnimationBinding a = t.animation;
            JSONObject binding = new JSONObject();
            binding.put("preset", a.preset());
            if (a.startOffsetBeats() != null) {
                binding.put("startOffsetBeats", num(Numbers.beat(a.startOffsetBeats())));
            }
            if (a.durationBeats() != null) {
                binding.put("durationBeats", num(Numbers.beat(a.durationBeats())));
            }
            if (a.hideBeforeStart() != null) {
                binding.put("hideBeforeStart", a.hideBeforeStart());
            }
            out.put("noteAnimation", binding);
        }
        return out;
    }

    private static JSONObject note(Note n) {
        JSONObject out = new JSONObject();
        out.put("noteType", n.noteType().getType());
        out.put("beat", num(Numbers.beat(n.beat())));
        out.put("pos", triple(n.posX(), n.posY(), n.posZ()));
        out.put("scale", triple(f(n.scaleX()), f(n.scaleY()), f(n.scaleZ())));
        out.put("rotation", triple(f(n.rotationX()), f(n.rotationY()), f(n.rotationZ())));
        if (n.holdGroup() >= 0) {
            out.put("holdGroup", n.holdGroup());
        }
        NoteAnimationOverride a = n.animation();
        if (a != null && (a.disabled() || a.delayBeats() > 0)) {
            JSONObject override = new JSONObject();
            if (a.disabled()) {
                override.put("disabled", true);
            } else {
                override.put("delayBeats", num(Numbers.beat(a.delayBeats())));
            }
            out.put("animation", override);
        }
        return out;
    }

    private static JSONObject animation(NoteAnimation a) {
        JSONObject out = new JSONObject();
        channel(out, "positionOffset", a.positionOffset());
        channel(out, "rotationOffset", a.rotationOffset());
        channel(out, "scaleMultiplier", a.scaleMultiplier());
        return out;
    }

    private static void channel(JSONObject out, String name, List<NoteAnimation.Keyframe> keys) {
        if (keys == null || keys.isEmpty()) {
            return;
        }
        JSONArray array = new JSONArray();
        for (NoteAnimation.Keyframe k : keys) {
            JSONObject entry = new JSONObject();
            entry.put("at", num(k.at()));
            entry.put("value", triple(k.value().x(), k.value().y(), k.value().z()));
            entry.put("easingType", k.easingType() == null ? 0 : k.easingType().ordinal());
            array.add(entry);
        }
        out.put(name, array);
    }

    /**
     * 与 {@link Numbers#format(double)} 同语义：整数写 Long（无小数点，-0 归一为 0），
     * 其余写最短往返十进制（见 {@link JsonValues#decimal(double)}）。
     */
    static Object num(double v) {
        if (!Double.isFinite(v)) {
            throw new IllegalArgumentException("非有限数值: " + v);
        }
        if (v == 0) {
            return 0L;
        }
        if (v == Math.rint(v) && Math.abs(v) < 1e15) {
            return (long) v;
        }
        return JsonValues.decimal(v);
    }

    /** float 按它自己的最短写法转 double（1.1f 写成 1.1，而不是 1.100000023841858）。 */
    private static double f(float value) {
        return Double.parseDouble(Float.toString(value));
    }

    private static JSONArray triple(double a, double b, double c) {
        JSONArray out = new JSONArray();
        out.add(num(a));
        out.add(num(b));
        out.add(num(c));
        return out;
    }

    private static JSONArray strings(List<String> list) {
        JSONArray out = new JSONArray();
        out.addAll(list);
        return out;
    }

    /**
     * 特效属性规整：数字统一按 {@link #num(double)} 写（整数不带小数点，BigDecimal / Float 也一样），
     * 字符串 / 布尔 / 嵌套容器保留，其它类型写成字符串。
     */
    private static Object canonical(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Map<?, ?> map) {
            JSONObject out = new JSONObject();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(String.valueOf(entry.getKey()), canonical(entry.getValue()));
            }
            return out;
        }
        if (v instanceof List<?> list) {
            return canonicalList(list);
        }
        if (v instanceof Object[] array) {
            return canonicalList(Arrays.asList(array));
        }
        if (v instanceof String || v instanceof Boolean) {
            return v;
        }
        if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte
                || v instanceof BigInteger) {
            return v;
        }
        if (v instanceof Float fl) {
            return num(f(fl));
        }
        if (v instanceof Number n) {
            return num(n.doubleValue());
        }
        return String.valueOf(v);
    }

    private static JSONArray canonicalList(List<?> list) {
        JSONArray out = new JSONArray();
        for (Object item : list) {
            out.add(canonical(item));
        }
        return out;
    }
}
