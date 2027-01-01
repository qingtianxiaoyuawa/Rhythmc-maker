// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/Diagnostic.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 导出检查发现的一条问题。
 *
 * @param severity 等级
 * @param code     规则代号（稳定，供界面过滤 / 测试断言）
 * @param location RMCD 里的位置（翻译键 + 参数，渲染时再解析）；整张谱的问题为 null。
 *                 纯机器路径（如 {@code meta.songName}）用 {@link #rawLocation} 包成 Msg，原样显示
 * @param beat     所在拍；与拍无关时为 NaN
 * @param message  给玩家看的说明（翻译键 + 参数，渲染时再解析成当前语言）
 */
public record Diagnostic(Severity severity, String code, Msg location, double beat, Msg message) {

    public enum Severity {
        /** 阻止导出（可强制）。 */
        ERROR("charter.export.diag.severity.error"),
        WARN("charter.export.diag.severity.warn"),
        INFO("charter.export.diag.severity.info"),
        /** 性能数据与预算。 */
        PERF("charter.export.diag.severity.perf");

        private final String key;

        Severity(String key) {
            this.key = key;
        }

        /** 等级名（翻译键）。 */
        public Msg label() {
            return Msg.of(key);
        }
    }

    public Diagnostic {
        message = message == null ? Msg.of("charter.export.diag.noMessage") : message;
    }

    /**
     * 纯机器路径（RMCD 字段名 / 下标，如 {@code meta.songName}）作为位置：原样显示，不译。
     * 空串 = 整张谱的问题，返回 null。
     */
    public static Msg rawLocation(String path) {
        return path == null || path.isEmpty() ? null : Msg.of("charter.export.origin.raw", path);
    }

    /** 排序用的位置键：同等级、同拍时按位置排（整张谱的问题排最前）。 */
    private static String locationKey(Msg location) {
        return location == null ? "" : location.key() + location.args();
    }

    /** 一行摘要（翻译键）：有没有位置、有没有拍，各用一条模板。 */
    public Msg line() {
        boolean hasBeat = Double.isFinite(beat);
        if (location != null && hasBeat) {
            return Msg.of("charter.export.diag.line.full", severity.label(), location, Numbers.format(beat), message);
        }
        if (location != null) {
            return Msg.of("charter.export.diag.line.location", severity.label(), location, message);
        }
        if (hasBeat) {
            return Msg.of("charter.export.diag.line.beat", severity.label(), Numbers.format(beat), message);
        }
        return Msg.of("charter.export.diag.line.bare", severity.label(), message);
    }

    /** 收集器：同一规则同一位置只记一次。 */
    public static final class Sink {
        private final List<Diagnostic> items = new ArrayList<>();
        private final java.util.Set<String> seen = new java.util.HashSet<>();

        public void add(Severity severity, String code, Msg location, double beat, Msg message) {
            String key = code + '|' + location + '|' + message;
            if (seen.add(key)) items.add(new Diagnostic(severity, code, location, beat, message));
        }

        /** 位置是纯机器路径（字符串）：原样显示。 */
        public void error(String code, String location, double beat, Msg message) {
            error(code, rawLocation(location), beat, message);
        }

        /** 位置是带译文的 origin。 */
        public void error(String code, Msg location, double beat, Msg message) {
            add(Severity.ERROR, code, location, beat, message);
        }

        public void warn(String code, String location, double beat, Msg message) {
            warn(code, rawLocation(location), beat, message);
        }

        public void warn(String code, Msg location, double beat, Msg message) {
            add(Severity.WARN, code, location, beat, message);
        }

        public void info(String code, String location, double beat, Msg message) {
            info(code, rawLocation(location), beat, message);
        }

        public void info(String code, Msg location, double beat, Msg message) {
            add(Severity.INFO, code, location, beat, message);
        }

        public void perf(String code, Msg message) {
            add(Severity.PERF, code, null, Double.NaN, message);
        }

        public boolean hasErrors() {
            return items.stream().anyMatch(d -> d.severity() == Severity.ERROR);
        }

        public long count(Severity severity) {
            return items.stream().filter(d -> d.severity() == severity).count();
        }

        /** 按等级、再按拍排序的只读列表。 */
        public List<Diagnostic> sorted() {
            List<Diagnostic> copy = new ArrayList<>(items);
            copy.sort(Comparator.comparing(Diagnostic::severity)
                    .thenComparingDouble(d -> Double.isFinite(d.beat()) ? d.beat() : -1)
                    .thenComparing(d -> locationKey(d.location())));
            return List.copyOf(copy);
        }
    }
}
