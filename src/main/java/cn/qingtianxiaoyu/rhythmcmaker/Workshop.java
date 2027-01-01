package cn.qingtianxiaoyu.rhythmcmaker;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.*;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.item.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

/** The editor lives only in an empty extension of the hub. All mutations run on the server thread. */
public final class Workshop {
    private Workshop() {}
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("Maker/Workshop");
    public record Cell(Key key,int index,boolean marker) {
        public BlockState state(TrackStyle style){
            var sample=style.get(key);
            return marker?sample.marker(index):sample.blocks().get(index);
        }
    }
    public record View(UUID owner,TrackStyle draft,Size size,Map<BlockPos,Cell> cells,boolean dirty,boolean undo,boolean redo) {}
    private static volatile View view;
    public static View view(){return view;}
    public static boolean editing(ServerPlayerEntity p){return view!=null && view.owner.equals(p.getUuid());}
    private static Session session;
    private static ServerWorld hub;
    private static volatile DisplayEntity.BlockDisplayEntity wool;
    private static DisplayEntity.TextDisplayEntity label;
    public static final Vec3d ENTRANCE=new Vec3d(.5,66.25,4.5);
    // Keep the centreline anchor separate from the offset interaction and display position.
    static final Vec3d PORTAL=ENTRANCE.add(-3,0,0);

    public static boolean isGuide(net.minecraft.entity.Entity target) {
        return HubGuide.isGuide(target);
    }

    private static void portal(ServerWorld world,int tick) {
        if(world.getPlayers().isEmpty()) return;
        if(wool==null || wool.isRemoved() || label==null || label.isRemoved()) {
            clearPortal();
            wool=new DisplayEntity.BlockDisplayEntity(EntityType.BLOCK_DISPLAY,world) {
                @Override public boolean shouldSave(){return false;}
            };
            wool.setBlockState(Blocks.YELLOW_WOOL.getDefaultState());
            wool.setPosition(PORTAL);
            world.spawnEntity(wool);
            label=new DisplayEntity.TextDisplayEntity(EntityType.TEXT_DISPLAY,world) {
                @Override public boolean shouldSave(){return false;}
            };
            caption(label,"轨道外观","右键以管理");
            label.setPosition(PORTAL.add(0,.58,0));
            label.setBackground(0x88131e33);
            world.spawnEntity(label);
        }
        float angle=(float)((tick*.033)%(Math.PI*2));
        wool.setInterpolationDuration(2);
        wool.setStartInterpolation(0);
        var rotation=new Quaternionf().rotateY(angle);
        var shift=new Vector3f(-.29f,-.29f,-.29f).rotate(rotation).add(0,(float)Math.sin(angle*2)*.07f,0);
        wool.setTransformation(new AffineTransformation(shift,rotation,new Vector3f(.58f),new Quaternionf()));
    }
    private static void caption(DisplayEntity.TextDisplayEntity display,String title,String hint) {
        display.setText(Text.literal(title+"\n"+hint).styled(style->style.withColor(0xffffff).withBold(false)));
        display.setLineWidth(230);
        display.setDisplayFlags((byte)0);
        display.setBackground(0);
        display.setBillboardMode(DisplayEntity.BillboardMode.CENTER);
    }
    private static void clearPortal(){
        if(wool!=null) wool.discard();
        if(label!=null) label.discard();
        wool=null;label=null;
    }
    public static boolean aiming(net.minecraft.entity.player.PlayerEntity player) {
        var eye=player.getEyePos();
        return new Box(PORTAL.add(-.5,-.52,-.5),PORTAL.add(.5,1.13,.5)).raycast(eye,eye.add(player.getRotationVec(1f).multiply(5.5))).isPresent();
    }
    public static boolean entranceVisible(){return wool!=null && view==null;}

