package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.Plan;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditRules;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import java.util.*;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.entity.*;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.decoration.Brightness;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.*;

/** Raw authoring view only. Nothing here samples playback events or writes to a server world. */
public final class NoteSelectionView {
    private static final Block[] BLOCKS={Blocks.TNT,Blocks.OBSERVER,Blocks.DIAMOND_BLOCK,Blocks.REDSTONE_BLOCK};
    private static volatile Map<BlockPos,Block> mask=Map.of(); // immutable for chunk-mesh workers
    private static NoteSelectionView active;
    private static int nextId=-1000000;
    private ClientWorld world;
    private String chart;
    private final Map<String,BlockDisplayEntity> proxies=new HashMap<>();
    private final Map<Integer,String> proxyIds=new HashMap<>();
    private Map<String,Visual> visible=new HashMap<>();
    private boolean filling;
    private final Map<BlockPos,Block> previousBlocks=new HashMap<>();
    private final Map<String,BlockDisplayEntity> synced=new HashMap<>();
    private long checkedTick=-1,viewGeneration=-1,gestureGeneration=-1;
    private int anchor=Integer.MIN_VALUE,lastRadius=-1;
    private double lastShift=Double.NaN;
    private Set<String> selection=Set.of();
    private record Visual(Note note,double x,double y,double z,AffineTransformation shape,boolean glow) {}

