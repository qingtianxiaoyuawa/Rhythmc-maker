package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import net.minecraft.client.MinecraftClient;

import cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths;
import java.awt.Font;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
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
    record Face(String id,String label,Font font) {}
    private static final int MAX_BYTES=32*1024*1024;
    private static final String[] BUILTIN={"zcoolkuaile","mashanzheng","rajdhani"};
    private static final String[] TITLES={"站酷快乐体","马善政楷体","Rajdhani Bold · 西文"};
    private static volatile List<Face> extras=List.of();
    private static CompletableFuture<Void> initial;
    private static Path directory(){return MakerPaths.root().resolve("fonts");}

    static synchronized CompletableFuture<Void> prepare(){
        if(initial==null)initial=CompletableFuture.runAsync(()->{
            var loaded=new ArrayList<Face>();
            for(int i=0;i<BUILTIN.length;i++){
                String name=BUILTIN[i];
                try(var stream=PictureFonts.class.getResourceAsStream("/assets/rhythmc_maker/font/"+name+".ttf")){
                    if(stream==null)throw new IOException("Missing preset "+name);
                    loaded.add(new Face("preset:"+name,TITLES[i],decode(stream.readNBytes(MAX_BYTES+1))));
                }catch(IOException bad){warn("预设字体加载失败",bad);}
            }
            try{loaded.addAll(scan(directory()));}
            catch(IOException bad){warn("自定义字体目录读取失败",bad);}
            extras=List.copyOf(loaded);
        });
        return initial;
    }

    private static void warn(String message,Exception bad){
        org.slf4j.LoggerFactory.getLogger("Maker/Fonts").warn("{} ({})",message,bad.getClass().getSimpleName());
    }
    private static Font decode(byte[] data)throws IOException {
        if(data.length==0 || data.length>MAX_BYTES)throw new IOException("字体需小于或等于 32 MB");
        try{
            var font=Font.createFont(Font.TRUETYPE_FONT,new ByteArrayInputStream(data)).deriveFont(28f);
            if(font.getNumGlyphs()<2)throw new IOException("字体没有可用字形");
            return font;
        }catch(java.awt.FontFormatException|RuntimeException bad){throw new IOException("无法识别字体，请选择 TTF 或 OTF 文件",bad);}
    }
    private static byte[] read(Path path)throws IOException {
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("请选择本地字体文件");
        try(var input=Files.newInputStream(path)){return input.readNBytes(MAX_BYTES+1);}
    }
    private static String hash(byte[] data){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private static Face face(String hash,Font font){
        return new Face("local:"+hash,font.getFontName(Locale.SIMPLIFIED_CHINESE)+" · "+hash.substring(0,6),font);
    }
    static List<Face> scan(Path dir)throws IOException{
        var result=new ArrayList<Face>();
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))return result;
        try(var paths=Files.newDirectoryStream(dir,"*.ttf")){
            for(Path path:paths)try{
                if(!path.getFileName().toString().matches("[0-9a-f]{64}[.]ttf"))continue;
                byte[] bytes=read(path);
                String hash=hash(bytes);
                if(!path.getFileName().toString().equals(hash+".ttf"))continue;
                result.add(face(hash,decode(bytes)));
            }catch(IOException bad){warn("已跳过损坏的字体",bad);}
        }
        result.sort(java.util.Comparator.comparing(Face::label));
        return result;
    }
    static synchronized Face install(Path source,Path dir)throws IOException{
        String name=source.getFileName().toString().toLowerCase(Locale.ROOT);
        if(!name.endsWith(".ttf")&&!name.endsWith(".otf"))throw new IOException("请选择 TTF 或 OTF 文件");
        byte[] bytes=read(source);
        String hash=hash(bytes);
        Face face=face(hash,decode(bytes));
        Path file=dir.resolve(hash+".ttf");
        if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))MakerPaths.writePrepared(file,tmp->Files.write(tmp,bytes));
        else if(!hash.equals(hash(read(file))))throw new IOException("字体库中有损坏的同名文件，已保留原文件");
        return face;
    }
    static CompletableFuture<String> importFont(Path source){
        return prepare().thenApplyAsync(ignored->{
            try{
                Face face=install(source,directory());
                synchronized(PictureFonts.class){
                    if(index(face.id)<0){
                        var next=new ArrayList<>(extras);
                        next.add(face);
                        extras=List.copyOf(next);
                    }
                }
                return face.id;
            }catch(IOException bad){throw new java.util.concurrent.CompletionException(bad);}
        });
    }
    static int size(){return LABELS.length+extras.size();}
    static String label(int i){return i<0?"缺少原字体 · 字形已保留":i<LABELS.length?LABELS[i]:extras.get(i-LABELS.length).label;}
    static int index(Glyphs glyphs) { return index(glyphs.font()); }
    static int index(String id){
        int i=List.of(IDS).indexOf(id);
        if(i>=0)return i;
        var faces=extras;
        for(int j=0;j<faces.size();j++)if(faces.get(j).id.equals(id))return LABELS.length+j;
        return -1;
    }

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
        if(index<0 || index>=size())throw new IllegalArgumentException("请导入原字体，或选择其他字体");
        Face custom=index<IDS.length?null:extras.get(index-IDS.length);
        Font font = custom==null?new Font(family, style, 28):custom.font;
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
        return new Glyphs(custom==null?IDS[index]:custom.id, text, rect.width, rect.height, chosen);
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
