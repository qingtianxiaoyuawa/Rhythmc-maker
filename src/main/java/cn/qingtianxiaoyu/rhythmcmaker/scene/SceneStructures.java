package cn.qingtianxiaoyu.rhythmcmaker.scene;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import net.minecraft.block.*;
import net.minecraft.registry.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.gen.chunk.*;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.structure.Structure;
import java.util.*;

/** A catalog of installed vanilla structures, with the corresponding individual NBT templates. */
public final class SceneStructures {
    private static final Map<String,String> NAMES=new LinkedHashMap<>();
    static {
        String[] pairs={"village_plains 平原村庄","ancient_city 远古城市","village_desert 沙漠村庄","village_savanna 热带草原村庄",
                "village_snowy 雪原村庄","village_taiga 针叶林村庄","trial_chambers 试炼密室","trail_ruins 古迹废墟","pillager_outpost 掠夺者前哨站",
                "mansion 林地府邸","stronghold 要塞","monument 海底神殿","fortress 下界要塞","bastion_remnant 堡垒遗迹","end_city 末地城",
                "shipwreck 沉船","shipwreck_beached 搁浅的沉船","igloo 雪屋","swamp_hut 沼泽小屋","jungle_pyramid 丛林神庙","desert_pyramid 沙漠神殿",
                "ocean_ruin_cold 冷水海底废墟","ocean_ruin_warm 暖水海底废墟","mineshaft 废弃矿井","mineshaft_mesa 恶地矿井",
                "ruined_portal 废弃传送门","ruined_portal_desert 沙漠传送门","ruined_portal_jungle 丛林传送门","ruined_portal_mountain 山地传送门",
                "ruined_portal_nether 下界废弃传送门","ruined_portal_ocean 海洋传送门","ruined_portal_swamp 沼泽传送门",
                "nether_fossil 下界化石","buried_treasure 埋藏的宝藏"};
        for(String p:pairs){String[] a=p.split(" ");NAMES.put(a[0],a[1]);}
    }
    private final ServerWorld world;
    private final StructureTemplateManager templates;
    private final ChunkGenerator terrain;
    private final NoiseConfig noise;
    private final List<String> roots;
    private List<String> parts,listing;
    private String listedGroup,listedSearch;
    private final Map<String,Building> thumbnails=new HashMap<>();
    private Model last;
    public SceneStructures(ServerWorld world){
        this.world=world;
        var registry=world.getRegistryManager();
        templates=world.getServer().getStructureTemplateManager();
        var biomes=registry.getOrThrow(RegistryKeys.BIOME);
        var flat=FlatChunkGeneratorConfig.getDefaultConfig(biomes,registry.getOrThrow(RegistryKeys.STRUCTURE_SET),registry.getOrThrow(RegistryKeys.PLACED_FEATURE));
        terrain=new FlatChunkGenerator(flat.with(List.of(new FlatChunkGeneratorLayer(138,Blocks.STONE)),Optional.empty(),
                biomes.getOrThrow(net.minecraft.world.biome.BiomeKeys.PLAINS)));
        noise=world.getChunkManager().getNoiseConfig();
        roots=new ArrayList<>();
        var structures=registry.getOrThrow(RegistryKeys.STRUCTURE);
        for(String id:NAMES.keySet())if(structures.containsId(Identifier.ofVanilla(id)))roots.add(id);
        structures.getIds().stream().filter(i->i.getNamespace().equals("minecraft")).map(Identifier::getPath)
                .filter(id->!roots.contains(id)).sorted().forEach(roots::add);
    }
    private List<String> parts(){
        if(parts==null)parts=templates.streamTemplates().filter(i->i.getNamespace().equals("minecraft")).map(Identifier::getPath)
                .filter(p->p.contains("/") && !p.contains("/animals/") && !p.contains("/villagers/") && !p.contains("/entities/")).distinct().sorted().toList();
        return parts;
    }
    private static String prefix(String id){
        if(id.startsWith("village_"))return "village/"+id.substring(8)+"/";
        if(id.startsWith("ruined_portal"))return "ruined_portal/";
        if(id.startsWith("ocean_ruin"))return "underwater_ruin/";
        return switch(id){
            case "mansion" -> "woodland_mansion/";
            case "shipwreck_beached" -> "shipwreck/";
            case "bastion_remnant" -> "bastion/";
            case "nether_fossil" -> "nether_fossils/";
            default -> id+"/";
        };
    }
    private static final Map<String,String> PART_LABELS=new LinkedHashMap<>();
    private static final java.util.regex.Pattern BIOME_PREFIX=java.util.regex.Pattern.compile("^(plains|taiga|desert|snowy|savanna)_");
    static {
        String[] labels={"cartographer 制图室","shepherd 牧羊屋","tannery 皮匠铺","fletcher 制箭铺","mason 石匠铺","lamp 路灯",
                "straight 直路","crossroad 路口","turn 转角","terminator 路尾","decor 装饰","weaponsmith 铁匠铺","animal_pen 牲畜围栏","accessory 装饰","tool_smith 工具匠铺","toolsmith 工具匠铺","armorer 盔甲匠铺","temple 神庙","library 图书馆",
                "small_house 小屋","medium_house 民居","big_house 大屋","farm 农田","butcher 屠夫铺","fisher 渔屋","stable 马厩",
                "meeting_point 集会点","fountain 喷泉","center 中心","barracks 营房","wall 围墙","tower 塔楼","entrance 入口","bridge 桥梁"};
        for(String pair:labels){
            int split=pair.indexOf(' ');
            PART_LABELS.put(pair.substring(0,split),pair.substring(split+1));
        }
    }
    private static String title(String id){
        if(NAMES.containsKey(id))return NAMES.get(id);
        String key=id.substring(id.lastIndexOf('/')+1);
        for(var label:PART_LABELS.entrySet()){
            int at=key.indexOf(label.getKey());
            if(at>=0){
                String suffix=key.substring(at+label.getKey().length()).replace('_',' ').trim();
                return (id.contains("/zombie/")?"荒废":"")+label.getValue()+(suffix.isEmpty()?"":" "+suffix);
            }
        }
        return BIOME_PREFIX.matcher(key).replaceFirst("").replace('_',' ');
    }
    List<String> options(String group,String search){
        if(group.equals(listedGroup) && search.equals(listedSearch))return listing;
        var ids=new ArrayList<String>();
        if(group.isEmpty())ids.addAll(roots);
        else{
            require(roots.contains(group),"结构不存在");
            ids.add(group);
            String path=prefix(group);
            boolean village=group.startsWith("village_");
            parts().stream().filter(p->p.startsWith(path) || village && p.startsWith("village/common/"))
                    .sorted(Comparator.comparingInt(p->p.contains("weaponsmith")&&!p.contains("/zombie/")?0:p.contains("/houses/")?1:2))
                    .forEach(ids::add);
        }
        String filter=search.strip().toLowerCase(Locale.ROOT);
        if(!filter.isEmpty())ids.removeIf(id->!id.equals(group) && !(title(id)+" "+id).toLowerCase(Locale.ROOT).contains(filter));
        listedGroup=group;listedSearch=search;
        listing=List.copyOf(ids);
        return listing;
    }
    public record Model(String id,Map<BlockPos,BlockState> cells,BlockPos min,int w,int h,int d) {}
    public final class Build {
        final String id;
        final StructureCanvas canvas;
        final Iterator<StructurePiece> pieces;
        final BlockPos pivot;
        final long seed;
        Model model;
        Build(String id){
            this.id=id;
            seed=id.hashCode();
            canvas=new StructureCanvas(world,seed);
            if(last!=null && last.id.equals(id)){model=last;pieces=null;pivot=null;return;}
            if(id.contains("/")){
                require(parts().contains(id),"找不到结构部件");
                var t=templates.getTemplate(Identifier.ofVanilla(id)).orElseThrow();
                var data=new StructurePlacementData().setIgnoreEntities(true).setRandom(canvas.getRandom());
                t.place(canvas,BlockPos.ORIGIN,BlockPos.ORIGIN,data,canvas.getRandom(),Block.FORCE_STATE);
                pieces=Collections.emptyIterator();pivot=BlockPos.ORIGIN;
            }else{
                require(roots.contains(id),"找不到原版结构");
                var registry=world.getRegistryManager();
                var entry=registry.getOrThrow(RegistryKeys.STRUCTURE).getEntry(Identifier.ofVanilla(id)).orElseThrow();
                List<StructurePiece> list=id.equals("monument")
                        ?List.of(new OceanMonumentGenerator.Base(canvas.getRandom(),0,0,Direction.SOUTH)):List.of();
                for(int i=0;i<16 && list.isEmpty();i++){
                    var chunk=new ChunkPos(i*13,i*7);
                    var context=new Structure.Context(registry,terrain,terrain.getBiomeSource(),noise,templates,seed,chunk,canvas,b->true);
                    var position=entry.value().getValidStructurePosition(context);
                    if(position.isPresent())list=position.get().generate().toList().pieces();
                }
                require(!list.isEmpty(),"该结构在当前地形下无法生成");
                pieces=list.iterator();
                var box=list.getFirst().getBoundingBox();
                pivot=box.getCenter().withY(box.getMinY());
                canvas.underground=id.startsWith("mineshaft") || id.equals("stronghold") || id.equals("buried_treasure");
                canvas.ground=id.equals("monument")?39:canvas.underground?Math.min(290,box.getMaxY()+12):Math.clamp(box.getMinY(),54,90);
                if(id.equals("buried_treasure"))canvas.ground=64;
            }
        }
        public boolean advance(){
            if(model!=null)return true;
            if(pieces.hasNext()){
                var piece=pieces.next();
                var box=piece.getBoundingBox();
                var area=new BlockBox(box.getMinX()-16,-64,box.getMinZ()-16,box.getMaxX()+16,319,box.getMaxZ()+16);
                piece.generate(canvas,world.getStructureAccessor(),terrain,canvas.getRandom(),area,new ChunkPos(box.getCenter()),pivot);
                return false;
            }
            var cells=canvas.cells;
            cells.entrySet().removeIf(e->{
                var state=e.getValue();
                return state.isAir() || state.isOf(Blocks.STRUCTURE_VOID) || state.isOf(Blocks.STRUCTURE_BLOCK)
                    || state.isOf(Blocks.JIGSAW) || state.isOf(Blocks.COMMAND_BLOCK) || state.isOf(Blocks.REPEATING_COMMAND_BLOCK)
                    || state.isOf(Blocks.CHAIN_COMMAND_BLOCK);
            });
            require(!cells.isEmpty(),"部件不含可放置方块");
            var box=BlockBox.encompassPositions(cells.keySet()).orElseThrow();
            model=last=new Model(id,cells,new BlockPos(box.getMinX(),box.getMinY(),box.getMinZ()),
                    box.getBlockCountX(),box.getBlockCountY(),box.getBlockCountZ());
            return true;
        }
        public Model model(){return model;}
    }
    public Build build(String id){return new Build(id);}
    final class Catalog {
        final List<String> ids;
        final List<Building> page=new ArrayList<>();
        final int first,batch;
        Build building;
        Catalog(Settings s){
            ids=options(s.group,s.filter);
            // Return costly root structures individually so the first image never waits for a second city.
            batch=galleryBatch(s.group);
            if(s.galleryPage==0){
                for(String id:ids)page.add(new Building(id,title(id),-1,0,0,""));
                first=ids.size();
            }else first=Math.min((s.galleryPage-1)*batch,ids.size());
        }
        boolean advance(){
            if(first+page.size()>=ids.size() || page.size()>=batch)return true;
            String id=ids.get(first+page.size());
            try{
                if(!thumbnails.containsKey(id)){
                    if(building==null)building=build(id);
                    if(!building.advance())return false;
                    var m=building.model;
                    var image=new BuildingThumbnail(m.w,m.h,m.d);
                    m.cells.forEach((p,b)->image.add(p.getX()-m.min.getX(),p.getY()-m.min.getY(),p.getZ()-m.min.getZ(),b));
                    thumbnails.put(id,image.image(id,title(id)));
                }
                page.add(thumbnails.get(id));
            }catch(RuntimeException error){
                page.add(new Building(id,title(id),0,0,0,""));
            }
            building=null;
            return false;
        }
    }
}
