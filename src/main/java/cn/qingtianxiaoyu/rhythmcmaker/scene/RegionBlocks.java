package cn.qingtianxiaoyu.rhythmcmaker.scene;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import net.minecraft.block.*;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import java.util.*;
import java.util.function.Consumer;
import static java.lang.Math.*;

public final class RegionBlocks {
    // Do not let water, gravity or redstone mutate the next section before it is validated.
    private static final int WRITE_FLAGS=Block.NOTIFY_LISTENERS|Block.FORCE_STATE_AND_SKIP_CALLBACKS_AND_DROPS;
    private static final BlockState AIR=Blocks.AIR.getDefaultState();
    private record History(SceneGrid before,SceneGrid after,Map<Integer,net.minecraft.nbt.NbtCompound> entities,String label,long date) {}
    public java.util.List<cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes.Row> rows(){
        var result=new ArrayList<cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes.Row>();
        for(var i=undo.descendingIterator();i.hasNext();){var e=i.next();result.add(new cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes.Row(e.label,e.date,e.before.size(),false));}
        for(var e:redo)result.add(new cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes.Row(e.label,e.date,e.before.size(),true));
        return List.copyOf(result);
    }
    private void remember(History entry){
        undo.push(entry);redo.clear();
        while(undo.size()>1 && (undo.size()>200 || undo.stream().mapToLong(item->(long)item.before.allocated()+item.after.allocated()).sum()>32_000_000L))undo.removeLast();
    }
    public void recordVanilla(ServerWorld world, Bounds b, Map<BlockPos,BlockState> original){
        if(busy()||original.isEmpty())return;
        SceneGrid before=null,after=null;
        var entities=new HashMap<Integer,net.minecraft.nbt.NbtCompound>();
        for(var e:original.entrySet()){
            var pos=e.getKey();var old=e.getValue();var next=world.getBlockState(pos);
            if(old==next||!inside(b,pos))continue;
            // Never reconstruct a container from its block type alone.
            if(old.hasBlockEntity()){resetHistory();return;}
            if(before==null){before=new SceneGrid(b);after=new SceneGrid(b);}
            int index=before.index(pos);before.set(index,old);after.set(index,next);
            if(next.hasBlockEntity()){
                var entity=world.getBlockEntity(pos);
                if(entity!=null)entities.put(index,entity.createNbt(world.getRegistryManager()));
            }
        }
        if(before!=null)remember(new History(before,after,entities,"场景方块",System.currentTimeMillis()));
    }
    private final Deque<History> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    public record Structure(Building card,List<String> palette,int[] cells) {}
    private Structure clipboard,preset;
    private SceneStructures library;
    private Job job;
    public Structure snapshot(String name){
        require(preset!=null && preset.card()!=null && name.equals(preset.card().id()),"建筑预设为空");
        return preset;
    }
    public void restore(String name,Structure data){
        require(data!=null && data.cells!=null && data.cells.length>0 && data.palette!=null && !data.palette.isEmpty(),"无效建筑预设");
        if(data.card==null)require(data.cells.length%4==0,"建筑坐标损坏");
        else{
            var b=data.card;
            require(name.equals(b.id()) && b.width()>0 && b.height()>0 && b.depth()>0
                    && Math.multiplyExact(Math.multiplyExact(b.width(),b.height()),b.depth())==data.cells.length,"无效建筑尺寸");
        }
        preset=data;
    }
    private static BlockState parse(String text){
        try{
            var state=net.minecraft.command.argument.BlockArgumentParser.block(Registries.BLOCK,text,false).blockState();
            require(!state.hasBlockEntity(),"预设包含方块实体");return state;
        }catch(com.mojang.brigadier.exceptions.CommandSyntaxException e){throw new IllegalArgumentException("无效建筑方块");}
    }
    private static BlockState block(String id){
        Identifier key=Identifier.tryParse(id);
        require(key!=null,"方块 ID 无效");
        var state=Registries.BLOCK.getOptionalValue(key).orElseThrow(()->new IllegalArgumentException("找不到方块")).getDefaultState();
        require(!state.hasBlockEntity(),"暂不支持带方块实体的方块");
        return state;
    }
    private static BlockPos pos(Point p){require(p!=null,"请指定目标位置");return new BlockPos(p.x(),p.y(),p.z());}
    private static boolean inside(Bounds b,BlockPos p){return b.inside(p.getX(),p.getY(),p.getZ());}
    public void resetHistory(){undo.clear();redo.clear();clipboard=preset=null;library=null;}
    public boolean busy(){return job!=null;}
    public String progress(){
        if(job==null)return "";
        if(job.reverting)return "正在撤回 · 剩余 "+job.written+" 格";
        if(job.catalog!=null)return "正在生成缩略图";
        if(job.build!=null)return "正在拼装原版结构";
        if(job.read<job.total)return "正在读取  "+job.read+" / "+job.total;
        if(!job.planned)return "正在检查目标方块";
        return "正在写入  "+job.written+" / "+job.f.changed;
    }
    public void requestCancel(Consumer<Feedback> done){
        if(job==null){var f=new Feedback();f.message="已取消区域操作";done.accept(f);return;}
        job.reverting=true;job.complete=done;job.f.message="已取消区域操作";
    }
    // Session teardown is the last chance to revert before the world is unloaded.
    public void cancel(){if(job!=null){while(!job.rollback(Long.MAX_VALUE)){}job=null;}}
    public void tick(){
        Job current=job;
        if(current==null)return;
        long deadline=System.nanoTime()+4_000_000;
        try{
            if(current.reverting){
                if(!current.rollback(deadline))return;
                job=null;current.f.samples.clear();current.complete.accept(current.f);
            }else if(current.advance(deadline)){
                job=null;current.finish();
            }
        }catch(RuntimeException error){
            job=current;
            current.reverting=true;current.f.message="区域操作已撤回 · "+error.getMessage();
        }
    }
    public void start(ServerWorld world,Bounds bounds,Settings s,boolean preview,Feedback f,Consumer<Feedback> done){
        require(job==null,"正在处理选区");
        s.check();
        job=new Job(world,bounds,s,preview,f,done);
    }
    // Follow the actual A -> B diagonal. Oversample the quadratic axis to keep adjacent voxels connected.
    private static Set<BlockPos> trace(BlockPos a,BlockPos b,boolean curve){
        int dx=b.getX()-a.getX(),dy=b.getY()-a.getY(),dz=b.getZ()-a.getZ();
        int length=max(abs(dx),max(abs(dy),abs(dz)));
        if(length==0)return Set.of(a);
        boolean bendY=curve && dy!=0 && (dx!=0 || dz!=0);
        boolean bendZ=curve && dy==0 && dx!=0 && dz!=0;
        int steps=length*(bendY || bendZ?2:1);
        var cells=new HashSet<BlockPos>();
        for(int i=0;i<=steps;i++){
            double t=(double)i/steps, eased=t*(2-t);
            cells.add(a.add((int)round(dx*t),(int)round(dy*(bendY?eased:t)),(int)round(dz*(bendZ?eased:t))));
        }
        return cells;
    }
    private final class Job {
        final ServerWorld world;
        final Bounds bounds;
        final Settings s;
        final boolean preview;
        final Feedback f;
        Consumer<Feedback> complete;
        SceneGrid before,desired;
        Map<Integer,net.minecraft.nbt.NbtCompound> entities=new HashMap<>();
        int x,y,z,w,h,d,total,read,written,next,last=-1;
        int minI,minJ,minK,scanWidth,scanHeight;
        boolean planned,reverting;
        BlockState fill,from;
        Set<BlockPos> path=Set.of();
        Structure clip;
        BlockState[] palette;
        int[] captured;
        BuildingThumbnail image;
        Map<BlockState,Integer> indices;
        SceneStructures.Catalog catalog;
        SceneStructures.Build build;
        Iterator<Map.Entry<BlockPos,BlockState>> pieces;
        BlockPos origin;
        Job(ServerWorld world,Bounds bounds,Settings s,boolean preview,Feedback f,Consumer<Feedback> done){
            this.world=world;this.bounds=bounds;this.s=s;this.preview=preview;this.f=f;complete=done;
            if(s.op==Op.UNDO || s.op==Op.REDO){
                var history=s.op==Op.UNDO?undo.peek():redo.peek();
                require(history!=null,"没有可撤销或恢复的操作");
                before=s.op==Op.UNDO?history.after:history.before;
                desired=s.op==Op.UNDO?history.before:history.after;
                entities=history.entities;f.changed=desired.size();planned=true;return;
            }
            if(s.op==Op.CATALOG || s.op==Op.STRUCTURE){
                if(library==null)library=new SceneStructures(world);
                if(s.op==Op.CATALOG){catalog=library.new Catalog(s);return;}
            }
            before=new SceneGrid(bounds);desired=new SceneGrid(bounds);
            if(s.op==Op.STRUCTURE || s.op==Op.PASTE || s.op==Op.LOAD){
                origin=pos(s.op==Op.PASTE?s.target:s.a);
                require(inside(bounds,origin),"请在搭建区域内设置 A 点");
                if(s.op==Op.STRUCTURE){build=library.build(s.structure);return;}
                clip=s.op==Op.LOAD?preset:clipboard;
                require(clip!=null,"暂无剪贴板或建筑预设");
                total=clip.card==null?clip.cells.length/4:clip.cells.length;
                palette=new BlockState[clip.palette.size()];
                return;
            }
            BlockPos a=pos(s.a),b=pos(s.b);
            boolean crop=s.skip && (s.op==Op.FILL || s.op==Op.REPLACE || s.op==Op.SHAPE && s.form<3);
            require(crop || inside(bounds,a) && inside(bounds,b),"A、B 点须在搭建区域内");
            x=min(a.getX(),b.getX());y=min(a.getY(),b.getY());z=min(a.getZ(),b.getZ());
            w=abs(a.getX()-b.getX())+1;h=abs(a.getY()-b.getY())+1;d=abs(a.getZ()-b.getZ())+1;
            minI=Math.max(0,bounds.min().x()-x);minJ=Math.max(0,bounds.min().y()-y);minK=Math.max(0,bounds.min().z()-z);
            scanWidth=Math.min(w,bounds.max().x()-x+1)-minI;
            scanHeight=Math.min(h,bounds.max().y()-y+1)-minJ;
            int scanDepth=Math.min(d,bounds.max().z()-z+1)-minK;
            require(scanWidth>0 && scanHeight>0 && scanDepth>0,"选区完全位于场景之外");
            total=Math.multiplyExact(Math.multiplyExact(scanWidth,scanHeight),scanDepth);
            if(crop)f.out=(int)Math.min(Integer.MAX_VALUE,(double)w*h*d-total);
            if(!preview && (s.op==Op.STORE || s.op==Op.COPY)){
                captured=new int[total];indices=new LinkedHashMap<>();image=new BuildingThumbnail(w,h,d);
            }
            if(s.op==Op.FILL || s.op==Op.REPLACE || s.op==Op.SHAPE)fill=block(s.block);
            if(s.op==Op.REPLACE)from=block(s.from);
            if(s.op==Op.SHAPE && (s.form==3 || s.form==4))path=trace(a,b,s.form==4);
        }
        void put(BlockPos p,BlockState state){
            if(!inside(bounds,p) || !world.isInBuildLimit(p) || !world.getWorldBorder().contains(p)){
                f.out++;f.mark(p.getX(),p.getY(),p.getZ(),-1);return;
            }
            desired.set(desired.index(p),state);
        }
        BlockState get(BlockPos p){
            require(inside(bounds,p) && world.isInBuildLimit(p) && world.getWorldBorder().contains(p),"超出场景边界");
            var state=world.getBlockState(p);
            require(!state.hasBlockEntity(),"目标含方块实体，已保护原数据");
            return state;
        }
        void scan(int index){
            if(pieces!=null){
                var e=pieces.next();put(origin.add(e.getKey()),e.getValue());f.selected++;f.nonAir++;return;
            }
            if(clip!=null){
                var b=clip.card;
                int[] a=clip.cells;
                int i=b==null?a[index*4]:index%b.width(),j=b==null?a[index*4+1]:index/b.width()%b.height(),
                    k=b==null?a[index*4+2]:index/b.width()/b.height();
                int key=b==null?a[index*4+3]:a[index];
                require(i>=0 && j>=0 && k>=0 && key>=0 && key<palette.length,"无效预设坐标或方块");
                if(palette[key]==null)palette[key]=parse(clip.palette.get(key));
                BlockState value=palette[key];
                f.selected++;
                if(!value.isAir())f.nonAir++;
                if(!value.isAir() || s.air)put(origin.add(i,j,k),value);
                return;
            }
            int i=minI+index%scanWidth,j=minJ+index/scanWidth%scanHeight,k=minK+index/scanWidth/scanHeight;
            var p=new BlockPos(x+i,y+j,z+k);
            var old=get(p);
            f.selected++;if(!old.isAir())f.nonAir++;
            int t=s.thickness;
            boolean ex=min(i,w-1-i)<t,ey=min(j,h-1-j)<t,ez=min(k,d-1-k)<t;
            switch(s.op){
                case SELECT -> {}
                case COPY,STORE -> {
                    if(captured!=null){
                        captured[index]=indices.computeIfAbsent(old,key->indices.size());
                        image.add(i,j,k,old);
                    }
                }
                case DUPLICATE -> {
                    if(!old.isAir() || s.air)put(p.add((int)s.dx,(int)s.dy,(int)s.dz),old);
                }
                case DELETE -> put(p,AIR);
                case REPLACE -> {if(old.isOf(from.getBlock()))put(p,fill);}
                case FILL -> {
                    if(switch(s.form){
                        case 1,2 -> ex||ey||ez;case 3 -> ex||ez;case 4 -> j<t;case 5 -> j>=h-t;
                        case 6 -> ex&&ey||ey&&ez||ex&&ez;case 7 -> old.isAir();default -> true;
                    })put(p,fill);
                    else if(s.form==1)put(p,AIR);
                }
                case SHAPE -> {
                    double a=(2.0*i+1-w)/w,b=(2.0*j+1-h)/h,c=(2.0*k+1-d)/d;
                    double rad=a*a+c*c;
                    if(switch(s.form){
                        case 0 -> rad+b*b<=1;case 1 -> rad<=1;
                        case 2 -> rad<=1 && rad>=pow(max(0,1-2.0*t/min(w,d)),2);
                        case 3,4 -> path.contains(p);
                        default -> false;
                    })put(p,fill);
                }
                case MOVE,MIRROR,FLIP,ROTATE -> {
                    int key=desired.index(p);if(!desired.keys.get(key))desired.set(key,AIR);
                    if(old.isAir()&&!s.air)return;
                    switch(s.op){
                        case MOVE -> put(p.add((int)s.dx,(int)s.dy,(int)s.dz),old);
                        case MIRROR -> put(new BlockPos(x+w-1-i,y+j,z+k),old.mirror(BlockMirror.FRONT_BACK));
                        case FLIP -> put(new BlockPos(x+i,y+j,z+d-1-k),old.mirror(BlockMirror.LEFT_RIGHT));
                        case ROTATE -> {
                            int u=i,v=k,depth=d,width=w;
                            for(int q=0;q<s.angle;q++){int tmp=u;u=depth-1-v;v=tmp;int swap=width;width=depth;depth=swap;}
                            put(new BlockPos(x+u,y+j,z+v),old.rotate(BlockRotation.values()[s.angle]));
                        }
                        default -> {}
                    }
                }
                default -> throw new IllegalArgumentException("不支持的场景操作");
            }
        }
        boolean matches(int key,BlockPos p,BlockState expected){
            if(!inside(bounds,p) || !world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || world.getBlockState(p)!=expected)return false;
            if(!expected.hasBlockEntity())return true;
            var entity=world.getBlockEntity(p);
            return entity!=null && entity.createNbt(world.getRegistryManager()).equals(entities.get(key));
        }
        boolean advance(long deadline){
            if(catalog!=null){
                while(!catalog.advance())if(System.nanoTime()>=deadline)return false;
                f.gallery=new Gallery(s.group,s.galleryPage,catalog.ids.size(),catalog.page);
                return true;
            }
            if(build!=null){
                while(!build.advance())if(System.nanoTime()>=deadline)return false;
                var m=build.model();
                origin=origin.add(-m.w()/2,0,-m.d()/2).subtract(m.min());
                pieces=m.cells().entrySet().iterator();total=m.cells().size();build=null;
            }
            int budget=8192;
            while(read<total && budget-->0 && System.nanoTime()<deadline)scan(read++);
            if(read<total)return false;
            if(!planned){
                for(int k;(k=desired.keys.nextSetBit(next))>=0;){
                    if(budget--<=0 || System.nanoTime()>=deadline)return false;
                    var p=desired.position(k);
                    var old=get(p);
                    if(old!=desired.get(k)){
                        before.set(k,old);
                        int count=++f.changed;
                        if(count<=512)f.mark(p.getX(),p.getY(),p.getZ(),5);
                        else{
                            int pick=(int)Math.floorMod(0x9e3779b97f4a7c15L*count,count);
                            if(pick<512)f.samples.set(pick,new Sample(p.getX(),p.getY(),p.getZ(),5));
                        }
                    }else desired.remove(k);
                    next=k+1;
                }
                next=0;planned=true;
            }
            if(preview)return true;
            require(f.out==0 || s.skip && switch(s.op){
                case FILL,REPLACE,SHAPE,PASTE,LOAD,STRUCTURE,DUPLICATE -> true;
                default -> false;
            },"越界 "+f.out+" 格，未修改场景");
            if(s.op==Op.DUPLICATE || s.op==Op.MOVE)require(f.changed>0,"目标没有变化");
            // A single history spans every section. Never continue into the next 65,536-cell batch this tick.
            int limit=Math.min(1024,65536-(written&65535));
            for(int i=0;i<limit && written<f.changed && System.nanoTime()<deadline;i++){
                int k=desired.keys.nextSetBit(next);
                var p=desired.position(k);
                if(!matches(k,p,before.get(k)))throw new IllegalArgumentException("方块已变化，请重新预览 · "+p.toShortString());
                var state=desired.get(k);
                require(world.setBlockState(p,state,WRITE_FLAGS),"方块写入失败");
                written++;last=k;next=k+1;
                if(state.hasBlockEntity()){
                    var entity=world.getBlockEntity(p);
                    if(entity!=null)entities.put(k,entity.createNbt(world.getRegistryManager()));
                }
            }
            return written==f.changed;
        }
        boolean rollback(long deadline){
            for(int i=0;i<1024 && written>0 && System.nanoTime()<deadline;i++){
                int k=last;
                BlockPos p=desired.position(k);
                if(matches(k,p,desired.get(k)))world.setBlockState(p,before.get(k),WRITE_FLAGS);
                written--;last=desired.keys.previousSetBit(k-1);
            }
            return written==0;
        }
        void finish(){
            if(catalog!=null){complete.accept(f);return;}
            if(!preview){
                if(captured!=null){
                    if(s.op==Op.STORE)require(f.nonAir>0,"选区内没有建筑，未覆盖预设");
                    var data=new Structure(image.image(s.name,s.name),
                            indices.keySet().stream().map(net.minecraft.command.argument.BlockArgumentParser::stringifyBlockState).toList(),captured);
                    if(s.op==Op.COPY)clipboard=data;else preset=data;
                }
                if(f.changed>0){
                    if(s.op==Op.UNDO)redo.push(undo.pop());
                    else if(s.op==Op.REDO)undo.push(redo.pop());
                    else {
                        remember(new History(before,desired,entities,s.op.label,System.currentTimeMillis()));
                    }
                }
                f.applied=true;
            }
            String label=s.op==Op.FLIP?"前后镜像":s.op.label;
            f.message=(preview?"预览":label+"完成")+" · "+(s.op==Op.SELECT?"总计 "+f.selected+" 格 · 非空气 "+f.nonAir:
                    (preview?"将修改 ":"修改 ")+f.changed+" 格")+(f.out>0?" · 越界 "+f.out:"");
            complete.accept(f);
        }
    }
}
