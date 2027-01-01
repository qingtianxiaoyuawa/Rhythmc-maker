// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/GlyphMetrics.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

/**
 * 字形前进宽度（文字单位，原版默认字体）。宿主侧没有字体数据：客户端启动时注册 {@link Provider}
 * （{@code TextRenderer.getWidth}），注册前只认空格（4）。字形点阵合并（T3b）只在宽度已知时开启。
 */
public final class GlyphMetrics {
    @FunctionalInterface
    public interface Provider {
        /** 普通（非加粗）字符串的宽度；不知道返回 -1。 */
        int width(String text);
    }

    private static volatile Provider provider;
    /** 本次导出里查过的宽度（Provider 要跨线程回客户端线程取，逐格查太慢）。 */
    private static final java.util.Map<String, Integer> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private GlyphMetrics() {
    }

    public static void set(Provider value) {
        provider = value;
        CACHE.clear();
    }

    /** 每次导出开始时清空（资源包可能换了字体）。 */
    static void clearCache() {
        CACHE.clear();
    }

    public static boolean available() {
        return provider != null;
    }

    /** 单个字形的前进宽度；不知道返回 -1。 */
    public static int advance(String glyph) {
        if (" ".equals(glyph)) return 4;
        Provider p = provider;
        if (p == null) return -1;
        return CACHE.computeIfAbsent(glyph, g -> {
            try {
                int w = p.width(g);
                return w > 0 ? w : -1;
            } catch (RuntimeException e) {
                return -1;
            }
        });
    }

    /** 只由空格组成的单行文字的宽度（零宽字符算 0）；含别的字符返回 -1。 */
    static int blankWidth(String text) {
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ') w += 4;
            else if (c == '‌' || c == '​') continue;
            else return -1;
        }
        return w;
    }

    /** 用空格（4）与加粗空格（5）拼出恰好 {@code width} 宽的空白；拼不出返回 null。加粗段以 §r 结束（会重置颜色）。 */
    static String pad(int width) {
        for (int bold = 0; bold * 5 <= width; bold++) {
            int rest = width - bold * 5;
            if (rest % 4 == 0) {
                StringBuilder sb = new StringBuilder();
                sb.append(" ".repeat(rest / 4));
                if (bold > 0) sb.append("§l").append(" ".repeat(bold)).append("§r");
                return sb.toString();
            }
        }
        return null;
    }
}
