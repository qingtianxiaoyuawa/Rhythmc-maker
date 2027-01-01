// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/EffectRules.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;
import java.util.Set;

/** Shared, server authoritative validation and starter values for the Reborn effect vocabulary. */
public final class EffectRules {
    public static final int MAX_EFFECTS = 4096;
    public static final int MAX_PROPERTIES_BYTES = 16_384;
    /** 挂着动画片段（{@code _studio}）的 TEXT_DISPLAY 属性上限：动画编辑器的保存数据最多 10 MiB。 */
    public static final int MAX_STUDIO_PROPERTIES_BYTES = 10 * 1024 * 1024;
    /** 编辑器专有键前缀：`_` 前缀的属性只服务编辑器 UI，运行时会忽略，RMCC 编译器必须剥掉。 */
    public static final String EDITOR_KEY_PREFIX = "_";
    /** 特效自定义名称键（特效面板「名称」行；不进入 RMCC）。 */
    public static final String NAME_KEY = "_name";
    /** 自定义名称最大长度。 */
    public static final int MAX_NAME_CHARS = 64;
    /** 天气：晴 / 雨 / 雷暴 / 降雪（制谱器里雪由客户端把降水画成雪实现；Reborn 面向原版客户端，雪会降级成雨）。 */
    private static final Set<String> WEATHER = Set.of("CLEAR", "DOWNFALL", "THUNDER", "SNOW");
    /** TIME 渐变方向：顺时针 = 时间数值增大，逆时针 = 减小。 */
    private static final Set<String> TIME_DIRECTIONS = Set.of("CLOCKWISE", "COUNTERCLOCKWISE");
    private static final Set<String> FIREWORK_TYPES = Set.of("BALL", "BALL_LARGE", "BURST", "CREEPER", "STAR");
    private static final Set<String> NOTE_TYPES = Set.of("TAP", "LOOK", "HOLD", "DODGE");
    private static final Set<String> DISPLAY_TYPES = Set.of("TEXT", "SHADOW", "OPACITY", "BACKGROUND_COLOR",
            "LINEAR_TRANSFORMATION", "GLOWING", "FRAME");
    /** 文字展示创建时的对齐方式（可选）。 */
    private static final Set<String> TEXT_ALIGNMENTS = Set.of("CENTER", "LEFT", "RIGHT");
    /** GLOW_COLOR 可选颜色：不含 RED / AQUA（越线音符的红色描边与青色 HOLD 不能与效果颜色混淆）。 */
    private static final Set<String> GLOW_COLORS = Set.of("BLACK", "DARK_BLUE", "DARK_GREEN", "DARK_AQUA", "DARK_RED",
            "DARK_PURPLE", "GOLD", "GRAY", "DARK_GRAY", "BLUE", "GREEN", "LIGHT_PURPLE", "YELLOW", "WHITE");
    /** 旧谱里可能存在的 GLOW_COLOR 取值：加载时照常接受，新建 / 改色时拒绝。 */
    private static final Set<String> GLOW_COLORS_LEGACY = Set.of("BLACK", "DARK_BLUE", "DARK_GREEN", "DARK_AQUA",
            "DARK_RED", "DARK_PURPLE", "GOLD", "GRAY", "DARK_GRAY", "BLUE", "GREEN", "AQUA", "RED", "LIGHT_PURPLE",
            "YELLOW", "WHITE");

    private EffectRules() {
    }

    static Msg validate(EffectType type, JSONObject p) { return validate(type, p, false); }

    public static Msg validateLegacy(EffectType type, JSONObject p) {
        return validate(type, p, true);
    }