    static void disconnect(){if(active!=null)active.close();}
    static void register(){
        ModelLoadingPlugin.register(ctx->ctx.modifyBlockModelAfterBake().register(ModelModifier.WRAP_LAST_PHASE,(model,baked)->{
            if(!Arrays.asList(BLOCKS).contains(baked.state().getBlock()))return model;
            return new WrapperBlockStateModel(model){
                private boolean hidden(BlockRenderView view,BlockPos pos,BlockState state){return view!=EmptyBlockRenderView.INSTANCE && mask.get(pos)==state.getBlock();}
                @Override public void emitQuads(QuadEmitter out,BlockRenderView view,BlockPos pos,BlockState state,Random rng,Predicate<Direction> cull){if(!hidden(view,pos,state))super.emitQuads(out,view,pos,state,rng,cull);}
                @Override public Object createGeometryKey(BlockRenderView view,BlockPos pos,BlockState state,Random rng){return hidden(view,pos,state)?this:super.createGeometryKey(view,pos,state,rng);}
            };
        }));
    }
    private void mask(Map<BlockPos,Block> next){
        if(mask.equals(next))return;var dirty=new HashSet<ChunkSectionPos>();
        mask.forEach((p,b)->{if(next.get(p)!=b)dirty.add(ChunkSectionPos.from(p));});next.forEach((p,b)->{if(mask.get(p)!=b)dirty.add(ChunkSectionPos.from(p));});
        mask=Map.copyOf(next);var client=MinecraftClient.getInstance();if(client.world==world && world!=null)for(var s:dirty)client.worldRenderer.scheduleChunkRender(s.getSectionX(),s.getSectionY(),s.getSectionZ());
    }
    void transition(Plan edit){
        for(var n:edit.before().values())if(!NoteEditRules.usesDisplayEntity(n)){
            var pos=BlockPos.ofFloored(n.x,n.y,n.z);var next=edit.after().get(n.id);
            if(next==null||NoteEditRules.usesDisplayEntity(next)||next.type!=n.type||!pos.equals(BlockPos.ofFloored(next.x,next.y,next.z)))previousBlocks.put(pos,BLOCKS[n.type]);
        }
    }
    void sync(MinecraftClient client,String chart,NoteWorkspaceView data,Set<String> selected,Plan draft,long serial,double shift,Vec3d camera,float fov){
        if(client.world==null)return;if(world!=client.world){close();world=client.world;}active=this;this.chart=chart;
        double aspect=client.getWindow().getFramebufferWidth()/(double)Math.max(1,client.getWindow().getFramebufferHeight());
        int radius=(int)Math.clamp((camera.y-60)*Math.tan(Math.toRadians(fov*.5))*Math.max(1,aspect)+12,24,160);
        int chunk=(int)Math.floor(camera.z/16);long tick=world.getTime();
        if(!filling&&checkedTick==tick&&viewGeneration==data.generation&&gestureGeneration==serial&&chunk==anchor&&radius==lastRadius&&lastShift==shift&&selection.equals(selected))return;
        if(checkedTick!=tick||anchor!=chunk||lastRadius!=radius){synced.clear();var box=new Box(camera.x-radius-16,world.getBottomY(),camera.z-radius-16,camera.x+radius+16,world.getTopYInclusive()+1,camera.z+radius+16);
            for(var entity:world.getEntitiesByClass(BlockDisplayEntity.class,box,e->!proxyIds.containsKey(e.getId()))){var id=NoteTargetResolver.resolveNoteId(entity,chart);if(id!=null)synced.put(id,entity);}}
        checkedTick=tick;viewGeneration=data.generation;gestureGeneration=serial;anchor=chunk;lastRadius=radius;lastShift=shift;
        if(!selection.equals(selected))selection=Set.copyOf(selected);
        var glowGroups=new HashSet<Integer>();for(String id:selected){var note=data.notes.get(id);if(note!=null&&note.holdGroup>=0)glowGroups.add(note.holdGroup);}
        var candidates=new LinkedHashMap<String,Note>();int pad=(int)Math.ceil(radius/16d)+1;
        for(int z=chunk-pad;z<=chunk+pad;z++){var ids=data.chunks.get(z);if(ids!=null)for(String id:ids)candidates.put(id,data.notes.get(id));}
        var nextMask=new HashMap<BlockPos,Block>();previousBlocks.entrySet().removeIf(e->world.isChunkLoaded(e.getKey())&&!world.getBlockState(e.getKey()).isOf(e.getValue()));
        previousBlocks.forEach((pos,b)->{if(Math.abs((pos.getZ()>>4)-chunk)<=pad)nextMask.put(pos,b);});
        for(int z=chunk-pad;z<=chunk+pad;z++){var ids=data.rawChunks.get(z);if(ids!=null)for(String id:ids){var n=data.notes.get(id);
            if(!NoteEditRules.usesDisplayEntity(n))nextMask.put(BlockPos.ofFloored(n.x,n.y,n.z),BLOCKS[n.type]);}}
        if(draft!=null){draft.before().keySet().forEach(candidates::remove);candidates.putAll(draft.after());}
        if(shift!=0){for(String id:data.expand(selected)){var n=data.notes.get(id);if(n!=null)candidates.putIfAbsent(id,n);}}
        var keep=new HashSet<String>();var previous=visible;visible=new HashMap<>();filling=false;
        // Large chords/fast scrubs should not create a whole camera window's worth of entities in one frame.
        int newEntities=0;
        for(int pass=0;pass<2;pass++)for(var n:candidates.values()){
            boolean glow=selected.contains(n.id)||glowGroups.contains(n.holdGroup);if(glow!=(pass==0))continue;double x=n.x+.5,y=n.y+.5,z=NoteWorkspaceView.visualZ(n)-(glow?shift*data.divisions():0);
            if(Math.abs(x-camera.x)>radius+16||Math.abs(z-camera.z)>radius+16||!world.isChunkLoaded(BlockPos.ofFloored(x,y,z)))continue;
            var prior=previous.get(n.id);var shape=prior!=null && prior.note==n?prior.shape:NoteGeometry.editorTransform(n);
            visible.put(n.id,prior!=null&&prior.note==n&&prior.x==x&&prior.y==y&&prior.z==z&&prior.glow==glow?prior:new Visual(n,x,y,z,shape,glow));
            var real=synced.get(n.id);if(real!=null&&!real.isRemoved()&&real.getBlockState().isOf(BLOCKS[n.type])&&real.squaredDistanceTo(x,y,z)<.0625)continue;
            keep.add(n.id);var proxy=proxies.get(n.id);
            if(proxy==null||proxy.isRemoved()){
                if(newEntities>=48){filling=true;var raw=BlockPos.ofFloored(n.x,n.y,n.z);if(!previousBlocks.containsKey(raw))nextMask.remove(raw);continue;}
                newEntities++;if(proxy!=null)proxyIds.remove(proxy.getId());proxy=new BlockDisplayEntity(EntityType.BLOCK_DISPLAY,world);
                while(world.getEntityById(nextId)!=null)nextId--;proxy.setId(nextId--);proxy.setNoGravity(true);proxy.setBrightness(Brightness.FULL);proxy.setViewRange(4f);proxy.setTeleportDuration(0);proxy.setInterpolationDuration(0);
                proxy.setBlockState(BLOCKS[n.type].getDefaultState());proxy.setPosition(x,y,z);proxy.setTransformation(visible.get(n.id).shape);world.addEntity(proxy);proxy.tick();proxies.put(n.id,proxy);proxyIds.put(proxy.getId(),n.id);
            }else{if(!proxy.getBlockState().isOf(BLOCKS[n.type]))proxy.setBlockState(BLOCKS[n.type].getDefaultState());proxy.setPosition(x,y,z);}
            proxy.setGlowing(glow);
        }
        proxies.entrySet().removeIf(e->{if(keep.contains(e.getKey()))return false;remove(e.getValue());return true;});mask(nextMask);
    }
    public static void apply(DisplayEntity entity,DisplayEntityRenderState state){
        var a=active;if(a==null || !(entity instanceof BlockDisplayEntity) || !(MinecraftClient.getInstance().currentScreen instanceof NoteWorkspaceScreen))return;
        var key=a.proxyIds.get(entity.getId());boolean proxy=key!=null;if(!proxy)key=NoteTargetResolver.resolveNoteId(entity,a.chart);if(key==null)return;
        var v=a.visible.get(key);if(v==null||(!proxy&&a.proxies.containsKey(key))){state.displayRenderState=null;state.outlineColor=0;return;}
        applyAuthoringPose(state,v.x,v.y,v.z,v.shape,v.glow);
    }
    static void applyAuthoringPose(DisplayEntityRenderState state,double x,double y,double z,AffineTransformation shape,boolean selected){
        var base=state.displayRenderState;if(base==null)return;state.x=x;state.y=y;state.z=z;state.outlineColor=selected?0xFFFFFFFF:0;
        // Static note blocks occlude the light at their own center. Keep authoring illumination local
        // to the extracted state; never change a synchronized display or the world's lighting.
        state.light=Brightness.FULL.pack();
        state.displayRenderState=new DisplayEntity.RenderState(DisplayEntity.AbstractInterpolator.constant(shape),base.billboardConstraints(),Brightness.FULL.pack(),base.shadowRadius(),base.shadowStrength(),base.glowColorOverride());
    }
    private void remove(BlockDisplayEntity e){proxyIds.remove(e.getId());if(world!=null&&world.getEntityById(e.getId())==e)world.removeEntity(e.getId(),Entity.RemovalReason.DISCARDED);}
    void close(){proxies.values().forEach(this::remove);proxies.clear();visible.clear();synced.clear();previousBlocks.clear();if(active==this){active=null;mask(Map.of());}world=null;checkedTick=-1;anchor=Integer.MIN_VALUE;filling=false;}
}
