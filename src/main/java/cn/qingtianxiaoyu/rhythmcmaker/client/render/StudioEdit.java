package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

/** Source handles are draft-only. No editor keys belong to official properties. */
final class StudioEdit {
    static double start(JsonObject d){return number(d,"beat",0);}
    static double end(JsonObject d){return start(d)+span(d);}
    static String group(JsonObject d){return d.has("editGroup")?d.get("editGroup").getAsString():"";}
    static boolean intersects(double from,double until,JsonObject other){
        return Math.abs(start(other)-from)<1e-7 || from<end(other)-1e-7 && until>start(other)+1e-7;
    }
    static void fitFade(ChartManifest chart, JsonObject d) {
        if(!"TITLE".equals(type(d)))return;
        var p=d.getAsJsonObject("properties");
        long in=(long)number(p,"fadeIn",0),out=(long)number(p,"fadeOut",0),ms=millis(chart,start(d),span(d));
        if(in+out<=ms)return;
        long first=Math.round(ms*in/(double)(in+out));
        p.addProperty("fadeIn",first);p.addProperty("fadeOut",ms-first);
    }
    static JsonObject resize(ChartManifest chart,JsonObject original,double from,double until,boolean scale,long clock){
        if(from<0||until-from<1e-7)throw new IllegalArgumentException("片段长度无效");
        var d=original.deepCopy();
        var all=d.getAsJsonArray("frames").deepCopy();
        if(d.has("trimKeys"))all.addAll(d.remove("trimKeys").getAsJsonArray());
        var active=new JsonArray();var hidden=new JsonArray();
        double shift=from-start(original), length=until-from, ratio=length/span(original);
        if(!scale && type(d).equals("TIME")){
            if(until<end(original)&&!d.has("trimTimeEnd")){
                d.addProperty("trimTimeEnd",end(original)-from);
                d.add("trimTimeValue",original.getAsJsonObject("properties").get("time").deepCopy());
            }else if(d.has("trimTimeEnd")){
                double endpoint=number(original,"trimTimeEnd",0)-shift;
                d.addProperty("trimTimeEnd",endpoint);
                if(length>=endpoint-1e-8){
                    d.getAsJsonObject("properties").add("time",d.remove("trimTimeValue"));
                    d.remove("trimTimeEnd");
                }
            }
            if(shift>0&&!d.has("trimTimeStart")){
                d.addProperty("trimTimeStart",-shift);
                if(original.has("startTime"))d.add("trimTimeOrigin",original.get("startTime"));
            }else if(d.has("trimTimeStart")){
                double origin=number(original,"trimTimeStart",0)-shift;
                d.addProperty("trimTimeStart",origin);
                if(origin>=-1e-8){
                    d.remove("trimTimeStart");d.remove("startTime");
                    if(d.has("trimTimeOrigin"))d.add("startTime",d.remove("trimTimeOrigin"));
                }
            }
            if(shift>0)d.add("startTime",EffectClipFrames.sample(original,"time",shift,clock));
            if(until<end(original))d.getAsJsonObject("properties").add("time",EffectClipFrames.sample(original,"time",until-start(original),clock));
        }
        if(!scale && Math.abs(shift)>1e-8 && EffectClipFrames.canAuthorKeys(type(d))){
            var base=d.has("trimBase")?d.getAsJsonObject("trimBase"):new JsonObject();
            var props=d.getAsJsonObject("properties");
            var channels=new HashSet<String>();
            for(var v:all)channels.add(v.getAsJsonObject().get("channel").getAsString());
            for(String ch:channels){
                if(ch.equals("time"))continue;
                if(ch.equals("track"))continue;
                if(!base.has(ch))base.add(ch,EffectClipFrames.initial(props,ch));
                var value=EffectClipFrames.sample(original,ch,shift,clock);
                if(shift<0){
                    value=base.get(ch).deepCopy();
                    double best=Double.NEGATIVE_INFINITY;
                    for(var v:all){var k=v.getAsJsonObject();double t=number(k,"at",0);
                        if(ch.equals(k.get("channel").getAsString())&&t<=shift&&t>best){value=k.get("value").deepCopy();best=t;}}
                }
                if(ch.equals("rotation"))for(int i=0;i<3;i++)value.getAsJsonArray().set(i,new JsonPrimitive(Math.toDegrees(value.getAsJsonArray().get(i).getAsDouble())));
                props.add(ch,value);
            }
            d.add("trimBase",base);
        }
        for(var v:all){
            var key=v.getAsJsonObject();
            double t=number(key,"at",0);
            t=scale?t*ratio:t-shift;
            key.addProperty("at",t);
            (t<=1e-8||t>=length-1e-8?hidden:active).add(key);
        }
        d.add("frames",active);
        if(!hidden.isEmpty())d.add("trimKeys",hidden);
        d.addProperty("beat",from);d.addProperty("span",length);fitFade(chart,d);
        return d;
    }

