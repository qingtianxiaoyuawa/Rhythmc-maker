package cn.qingtianxiaoyu.rhythmcmaker.common.text;

import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

public final class EffectTextFormatter {
    private static final EffectTextFormatter INSTANCE = new EffectTextFormatter();

    private EffectTextFormatter() {
    }

    public static EffectTextFormatter getInstance() {
        return INSTANCE;
    }

    public Text text(String value, int fallbackColor) {
        if (value == null || value.isEmpty()) return Text.empty();
        MutableText result = Text.empty();
        for (var segment : preview(value, fallbackColor)) {
            Style style = Style.EMPTY.withColor(segment.color()).withBold(segment.bold())
                    .withItalic(segment.italic()).withObfuscated(segment.obfuscated())
                    .withStrikethrough(segment.strikethrough()).withUnderline(segment.underlined());
            result.append(Text.literal(segment.text()).setStyle(style));
        }
        return result;
    }

    public String normalize(String value) {
        if (value == null || value.isEmpty()) return value == null ? "" : value;
        StringBuilder result = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == '\u00A7' && index + 1 < value.length()
                    && Formatting.byCode(Character.toLowerCase(value.charAt(index + 1))) != null) {
                result.append('&');
            } else {
                result.append(character);
            }
        }
        return result.toString();
    }

    public List<PreviewSegment> preview(String value, int fallbackColor) {
        List<PreviewSegment> segments = new ArrayList<>();
        if (value == null || value.isEmpty()) return segments;
        value = EffectGradient.expand(value);
        Style style = Style.EMPTY.withColor(fallbackColor);
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == '<' && value.startsWith("<#", index) && index + 9 <= value.length()
                    && value.charAt(index+8)=='>' && value.substring(index+2,index+8).matches("[0-9a-fA-F]{6}")) {
                if (!text.isEmpty()) {
                    segments.add(new PreviewSegment(text.toString(), style.getColor()==null?fallbackColor:style.getColor().getRgb(),
                            style.isBold(), style.isItalic(), style.isObfuscated(), style.isStrikethrough(), style.isUnderlined()));
                    text.setLength(0);
                }
                style=style.withColor(Integer.parseInt(value.substring(index+2,index+8),16));
                index+=8;
                continue;
            }
            if ((character != '&' && character != '\u00A7') || index + 1 >= value.length()) {
                text.append(character);
                continue;
            }
            Formatting formatting = Formatting.byCode(Character.toLowerCase(value.charAt(index + 1)));
            if (formatting == null) {
                text.append(character);
                continue;
            }
            if (!text.isEmpty()) {
                segments.add(new PreviewSegment(text.toString(), style.getColor() == null ? fallbackColor : style.getColor().getRgb(),
                        style.isBold(), style.isItalic(), style.isObfuscated(), style.isStrikethrough(), style.isUnderlined()));
                text.setLength(0);
            }
            if (formatting == Formatting.RESET) style = Style.EMPTY.withColor(fallbackColor);
            else if (formatting.isColor()) style = Style.EMPTY.withColor(formatting);
            else style = style.withFormatting(formatting);
            index++;
        }
        if (!text.isEmpty()) {
            segments.add(new PreviewSegment(text.toString(), style.getColor() == null ? fallbackColor : style.getColor().getRgb(),
                    style.isBold(), style.isItalic(), style.isObfuscated(), style.isStrikethrough(), style.isUnderlined()));
        }
        return List.copyOf(segments);
    }

    public record PreviewSegment(String text, int color, boolean bold, boolean italic, boolean obfuscated, boolean strikethrough, boolean underlined) {
    }
}