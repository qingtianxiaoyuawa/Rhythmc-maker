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
    public record Change(BlockPos pos,BlockState before,BlockState after) {}
    private record Clip(Map<BlockPos,BlockState> data) {}
    private static final BlockState AIR=Blocks.AIR.getDefaultState();
    private final Deque<List<Change>> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private Clip clipboard;
    private final Map<String,Clip> presets=new HashMap<>();
    private Job job;
    public record Structure(List<String> palette,int[] cells) {}
    public Structure snapshot(String name){
        Clip clip=presets.get(name);require(clip!=null && !clip.data.isEmpty(),"建筑预设为空");
        Map<BlockState,Integer> indices=new LinkedHashMap<>();
        int[] cells=new int[clip.data.size()*4];int i=0;
        for(var e:clip.data.entrySet()){
            var p=e.getKey();cells[i++]=p.getX();cells[i++]=p.getY();cells[i++]=p.getZ();
            cells[i++]=indices.computeIfAbsent(e.getValue(),k->indices.size());
        }
        return new Structure(indices.keySet().stream().map(net.minecraft.command.argument.BlockArgumentParser::stringifyBlockState).toList(),cells);
    }
    public void restore(String name,Structure data){
        require(data.cells.length>0 && data.cells.length<=4*65536 && data.cells.length%4==0 && data.palette.size()<=65536,"无效建筑预设");
        var states=new ArrayList<BlockState>();
        for(String text:data.palette){
            try{
                var state=net.minecraft.command.argument.BlockArgumentParser.block(Registries.BLOCK,text,false).blockState();
                require(!state.hasBlockEntity(),"无法放置方块实体");states.add(state);
            }catch(com.mojang.brigadier.exceptions.CommandSyntaxException e){throw new IllegalArgumentException("无效建筑方块");}
        }
        var map=new LinkedHashMap<BlockPos,BlockState>();int[] a=data.cells;
        for(int i=0;i<a.length;i+=4){
            for(int j=0;j<3;j++)require(a[i+j]>=0 && a[i+j]<=65535,"建筑坐标无效");
            map.put(new BlockPos(a[i],a[i+1],a[i+2]),states.get(a[i+3]));
        }
        presets.clear();presets.put(name,new Clip(map));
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
    public void resetHistory(){undo.clear();redo.clear();clipboard=null;}
    public boolean busy(){return job!=null;}
    public String progress(){
        if(job==null)return "";
        if(!job.planned)return "正在读取选区  "+job.read+" / "+job.total;
        return "正在写入方块  "+job.written+" / "+job.changes.size();
    }
    public void cancel(){if(job!=null){job.rollback();job=null;}}
    public void tick(){
        if(job==null)return;
        Job current=job;
        try{
            if(!current.advance())return;
            job=null;current.finish();
        }catch(RuntimeException error){
            job=null;current.rollback();current.f.message="区域操作已撤回 · "+error.getMessage();current.complete.accept(current.f);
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
        final Consumer<Feedback> complete;
        final Map<BlockPos,BlockState> source=new LinkedHashMap<>(),desired=new LinkedHashMap<>();
        final List<Change> changes=new ArrayList<>();
        int x,y,z,w,h,d,total,read,written;
        boolean planned;
        BlockState fill,from;
        Set<BlockPos> path=Set.of();
        Job(ServerWorld world,Bounds bounds,Settings s,boolean preview,Feedback f,Consumer<Feedback> done){
            this.world=world;this.bounds=bounds;this.s=s;this.preview=preview;this.f=f;complete=done;
            if(s.op==Op.UNDO || s.op==Op.REDO){
                var list=s.op==Op.UNDO?undo.peek():redo.peek();
                require(list!=null,"没有可撤销或恢复的操作");
                for(var c:list) changes.add(s.op==Op.UNDO?new Change(c.pos,c.after,c.before):c);
                planned=true;return;
            }
            if(s.op==Op.PASTE || s.op==Op.LOAD){
                Clip clip=s.op==Op.LOAD?presets.get(s.name):clipboard;require(clip!=null,"暂无剪贴板或建筑预设");
                BlockPos target=pos(s.target);
                clip.data.forEach((p,state)->{if(!state.isAir()||s.air)put(target.add(p),state);});
                return;
            }
            BlockPos a=pos(s.a),b=pos(s.b);
            x=min(a.getX(),b.getX());y=min(a.getY(),b.getY());z=min(a.getZ(),b.getZ());
            w=abs(a.getX()-b.getX())+1;h=abs(a.getY()-b.getY())+1;d=abs(a.getZ()-b.getZ())+1;
            require((long)w*h*d*(s.op==Op.STACK?s.count:1)<=65536,"单次最多处理 65536 格，请缩小选区或减少份数");
            total=w*h*d;
            if(s.op==Op.FILL || s.op==Op.REPLACE || s.op==Op.SHAPE)fill=block(s.block);
            if(s.op==Op.REPLACE)from=block(s.from);
            if(s.op==Op.SHAPE && (s.form==3 || s.form==4))path=trace(a,b,s.form==4);
        }
        void put(BlockPos p,BlockState state){
            if(!inside(bounds,p)){f.out++;f.mark(p.getX(),p.getY(),p.getZ(),-1);return;}
            desired.put(p,state);
        }
        BlockState get(BlockPos p){
            require(inside(bounds,p) && world.isInBuildLimit(p) && world.getWorldBorder().contains(p),"超出场景边界");
            require(world.isChunkLoaded(p),"目标区块未加载，请靠近后重试");
            BlockState state=world.getBlockState(p);
            require(!state.hasBlockEntity(),"选区涉及方块实体，已保护原数据");
            return state;
        }
        void scan(int index){
            int i=index%w,j=index/w%h,k=index/w/h;
            var p=new BlockPos(x+i,y+j,z+k);
            if(!inside(bounds,p)){f.out++;f.mark(p.getX(),p.getY(),p.getZ(),-1);return;}
            var old=get(p);
            f.selected++;if(!old.isAir())f.nonAir++;
            int t=s.thickness;
            boolean ex=min(i,w-1-i)<t,ey=min(j,h-1-j)<t,ez=min(k,d-1-k)<t;
            switch(s.op){
                case SELECT -> {}
                case COPY,CUT,STORE -> {
                    source.put(new BlockPos(i,j,k),old);
                    if(s.op==Op.CUT)put(p,AIR);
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
                case MOVE,MIRROR,FLIP,ROTATE,STACK -> {
                    if(s.op!=Op.STACK)desired.putIfAbsent(p,AIR);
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
                        case STACK -> {
                            for(int n=1;n<=s.count;n++){
                                boolean mirror=s.alternate && n%2==1;
                                put(p.add((int)s.dx*n+(mirror?w-1-2*i:0),(int)s.dy*n,(int)s.dz*n),mirror?old.mirror(BlockMirror.FRONT_BACK):old);
                            }
                        }
                        default -> {}
                    }
                }
                default -> throw new IllegalArgumentException("不支持的场景操作");
            }
        }
        Iterator<Map.Entry<BlockPos,BlockState>> targets;
        boolean advance(){
            int budget=2048;
            while(read<total && budget-->0)scan(read++);
            if(read<total)return false;
            if(!planned){
                if(targets==null)targets=desired.entrySet().iterator();
                while(targets.hasNext() && budget-->0){
                    var e=targets.next();var p=e.getKey();var old=get(p);
                    if(old!=e.getValue()){
                        changes.add(new Change(p,old,e.getValue()));
                        f.mark(p.getX(),p.getY(),p.getZ(),5);
                    }
                }
                if(targets.hasNext())return false;
                planned=true;
            }
            f.changed=changes.size();
            if(preview)return true;
            require(f.out==0 || s.skip && switch(s.op){
                case FILL,REPLACE,SHAPE,PASTE,LOAD,STACK -> true;
                default -> false;
            },
                    "越界 "+f.out+" 格，未修改场景");
            if(s.op==Op.COPY || s.op==Op.STORE || s.op==Op.CUT)require(!source.isEmpty(),"选区为空");
            for(int i=0;i<512 && written<changes.size();i++){
                var c=changes.get(written);
                require(get(c.pos)==c.before,"方块已变化，请重新预览");
                require(world.setBlockState(c.pos,c.after,Block.NOTIFY_LISTENERS|Block.FORCE_STATE),"方块写入失败");written++;
            }
            return written==changes.size();
        }
        void rollback(){
            while(written>0){
                Change c=changes.get(--written);
                if(inside(bounds,c.pos)&&world.getBlockState(c.pos)==c.after)world.setBlockState(c.pos,c.before,Block.NOTIFY_LISTENERS|Block.FORCE_STATE);
            }
        }
        void finish(){
            if(!preview){
                if(s.op==Op.COPY || s.op==Op.CUT)clipboard=new Clip(source);
                if(s.op==Op.STORE){require(!source.isEmpty(),"选区为空");presets.clear();presets.put(s.name,new Clip(source));}
                if(!changes.isEmpty()){
                    if(s.op==Op.UNDO)redo.push(undo.pop());
                    else if(s.op==Op.REDO)undo.push(redo.pop());
                    else {
                        undo.push(changes);redo.clear();
                        while(undo.size()>20 || undo.stream().mapToInt(List::size).sum()>262144)undo.removeLast();
                    }
                }
                f.applied=true;
            }
            f.message=(preview?"预览":(s.op==Op.FLIP?"前后镜像":s.op.label)+"完成")+" · "+f.selected+" 格 · 非空气 "+f.nonAir+" · 修改 "+f.changed+" · 越界 "+f.out;
            complete.accept(f);
        }
    }
}
