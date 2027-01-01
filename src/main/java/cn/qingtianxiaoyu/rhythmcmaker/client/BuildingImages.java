package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.Building;
import cn.qingtianxiaoyu.rhythmcmaker.scene.BuildingThumbnail;
import net.minecraft.client.MinecraftClient;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Render-thread cache with off-thread geometry decoding. Only visible cards enter the queue. */
final class BuildingImages {
    private static final Map<String,Building> waiting=new LinkedHashMap<>();
    private static final Set<String> failed=new HashSet<>();
    private static CompletableFuture<BuildingThumbnail.Geometry> decoding;
    private static final Map<String,CompletableFuture<BuildingThumbnail.Geometry>> ready=new LinkedHashMap<>();
    private static SceneThumbRenderer.GalleryRender render;
    private static String current;
    private static Building source;
    private static Object atlas;
    private static final Set<String> uploading=new HashSet<>();
    private static int generation;
    private static String key(Building b){
        return "building:"+generation+":"+b.id()+":"+b.width()+"x"+b.height()+"x"+b.depth()+":"+b.mesh().hashCode();
    }
    static void disconnect() {
        reset();
        atlas = null;
        generation++;
        failed.clear();
        uploading.clear();
    }
    private static void reset() {
        if(render!=null)render.dispose();
        render=null;decoding=null;current=null;source=null;waiting.clear();ready.clear();
    }
    static void beginGrid(){waiting.clear();}
    static boolean failed(Building b){return !b.mesh().isEmpty() && failed.contains(key(b));}
    static float aspect(Building b){return ScenePreviewTextures.aspect(key(b));}
    static int texture(Building b){
        if(b.mesh().isEmpty())return 0;
        String key=key(b);
        int texture=ScenePreviewTextures.cached(key);
        if(texture==0 && !key.equals(current) && !failed.contains(key) && !uploading.contains(key))waiting.put(key,b);
        return texture;
    }
    static void tick(MinecraftClient mc,boolean active){
        if(!active && current==null && waiting.isEmpty() && ready.isEmpty())return;
        Object model=mc.getBlockRenderManager().getModel(net.minecraft.block.Blocks.STONE.getDefaultState());
        if(!active || atlas!=model){
            reset();
            if(atlas!=model){atlas=model;generation++;failed.clear();}
            return;
        }
        try{
            ready.keySet().retainAll(waiting.keySet());
            int scheduled=0;
            for(var entry:waiting.entrySet()){
                if(++scheduled>2)break;
                Building b=entry.getValue();
                ready.computeIfAbsent(entry.getKey(),key->CompletableFuture.supplyAsync(()->{
                    try{return BuildingThumbnail.decode(b);}
                    catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
                }));
            }
            if(current==null){
                if(waiting.isEmpty())return;
                current=waiting.keySet().iterator().next();
                source=waiting.remove(current);
                decoding=ready.remove(current);
            }
            if(!decoding.isDone())return;
            if(render==null)render=new SceneThumbRenderer.GalleryRender(source,decoding.join());
            if(render.draw()){
                String key=current;
                int epoch=generation;
                uploading.add(key);
                render.finish(pixels->{
                    uploading.remove(key);
                    if(epoch!=generation || ScenePreviewTextures.cached(key)!=0)return;
                    try{ScenePreviewTextures.uploadBuilding(key,pixels);}
                    catch(RuntimeException ex){failed.add(key);}
                });
                render=null;decoding=null;current=null;source=null;
            }
        }catch(RuntimeException ex){
            if(render!=null)render.dispose();
            failed.add(current);
            org.slf4j.LoggerFactory.getLogger("rhythmc_maker").warn("无法渲染建筑缩略图",ex);
            render=null;decoding=null;current=null;source=null;
        }
    }
}