    private static Path workRoot(ServerWorld w) {
        return w.getServer().getSavePath(WorldSavePath.ROOT).resolve("rhythmc maker").resolve("workshop");
    }
    private static Path draftPath(ServerPlayerEntity p){
        return workRoot(p.getEntityWorld()).resolve(p.getUuid()+".draft");
    }
    private static Path marker(ServerWorld w){return workRoot(w).resolve("temporary.json");}
    private record Journal(UUID owner,String style,int direction,int selected,JsonArray items,boolean floating) {}
    private static volatile UUID recovering;
    public static boolean hasRecovery(UUID id){return id.equals(recovering);}
    private static Journal snapshot(ServerPlayerEntity p,String id,int dir) {
        var ops=p.getRegistryManager().getOps(JsonOps.INSTANCE);
        var items=new JsonArray();
        for(int i=0;i<p.getInventory().size();i++)
            items.add(ItemStack.OPTIONAL_CODEC.encodeStart(ops,p.getInventory().getStack(i)).getOrThrow());
        return new Journal(p.getUuid(),id,dir,p.getInventory().getSelectedSlot(),items,true);
    }
    private static void restoreInventory(ServerPlayerEntity p,Journal journal) {
        var inv=p.getInventory();
        var ops=p.getRegistryManager().getOps(JsonOps.INSTANCE);
        List<ItemStack> restored=new ArrayList<>();
        for(var item:journal.items) restored.add(ItemStack.OPTIONAL_CODEC.parse(ops,item).getOrThrow());
        inv.clear();
        for(int i=0;i<Math.min(inv.size(),restored.size());i++) inv.setStack(i,restored.get(i));
        inv.setSelectedSlot(journal.selected);
        RhythmcMaker.restoreHubItems(p);
    }
    private static BlockPos at(int dir,int x,int y,int z){
        return switch(dir) {
            // Keep legacy directions intact for recovery of unfinished workshop sessions.
            case 3 -> new BlockPos(x+36,y,-z+21);
            case 1 -> new BlockPos(x,y,z);
            case 2 -> new BlockPos(z,y,-x);
            case -2 -> new BlockPos(-z,y,x);
            default -> throw new IllegalArgumentException("工坊方向错误");
        };
    }
    private static int locate(ServerWorld w) throws IOException {
        for(int dir:new int[]{3,1,2,-2}) {
            boolean clear=true;
            for(int z=13;z<=29 && clear;z++)
                for(int x=-14;x<=14 && clear;x++) for(int y=64;y<=71;y++)
                    if(!w.getBlockState(at(dir,x,y,z)).isAir()){clear=false;break;}
            if(clear)return dir;
        }
        throw new IOException("大厅周围没有足够的空位，已保留原有建筑");
    }
    private static void standAtStart(ServerPlayerEntity player,int dir) {
        var pos=at(dir,-9,66,27);
        player.teleport(hub,pos.getX()+.5,pos.getY(),pos.getZ()+.5,Set.of(),
                dir==3 ? 0 : dir==1 ? 180 : dir==2 ? 90 : -90,0,false);
        if(hub.getBlockState(pos.down()).isAir() && player.getAbilities().allowFlying){
            player.getAbilities().flying=true;
            player.sendAbilitiesUpdate();
        }
    }
    private static Map<BlockPos,Cell> layout(int dir,Size size) {
        Map<BlockPos,Cell> cells=new HashMap<>();
        for(int i=-2;i<12;i++) {
            Part part=i==-2?Part.START:i==-1?Part.PLAY:Part.at(i,4);
            Key k=new Key(size,part);
            var base=classic().get(k).blocks();
            for(int index=0;index<base.size();index++) {
                if(i==0?!k.frameCell(index):base.get(index).isAir())continue;
                int x=(part==Part.PLAY ? 9:-9)+index%k.w()-k.w()/2;
                int y=(part.platform()?65:64)+index/(k.w()*k.d());
                int z=part.platform()?25+index/k.w()%5:24-i;
                cells.put(at(dir,x,y,z),new Cell(k,index,i==0));
            }
        }
        return Map.copyOf(cells);
    }
    private static void draw(ServerWorld w,Map<BlockPos,BlockState> blocks) {
        blocks.forEach((pos,block)->{if(w.getBlockState(pos)!=block)w.setBlockState(pos,block,Block.NOTIFY_LISTENERS);});
    }
    private static void cleanup(ServerWorld w,Journal saved) {
        int dir=saved.direction;
        Set<BlockPos> positions=new HashSet<>();
        // Only a pre-floating workshop journal owns the old bridge and floor.
        if(!saved.floating)for(int z=7;z<=32;z++){
            int radius=z<10?1:17;
            for(int x=-radius;x<=radius;x++)positions.add(at(dir,x,64,z));
        }
        for(var size:SIZES)positions.addAll(layout(dir,size).keySet());
        for(var pos:positions) {
            BlockState b=w.getBlockState(pos);
            if(!b.isAir() && allowed(b)) w.setBlockState(pos,Blocks.AIR.getDefaultState(),Block.NOTIFY_LISTENERS);
        }
    }
    private static final class Session {
        final Journal journal;
        final Deque<TrackStyle> past=new ArrayDeque<>(),future=new ArrayDeque<>();
        TrackStyle style;
        Size size=DEFAULT;
        Map<BlockPos,Cell> cells=Map.of();
        long saveAt;
        final List<DisplayEntity.TextDisplayEntity> signs=new ArrayList<>();
        void clearSigns() {
            signs.forEach(DisplayEntity.TextDisplayEntity::discard);
            signs.clear();
        }
        void showSigns() {
            clearSigns();
            int edge=-9+size.width()/2+1;
            int top=66+size.height();
            // In this four-subdivision sample, indices 8, 5, 2 are respectively a beat, A and B.
            sign(Part.BEAT,edge,top,16,"每拍的起点");
            sign(Part.BEAT,edge,top+2,24,"选中起始拍时显示","起始 Beat 框");
            sign(Part.A,edge,top,19,"奇数分拍");
            sign(Part.B,edge,top,22,"偶数分拍");
            sign(Part.START,-9,top+4,27,"进入谱面时站立");
            sign(Part.PLAY,9,top+4,27,"同步起点平台 · 只读");
        }
        void sign(Part part,int x,int y,int z,String purpose) {
            sign(part,x,y,z,purpose,part.label);
        }
        void sign(Part part,int x,int y,int z,String purpose,String title) {
            var pos=at(journal.direction,x,y,z);
            var sign=new DisplayEntity.TextDisplayEntity(EntityType.TEXT_DISPLAY,hub){
                @Override public boolean shouldSave(){return false;}
            };
            caption(sign,title,purpose);
            float scale=part.platform()?2.12f:part==Part.BEAT?1.40f:1.58f;
            sign.setTransformation(new AffineTransformation(new Vector3f(),new Quaternionf(),new Vector3f(scale),new Quaternionf()));
            // Wider samples put the wall closer to the viewing aisle. Clear its near edge at oblique angles.
            double lift=part.platform()?0:Math.max(0,size.width()-3)*.26;
            sign.setPosition(pos.getX()+.5,pos.getY()+.75+lift,pos.getZ()+.5);
            if(hub.spawnEntity(sign))signs.add(sign);
        }
        Session(Journal journal,TrackStyle style){this.journal=journal;this.style=style;}
        void update() {
            view=new View(journal.owner,style,size,cells,!style.equals(findOriginal()),!past.isEmpty(),!future.isEmpty());
        }
        TrackStyle findOriginal(){return Personalization.find(style.id());}
        void render(Size next) {
            Map<BlockPos,BlockState> floor=new HashMap<>();
            var newCells=layout(journal.direction,next);
            for(var p:cells.keySet())if(!newCells.containsKey(p))floor.putIfAbsent(p,Blocks.AIR.getDefaultState());
            boolean refreshSigns=!next.equals(size) || signs.size()!=Part.values().length+1;
            cells=newCells;size=next;
            if(refreshSigns)showSigns();
            cells.forEach((p,c)->floor.put(p,c.state(style)));
            draw(hub,floor);
            update();
        }
        // Let vanilla decide whether the interaction succeeds, then read the actual state,
        // including the placement axis. Only one target can be pending between callbacks.
        BlockPos pendingEdit;
        void watch(BlockPos pos){
            flushEdit();
            pendingEdit=pos.toImmutable();
        }
        void flushEdit(){
            var pos=pendingEdit;
            if(pos==null)return;
            pendingEdit=null;
            var cell=cells.get(pos);
            if(cell==null || cell.key.part()==Part.PLAY)return;
            var state=hub.getBlockState(pos);
            if(!state.isAir()&&!allowed(state)){render(size);return;}
            change(cell.marker?style.changeMarker(cell.key,cell.index,state):style.change(cell.key,cell.index,state),true);
        }
        void change(TrackStyle next,boolean history) {
            next=next.synchronizedPlatforms();
            if(next.equals(style))return;
            if(history) {
                past.addLast(style);
                if(past.size()>96)past.removeFirst();
                future.clear();
            }
            style=next;
            saveAt=hub.getServer().getTicks()+12L;
            render(size);
        }
    }
    private static Journal pending;
    private static final Gson JSON=new Gson();
    public static void open(ServerPlayerEntity p,String id,boolean resume) throws IOException {
        Personalization.requireHub(p);
        if(session!=null || hub!=p.getEntityWorld() || pending!=null)throw new IOException("工坊正在准备，请稍后再试");
        if(hasRecovery(p.getUuid()) && !resume) throw new IOException("请先处理未完成的草稿");
        TrackStyle draft=resume ? StyleArchive.read(draftPath(p),id) : Personalization.find(id);
        if(draft.builtin()) throw new IOException("请先复制经典外观");
        int dir=locate(hub);
        var journal=snapshot(p,draft.id(),dir);
        StyleArchive.atomic(workRoot(hub).resolve(p.getUuid()+".id"),draft.id().getBytes(StandardCharsets.UTF_8));
        StyleArchive.atomic(marker(hub),JSON.toJson(journal).getBytes(StandardCharsets.UTF_8));
        try {
            session=new Session(journal,draft);
            session.render(DEFAULT);
            p.getInventory().clear();
            p.getInventory().setStack(8,new ItemStack(RhythmcMaker.WORKSHOP_ITEM));
            p.getInventory().setSelectedSlot(8);
            p.currentScreenHandler.sendContentUpdates();
            standAtStart(p,dir);
            recovering=null;
            clearPortal();
        } catch(RuntimeException e) {
            close(p,false);
            throw e;
        }
    }
    private static String recoveryStyle;
    public static void recovery(ServerPlayerEntity p,boolean resume) throws IOException {
        Personalization.requireHub(p);
        if(!hasRecovery(p.getUuid()))return;
        if(resume) open(p,recoveryStyle,true);
        else {
            Files.deleteIfExists(draftPath(p));
            Files.deleteIfExists(workRoot(hub).resolve(p.getUuid()+".id"));
            recovering=null;
        }
    }
    private static Session owner(ServerPlayerEntity p) {
        Personalization.requireHub(p);
        if(!editing(p))throw new IllegalStateException("未在工坊中");
        session.flushEdit();
        return session;
    }
    public static void resize(ServerPlayerEntity p,Size size) {
        var s=owner(p);
        s.render(size);
        standAtStart(p,s.journal.direction);
    }
    public static void history(ServerPlayerEntity p,boolean redo) {
        var s=owner(p);
        var src=redo?s.future:s.past;
        if(src.isEmpty())return;
        (redo?s.past:s.future).addLast(s.style);
        s.change(src.removeLast(),false);
    }
    public static void restore(ServerPlayerEntity p,Set<Part> parts) {
        var s=owner(p);
        if(!EDITABLE.containsAll(parts))throw new IllegalArgumentException("播放平台只读");
        var keys=new HashSet<Key>();
        for(var part:parts)keys.add(new Key(s.size,part));
        s.change(s.style.restore(keys),true);
    }
    public static void stretch(ServerPlayerEntity p,View expected,Set<Size> targets,Set<Part> parts,boolean protect) {
        var s=owner(p);
        if(!EDITABLE.containsAll(parts))throw new IllegalArgumentException("播放平台只读");
        if(expected!=view)throw new IllegalStateException("样板已变化，请重新预览");
        s.change(s.style.stretch(s.size,targets,parts,protect).result(),true);
    }
    private static boolean canEdit(View v,net.minecraft.entity.player.PlayerEntity player,BlockPos pos) {
        var cell=v.cells.get(pos);
        return v.owner.equals(player.getUuid()) && cell!=null && EDITABLE.contains(cell.key.part());
    }
    public static void finish(ServerPlayerEntity p,boolean save,boolean apply) throws IOException {
        var s=owner(p);
        if(save) {
            s.flushEdit();
            Personalization.save(p,s.style);
            if(apply)Personalization.use(p,s.style.id());
        }
        close(p,true);
    }
    private static void close(ServerPlayerEntity p,boolean discard) throws IOException {
        var s=session;
        if(s==null)return;
        s.flushEdit();
        if(discard || s.style.equals(s.findOriginal())) Files.deleteIfExists(draftPath(p));
        else StyleArchive.atomic(draftPath(p),StyleArchive.encode(s.style));
        if(p.getEntityWorld()==hub) p.teleport(hub,.5,65,.5,Set.of(),0,0,false);
        restoreInventory(p,s.journal);
        s.clearSigns();
        Map<BlockPos,BlockState> owned=new HashMap<>();
        s.cells.forEach((pos,cell)->owned.put(pos,cell.state(s.style)));
        owned.forEach((pos,state)->{
            if(hub.getBlockState(pos)==state)hub.setBlockState(pos,Blocks.AIR.getDefaultState(),Block.NOTIFY_LISTENERS);
        });
        Files.deleteIfExists(marker(hub));
        session=null;view=null;
        if(!Files.exists(draftPath(p)))Files.deleteIfExists(workRoot(hub).resolve(p.getUuid()+".id"));
    }
    static void leave(ServerPlayerEntity p) {
        if(editing(p)) try {close(p,false);}
        catch(Exception e){LOG.error("Could not close workshop",e);}
    }
    static void stop(MinecraftServer server){
        if(session!=null) {
            var p=server.getPlayerManager().getPlayer(session.journal.owner);
            if(p!=null)leave(p);
        }
        if(session!=null)session.clearSigns();
        clearPortal();
        hub=null;pending=null;view=null;session=null;recovering=null;
    }
    static void tick(MinecraftServer server) {
        int now=server.getTicks();
        try {
            if(hub!=server.getOverworld()) {
                hub=server.getOverworld();
                if(Files.isRegularFile(marker(hub))) {
                    var saved=JSON.fromJson(Files.readString(marker(hub)),Journal.class);
                    if(saved!=null && (saved.direction==3 || saved.direction==1 || Math.abs(saved.direction)==2)) {
                        pending=saved;cleanup(hub,saved);
                    }
                }
            }
            if(session==null) {
                if(now%2==0)portal(hub,now);
                if(now%20!=0)return;
                for(var p:hub.getPlayers()) {
                    if(!RhythmcMaker.inStyleHub(p) || !p.getInventory().getStack(8).isOf(RhythmcMaker.SETTINGS_ITEM))continue;
                    if(pending!=null && pending.owner.equals(p.getUuid())) {
                        restoreInventory(p,pending);Files.deleteIfExists(marker(hub));pending=null;
                    }
                    if(recovering==null && Files.isRegularFile(draftPath(p))) {
                        recoveryStyle=Files.readString(workRoot(hub).resolve(p.getUuid()+".id")).strip();
                        UUID.fromString(recoveryStyle);
                        recovering=p.getUuid();
                    }
                }
                return;
            }
            var p=server.getPlayerManager().getPlayer(session.journal.owner);
            if(p==null)return;
            if(p.getEntityWorld()!=hub){leave(p);return;}
            session.flushEdit();
            var inv=p.getInventory();
            boolean changed=false;
            for(int i=0;i<inv.size();i++)if(i!=8 && inv.getStack(i).isOf(RhythmcMaker.WORKSHOP_ITEM)) {
                inv.setStack(i,ItemStack.EMPTY);changed=true;
            }
            if(!inv.getStack(8).isOf(RhythmcMaker.WORKSHOP_ITEM)){
                inv.setStack(8,new ItemStack(RhythmcMaker.WORKSHOP_ITEM));changed=true;
            }
            if(changed)p.currentScreenHandler.sendContentUpdates();
            if(session.saveAt!=0 && now>=session.saveAt) {
                session.saveAt=now+100;
                StyleArchive.atomic(draftPath(p),StyleArchive.encode(session.style));
                session.saveAt=0;
            }
        }catch(Exception e){
            if(now%100==0) LOG.error("Cannot synchronize workshop",e);
        }
    }
    static void register(){
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
            if(session!=null && world==hub && entity instanceof net.minecraft.entity.ItemEntity item
                    && item.getStack().isOf(RhythmcMaker.WORKSHOP_ITEM)) item.discard();
        });
        UseBlockCallback.EVENT.register((p,w,h,hit)->{
            var v=view;
            if(v==null || w.getRegistryKey()!=net.minecraft.world.World.OVERWORLD)return ActionResult.PASS;
            var stack=p.getStackInHand(h);
            if(stack.isEmpty() && v.cells.containsKey(hit.getBlockPos()))return ActionResult.PASS;
            if(!(stack.getItem() instanceof BlockItem item) || !allowed(item.getBlock().getDefaultState()))
                return ActionResult.FAIL;
            var ctx=new ItemPlacementContext(p,h,stack,hit);
            var pos=ctx.getBlockPos();
            if(!canEdit(v,p,pos) || !w.getBlockState(pos).isAir())return ActionResult.FAIL;
            if(!w.isClient() && w==hub)session.watch(pos);
            return ActionResult.PASS;
        });
        UseItemCallback.EVENT.register((p,w,h)->view!=null && !p.getStackInHand(h).isEmpty() && w.getRegistryKey()==net.minecraft.world.World.OVERWORLD
                ? ActionResult.FAIL:ActionResult.PASS);
        AttackBlockCallback.EVENT.register((p,w,h,pos,side)->{
            var v=view;
            return v==null || w.getRegistryKey()!=net.minecraft.world.World.OVERWORLD || canEdit(v,p,pos)
                    ? ActionResult.PASS:ActionResult.FAIL;
        });
        PlayerBlockBreakEvents.BEFORE.register((w,p,pos,b,e)->{
            if(session==null || w!=hub)return true;
            if(!canEdit(view,p,pos))return false;
            session.watch(pos);
            return true;
        });
    }
}
