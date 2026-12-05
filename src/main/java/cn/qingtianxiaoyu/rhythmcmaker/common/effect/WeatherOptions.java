package cn.qingtianxiaoyu.rhythmcmaker.common.effect;

import java.util.List;

public final class WeatherOptions {
    public record Option(String code, String label, boolean configured, boolean precipitating, boolean thunder, boolean snow) {}

    public static final Option UNSET = new Option("UNSET", "不设置", false, false, false, false);
    public static final Option CLEAR = new Option("CLEAR", "晴朗", true, false, false, false);
    public static final List<Option> VALUES = List.of(
            UNSET,
            CLEAR,
            new Option("RAIN", "降雨", true, true, false, false),
            new Option("THUNDER", "雷暴", true, true, true, false),
            new Option("SNOW", "降雪", true, true, false, true)
    );

    private WeatherOptions() {
    }

    public static List<String> labels() {
        return VALUES.stream().map(Option::label).toList();
    }

    public static List<String> initialLabels() {
        return labels();
    }

    public static List<String> codes() {
        return VALUES.stream().map(Option::code).toList();
    }

    public static Option parse(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT)
                .replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "", "不设置", "UNSET" -> UNSET;
            case "晴朗", "CLEAR", "SUNNY" -> CLEAR;
            case "降雨", "RAIN", "DOWNFALL" -> VALUES.get(2);
            case "雷暴", "THUNDER", "THUNDERSTORM", "STORM" -> VALUES.get(3);
            case "降雪", "SNOW", "SNOWY" -> VALUES.get(4);
            default -> null;
        };
    }
}
