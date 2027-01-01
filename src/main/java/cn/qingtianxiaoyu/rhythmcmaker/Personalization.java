package cn.qingtianxiaoyu.rhythmcmaker;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class Personalization {
    private Personalization() {}
    private static final Gson JSON=new Gson();
    private static final Path ROOT=FabricLoader.getInstance().getConfigDir().resolve("rhythmc_maker");
    private static final Path SETTINGS=ROOT.resolve("personalization.json"), STYLES=ROOT.resolve("styles");
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("Maker/Appearance");
    private record Preferences(String active,int sound,int pitch) {}
    private static volatile Preferences prefs=new Preferences("classic",0,10);
    private static volatile List<TrackStyle> library=List.of();
    public static final String[] SOUNDS={"经典","底鼓＋低音","竖琴","木琴","钟"};
    public static int sound(){return prefs.sound;}
    public static int pitchStep(){return prefs.pitch;}
    public static float pitch(){return prefs.pitch/20f;}
    public static List<SoundEvent> layers(){return layers(prefs.sound);}
    public static List<SoundEvent> layers(int sound){
        return switch(sound) {
            case 1 -> List.of(SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value(),SoundEvents.BLOCK_NOTE_BLOCK_BASS.value());
            case 2 -> List.of(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value());
            case 3 -> List.of(SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value());
            case 4 -> List.of(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value());
            default -> List.of(SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value());
        };
    }
    public static List<TrackStyle> library(){return library;}
    public static TrackStyle find(String id){
        for(var s:library) if(s.id().equals(id)) return s;
        return TrackStyle.classic();
    }
    public static TrackStyle current(){return find(prefs.active);}
    public static TrackStyle byName(String name) {
        for(var s:library) if(s.name().equalsIgnoreCase(name.strip())) return s;
        return null;
    }
    static void load() {
        var all=new ArrayList<TrackStyle>();
        all.add(TrackStyle.classic());
        try {
            Files.createDirectories(STYLES);
            try(var list=Files.list(STYLES)){
                for(Path p:list.filter(f->f.toString().endsWith(".rmstyle")).sorted().toList()) {
                    try {
                        String id=UUID.fromString(p.getFileName().toString().split("\\.")[0]).toString();
                        var s=StyleArchive.read(p,id);
                        if(all.stream().noneMatch(a->a.name().equalsIgnoreCase(s.name()))) all.add(s);
                    } catch(Exception e) { LOG.warn("Ignoring an invalid style file; retaining original"); }
                }
            }
        } catch(IOException e) { LOG.warn("Cannot list custom styles"); }
        library=List.copyOf(all);
        prefs=new Preferences("classic",0,10);
        if(Files.isRegularFile(SETTINGS)) try {
            var stored=JSON.fromJson(Files.readString(SETTINGS),Preferences.class);
            prefs=new Preferences(find(stored.active).id(),Math.clamp(stored.sound,0,4),Math.clamp(stored.pitch,10,40));
        } catch(Exception e) { LOG.warn("Cannot read personalization settings"); }
    }
    private static void persist(Preferences value) throws IOException {
        StyleArchive.atomic(SETTINGS,JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
        prefs=value;
    }
    public static void audio(int sound,int pitch) throws IOException {
        persist(new Preferences(prefs.active,Math.clamp(sound,0,4),Math.clamp(pitch,10,40)));
    }
    public static void requireHub(ServerPlayerEntity p) {
        if(!RhythmcMaker.inStyleHub(p)) throw new IllegalStateException("请返回制谱器大厅后切换轨道外观");
    }
    public static void use(ServerPlayerEntity p,String id) throws IOException {
        requireHub(p);
        if(!find(id).id().equals(id)) throw new IOException("外观不存在");
        persist(new Preferences(id,prefs.sound,prefs.pitch));
    }
    private static Path file(String id){return STYLES.resolve(UUID.fromString(id)+".rmstyle");}
    public static void save(ServerPlayerEntity p,TrackStyle style) throws IOException {
        requireHub(p);
        if(style.builtin()) throw new IOException("经典外观只读");
        var other=byName(style.name());
        if(other!=null && !other.id().equals(style.id())) throw new IOException("外观名称已存在");
        style=style.synchronizedPlatforms();
        StyleArchive.store(file(style.id()),style);
        var next=new ArrayList<>(library);
        String savedId=style.id();
        next.removeIf(s->s.id().equals(savedId));
        next.add(style);
        library=List.copyOf(next);
    }
    public static void delete(ServerPlayerEntity p,String id) throws IOException {
        requireHub(p);
        if(find(id).builtin() || Workshop.editing(p)) throw new IOException("当前外观不能删除");
        boolean active=prefs.active.equals(id);
        if(active) use(p,"classic");
        try {Files.delete(file(id));}
        catch(IOException e){if(active) use(p,id);throw e;}
        library=library.stream().filter(s->!s.id().equals(id)).toList();
    }
    static boolean internal(Path path) {
        return path.toAbsolutePath().normalize().startsWith(ROOT.toAbsolutePath().normalize());
    }
}
