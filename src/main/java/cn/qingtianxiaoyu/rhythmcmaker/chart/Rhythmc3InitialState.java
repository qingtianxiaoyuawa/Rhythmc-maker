package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.WeatherOptions;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** The opening state is part of the playable RMCC, including when no Maker project is supplied. */
final class Rhythmc3InitialState {
    private static final Map<String, Integer> TIMES = Map.of("日出", 0, "正午", 6000, "日落", 12000, "午夜", 18000);
    private static final Map<String, String> COLORS = Map.ofEntries(
            Map.entry("黑", "BLACK"), Map.entry("蓝", "DARK_BLUE"), Map.entry("绿", "DARK_GREEN"),
            Map.entry("青", "DARK_AQUA"), Map.entry("红", "DARK_RED"), Map.entry("紫", "DARK_PURPLE"),
            Map.entry("橙", "GOLD"), Map.entry("浅灰", "GRAY"), Map.entry("灰", "DARK_GRAY"),
            Map.entry("亮蓝", "BLUE"), Map.entry("亮绿", "GREEN"), Map.entry("粉", "LIGHT_PURPLE"),
            Map.entry("黄", "YELLOW"), Map.entry("白", "WHITE"));

    private Rhythmc3InitialState() {}

    private static String setting(String raw) {
        String value = Objects.toString(raw, "").strip().toUpperCase(Locale.ROOT);
        return "不设置".equals(value) ? "" : value;
    }

    static void write(JsonObject meta, ChartManifest chart) throws IOException {
        var state = new JsonObject();
        String time = setting(chart.initialTime);
        if (!time.isEmpty()) {
            try {
                state.addProperty("time", TIMES.containsKey(time) ? TIMES.get(time) : Math.floorMod(Long.parseLong(time), 24000));
            } catch (NumberFormatException invalid) {
                throw new IOException("开场时间无效", invalid);
            }
        }
        var weather = WeatherOptions.parse(chart.initialWeather);
        if (weather == null) throw new IOException("开场天气无效");
        if (weather.configured()) state.addProperty("weather", "RAIN".equals(weather.code()) ? "DOWNFALL" : weather.code());
        String glow = setting(chart.initialGlowColor);
        if (!glow.isEmpty()) {
            String code = COLORS.getOrDefault("深灰".equals(glow) ? "灰" : glow, glow);
            if (!COLORS.containsValue(code)) throw new IOException("开场发光颜色无效");
            state.addProperty("glowColor", code);
        }
        if (!state.isEmpty()) meta.add("initialState", state);
    }

    static void read(JsonObject meta, ChartManifest chart) throws IOException {
        if (!meta.has("initialState")) return;
        var state = meta.getAsJsonObject("initialState");
        if (state.has("time")) {
            int ticks = Math.floorMod(state.get("time").getAsBigDecimal().longValueExact(), 24000);
            chart.initialTime = TIMES.entrySet().stream().filter(e -> e.getValue() == ticks)
                    .map(Map.Entry::getKey).findFirst().orElse(Integer.toString(ticks));
        }
        if (state.has("weather")) {
            var option = WeatherOptions.parse(state.get("weather").getAsString());
            if (option == null || !option.configured()) throw new IOException("开场天气无效");
            chart.initialWeather = option.label();
        }
        if (state.has("glowColor")) {
            String code = setting(state.get("glowColor").getAsString());
            chart.initialGlowColor = COLORS.entrySet().stream().filter(e -> e.getValue().equals(code))
                    .map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IOException("开场发光颜色无效"));
        }
    }
}
