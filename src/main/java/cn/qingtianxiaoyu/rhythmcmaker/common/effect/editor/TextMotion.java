package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectGradient;
import com.google.gson.*;
import java.util.*;
import java.util.function.DoubleUnaryOperator;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames.*;

/** Non-destructive TextDisplay animation blocks. Only the compiled copy contains sampled keys. */
public final class TextMotion {
    private TextMotion() {}
    public enum Group { ENTER, LOOP, EXIT }
    public enum Preset {
        APPEAR("出现",0), FADE_IN("淡入",0), RISE_IN("上浮进入",1), DROP_IN("下落进入",1),
        SLIDE_IN("左侧滑入",1), SLIDE_IN_RIGHT("右侧滑入",1), ZOOM_IN("缩放进入",2.5),
        POP_IN("弹出",0), BOUNCE_IN("弹跳进入",0), SPIN_IN("旋转进入",180),
        SWIVEL_IN("翻转进入",90), STRETCH_IN("横向展开",0), TYPEWRITER("打字机",0),
        PULSE("脉冲",.15), BREATHE("呼吸",.08), SPIN("旋转",360), SWAY("摇摆",10), FLASH("闪烁",.8), BOB("浮动",.15),
        DISAPPEAR("消失",0), FADE_OUT("淡出",0), SINK_OUT("下沉离开",1), RISE_OUT("上浮离开",1),
        SLIDE_OUT("向左滑出",1), SLIDE_OUT_RIGHT("向右滑出",1), ZOOM_OUT("放大离开",2.5),
        SHRINK_OUT("缩小消失",0), SPIN_OUT("旋转离开",180), SWIVEL_OUT("翻转离开",90), STRETCH_OUT("横向收起",0);

        public final String label;
        public final double amount;
        Preset(String label,double amount){this.label=label;this.amount=amount;}
        public Group group(){
            return switch(this){
                case PULSE,BREATHE,SPIN,SWAY,FLASH,BOB -> Group.LOOP;
                case DISAPPEAR,FADE_OUT,SINK_OUT,RISE_OUT,SLIDE_OUT,SLIDE_OUT_RIGHT,ZOOM_OUT,
                        SHRINK_OUT,SPIN_OUT,SWIVEL_OUT,STRETCH_OUT -> Group.EXIT;
                default -> Group.ENTER;
            };
        }
        public String unit(){
            return switch(this){
                case SPIN_IN,SPIN_OUT,SWIVEL_IN,SWIVEL_OUT,SPIN,SWAY -> "度";
                case ZOOM_IN,ZOOM_OUT -> "倍";
                case PULSE,BREATHE,FLASH -> "比例";
                default -> "格";
            };
        }
        double duration(){
            return switch(this){
                case TYPEWRITER,BREATHE,BOB -> 2;
                case BOUNCE_IN,PULSE,SWAY,FLASH -> 1;
                case SPIN -> 4;
                default -> .5;
            };
        }
        public boolean easeable(){return group()!=Group.LOOP && this!=APPEAR && this!=DISAPPEAR && this!=TYPEWRITER;}
        public JsonObject create(double length){
            double duration=group()==Group.LOOP?length:Math.min(length,duration());
            var f=new JsonObject();
            f.addProperty("preset",name());
            f.addProperty("start",group()==Group.EXIT?length-duration:0);
            f.addProperty("end",group()==Group.EXIT?length:duration);
            f.addProperty("amount",amount);
            f.addProperty("period",group()==Group.LOOP?duration():1);
            f.addProperty("ease",switch(this){
                case POP_IN -> 23;
                case BOUNCE_IN -> 29;
                case SHRINK_OUT -> 22;
                default -> !easeable()?0:group()==Group.EXIT?7:8;
            });
            f.addProperty("enabled",true);
            return f;
        }
        String channel(){
            return switch(this){
                case RISE_IN,DROP_IN,SLIDE_IN,SLIDE_IN_RIGHT,SINK_OUT,RISE_OUT,SLIDE_OUT,SLIDE_OUT_RIGHT,BOB -> "position";
                case SPIN_IN,SPIN_OUT,SWIVEL_IN,SWIVEL_OUT,SPIN,SWAY -> "rotation";
                case TYPEWRITER -> "text";
                case APPEAR,DISAPPEAR,FADE_IN,FADE_OUT,FLASH -> "targetOpacity";
                default -> "scale";
            };
        }
        boolean affects(String ch){
            if(ch.equals(channel()))return true;
            if(ch.equals("scale"))return this==SPIN_IN||this==SPIN_OUT;
            return ch.equals("targetOpacity")&&group()!=Group.LOOP&&this!=TYPEWRITER&&this!=SHRINK_OUT;
        }
    }

