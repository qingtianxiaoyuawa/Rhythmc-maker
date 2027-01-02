package cn.qingtianxiaoyu.rhythmcmaker;

import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/** Immutable appearance samples for each track size, with a read-only playback mirror. */
public record TrackStyle(String id, String name, Map<Key, Sample> samples) {
    public enum Part {
        BEAT("整拍"), A("分拍 A"), B("分拍 B"), START("制谱器起点平台"), PLAY("播放初始平台");
        public final String label;
        Part(String label) { this.label = label; }
        public boolean platform() { return this == START || this == PLAY; }
        public static Part at(int i, int divisions) {
            return i % divisions == 0 ? BEAT : i % 2 == 1 ? A : B;
        }
    }
    public static final Set<Part> EDITABLE=Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(Part.PLAY)));

    // Retain both archive entries, but only the starting platform is authored.
    TrackStyle synchronizedPlatforms() {
        Map<Key,Sample> next=null;
        for(var size:SIZES){
            var start=get(new Key(size,Part.START));
            var play=new Key(size,Part.PLAY);
            if(start.equals(get(play)))continue;
            if(next==null)next=new HashMap<>(samples);
            next.put(play,start);
        }
        return next==null ? this : new TrackStyle(id,name,next);
    }

    public record Size(int width, int height) {
        public Size {
            if (width < 1 || width > 9 || width % 2 == 0 || height < 3 || height > 5)
                throw new IllegalArgumentException("不支持此轨道尺寸");
        }
        public String toString() { return width + " × " + height; }
    }
    public static final List<Size> SIZES = java.util.stream.IntStream.range(0,15)
            .mapToObj(i -> new Size(1 + i/3*2, 3+i%3)).toList();
    public static final Size DEFAULT = new Size(3,3);
    public record Key(Size size, Part part) {
        public int w() { return size.width+2; }
        public int h() { return size.height+2; }
        public int d() { return part.platform() ? 5 : 1; }
        public int count() { return w()*h()*d(); }
        public boolean frameCell(int i) {
            return part==Part.BEAT && i>=0 && i<count() && (i<w() || i%w()==0 || i%w()==w()-1);
        }
        public int index(int x,int y,int z) { return (y*d()+z)*w()+x; }
        public String path() { return "structures/"+size.width+"x"+size.height+"/"+part.name().toLowerCase(Locale.ROOT)+".nbt"; }
    }
    public enum Origin {
        ORIGINAL("经典"), STRETCHED("自动生成"), MANUAL("手动修改");
        public final String label;
        Origin(String label) { this.label=label; }
    }
    // The starting beat is an overlay on an ordinary beat. Only non-default border cells are stored.
    public record Sample(Origin origin,List<BlockState> blocks,Map<Integer,BlockState> frame) {
        public Sample(Origin origin,List<BlockState> blocks){this(origin,blocks,Map.of());}
        public Sample { blocks=List.copyOf(blocks);frame=Map.copyOf(frame); }
        public BlockState marker(int index){return frame.getOrDefault(index,Blocks.LIME_CONCRETE.getDefaultState());}
    }
    public static final List<Key> KEYS = SIZES.stream().flatMap(s -> Arrays.stream(Part.values()).map(p -> new Key(s,p))).toList();

    public TrackStyle {
        samples=Map.copyOf(samples);
        if (samples.size()!=KEYS.size()) throw new IllegalArgumentException("结构数量不完整");
        for (Key k:KEYS) if (samples.get(k)==null || samples.get(k).blocks.size()!=k.count())
            throw new IllegalArgumentException("结构尺寸错误");
    }

    private static class Classics {
        static final TrackStyle VALUE = create();
        static TrackStyle create() {
            Map<Key,Sample> parts = new HashMap<>();
            for (Key k:KEYS) parts.put(k,new Sample(Origin.ORIGINAL,RhythmcMaker.classicBlocks(k)));
            return new TrackStyle("classic","经典",parts);
        }
    }
    public static TrackStyle classic() { return Classics.VALUE; }
    public boolean builtin() { return id.equals("classic")||id.equals("technology"); }
    public TrackStyle named(String id,String name) {
        String clean = name.strip();
        if ("classic".equals(id) || clean.isBlank() || clean.length()>32 || clean.equals("经典") || clean.contains("##")
                || clean.matches(".*[\\\\/:*?\"<>|].*") || clean.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("名称须为 1～32 个字符，不能使用保留名称或特殊符号");
        return new TrackStyle(id,clean,samples);
    }
    public Sample get(Key key) { return samples.get(key); }
    public TrackStyle change(Key key,int index,BlockState state) {
        if (builtin()) throw new IllegalStateException("请先复制内置外观");
        var old=get(key);
        var base=classic().get(key);
        if (base.blocks.get(index).isAir() || !state.isOf(Blocks.AIR) && !allowed(state)) throw new IllegalArgumentException("请使用安全的完整装饰方块");
        if (old.blocks.get(index)==state) return this;
        var cells=new ArrayList<>(old.blocks);
        cells.set(index,state);
        var next=new HashMap<>(samples);
        next.put(key,cells.equals(base.blocks) && old.frame.isEmpty() ? base : new Sample(Origin.MANUAL,cells,old.frame));
        return new TrackStyle(id,name,next);
    }
    public TrackStyle changeMarker(Key key,int index,BlockState state) {
        if (builtin() || !key.frameCell(index) || !state.isOf(Blocks.AIR) && !allowed(state))
            throw new IllegalArgumentException("起始 Beat 框只能使用安全的装饰方块或空气");
        var old=get(key);
        if(old.marker(index)==state)return this;
        var frame=new HashMap<>(old.frame);
        if(state.isOf(Blocks.LIME_CONCRETE))frame.remove(index);else frame.put(index,state);
        var next=new HashMap<>(samples);
        var base=classic().get(key);
        next.put(key,frame.isEmpty() && old.blocks.equals(base.blocks)?base:new Sample(Origin.MANUAL,old.blocks,frame));
        return new TrackStyle(id,name,next);
    }
    public TrackStyle restore(Set<Key> keys) {
        var next=new HashMap<>(samples);
        for (Key k:keys) next.put(k,classic().get(k));
        return new TrackStyle(id,name,next);
    }

    // Map each half separately. Keep side walls, centre line, floor and cap stationary.
    private static int horizontal(int x,int width,int source) {
        if (x==0 || x==width-1) return x==0 ? 0 : source-1;
        int delta=x-width/2;
        if (delta==0 || source==3) return source/2;
        return source/2 + Integer.signum(delta) * (1 + Math.round((Math.abs(delta)-1)*(source/2-2)/(float)Math.max(1,width/2-2)));
    }
    private static int vertical(int y,int height,int source,boolean platform) {
        int cap=platform ? 2 : 1;
        if (y>=height-cap) return source-(height-y);
        if (y==0) return 0;
        return 1+(y-1)*(source-cap-1)/(height-cap-1);
    }
    public record Stretch(TrackStyle result,int updated,int skipped) {}
    public Stretch stretch(Size from,Set<Size> targets,Set<Part> parts,boolean protect) {
        var next=new HashMap<>(samples);
        int updated=0,skipped=0;
        for (Key k:KEYS) {
            if (!targets.contains(k.size) || k.size.equals(from) || !parts.contains(k.part)) continue;
            if (protect && get(k).origin==Origin.MANUAL) { skipped++;continue; }
            Key source=new Key(from,k.part);
            var src=get(source).blocks;
            var cells=new ArrayList<>(classic().get(k).blocks);
            var frame=new HashMap<Integer,BlockState>();
            for (int y=0;y<k.h();y++) for (int z=0;z<k.d();z++) for (int x=0;x<k.w();x++) {
                int i=k.index(x,y,z);
                int ax=horizontal(x,k.w(),source.w());
                int ay=vertical(y,k.h(),source.h(),k.part.platform());
                int mapped=source.index(ax,ay,z);
                if(k.frameCell(i) && get(source).frame.containsKey(mapped))frame.put(i,get(source).marker(mapped));
                if (cells.get(i).isAir()) continue;
                // Keep the template mask distinct from deliberately erased decoration.
                if (!classic().get(source).blocks.get(mapped).isAir()) cells.set(i,src.get(mapped));
            }
            next.put(k,new Sample(Origin.STRETCHED,cells,frame));
            updated++;
        }
        var result=new TrackStyle(id,name,next);
        if(parts.contains(Part.START) && !parts.contains(Part.PLAY))result=result.synchronizedPlatforms();
        return new Stretch(result,updated,skipped);
    }

    // Whitelist only inert full cubes. In particular, the four note blocks must never be structural.
    private static final Set<String> SOLID=Set.of(("stone smooth_stone cobblestone mossy_cobblestone granite diorite andesite "+
            "polished_granite polished_diorite polished_andesite deepslate cobbled_deepslate polished_deepslate deepslate_bricks "+
            "deepslate_tiles bricks stone_bricks mossy_stone_bricks chiseled_stone_bricks sandstone smooth_sandstone red_sandstone "+
            "blackstone polished_blackstone polished_blackstone_bricks basalt smooth_basalt quartz_block smooth_quartz quartz_bricks "+
            "nether_bricks red_nether_bricks end_stone end_stone_bricks purpur_block prismarine dark_prismarine prismarine_bricks "+
            "obsidian crying_obsidian iron_block gold_block emerald_block lapis_block netherite_block coal_block amethyst_block "+
            "glass tinted_glass glowstone sea_lantern shroomlight verdant_froglight pearlescent_froglight ochre_froglight "+
            "calcite tuff mud_bricks packed_mud terracotta bone_block bookshelf dried_kelp_block honeycomb_block").split(" "));
    public static boolean allowed(BlockState state) {
        Identifier id=Registries.BLOCK.getId(state.getBlock());
        if (!id.getNamespace().equals("minecraft")) return false;
        String p=id.getPath();
        return SOLID.contains(p) || p.endsWith("_stained_glass") || p.endsWith("_concrete")
                || p.endsWith("_terracotta") || p.endsWith("_planks") || p.endsWith("_wool")
                || p.endsWith("_log") || p.endsWith("_wood");
    }
    public static BlockState material(String name) {
        int bracket=name.indexOf('[');
        Identifier id=Identifier.tryParse(bracket<0?name:name.substring(0,bracket));
        if (id==null || !Registries.BLOCK.containsId(id)) throw new IllegalArgumentException("未知材质");
        var state=Registries.BLOCK.get(id).getDefaultState();
        if (state.getBlock()!=Blocks.AIR && !allowed(state)) throw new IllegalArgumentException("不支持的材质");
        if(bracket<0)return state;
        for(var variant:state.getBlock().getStateManager().getStates())
            if(materialId(variant).equals(name))return variant;
        throw new IllegalArgumentException("无效的方块方向");
    }
    public static String materialId(BlockState state) {
        return state==state.getBlock().getDefaultState() ? Registries.BLOCK.getId(state.getBlock()).toString()
                : net.minecraft.command.argument.BlockArgumentParser.stringifyBlockState(state);
    }
}
