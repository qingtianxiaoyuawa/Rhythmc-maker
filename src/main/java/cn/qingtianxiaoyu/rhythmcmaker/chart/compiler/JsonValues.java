// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, persistence/JsonValues.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * FastJSON2 树的深拷贝与数字写法。
 *
 * <p>深拷贝：容器（对象 / 数组）递归复制，标量共享（String / Number / Boolean 不可变）。
 * 语义与旧的「{@code toJSONString} 再 {@code parseObject}」一致，但不再整棵序列化：
 * 对象里值为 {@code null} 的键丢弃（与 FastJSON2 默认输出一致），数组里的 null 保留。</p>
 */
public final class JsonValues {

    private JsonValues() {
    }

    /**
     * 有限 double 的最短往返十进制写法，用 {@link BigDecimal} 交给 FastJSON2 输出。
     *
     * <p>不直接放 {@code Double}：FastJSON2 2.0.61 直接写 double 时约 0.5% 的值会多出尾数
     * （{@code 0.0734} 写成 {@code 0.07340000000000001}）。值能无损往返，但文件难读、版本 diff 变噪。
     * BigDecimal 路径与 {@link Double#toString} 文本一致（仅 E 记号的写法不同，如 {@code 1.0E+21}），数值完全相同。</p>
     */
    public static BigDecimal decimal(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("charter.persist.json.nonFinite");
        }
        return new BigDecimal(Double.toString(value));
    }

    /** 深拷贝一个对象；{@code null} 视为空对象。 */
    public static JSONObject deepCopy(JSONObject source) {
        JSONObject out = new JSONObject();
        if (source == null) {
            return out;
        }
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            Object value = copyValue(entry.getValue());
            if (value != null) {
                out.put(entry.getKey(), value);
            }
        }
        return out;
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            JSONObject out = new JSONObject();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                Object copied = copyValue(entry.getValue());
                if (copied != null) {
                    out.put(String.valueOf(entry.getKey()), copied);
                }
            }
            return out;
        }
        if (value instanceof List<?> list) {
            return copyList(list);
        }
        if (value instanceof Object[] array) {
            return copyList(Arrays.asList(array));
        }
        return value;
    }

    private static JSONArray copyList(List<?> list) {
        JSONArray out = new JSONArray();
        for (Object item : list) {
            out.add(copyValue(item));
        }
        return out;
    }
}