    private record Block(Preset kind,double from,double to,double amount,double period,int ease) {
        Block(JsonObject f){
            this(Preset.valueOf(f.get("preset").getAsString()),number(f,"start",Double.NaN),
                    number(f,"end",Double.NaN),number(f,"amount",Double.NaN),
                    number(f,"period",Double.NaN),f.get("ease").getAsInt());
        }
        Block {
            if(!Double.isFinite(from)||!Double.isFinite(to)||to-from<=1e-9||!Double.isFinite(amount)
                    ||Math.abs(amount)>36000||!(period>=1d/64&&period<=1e6)||ease<0||ease>33)
                throw new IllegalArgumentException("文字动画范围、幅度、周期或缓动无效");
        }
        double factor(double at){
            if(kind.group()==Group.LOOP){
                double phase=(at-from)/period;
                double t=phase-Math.floor(phase);
                return switch(kind){
                    case FLASH -> 1-Math.clamp(amount,0,1)*(t<.8?officialEase(8,t/.8):1-officialEase(7,(t-.8)/.2));
                    case PULSE -> 1+amount*(t<.6?1-officialEase(8,t/.6):0);
                    case BREATHE -> 1+amount*(1-Math.cos(2*Math.PI*t))*.5;
                    case SPIN -> amount*phase;
                    default -> amount*Math.sin(2*Math.PI*t);
                };
            }
            double t=Math.clamp((at-from)/(to-from),0,1);
            return t==0||t==1?t:officialEase(ease,t);
        }
        void apply(String ch,double at,JsonArray values){
            boolean enter=kind.group()==Group.ENTER;
            double p=factor(at),offset=enter?1-p:p;
            int axis=switch(kind){
                case SLIDE_IN,SLIDE_IN_RIGHT,SLIDE_OUT,SLIDE_OUT_RIGHT,STRETCH_IN,STRETCH_OUT -> 0;
                case SWAY,SPIN,SPIN_IN,SPIN_OUT -> 2;
                default -> 1;
            };
            if(ch.equals("scale")){
                double mul=switch(kind){
                    case PULSE,BREATHE -> p;
                    case ZOOM_IN,ZOOM_OUT -> 1+(amount-1)*offset;
                    default -> 1-offset;
                };
                for(int i=0;i<3;i++)if(i==0||kind!=Preset.STRETCH_IN&&kind!=Preset.STRETCH_OUT)
                    values.set(i,new JsonPrimitive(Math.max(0,values.get(i).getAsDouble()*mul)));
            }else{
                double delta=switch(kind){
                    case SWAY,BOB,SPIN -> p;
                    case DROP_IN,SLIDE_IN_RIGHT,RISE_OUT,SLIDE_OUT_RIGHT,SPIN_OUT,SWIVEL_OUT -> amount*offset;
                    default -> -amount*offset;
                };
                if(ch.equals("rotation"))delta=Math.toRadians(delta);
                values.set(axis,new JsonPrimitive(values.get(axis).getAsDouble()+delta));
            }
        }
        double opacity(double at){
            return switch(kind){
                case APPEAR -> at<from?0:1;
                case DISAPPEAR -> at<to?1:0;
                case POP_IN,BOUNCE_IN -> Math.clamp((at-from)/(to-from)*(kind==Preset.POP_IN?2:4),0,1);
                case FLASH -> factor(at);
                default -> Math.clamp(kind.group()==Group.ENTER?factor(at):1-factor(at),0,1);
            };
        }
    }
    /** A read-only local sample for the picker, independent of the chart clock. */
    public record Preview(String text,double x,double y,double sx,double sy,double yaw,double roll,double alpha){}
    public static Preview preview(JsonObject settings,double phase,String text){
        var b=new Block(settings);
        boolean loop=b.kind.group()==Group.LOOP;
        double t=loop?phase:Math.clamp((phase-.10)/.68,-.1,1.1);
        double at=b.from+t*(loop?b.period:b.to-b.from);
        double[] pose={0,0,0,0,1,1};
        for(String ch:List.of("position","rotation","scale")){
            if(!b.kind.affects(ch))continue;
            var v=new JsonArray();
            for(int i=0;i<3;i++)v.add(ch.equals("scale")?1d:0d);
            b.apply(ch,at,v);
            int index=ch.equals("position")?0:ch.equals("rotation")?2:4;
            int axis=ch.equals("rotation")?1:0;
            pose[index]=v.get(axis).getAsDouble();
            pose[index+1]=v.get(axis+1).getAsDouble();
        }
        if(b.kind==Preset.TYPEWRITER)text=EffectGradient.prefix(text,b.factor(at));
        return new Preview(text,pose[0],pose[1],pose[4],pose[5],pose[2],pose[3],
                b.kind.affects("targetOpacity")?b.opacity(at):1);
    }

    public static void alignEdges(JsonObject d){
        if(!d.has("motions"))return;
        double length=EffectClips.span(d);
        for(var item:d.getAsJsonArray("motions")){
            var motion=item.getAsJsonObject();
            var group=Preset.valueOf(motion.get("preset").getAsString()).group();
            if(group==Group.LOOP)continue;
            double duration=Math.min(length,motion.get("end").getAsDouble()-motion.get("start").getAsDouble());
            motion.addProperty("start",group==Group.EXIT?length-duration:0);
            motion.addProperty("end",group==Group.EXIT?length:duration);
        }
    }