    record Cut(JsonObject left,JsonObject right){}
    static Cut split(ChartManifest chart,JsonObject original,double at,List<JsonObject> used,long clock){
        String t=type(original);
        if(!EffectClipFrames.canAuthorKeys(t)||at<=start(original)+1e-7||at>=end(original)-1e-7)
            throw new IllegalArgumentException("请在可分割的持续特效内部切分");
        if(original.has("cutId"))throw new IllegalArgumentException("请先合并或解除原切分关联");
        var p=original.getAsJsonObject("properties");
        if(t.equals("TITLE")&&(millis(chart,start(original),at-start(original))<number(p,"fadeIn",0)
                ||millis(chart,at,end(original)-at)<number(p,"fadeOut",0)))
            throw new IllegalArgumentException("淡入淡出区不能分割");
        if(t.equals("TIME")&&!original.has("startTime"))
            throw new IllegalArgumentException("请先明确世界初始时间，避免切分改变播放结果");
        for(var v:original.getAsJsonArray("frames")){
            var k=v.getAsJsonObject();
            if(t.equals("TIME")&&!"linear".equals(k.get("curve").getAsString())
                    ||!"step".equals(k.get("curve").getAsString())&&!t.equals("TIME")&&start(original)+number(k,"at",0)>at
                    ||k.get("channel").getAsString().equals("track"))
                throw new IllegalArgumentException("切分可能改变插值或跟随关系，已取消");
        }
        var left=resize(chart,original,start(original),at,false,clock);
        var right=copy(resize(chart,original,at,end(original),false,clock),chart,used);
        detachCopy(right);
        if(t.equals("TITLE")){
            left.getAsJsonObject("properties").addProperty("fadeIn",number(p,"fadeIn",0));
            left.getAsJsonObject("properties").addProperty("fadeOut",0);
            right.getAsJsonObject("properties").addProperty("fadeIn",0);
            right.getAsJsonObject("properties").addProperty("fadeOut",number(p,"fadeOut",0));
        }
        var id=UUID.randomUUID().toString();
        for(var d:List.of(left,right)){
            compile(chart,d);
            d.addProperty("cutId",id);
            for(String field:List.of("trimKeys","trimBase","trimTimeStart","trimTimeEnd","trimTimeValue","trimTimeOrigin"))d.remove(field);
        }
        left.add("cutSource",original.deepCopy());
        left.add("cutRight",withoutSource(right));
        left.add("cutLeft",withoutSource(left));
        return new Cut(left,right);
    }
    private static JsonObject withoutSource(JsonObject d){
        var result=d.deepCopy();
        result.remove("_effectEditorSlot");
        for(String field:List.of("cutSource","cutLeft","cutRight"))result.remove(field);
        return result;
    }
    static void detach(JsonObject d){
        for(String key:List.of("cutId","cutSource","cutLeft","cutRight"))d.remove(key);
    }
    static JsonObject join(JsonObject left,JsonObject right){
        if(!left.has("cutSource")||!withoutSource(left).equals(left.get("cutLeft"))||!withoutSource(right).equals(left.get("cutRight")))
            throw new IllegalArgumentException("只能还原同源、相邻且未修改的切分对");
        var source=left.getAsJsonObject("cutSource").deepCopy();
        if(left.has("_effectEditorSlot"))source.add("_effectEditorSlot",left.get("_effectEditorSlot"));
        return source;
    }

    record Snap(double beat,String label){}
    static Snap snap(double beat,double radius,double head,int grid,List<JsonObject> data,
                     EffectTrackLayoutModel layout,int origin,Set<Integer> omit,boolean keys){
        if(Math.abs(beat-head)<=radius)return new Snap(head,"播放头");
        for(boolean same:new boolean[]{true,false}){
            Snap best=null;
            double distance=radius;
            for(int i=0;i<data.size();i++){
                if(omit.contains(i)||layout.position(i).trackId.equals(layout.position(origin).trackId)!=same)continue;
                var d=data.get(i);
                double edge=Math.abs(beat-start(d))<=Math.abs(beat-end(d))?start(d):end(d);
                if(Math.abs(edge-beat)<=distance){distance=Math.abs(edge-beat);best=new Snap(edge,"边界");}
                if(d.has("frames")&&(!keys||i!=origin))for(var v:d.getAsJsonArray("frames")){
                    double key=start(d)+number(v.getAsJsonObject(),"at",0);
                    if(Math.abs(key-beat)<distance){distance=Math.abs(key-beat);best=new Snap(key,"关键帧");}
                }
            }
            if(best!=null)return best;
        }
        double tick=Math.round(beat*grid)/(double)grid;
        return new Snap(tick,Math.abs(beat-tick)<=radius?"网格":"");
    }
}
