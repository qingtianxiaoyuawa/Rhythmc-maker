package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import net.minecraft.client.MinecraftClient;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.*;

/** Font rasterization only happens on edits. A saved clip never needs the original system font. */
final class PictureFonts {
    private PictureFonts() {}
    static final String[] LABELS = {"原版 Minecraft", "无衬线", "无衬线粗体", "衬线", "等宽", "斜体"};
    private static final String[] IDS = {"minecraft", "sans", "bold", "serif", "mono", "italic"};
    static int index(Glyphs glyphs) { return Math.max(0, List.of(IDS).indexOf(glyphs.font())); }

    static Glyphs make(String text, int index) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("请输入文字");
        if (text.length() > 256 || text.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("请使用 256 字以内的单行文字");
        if (index == 0) {
            var mc = MinecraftClient.getInstance();
            int pixels = mc != null && mc.textRenderer != null
                    ? mc.textRenderer.getWidth(EffectTextFormatter.getInstance().text(text, 0xffffff))
                    : text.codePoints().map(c -> c > 127 ? 9 : 6).sum();
            if (pixels < 1 || pixels > 200) throw new IllegalArgumentException("原版单行上限 200 像素，请拆成多段");
            return new Glyphs(IDS[index], text, pixels, 10, List.of());
        }
        String family = switch (index) {
            case 3 -> Font.SERIF;
            case 4 -> Font.MONOSPACED;
            default -> Font.SANS_SERIF;
        };
        int style = switch (index) {
            case 2 -> Font.BOLD;
            case 5 -> Font.ITALIC;
            default -> Font.PLAIN;
        };
        Font font = new Font(family, style, 28);
        if (font.canDisplayUpTo(text) >= 0) throw new IllegalArgumentException("该字体缺少所需字形，请换用原版字体");
        var context = new FontRenderContext(null, false, true);
        TextLayout layout = new TextLayout(text, font, context);
        var rect = layout.getPixelBounds(context, 0, 0);
        if (rect.width < 1 || rect.height < 1 || rect.width > 8192 || rect.height > 256)
            throw new IllegalArgumentException("字形范围无效，请缩短文字");
        BufferedImage bitmap = new BufferedImage(rect.width, rect.height, BufferedImage.TYPE_BYTE_BINARY);
        Graphics2D graphics = bitmap.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            graphics.setColor(java.awt.Color.WHITE);
            layout.draw(graphics, -rect.x, -rect.y);
        } finally { graphics.dispose(); }
        // Try both scan directions. A tall vertical or horizontal bar becomes a single plane.
        var h = runs(bitmap, false);
        var v = runs(bitmap, true);
        var chosen = h.size() <= v.size() ? h : v;
        if (chosen.size() > CanvasPicture.LIMIT || chosen.isEmpty())
            throw new IllegalArgumentException("字形过于复杂，请缩短文字或换用原版字体");
        return new Glyphs(IDS[index], text, rect.width, rect.height, chosen);
    }

    private static List<Run> runs(BufferedImage mask, boolean transpose) {
        int width = transpose ? mask.getHeight() : mask.getWidth();
        int height = transpose ? mask.getWidth() : mask.getHeight();
        var list = new ArrayList<Run>();
        var previous = new HashMap<Integer, Integer>();
        var raster = mask.getRaster();
        for (int y = 0; y < height; y++) {
            var next = new HashMap<Integer, Integer>();
            int start = -1;
            for (int x = 0; x <= width; x++) {
                if (x < width && raster.getSample(transpose ? y : x, transpose ? x : y, 0) != 0) {
                    if (start < 0) start = x;
                } else if (start >= 0) {
                    int key = (start << 16) | x;
                    int i = previous.getOrDefault(key, list.size());
                    if (i == list.size()) {
                        list.add(transpose ? new Run(y, start, 1, x - start) : new Run(start, y, x - start, 1));
                        if (list.size() > CanvasPicture.LIMIT) return list;
                    } else {
                        var old = list.get(i);
                        list.set(i, new Run(old.x(), old.y(), old.w() + (transpose ? 1 : 0), old.h() + (transpose ? 0 : 1)));
                    }
                    next.put(key, i);
                    start = -1;
                }
            }
            previous = next;
        }
        return list;
    }
}
