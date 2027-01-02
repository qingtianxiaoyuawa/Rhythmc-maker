package cn.qingtianxiaoyu.rhythmcmaker.common.effect;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** LOOK outline palette. The brighter AQUA and RED are reserved for HOLD and DODGE. */
public final class GlowColors {
    private GlowColors() {}

    private static final Map<String, String> COLORS = Map.ofEntries(
            Map.entry("黑", "BLACK"), Map.entry("蓝", "DARK_BLUE"), Map.entry("绿", "DARK_GREEN"),
            Map.entry("青", "DARK_AQUA"), Map.entry("红", "DARK_RED"), Map.entry("紫", "DARK_PURPLE"),
            Map.entry("橙", "GOLD"), Map.entry("浅灰", "GRAY"), Map.entry("灰", "DARK_GRAY"),
            Map.entry("亮蓝", "BLUE"), Map.entry("亮绿", "GREEN"), Map.entry("粉", "LIGHT_PURPLE"),
            Map.entry("黄", "YELLOW"), Map.entry("白", "WHITE"));

    public static String code(String value) {
        String key = Objects.toString(value, "").strip().toUpperCase(Locale.ROOT);
        if ("深灰".equals(key)) return "DARK_GRAY";
        return COLORS.containsValue(key) ? key : COLORS.get(key);
    }

    public static String label(String value) {
        String code = code(value);
        for (var entry : COLORS.entrySet()) if (entry.getValue().equals(code)) return entry.getKey();
        return null;
    }
}
