package cn.qingtianxiaoyu.rhythmcmaker;

import com.google.gson.Gson;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import net.minecraft.nbt.*;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

/** Fixed, bounded archive. No archive entry names are ever resolved on disk. */
public final class StyleArchive {
    private StyleArchive() {}
    private record Manifest(int version,String minecraft,String name) {}
    private static final Gson GSON = new Gson();
    private static final int LIMIT=2*1024*1024;
    private static final Set<String> FILES=new HashSet<>(List.of("manifest.json","preview.png"));
    static { for (var k:KEYS) FILES.add(k.path()); }

    private static void entry(ZipOutputStream zip,String path,byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(bytes);
        zip.closeEntry();
    }
    public static byte[] encode(TrackStyle style) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try (var zip=new ZipOutputStream(bytes)) {
            entry(zip,"manifest.json",GSON.toJson(new Manifest(1,"1.21.11",style.name())).getBytes(StandardCharsets.UTF_8));
            entry(zip,"preview.png",preview(style));
            for (Key k:KEYS) {
                var data=new ByteArrayOutputStream();
                var tag=new NbtCompound();
                var sample=style.get(k);
                tag.putString("Origin",sample.origin().name());
                tag.putInt("Width",k.w());tag.putInt("Height",k.h());tag.putInt("Depth",k.d());
                for(int i=0;i<k.count();i++) {
                    if(sample.frame().containsKey(i))tag.putString("frame"+i,materialId(sample.marker(i)));
                    var block=sample.blocks().get(i);
                    if (!classic().get(k).blocks().get(i).isAir()) tag.putString("b"+i,materialId(block));
                }
                NbtIo.writeCompound(tag,new DataOutputStream(data));
                entry(zip,k.path(),data.toByteArray());
            }
        }
        return bytes.toByteArray();
    }
    private static byte[] preview(TrackStyle style) throws IOException {
        BufferedImage image=new BufferedImage(288,160,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        try {
            g.setColor(new java.awt.Color(0x142033));g.fillRect(0,0,288,160);
            for (int i=0;i<3;i++) {
                Key key=new Key(DEFAULT,Part.values()[i]);
                var cells=style.get(key).blocks();
                for (int j=0;j<cells.size();j++) if (!cells.get(j).isAir()) {
                    g.setColor(new java.awt.Color(color(cells.get(j))));
                    g.fillRect(9+94*i+j%5*17,100-j/5*17,16,16);
                }
            }
        } finally { g.dispose(); }
        var data=new ByteArrayOutputStream();
        ImageIO.write(image,"png",data);
        return data.toByteArray();
    }
    public static int color(net.minecraft.block.BlockState b) {
        return b.getMapColor(net.minecraft.world.EmptyBlockView.INSTANCE,net.minecraft.util.math.BlockPos.ORIGIN).color;
    }
    public static TrackStyle read(Path path,String id) throws IOException {
        if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) || Files.size(path)>LIMIT)
            throw new IOException("外观文件无效或超过 2 MiB");
        try(var in=Files.newInputStream(path)) { return decode(in.readNBytes(LIMIT+1),id).synchronizedPlatforms(); }
    }
    public static TrackStyle decode(byte[] bytes,String id) throws IOException {
        if(bytes.length>LIMIT) throw new IOException("外观包过大");
        // ZipInputStream alone accepts archives truncated after the last local entry.
        int end=bytes.length-22;
        var directory=java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        if(end<0 || directory.getInt(end)!=0x06054b50 || directory.getInt(end+4)!=0
                || directory.getShort(end+8)!=FILES.size() || directory.getShort(end+10)!=FILES.size()
                || directory.getShort(end+20)!=0 || directory.getInt(end+16)<0 || directory.getInt(end+12)<46*FILES.size()
                || (long)directory.getInt(end+16)+directory.getInt(end+12)!=end
                || directory.getInt(directory.getInt(end+16))!=0x02014b50)
            throw new IOException("外观包目录损坏或不完整");
        Map<String,byte[]> entries=new HashMap<>();
        try (var zip=new ZipInputStream(new ByteArrayInputStream(bytes))) {
            int remaining=LIMIT;
            for (ZipEntry e;(e=zip.getNextEntry())!=null;) {
                if(!FILES.contains(e.getName()) || entries.containsKey(e.getName()))
                    throw new IOException("外观包内存在未知或重复文件");
                byte[] data=zip.readNBytes(Math.min(65536,remaining)+1);
                remaining-=data.length;
                if (remaining<0 || data.length>65536) throw new IOException("外观解压超限");
                entries.put(e.getName(),data);
            }
            if(!entries.keySet().equals(FILES)) throw new IOException("外观文件不完整");
            var png=java.nio.ByteBuffer.wrap(entries.get("preview.png"));
            if(png.remaining()<33 || png.getLong(0)!=0x89504e470d0a1a0aL || png.getInt(12)!=0x49484452
                    || png.getInt(16)!=288 || png.getInt(20)!=160) throw new IOException("预览图格式错误");
            Manifest m=GSON.fromJson(new String(entries.get("manifest.json"),StandardCharsets.UTF_8),Manifest.class);
            if(m==null || m.version!=1 || !"1.21.11".equals(m.minecraft)) throw new IOException("外观版本不匹配");
            Map<Key,Sample> parts=new HashMap<>();
            for(Key k:KEYS) {
                var input=new DataInputStream(new ByteArrayInputStream(entries.get(k.path())));
                var tag=NbtIo.readCompound(input,NbtSizeTracker.of(128*1024));
                // Older playback samples used a fixed 3-high interior. Validate their original
                // mask before replacing them with the corresponding full-height START.
                boolean legacy=k.part()==Part.PLAY && k.h()!=5 && tag.getInt("Height",0)==5;
                var shape=legacy ? new Key(new Size(k.size().width(),3),Part.PLAY) : k;
                if(input.available()!=0 || tag.getInt("Width",0)!=k.w() || tag.getInt("Height",0)!=shape.h()
                        || tag.getInt("Depth",0)!=k.d()) throw new IOException("结构尺寸错误");
                var base=classic().get(shape).blocks();
                var cells=new ArrayList<>(base);
                int fields=4;
                for(int i=0;i<shape.count();i++) if(!base.get(i).isAir()) {
                    var state=material(tag.getString("b"+i,""));
                    cells.set(i,state);fields++;
                }
                // Older packs have no frame fields and therefore keep the classic lime marker.
                var frame=new HashMap<Integer,net.minecraft.block.BlockState>();
                if(k.part()==Part.BEAT)for(int i=0;i<k.count();i++){
                    if(!k.frameCell(i) || !tag.contains("frame"+i))continue;
                    frame.put(i,material(tag.getString("frame"+i,"")));fields++;
                }
                if (tag.getKeys().size()!=fields) throw new IOException("结构超出允许边界");
                var origin=Origin.valueOf(tag.getString("Origin",""));
                if(origin==Origin.ORIGINAL && (!cells.equals(base) || !frame.isEmpty())) throw new IOException("经典结构与原版不符");
                parts.put(k,legacy ? parts.get(new Key(k.size(),Part.START)) : new Sample(origin,cells,frame));
            }
            return new TrackStyle(id,m.name,parts).named(id,m.name);
        } catch (RuntimeException ex) { throw new IOException("外观名称、材质或结构数据无效",ex); }
    }
    static void atomic(Path target,byte[] data) throws IOException {
        Path parent=target.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path tmp=Files.createTempFile(parent,".style-",".tmp");
        try {
            Files.write(tmp,data);
            try { Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException e) { Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
    public static void export(Path target,TrackStyle style) throws IOException {
        if (Personalization.internal(target) || Files.isSymbolicLink(target))
            throw new IOException("请将外观导出到外观库以外的目录");
        store(target,style);
    }
    static void store(Path target,TrackStyle style) throws IOException {
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".rmstyle"))
            throw new IOException("请选择 .rmstyle 文件");
        byte[] bytes=encode(style);
        if(!decode(bytes,style.id()).equals(style)) throw new IOException("外观导出校验失败");
        atomic(target,bytes);
    }
}
