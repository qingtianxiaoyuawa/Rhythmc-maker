package cn.qingtianxiaoyu.rhythmcmaker;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes;
import cn.qingtianxiaoyu.rhythmcmaker.scene.RegionBlocks;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;

/** No player-provided path segments. Only detached DTOs cross the I/O boundary. */
final class RegionPresetStore {
    private RegionPresetStore(){}
    private static final int LIMIT=4*1024*1024;
    private static Path location(UUID player,String name,boolean blocks){
        return FabricLoader.getInstance().getConfigDir().resolve("rhythmc-maker-regions").resolve(player.toString())
            .resolve((blocks?"blocks-":"notes-")+UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8))+".json");
    }
    static CompletableFuture<Void> store(UUID player,String name,Object data,Executor io){
        Path path=location(player,name,data instanceof RegionBlocks.Structure);
        return CompletableFuture.runAsync(()->{
            try{
                Files.createDirectories(path.getParent());
                Path tmp=Files.createTempFile(path.getParent(),"region-",".tmp");
                try{
                    try(var writer=Files.newBufferedWriter(tmp)){JSON.toJson(data,writer);}
                    if(!(data instanceof RegionBlocks.Structure))require(Files.size(tmp)<=LIMIT,"预设过大");
                    Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                }finally{Files.deleteIfExists(tmp);}
            }catch(java.io.IOException error){throw new CompletionException(error);}
        },io);
    }
    private static final String LEGACY="旧建筑 ";
    private static Path readingPath(UUID player,String name,boolean blocks){
        Path regular=location(player,name,blocks);
        if(!blocks || !name.startsWith(LEGACY) || Files.isRegularFile(regular))return regular;
        try{
            var id=UUID.fromString(name.substring(LEGACY.length()));
            Path old=regular.resolveSibling("blocks-"+id+".json");
            if(Files.isRegularFile(old,LinkOption.NOFOLLOW_LINKS))return old;
        }catch(IllegalArgumentException ignored){}
        return regular;
    }
    static CompletableFuture<Gallery> catalog(UUID player,int page,String query,Executor io){
        return CompletableFuture.supplyAsync(()->{
            Path dir=location(player,"",true).getParent();
            var list=new java.util.ArrayList<Building>();
            if(Files.isDirectory(dir))try(var files=Files.newDirectoryStream(dir,"blocks-*.json")){
                for(Path file:files){
                    if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))continue;
                    // Only the leading card is needed. Never decode all cells to open the gallery.
                    try(var in=new com.google.gson.stream.JsonReader(Files.newBufferedReader(file))){
                        in.beginObject();
                        if(!in.hasNext())continue;
                        if(!"card".equals(in.nextName())){
                            String filename=file.getFileName().toString();
                            String key=LEGACY+UUID.fromString(filename.substring(7,filename.length()-5));
                            if(!file.equals(readingPath(player,key,true)) || !(key+" "+buildingLabel(key))
                                    .toLowerCase(java.util.Locale.ROOT).contains(query.strip().toLowerCase(java.util.Locale.ROOT)))continue;
                            try(var reader=Files.newBufferedReader(file)){
                                RegionBlocks.Structure data=JSON.fromJson(reader,RegionBlocks.Structure.class);
                                if(data.card()==null)list.add(cn.qingtianxiaoyu.rhythmcmaker.scene.BuildingThumbnail.legacy(key,data));
                            }
                            continue;
                        }
                        Building card=JSON.fromJson(in,Building.class);
                        if(card!=null && card.id()!=null && card.id().length()<=64 && card.id().equals(card.title())
                                && card.mesh()!=null && file.equals(location(player,card.id(),true))
                                && card.id().toLowerCase(java.util.Locale.ROOT).contains(query.strip().toLowerCase(java.util.Locale.ROOT)))list.add(card);
                    }catch(RuntimeException | java.io.IOException ignored){/* Other cards remain available. */}
                }
            }catch(java.io.IOException error){throw new CompletionException(error);}
            list.sort(java.util.Comparator.comparing(Building::title));
            int first=Math.min(page*6,list.size());
            return new Gallery("presets",page,list.size(),java.util.List.copyOf(list.subList(first,Math.min(first+6,list.size()))));
        },io);
    }
    static CompletableFuture<Object> read(UUID player,String name,boolean blocks,Executor io){
        Path path=readingPath(player,name,blocks);
        return CompletableFuture.supplyAsync(()->{
            if(blocks){
                try(var reader=Files.newBufferedReader(path)){
                    return JSON.fromJson(reader,RegionBlocks.Structure.class);
                }catch(java.io.IOException error){throw new CompletionException(error);}
            }
            try(var input=Files.newInputStream(path)){
                byte[] bytes=input.readNBytes(LIMIT+1);require(bytes.length<=LIMIT,"预设过大");
                String json=new String(bytes,StandardCharsets.UTF_8);
                RegionNotes.Clip clip=JSON.fromJson(json,RegionNotes.Clip.class);
                require(clip.notes().size()<=4096 && !clip.notes().isEmpty(),"音符数量无效");
                for(var n:clip.notes()){
                    require(!n.visualOnly && n.type>=0 && n.type<4 && (n.holdGroup<0 || n.type==2)
                        && n.holdRole!=null && Double.isFinite(n.animationDelayBeats) && n.animationDelayBeats>=0
                        && (n.sourceZ==null || Math.abs(n.sourceZ)<=10000),"属性无效");
                    for(var field:cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteTransformField.values())
                        require(field.get(n)>=field.minimum() && field.get(n)<=field.maximum(),"无效变换");
                }
                return clip;
            }catch(java.io.IOException error){throw new CompletionException(error);}
        },io);
    }
}
