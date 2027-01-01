// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/TextCompaction.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * T4 文字压缩：只认 {@code #RRGGBB} 与 {@code {#RRGGBB}} 两种单色码（PNG 字符画、BDEngine 导入用的就是它们）。
 * 相邻同色只留一个颜色码，后面只跟着空白的颜色码去掉。含渐变 / 字体 / 传统格式码（{@code < & §}）的文字不动。
 * 不删任何字符（行尾空格影响居中对齐）。
 */
public final class TextCompaction {
    private static final Pattern UNSAFE = Pattern.compile("[<&§]|\\{#[0-9a-fA-F]{6}[<>]");
    private static final Pattern COLOR = Pattern.compile("\\{#([0-9a-fA-F]{6})}|(?<!§)#([0-9a-fA-F]{6})");

    private TextCompaction() {
    }

    public static boolean safe(String text) {
        return text != null && !UNSAFE.matcher(text).find();
    }

    public static String compact(String text) {
        if (!safe(text)) return text;
        StringBuilder out = new StringBuilder(text.length());
        String current = null, pending = null;
        Matcher m = COLOR.matcher(text);
        int i = 0;
        while (i < text.length()) {
            if (text.charAt(i) == '#' || text.charAt(i) == '{') {
                m.region(i, text.length());
                if (m.lookingAt()) {
                    pending = (m.group(1) != null ? m.group(1) : m.group(2)).toUpperCase(java.util.Locale.ROOT);
                    i = m.end();
                    continue;
                }
            }
            char c = text.charAt(i++);
            if (!blank(c) && pending != null) {
                if (!pending.equals(current)) {
                    out.append('#').append(pending);
                    current = pending;
                }
                pending = null;
            }
            out.append(c);
        }
        return out.toString();
    }

    /** 画面等价的规范形：每个可见字符前标上它的颜色（无颜色码为空）；空白原样。 */
    public static String canonical(String text) {
        if (!safe(text)) return text == null ? "" : text;
        StringBuilder out = new StringBuilder(text.length() * 2);
        String current = "";
        Matcher m = COLOR.matcher(text);
        int i = 0;
        while (i < text.length()) {
            if (text.charAt(i) == '#' || text.charAt(i) == '{') {
                m.region(i, text.length());
                if (m.lookingAt()) {
                    current = (m.group(1) != null ? m.group(1) : m.group(2)).toUpperCase(java.util.Locale.ROOT);
                    i = m.end();
                    continue;
                }
            }
            char c = text.charAt(i++);
            if (blank(c)) out.append(c);
            else out.append('[').append(current).append(']').append(c);
        }
        return out.toString();
    }

    static boolean blank(char c) {
        return c == ' ' || c == '\n' || c == '‌' || c == '​' || c == '\t';
    }
}
