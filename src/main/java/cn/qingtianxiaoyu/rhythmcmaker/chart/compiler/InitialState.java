// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/InitialState.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 谱面开场状态：和初始场地同一时刻生效（场地贴好、早于第 0 拍），播放结束时还原。
 * <p>
 * 每项 {@code null} = 不设置，沿用当前世界 / 默认值，所以没写这一块的旧谱行为不变。
 * 取值规则和对应特效完全一致（{@link EffectRules}）：时间 0..23999 一圈、
 * 天气 CLEAR / DOWNFALL / THUNDER / SNOW、发光色同 GLOW_COLOR（不含 RED / AQUA）。
 * <p>
 * Chart Format（RMCD 与 RMCC 的 {@code meta.initialState}，三个键都可省）：
 * <pre>
 * "initialState": { "time": 18000, "weather": "DOWNFALL", "glowColor": "GOLD" }
 * </pre>
 * 运行时把它当成「第 0 拍之前已经生效的特效」（{@link #asEffects()}），所以后面第一条同类特效
 * 会从这里的取值接替（时间渐变的起点就是它）。
 *
 * @param time      世界时间（tick）；null = 沿用世界当前时间
 * @param weather   {@code CLEAR} / {@code DOWNFALL} / {@code THUNDER} / {@code SNOW}；null = 沿用世界当前天气
 * @param glowColor 音符发光色（ChatColor 名）；null = 默认白色
 */
public record InitialState(Long time, String weather, String glowColor) {
    public static final InitialState NONE = new InitialState(null, null, null);

    /** 一天的 tick 数（与时间特效一致，首尾相接）。 */
    public static final long DAY_TICKS = 24000L;

    public static final String KEY = "initialState";

    public InitialState {
        time = time == null ? null : Long.valueOf(Math.floorMod(time.longValue(), DAY_TICKS));
        weather = normalized(EffectType.WEATHER, "weather", weather);
        glowColor = normalized(EffectType.GLOW_COLOR, "color", glowColor);
    }

    public boolean isEmpty() {
        return time == null && weather == null && glowColor == null;
    }

    public InitialState withTime(Long value) {
        return new InitialState(value, weather, glowColor);
    }

    public InitialState withWeather(String value) {
        return new InitialState(time, value, glowColor);
    }

    public InitialState withGlowColor(String value) {
        return new InitialState(time, weather, value);
    }

    /** 大小写不敏感；不是该特效能接受的取值（含空白）一律当作没设置。 */
    private static String normalized(EffectType type, String key, String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.strip().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) {
            return null;
        }
        JSONObject probe = new JSONObject();
        probe.put(key, value);
        return EffectRules.validate(type, probe) == null ? value : null;
    }

    /** 开场要生效的特效（beat 0，按 时间 → 天气 → 发光色 排序）；运行时当作已经激活的特效处理。 */
    public List<Effect> asEffects() {
        List<Effect> effects = new ArrayList<>(3);
        if (time != null) {
            JSONObject p = new JSONObject();
            p.put("time", time);
            effects.add(new Effect(EffectType.TIME, 0d, p));
        }
        if (weather != null) {
            JSONObject p = new JSONObject();
            p.put("weather", weather);
            effects.add(new Effect(EffectType.WEATHER, 0d, p));
        }
        if (glowColor != null) {
            JSONObject p = new JSONObject();
            p.put("color", glowColor);
            effects.add(new Effect(EffectType.GLOW_COLOR, 0d, p));
        }
        return effects;
    }

    /** 只写设置过的键；全空返回空对象（调用方据此决定要不要写这一块）。 */
    public JSONObject toJson() {
        JSONObject out = new JSONObject();
        if (time != null) {
            out.put("time", time.longValue());
        }
        if (weather != null) {
            out.put("weather", weather);
        }
        if (glowColor != null) {
            out.put("glowColor", glowColor);
        }
        return out;
    }

    /** 宽松读取：缺的键 / 不认识的取值当作没设置；{@code null} 对象 = {@link #NONE}。 */
    public static InitialState fromJson(JSONObject json) {
        if (json == null) {
            return NONE;
        }
        Long time = null;
        Object rawTime = json.get("time");
        if (rawTime instanceof Number number) {
            time = number.longValue();
        }
        Object weather = json.get("weather");
        Object glow = json.get("glowColor");
        return new InitialState(time,
                weather instanceof String s ? s : null,
                glow instanceof String s ? s : null);
    }

    /**
     * 严格检查：写了但读不出来的键名（{@code time} / {@code weather} / {@code glowColor}），都读得出来返回 null。
     * 读 RMCD 时用它拒绝手改写坏的值，免得悄悄丢数据。
     */
    public static String invalidKey(JSONObject json) {
        if (json == null) {
            return null;
        }
        Object time = json.get("time");
        if (time != null && !(time instanceof Number)) {
            return "time";
        }
        InitialState parsed = fromJson(json);
        if (json.get("weather") != null && parsed.weather == null) {
            return "weather";
        }
        if (json.get("glowColor") != null && parsed.glowColor == null) {
            return "glowColor";
        }
        return null;
    }
}