    private static Msg validate(EffectType type, JSONObject p, boolean legacyGlowColors) {
        if (p == null) return Msg.of("charter.effect.rules.notObject", "properties");
        int limit = MAX_PROPERTIES_BYTES;
        if (p.toJSONString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > limit) {
            return limit == MAX_PROPERTIES_BYTES
                    ? Msg.of("charter.effect.rules.propertiesTooLarge", MAX_PROPERTIES_BYTES / 1024)
                    : Msg.of("charter.effect.rules.studioPropertiesTooLarge", MAX_STUDIO_PROPERTIES_BYTES / (1024 * 1024));
        }
        Msg timingError = EffectTiming.validate(type, p);
        if (timingError != null) return timingError;
        Msg nameError = validateEditorName(p);
        if (nameError != null) return nameError;
        return switch (type) {
            case EFFECT -> integer(p, "effectId", 0, 255) != null ? integer(p, "effectId", 0, 255)
                    : integer(p, "amplifier", 0, 255) != null ? integer(p, "amplifier", 0, 255) : null;
            case HOLOGRAM -> vector(p, "location") != null ? vector(p, "location")
                    : strings(p, "contents", true) != null ? strings(p, "contents", true) : null;
            case REMOVE_HOLOGRAM, TEXT_DISPLAY_REMOVE, TEXT_DISPLAY_DESYNC_TRACK -> string(p, "id");
            case TITLE -> text(p, "title") != null ? text(p, "title") : text(p, "subtitle");
            case FIREWORK -> fireworks(p);
            case TIME -> integerLong(p, "time", 0, 24000) != null ? integerLong(p, "time", 0, 24000)
                    : p.containsKey("direction") ? oneOf(p, "direction", TIME_DIRECTIONS) : null;
            // 与 EFFECT 同一口径（RMCD 从 0 起，0 = 速度），否则速度清不掉
            case CLEAR_EFFECT -> integerList(p, "effects", true, 0, 255);
            case WEATHER -> oneOf(p, "weather", WEATHER);
            case ARENA -> string(p, "arena");
            case TEXT_DISPLAY -> textDisplay(p);
            case TEXT_DISPLAY_EFFECT -> textDisplayEffect(p);
            case TEXT_DISPLAY_SYNC_TRACK -> string(p, "id") != null ? string(p, "id")
                    : integer(p, "track", 0, 4095) != null ? integer(p, "track", 0, 4095) : null;
            case HIDE_NOTES -> stringsFrom(p, "noteTypes", true, NOTE_TYPES) != null
                    ? stringsFrom(p, "noteTypes", true, NOTE_TYPES) : integerList(p, "tracks", true, 0, 4095);
            case GLOW_COLOR -> oneOf(p, "color", legacyGlowColors ? GLOW_COLORS_LEGACY : GLOW_COLORS);
            case MESSAGE -> strings(p, "contents", true);
            case JUDGE_FRAME_COLOR -> p.get("color") instanceof String name && name.matches("[a-z0-9][a-z0-9_-]{0,23}")
                    ? null : Msg.of("charter.effect.rules.valueInvalid", "color");
        };
    }

    /** 编辑器自定义名称（`_name`）：只做长度/类型校验；其余 `_` 前缀键当前不校验。 */
    private static Msg validateEditorName(JSONObject p) {
        if (!p.containsKey(NAME_KEY)) {
            return null;
        }
        Object value = p.get(NAME_KEY);
        return value instanceof String s && s.length() <= MAX_NAME_CHARS ? null
                : Msg.of("charter.effect.rules.nameTooLong", NAME_KEY, MAX_NAME_CHARS);
    }

    private static Msg fireworks(JSONObject p) {        Msg e = vectors(p, "locations"); if (e != null) return e;
        e = colors(p, "colors"); if (e != null) return e;
        e = colors(p, "fadeColors"); if (e != null) return e;
        e = oneOf(p, "type", FIREWORK_TYPES); if (e != null) return e;
        return bool(p, "flicker") != null ? bool(p, "flicker") : bool(p, "trail");
    }

