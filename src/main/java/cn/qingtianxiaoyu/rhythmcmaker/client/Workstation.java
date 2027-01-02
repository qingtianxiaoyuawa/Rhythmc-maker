package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;

/** One local workspace per active song. The server merges only the authoring data. */
public final class Workstation {
    private Workstation(){}
    private static String chartId;
    private static Authoring draft;
    private static boolean repeat;
    private static double[] selected;
    static int testMark=-1;
    static long generation;
    public static ChartManifest chart(){return ClientChartAccess.activeChart();}
    public static void reset(){
        EditSessions.clear();chartId=null;draft=null;selected=null;repeat=false;testMark=-1;generation++;
    }
    public static Authoring data(ChartManifest c){
        if(draft==null||!Objects.equals(c.id,chartId)){
            reset();chartId=c.id;draft=Authoring.copy(c.authoring);
        }
        return draft;
    }
    static void startMoved(ChartManifest c){
        if(data(c).in==null&&draft.valid(c))return;
        draft.in=null;if(!draft.valid(c)){draft.out=null;repeat=false;}
        save(c);
    }
    static void save(ChartManifest c){
        var d=Authoring.copy(data(c));c.authoring=d;
        RhythmcMakerClient.updateRegion();
        if(chart()!=null&&Objects.equals(chart().id,c.id))chart().authoring=d;
        var mc=MinecraftClient.getInstance();var server=mc.getServer();
        if(server==null||mc.player==null)return;
        var owner=mc.player.getUuid();String id=c.id;long request=++generation;
        server.execute(()->{
            try{RhythmcMaker.updateAuthoring(server,owner,id,d);}
            catch(Exception ex){mc.execute(()->{
                if(generation==request)toast("书签或区间尚未保存","请等待谱面就绪后重试");
            });}
        });
    }
    public static boolean looping(ChartManifest c){
        return c!=null&&repeat&&Objects.equals(c.id,chartId)&&draft!=null&&draft.valid(c);
    }
    public static void enable(ChartManifest c,boolean on){
        var d=data(c);
        if(on&&!d.valid(c)) {toast("区间过短","请将出点移到入点之后");return;}
        repeat=on;RhythmcMakerClient.updateRegion();
        toast(on?"循环播放已开启":"循环播放已关闭",on?rangeName(d.start(c),d.end(c)):"按 L 重新开启");
    }
    static void toast(String title,String detail){
        var hud=HudEventOverlay.getInstance();
        if(RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen))
            hud.editorNotice(title,detail);
        else hud.showToast(title,detail);
    }
    public static String number(double beat){
        return String.format(Locale.ROOT,"%.3f",beat).replaceFirst("\\.?0+$","");
    }
    static String rangeName(double a,double b){return number(a+1)+" – "+number(b+1)+" Beat";}
    public static String clock(double t){
        long ms=Math.round(Math.max(t,0)*1000);
        return String.format(Locale.ROOT,"%02d:%02d.%03d",ms/60000,ms/1000%60,ms%1000);
    }
    public static double playerBeat(ChartManifest c){
        var p=MinecraftClient.getInstance().player;
        if(p==null||Math.abs(p.getX())>45)return c.playbackStart(c.selectedStartBeat);
        return Authoring.finite(PlaybackCoordinates.editorBeatAtBlockZ(c,p.getBlockZ()),Authoring.last(c));
    }
    public static void select(ChartManifest c,double lo,double hi){
        if(c==null)return;data(c);
        selected=new double[]{lo,Math.max(lo+1./Math.max(1,c.divisionsPerBeat),hi)};
    }
    static double[] selection(ChartManifest c){
        data(c);var s=RegionClient.s;var b=RegionClient.bounds;
        if(s!=null&&!RegionClient.scene&&b!=null&&s.a!=null&&s.b!=null){
            double a=b.beat(s.a.z()),z=b.beat(s.b.z());
            return new double[]{Math.min(a,z),Math.max(a,z)+1./Math.max(1,c.divisionsPerBeat)};
        }
        return selected;
    }
    public static void setRange(ChartManifest c,double a,double b){
        if(c==null)return;
        data(c).range(c,a,b);save(c);
        toast("已设置播放区间",rangeName(draft.start(c),draft.end(c)));
    }
    public static void mark(ChartManifest c,double beat){
        var d=data(c);double at=Authoring.finite(beat,Authoring.last(c));
        var mark=new Authoring.Mark(null,"书签 "+(d.marks.size()+1),"",1,0xffede7de,false,at,at);
        d.marks.add(mark);save(c);toast("已创建书签",mark.name()+" · "+number(at+1)+" Beat");
    }
    public static double jump(ChartManifest c,double beat,boolean next){
        double best=next?Double.POSITIVE_INFINITY:Double.NEGATIVE_INFINITY;
        for(var m:data(c).marks){
            double b=m.start(c);
            if(next?b>beat+.0001&&b<best:b<beat-.0001&&b>best)best=b;
        }
        return Double.isFinite(best)?best:beat;
    }
    public static boolean key(KeyInput input,ChartManifest c,double beat,java.util.function.DoubleConsumer seek){
        if(c==null||!Double.isFinite(beat))return false;
        int mods=input.modifiers()&(GLFW_MOD_ALT|GLFW_MOD_SHIFT|GLFW_MOD_CONTROL|GLFW_MOD_SUPER);
        int key=input.key();
        if(mods==GLFW_MOD_CONTROL&&key==GLFW_KEY_M){mark(c,beat);return true;}
        if(mods==GLFW_MOD_ALT&&(key==GLFW_KEY_LEFT||key==GLFW_KEY_RIGHT)){
            double to=jump(c,beat,key==GLFW_KEY_RIGHT);if(to!=beat)seek.accept(to);
            else toast("没有更多书签","Ctrl + M 可以添加书签");
            return true;
        }
        if(mods==GLFW_MOD_SHIFT&&key==GLFW_KEY_L){
            var d=data(c);repeat=false;d.in=null;d.out=null;save(c);toast("循环区间已清除","将从谱面起始 Beat 播放");return true;
        }
        if(mods!=0)return false;
        if(key==GLFW_KEY_L){enable(c,!looping(c));return true;}
        if(key!=GLFW_KEY_I&&key!=GLFW_KEY_O)return false;
        var d=data(c);double at=Authoring.finite(beat,Authoring.last(c));
        if(key==GLFW_KEY_I){
            d.in=at;if(d.end(c)<=at)d.out=null;
        }else{
            d.out=at;if(d.start(c)>=at)d.in=0.;
        }
        save(c);toast(key==GLFW_KEY_I?"已设置入点":"已设置出点",rangeName(d.start(c),d.end(c)));return true;
    }
}
