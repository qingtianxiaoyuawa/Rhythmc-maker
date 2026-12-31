package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import com.google.gson.Gson;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.*;

public final class RegionTool {
    private RegionTool() {}
    public static final Gson JSON = new Gson();
    public enum Op {
        CANCEL("取消操作"), INFO("选区信息"), SELECT("多选"), COPY("复制"), DUPLICATE("复制粘贴"), PASTE("粘贴"), DELETE("删除"),
        MOVE("移动"), MIRROR("左右镜像"), FLIP("上下镜像"), SWAP("XY 互换"), REVERSE("时间反转"),
        SCALE("时间拉伸"), SNAP("拍点吸附"), TYPE("修改音符类型"), ATTR("音符属性"),
        @Deprecated STACK("已停用"), CURVE("曲线插值"), GENERATE("生成音符"), REGENERATE("重新生成"),
        FILL("填充"), REPLACE("替换"), ROTATE("旋转"), SHAPE("几何生成"), UNDO("撤销"), REDO("恢复"),
        CONFIG("音符配置生成"), RANDOM("随机生成"), CAPTURE("读取当前选区"),
        STORE("保存选区预设"), LOAD("预设生成"), STRUCTURE("结构生成"), CATALOG("浏览建筑");
        public final String label;
        Op(String label) { this.label = label; }
    }
    public enum Pattern {
        RUN("连续音符"), GAP("间隔音符"), DOUBLE("双押"), TRIPLE("三押"), DOWN("正拍"), UP("反拍"), TRIPLETS("三连音"),
        LR("左右交替"), LC("左中交替"), CR("中右交替"), CHORD("双押交替"), VERTICAL("上下交替"),
        DIAGONAL("对角交替"), PAIRS("两次一换"), CENTER("中心交替"), RIGHT("向右阶梯"), LEFT("向左阶梯"),
        RETURN("往返阶梯"), SPREAD("中心展开"), TL("TAP 与 LOOK 交替"), TD("TAP 与 DODGE 交替"),
        END_LOOK("连续 TAP 后接 LOOK"), PERIOD_DODGE("周期 DODGE"), HOLD("连续 HOLD"), ALTERNATE("左右交替 HOLD"),
        TWIN("双 HOLD"), HOLD_TAP("HOLD 与 TAP"), HOLD_LOOK("HOLD 与 LOOK"), CROSS("交错 HOLD"), CUSTOM("自定义排列");
        public final String label;
        Pattern(String label) { this.label = label; }
        public boolean fixedRhythm(){return this==DOWN || this==UP || this==TRIPLETS;}
        public boolean holdPairs(){
            return switch(this){case HOLD,ALTERNATE,TWIN,HOLD_TAP,HOLD_LOOK,CROSS -> true;default -> false;};
        }
        public boolean fixedType(){
            return holdPairs() || switch(this){case TL,TD,END_LOOK,PERIOD_DODGE,CUSTOM -> true;default -> false;};
        }
        public boolean usesEvery(){
            return switch(this){case LR,LC,CR,CHORD,VERTICAL,DIAGONAL,CENTER,SPREAD,TL,TD,END_LOOK,PERIOD_DODGE,ALTERNATE -> true;default -> false;};
        }
    }
    public enum Curve {
        LINE("直线"), STAIRS("阶梯"), SINE("正弦波 Sine"), COS("余弦波 Cosine"), TRI("三角波"), SAW("锯齿波"),
        SQUARE("方波"), BOUNCE("弹跳"), PARABOLA("抛物线"), CIRCLE("圆"), ELLIPSE("椭圆"), SPIRAL("螺旋"),
        EIGHT("8 字"), HEART("心形"), ROSE("玫瑰线"), BEZIER("三次贝塞尔"), TAN("正切 Tangent");
        public final String label;
        Curve(String label) { this.label=label; }
        public boolean centered(){
            return switch(this){case CIRCLE,ELLIPSE,SPIRAL,EIGHT,HEART,ROSE -> true;default -> false;};
        }
        public boolean wave(){
            return switch(this){case SINE,COS,TRI,SAW,SQUARE,TAN -> true;default -> false;};
        }
        public boolean periodic(){return centered() || wave() || this==BOUNCE;}
    }
    public record Point(int x,int y,int z) {}
    public record Bounds(Point min,Point max,int divisions,double limit,int track,String scope) {
        public boolean inside(double x,double y,double z) {
            return x>=min.x && x<=max.x && y>=min.y && y<=max.y && z>=min.z && z<=max.z;
        }
        public double beat(double z) { return (-3-z)/divisions; }
        public boolean valid(Point p) {
            return p!=null && inside(p.x,p.y,p.z) && (divisions==0 || beat(p.z)<=limit);
        }
    }
    public enum Noise { WHITE, PERLIN, BLUE }
    public record Tone(double x,double y,double beat,int type,int group,cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole role,
                       double sx,double sy,double sz,double rx,double ry,double rz,boolean disabled,double delay) {}
    public record Phrase(int version,String name,double duration,double interval,List<Tone> notes) {
        public Phrase {
            require(notes!=null && !notes.isEmpty() && notes.size()<=4096,"配置须包含 1–4096 个音符");
            notes=List.copyOf(notes);
        }
        public Phrase named(String title){return new Phrase(version,title,duration,interval,notes);}
    }
    public static boolean generation(Op op){return op==Op.CONFIG || op==Op.RANDOM || op==Op.CURVE;}
    // Payloads retain the existing protocol identifiers and string limits. One bounded stream per player.
    public static final class Parts {
        private static final int LIMIT=2_000_000;
        private long serial;
        private StringBuilder text;
        public static void send(String json,int size,java.util.function.Consumer<String> output){
            require(json.length()<=LIMIT,"配置过大");
            if(json.length()<=size){output.accept(json);return;}
            int from=0;
            while(from<json.length()){
                int to=Math.min(json.length(),from+size-1);
                if(Character.isHighSurrogate(json.charAt(to-1)))to--;
                output.accept((from==0?"[":to==json.length()?"]":"+")+json.substring(from,to));
                from=to;
            }
        }
        public String read(long id,String part){
            require(!part.isEmpty(),"配置内容为空");
            char flag=part.charAt(0);
            if(flag=='{'){text=null;return part;}
            if(flag=='['){serial=id;text=new StringBuilder();}
            require((flag=='[' || flag=='+' || flag==']') && text!=null && id==serial && text.length()+part.length()-1<=LIMIT,"配置分段无效");
            text.append(part,1,part.length());
            if(flag!=']')return null;
            var json=text.toString();text=null;return json;
        }
    }
    public record Building(String id,String title,int width,int height,int depth,String mesh) {}
    public static int galleryBatch(String group){return group.isEmpty()?1:2;}
    private static final java.util.regex.Pattern OLD_BUILDING=java.util.regex.Pattern.compile(
            "旧建筑 [a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    public static String buildingLabel(String name){
        return name.length()==40 && OLD_BUILDING.matcher(name).matches()
                ?"建筑 "+name.substring(4,10).toUpperCase(java.util.Locale.ROOT):name;
    }
    public record Gallery(String group,int page,int count,List<Building> entries) {}
    public static class Settings {
        public String structure="village_plains", group="", filter="";
        public int galleryPage;
        public Op op=Op.GENERATE;
        public Pattern pattern=Pattern.LR;
        public Curve curve=Curve.LINE;
        public Point a,b,target;
        public int range=3, mask=15, type, division=16, every=1, form, angle=1, thickness=1;
        public double dx,dy,dz,shift,length=4,hold=1,amplitude=1,period=4,scale=1,delay;
        public double start=-1,end=-1, low=-1,high=1,y,centerX,centerY=1;
        public boolean auto=true,skip,alternate,reverse,air,disable,absolute,moveAbsolute,expand,curveMode;
        // Source compatibility for legacy Java callers only. Never accepted over the wire.
        @Deprecated public transient boolean selected,span;
        @Deprecated public transient double step;
        public Phrase phrase;
        public double interval=.25, maxHold=2;
        public boolean replace, variableHold;
        @Deprecated public transient boolean multi; // Old in-process generators used a shared chord gate.
        public int minCount=1,maxCount=3;
        public long deleteRevision=-1;
        public int chance=100, simultaneous=1, strength=65;
        public long seed, excluded;
        public Noise noise=Noise.WHITE;
        public int attributes;
        public double[] scales={1,1,1}, rotations={0,0,0};
        public String block="minecraft:white_concrete", from="minecraft:stone", name="我的预设", custom="100001010100";
        public int easingX,easingY;
        public Settings copy(){return JSON.fromJson(JSON.toJson(this),Settings.class);}
        public void check() {
            require(structure!=null && group!=null && filter!=null && structure.length()<=256 && group.length()<=128
                    && filter.length()<=128 && galleryPage>=0 && galleryPage<1000000,"无效图库请求");
            require(interval>=1.0/4096 && interval<=100000 && maxHold>0 && maxHold<=100000,"请检查音符间隔和拍长");
            require(noise!=null && chance>=0 && chance<=100 && strength>=0 && strength<=100
                    && (simultaneous==-1 || simultaneous>=1 && simultaneous<=54)
                    && minCount>=1 && minCount<=maxCount && maxCount<=54,"随机生成参数无效");
            require(op!=null && pattern!=null && curve!=null && range>=0 && range<=3 && type>=0 && type<=3
                && division>0 && division<=192 && every>0 && every<=128
                && form>=0 && form<=(op==Op.SHAPE?4:7) && thickness>=1 && thickness<=128 && angle>=1 && angle<=3,"参数无效");
            for(double v:new double[]{dx,dy,dz,shift,length,hold,amplitude,period,scale,delay,start,end,low,high,y,centerX,centerY})
                require(Double.isFinite(v) && Math.abs(v)<=1_000_000,"数值超出范围");
            require(length>0 && hold>0 && period>0 && scale>0 && scale<=16 && delay>=0,"请检查时长或缩放");
            require(scales!=null && rotations!=null && scales.length==3 && rotations.length==3 && (attributes & ~255)==0,"属性参数无效");
            for(int i=0;i<3;i++)require(scales[i]>=.1 && scales[i]<=3 && Math.abs(rotations[i])<=180,"缩放须为 0.1–3，旋转须为 ±180° 以内");
            for(Point p:new Point[]{a,b,target}) if(p!=null)
                require(Math.abs((long)p.x)<=30000000 && Math.abs((long)p.z)<=30000000 && Math.abs((long)p.y)<=4096,"坐标无效");
            if(op==Op.STORE || op==Op.LOAD)require(name!=null && name.length()<=64 && !name.isBlank(),"请填写预设名称");
            if(pattern==Pattern.CUSTOM && (op==Op.GENERATE || op==Op.REGENERATE && !curveMode))require(custom!=null && custom.matches("[0-4]{3,384}") && custom.length()%3==0,"每行须为三个 0–4 的数字");
        }
    }
    public static void require(boolean ok,String message){if(!ok)throw new IllegalArgumentException(message);}
    public record Sample(double x,double y,double z,int kind) {}
    public static final class Feedback {
        public Bounds bounds;
        public Gallery gallery;
        public String message="";
        public int selected,changed,out,clash,nonAir,replaced,skipped;
        public int disabled;
        public long deleteRevision=-1;
        public Phrase phrase;
        public boolean applied,progress;
        public List<Sample> samples=new ArrayList<>();
        public void mark(double x,double y,double z,int kind) {
            if(samples.size()<512 || kind<0 && samples.size()<640)samples.add(new Sample(x,y,z,kind));
        }
    }
    public record Command(long serial,String scope,boolean preview,String json) implements CustomPayload {
        public static final Id<Command> ID=new Id<>(Identifier.of("rhythmc_maker","region_edit"));
        public static final PacketCodec<RegistryByteBuf,Command> CODEC=PacketCodec.of((v,b)->{
            b.writeLong(v.serial);b.writeString(v.scope,256);b.writeBoolean(v.preview);b.writeString(v.json,8192);
        },b->new Command(b.readLong(),b.readString(256),b.readBoolean(),b.readString(8192)));
        @Override public Id<Command> getId(){return ID;}
    }
    public record Reply(long serial,String json) implements CustomPayload {
        public static final Id<Reply> ID=new Id<>(Identifier.of("rhythmc_maker","region_result"));
        public static final PacketCodec<RegistryByteBuf,Reply> CODEC=PacketCodec.of((v,b)->{
            b.writeLong(v.serial);b.writeString(v.json,100000);
        },b->new Reply(b.readLong(),b.readString(100000)));
        @Override public Id<Reply> getId(){return ID;}
    }
}