    /**
     * 文字展示创建：位置 / 旋转 / 缩放 / 文本 / ID 必填；换行宽度、背景、透明度、阴影、透视、对齐可选。
     * 背景是 ARGB int（0 = 全透明），透明度 0..255。
     */
    private static Msg textDisplay(JSONObject p) {
        Msg e = string(p, "id"); if (e != null) return e;
        e = text(p, "text"); if (e != null) return e;
        e = vector(p, "position"); if (e != null) return e;
        e = vector(p, "rotation"); if (e != null) return e;
        e = vector(p, "scale"); if (e != null) return e;
        if (p.containsKey("lineWidth")) {
            e = integer(p, "lineWidth", 1, 1_000_000); if (e != null) return e;
        }
        if (p.containsKey("background")) {
            e = integer(p, "background", Integer.MIN_VALUE, Integer.MAX_VALUE); if (e != null) return e;
        }
        if (p.containsKey("opacity")) {
            e = integer(p, "opacity", 0, 255); if (e != null) return e;
        }
        if (p.containsKey("shadowed")) {
            e = bool(p, "shadowed"); if (e != null) return e;
        }
        if (p.containsKey("seeThrough")) {
            e = bool(p, "seeThrough"); if (e != null) return e;
        }
        if (p.containsKey("alignment")) {
            e = oneOf(p, "alignment", TEXT_ALIGNMENTS); if (e != null) return e;
        }
        return null;
    }

    private static Msg textDisplayEffect(JSONObject p) {
        Msg e = string(p, "id"); if (e != null) return e;
        e = oneOf(p, "type", DISPLAY_TYPES); if (e != null) return e;
        return switch (p.getString("type")) {
            case "TEXT" -> text(p, "text");
            case "SHADOW" -> bool(p, "shadowed");
            case "OPACITY" -> number(p, "targetOpacity", 0, 255);
            case "BACKGROUND_COLOR" -> rgba(p, "color");
            case "LINEAR_TRANSFORMATION" -> vector(p, "position") != null ? vector(p, "position")
                    : vector(p, "rotation") != null ? vector(p, "rotation") : vector(p, "scale");
            case "GLOWING" -> null;
            case "FRAME" -> frame(p);
            default -> Msg.of("charter.effect.rules.typeInvalid");
        };
    }

    /** 动画片段展开产物（一段区间）：起止画面 + 区间拍数；见 TextDisplayFrameEffect。 */
    private static Msg frame(JSONObject p) {
        Msg e = number(p, "spanBeats", 1.0e-6, 1_000_000); if (e != null) return e;
        if (p.containsKey("snap") && !(p.get("snap") instanceof Boolean)) return Msg.of("charter.effect.rules.notBoolean", "snap");
        e = frameState(p.get("from"), "from"); if (e != null) return e;
        return p.containsKey("to") ? frameState(p.get("to"), "to") : null;
    }

    private static Msg frameState(Object raw, String key) {
        if (!(raw instanceof JSONObject s)) return Msg.of("charter.effect.rules.notObject", key);
        if (!(s.get("matrix") instanceof JSONArray m) || m.size() != 16) return Msg.of("charter.effect.rules.numberCount", key + ".matrix", 16);
        for (Object item : m) if (!(item instanceof Number n) || !Double.isFinite(n.doubleValue())) return Msg.of("charter.effect.rules.numberInvalid", key + ".matrix");
        if (integer(s, "opacity", 0, 255) != null) return Msg.of("charter.effect.rules.intRange", key + ".opacity", 0, 255);
        return s.get("background") instanceof Number n && n.doubleValue() == n.intValue() ? null : Msg.of("charter.effect.rules.argbInteger", key + ".background");
    }