    public static void retime(JsonObject d,DoubleUnaryOperator map){
        if(!d.has("motions"))return;
        for(var item:d.getAsJsonArray("motions")){
            var f=item.getAsJsonObject();
            double a=number(f,"start",0),b=map.applyAsDouble(a);
            f.addProperty("start",b);
            f.addProperty("end",map.applyAsDouble(number(f,"end",0)));
            f.addProperty("period",Math.max(1d/64,map.applyAsDouble(a+number(f,"period",1))-b));
        }
    }

    /** Evaluate just the visible pose for the stage handles, without baking a whole clip per frame. */
    public static JsonArray pose(JsonObject d, String channel, double at) {
        var values = sample(d, channel, at, 0).getAsJsonArray();
        if (d.has("motions")) for (var item : d.getAsJsonArray("motions")) {
            var motion = item.getAsJsonObject();
            if (!motion.get("enabled").getAsBoolean()) continue;
            var block = new Block(motion);
            if (block.kind.affects(channel) && (block.kind.group() != Group.LOOP || at >= block.from && at < block.to))
                block.apply(channel, at, values);
        }
        return values;
    }

    static JsonObject bake(JsonObject d){
        var motions=d.getAsJsonArray("motions");
        if(!type(d).equals("TEXT_DISPLAY")||motions.size()>32)throw new IllegalArgumentException("每个文本展示实体最多添加 32 个动画");
        List<Block> blocks=new ArrayList<>();
        for(var item:motions){
            var f=item.getAsJsonObject();
            var b=new Block(f);
            if(f.get("enabled").getAsBoolean())blocks.add(b);
        }
        if(blocks.isEmpty())return d;
        var result=d.deepCopy();
        var props=result.getAsJsonObject("properties");
        var keys=result.getAsJsonArray("frames");
        result.addProperty("initialState",true);
        result.addProperty("degreeTransforms",true);
        double length=span(d);
        for(String ch:List.of("position","rotation","scale","targetOpacity","text")){
            var active=blocks.stream().filter(b->b.kind.affects(ch)).toList();
            if(active.isEmpty())continue;
            var times=new TreeSet<Double>();
            times.add(0d);
            for(var b:active){
                double a=Math.max(0,b.from),z=Math.min(length,b.to);
                if(a>=z)continue;
                double rate=b.kind.group()==Group.LOOP?Math.max(16,16/b.period):16;
                int n=Math.max(12,(int)Math.ceil(rate*(z-a)));
                if(n>8190)throw new IllegalArgumentException("动画采样过密，请缩短区间或增大周期");
                for(int i=0;i<=n;i++)times.add(i==n?z:a+(z-a)*i/n);
            }
            for(String list:List.of("frames","trimKeys"))if(result.has(list)){
                var iter=result.getAsJsonArray(list).iterator();
                while(iter.hasNext()){
                    var k=iter.next().getAsJsonObject();
                    if(!base(k.get("channel").getAsString()).equals(ch))continue;
                    double at=number(k,"at",0);
                    if(at>=0&&at<=length)times.add(at);
                    iter.remove();
                }
            }
            // Preserve interpolation outside the blocks, including trimmed and independent XYZ curves.
            if(!ch.equals("text")&&(d.has("trimKeys")||d.getAsJsonArray("frames").asList().stream().anyMatch(k->
                    base(k.getAsJsonObject().get("channel").getAsString()).equals(ch)))){
                if(length>512)throw new IllegalArgumentException("动画与关键帧组合过长，请分段");
                for(int i=1;i<=length*16;i++)times.add(i/16d);
            }
            if(times.size()>8192)throw new IllegalArgumentException("动画采样过密");
            JsonElement previous=null;
            for(double at:times){
                if(at>=length)continue;
                JsonElement value=sample(d,ch,at,0);
                double opacity=ch.equals("targetOpacity")?value.getAsDouble():0;
                for(var b:active){
                    if(b.kind.group()==Group.LOOP&&(at<b.from||at>=b.to))continue;
                    switch(ch){
                        case "targetOpacity" -> opacity*=b.opacity(at);
                        case "text" -> value=new JsonPrimitive(EffectGradient.prefix(value.getAsString(),b.factor(at)));
                        default -> b.apply(ch,at,value.getAsJsonArray());
                    }
                }
                if(ch.equals("targetOpacity"))value=new JsonPrimitive(Math.clamp(Math.round(opacity),0,255));
                if(at==0)assign(props,ch,value);
                else if(!value.equals(previous)){
                    var k=new JsonObject();
                    k.addProperty("channel",ch);k.addProperty("at",at);
                    k.addProperty("curve","step");k.add("value",value);
                    keys.add(k);
                }
                previous=value;
            }
        }
        return result;
    }
}