    private static Msg string(JSONObject p, String key) {
        Object v = p.get(key); return v instanceof String s && !s.isBlank() && s.length() <= 4096 ? null : Msg.of("charter.effect.rules.stringRequired", key, 4096);
    }
    private static Msg text(JSONObject p, String key) {
        Object v = p.get(key); return v instanceof String s && s.length() <= 4096 ? null : Msg.of("charter.effect.rules.textRequired", key, 4096);
    }
    private static Msg bool(JSONObject p, String key) { return p.get(key) instanceof Boolean ? null : Msg.of("charter.effect.rules.notBoolean", key); }
    private static Msg oneOf(JSONObject p, String key, Set<String> options) {
        return p.get(key) instanceof String s && options.contains(s) ? null : Msg.of("charter.effect.rules.valueInvalid", key);
    }
    private static Msg integer(JSONObject p, String key, int min, int max) {
        Object v=p.get(key); return v instanceof Number n && n.doubleValue()==n.intValue() && n.intValue()>=min && n.intValue()<=max ? null : Msg.of("charter.effect.rules.intRange", key, min, max);
    }
    private static Msg integerLong(JSONObject p, String key, long min, long max) {
        Object v=p.get(key); return v instanceof Number n && n.doubleValue()==n.longValue() && n.longValue()>=min && n.longValue()<=max ? null : Msg.of("charter.effect.rules.intRange", key, min, max);
    }
    private static Msg number(JSONObject p, String key, double min, double max) {
        Object v=p.get(key); return v instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue()>=min && n.doubleValue()<=max ? null : Msg.of("charter.effect.rules.numberOutOfRange", key);
    }
    private static Msg vector(JSONObject p, String key) {
        Object v=p.get(key); if (!(v instanceof JSONArray a) || a.size()!=3) return Msg.of("charter.effect.rules.numberCount", key, 3);
        for (Object item:a) if (!(item instanceof Number n) || !Double.isFinite(n.doubleValue())) return Msg.of("charter.effect.rules.numberInvalid", key);
        return null;
    }
    private static Msg vectors(JSONObject p, String key) {
        Object v=p.get(key); if (!(v instanceof JSONArray a) || a.isEmpty() || a.size()>128) return Msg.of("charter.effect.rules.coordinateCount", key, 1, 128);
        for (Object item:a) { JSONObject wrapper=new JSONObject(); wrapper.put("v", item); if (vector(wrapper,"v")!=null) return Msg.of("charter.effect.rules.coordinateInvalid", key); }
        return null;
    }
    private static Msg strings(JSONObject p, String key, boolean nonEmpty) {
        Object v=p.get(key); if (!(v instanceof JSONArray a) || a.size()>128 || (nonEmpty && a.isEmpty())) return Msg.of("charter.effect.rules.textListRequired", key);
        for (Object item:a) if (!(item instanceof String s) || s.length()>4096) return Msg.of("charter.effect.rules.textInvalid", key);
        return null;
    }
    private static Msg stringsFrom(JSONObject p, String key, boolean optional, Set<String> values) {
        if (optional && !p.containsKey(key)) return null;
        Msg e=strings(p,key,false); if(e!=null)return e;
        JSONArray a=p.getJSONArray(key); for(Object item:a) if(!values.contains(item)) return Msg.of("charter.effect.rules.unknownType", key);
        return null;
    }
    private static Msg integerList(JSONObject p, String key, boolean optional, int min, int max) {
        if (optional && !p.containsKey(key)) return null;
        Object v=p.get(key); if (!(v instanceof JSONArray a) || a.size()>4096) return Msg.of("charter.effect.rules.intListRequired", key);
        for(Object item:a) if(!(item instanceof Number n) || n.doubleValue()!=n.intValue() || n.intValue()<min || n.intValue()>max) return Msg.of("charter.effect.rules.intOutOfRange", key);
        return null;
    }
    private static Msg colors(JSONObject p, String key) {
        Object v=p.get(key); if (!(v instanceof JSONArray a) || a.isEmpty() || a.size()>32) return Msg.of("charter.effect.rules.rgbColorCount", key, 1, 32);
        for(Object item:a) { JSONObject wrapper=new JSONObject(); wrapper.put("c", item); if(rgba3(wrapper,"c")!=null)return Msg.of("charter.effect.rules.rgbColorInvalid", key); }
        return null;
    }
    private static Msg rgba(JSONObject p, String key) { return rgbaN(p,key,4); }
    private static Msg rgba3(JSONObject p, String key) { return rgbaN(p,key,3); }
    private static Msg rgbaN(JSONObject p,String key,int size) {
        Object v=p.get(key); if(!(v instanceof JSONArray a)||a.size()!=size)return Msg.of("charter.effect.rules.channelCount", key, size);
        for(Object item:a)if(!(item instanceof Number n)||n.doubleValue()!=n.intValue()||n.intValue()<0||n.intValue()>255)return Msg.of("charter.effect.rules.channelRange", key, 0, 255);
        return null;
    }
    private static JSONArray vec(double x,double y,double z) { return new JSONArray(List.of(x,y,z)); }
    private static JSONArray rgb(int r,int g,int b) { return new JSONArray(List.of(r,g,b)); }

}
