package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

/** Source handles are draft-only. No editor keys belong to official properties. */
final class StudioEdit {
    private static final List<String> CHAT=List.of("BLACK","DARK_BLUE","DARK_GREEN","DARK_AQUA","DARK_RED","DARK_PURPLE","GOLD","GRAY","DARK_GRAY","BLUE","GREEN","AQUA","RED","LIGHT_PURPLE","YELLOW","WHITE");
    private static final int[] GLOW={0,0xaa,0xaa00,0xaaaa,0xaa0000,0xaa00aa,0xffaa00,0xaaaaaa,0x555555,0x5555ff,0x55ff55,0x55ffff,0xff5555,0xff55ff,0xffff55,0xffffff};
    private static final List<String> DYES=List.of("white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black");
    private static final int[] DYE={0xf9fffe,0xf9801d,0xc74ebd,0x3ab3da,0xfed83d,0x80c71f,0xf38baa,0x474f52,0x9d9d97,0x169c9c,0x8932b8,0x3c44aa,0x835432,0x5e7c16,0xb02e26,0x1d1d21};
    static int swatch(JsonObject d){
        var p=d.getAsJsonObject("properties");
        if(p==null)return 0;
        if(type(d).equals("FIREWORK")&&p.has("colors")&&p.get("colors").isJsonArray()&&!p.getAsJsonArray("colors").isEmpty()){
            var first=p.getAsJsonArray("colors").get(0);
            if(!first.isJsonArray()||first.getAsJsonArray().size()!=3)return 0;
            var rgb=first.getAsJsonArray();
            if(rgb.asList().stream().anyMatch(v->!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber()))return 0;
            return 0xff000000|rgb.get(0).getAsInt()|rgb.get(1).getAsInt()<<8|rgb.get(2).getAsInt()<<16;
        }
        if(!p.has("color")||!p.get("color").isJsonPrimitive())return 0;
        boolean glow=type(d).equals("GLOW_COLOR");
        int index=(glow?CHAT:DYES).indexOf(p.get("color").getAsString());
        if(index<0)return 0;
        int rgb=(glow?GLOW:DYE)[index];
        return 0xff000000|Integer.reverseBytes(rgb)>>>8;
    }

    static double start(JsonObject d){return number(d,"beat",0);}
    static double end(JsonObject d){return start(d)+span(d);}
    static String group(JsonObject d){return d.has("editGroup")?d.get("editGroup").getAsString():"";}
    static boolean intersects(double from,double until,JsonObject other){
        return Math.abs(start(other)-from)<1e-7 || from<end(other)-1e-7 && until>start(other)+1e-7;
    }
    static void fitFade(ChartManifest chart, JsonObject d) {
        if(!"TITLE".equals(type(d)))return;
        var p=d.getAsJsonObject("properties");
        if(d.has("fadeInGrid")||d.has("fadeOutGrid")){
            double a=fadeBeats(chart,d,"fadeIn"),b=fadeBeats(chart,d,"fadeOut");
            if(a+b>span(d)){
                d.addProperty("fadeInGrid",span(d)*a/(a+b));
                d.addProperty("fadeOutGrid",span(d)*b/(a+b));
            }
            resolveFades(chart,d,p);
        }
        long in=(long)number(p,"fadeIn",0),out=(long)number(p,"fadeOut",0),ms=millis(chart,start(d),span(d));
        if(in+out<=ms)return;
        long first=Math.round(ms*in/(double)(in+out));
        p.addProperty("fadeIn",first);p.addProperty("fadeOut",ms-first);
    }
    // Dragging an event edge reattaches its animations. Splitting still samples
    // the original time window so it does not introduce a second entrance or exit.
    static JsonObject resizeEvent(ChartManifest chart,JsonObject original,double from,double until,boolean scale,long clock){
        var result=resize(chart,original,from,until,scale,clock);
        TextMotion.alignEdges(result);
        return result;
    }
    static JsonObject resize(ChartManifest chart,JsonObject original,double from,double until,boolean scale,long clock){
        if(from<0||until-from<1e-7)throw new IllegalArgumentException("片段长度无效");
        var d=original.deepCopy();
        var all=d.getAsJsonArray("frames").deepCopy();
        if(d.has("trimKeys"))all.addAll(d.remove("trimKeys").getAsJsonArray());
        var active=new JsonArray();var hidden=new JsonArray();
        double shift=from-start(original), length=until-from, ratio=length/span(original);
        if(type(d).equals("TEXT_DISPLAY")){
            d.addProperty("initialState",true);
            if(cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound.is(d)){
                if(scale)cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound.retimeChildren(d,t->t*ratio);
                else {
                    var meta=d.getAsJsonObject("compound");
                    meta.addProperty("in",number(meta,"in",0)+shift);
                }
            }
            TextMotion.retime(d,t->scale?t*ratio:t-shift);
            double origin=scale?number(d,"trimOrigin",0)*ratio:number(d,"trimOrigin",0)-shift;
            if(origin< -1e-8)d.addProperty("trimOrigin",origin);else d.remove("trimOrigin");
        }
        if(scale && type(d).equals("TITLE")){
            // Convert legacy millisecond fades at the original BPM before moving either edge.
            for(String field:List.of("fadeIn","fadeOut"))
                d.addProperty(field+"Grid",fadeBeats(chart,original,field)*ratio);
        }
        if(scale && type(d).equals("TIME")){
            for(String field:List.of("trimTimeStart","trimTimeEnd"))
                if(d.has(field))d.addProperty(field,number(original,field,0)*ratio);
        }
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
            if(until<end(original)){
                // At a step exactly on the cut only the right half should receive the jump.
                double t=until-start(original);
                var boundary=ClipInspector.atBeat(original,t,"time");
                if(boundary!=null&&"step".equals(boundary.get("curve").getAsString()))t=Math.nextDown(number(boundary,"at",t));
                d.getAsJsonObject("properties").add("time",EffectClipFrames.sample(original,"time",t,clock));
            }
        }
        if(!scale && Math.abs(shift)>1e-8 && EffectClipFrames.canAuthorKeys(type(d))){
            var base=d.has("trimBase")?d.getAsJsonObject("trimBase"):new JsonObject();
            var props=d.getAsJsonObject("properties");
            var channels=new HashSet<String>();
            for(var v:all)channels.add(v.getAsJsonObject().get("channel").getAsString());
            for(String ch:channels){
                if(ch.equals("time"))continue;
                if(!base.has(ch))base.add(ch,EffectClipFrames.initial(props,ch));
                var value=EffectClipFrames.sample(original,ch,shift,clock);
                if(shift<0&&!EffectClipFrames.studioCurve(type(d),ch)){
                    value=base.get(ch).deepCopy();
                    double best=Double.NEGATIVE_INFINITY;
                    for(var v:all){var k=v.getAsJsonObject();double t=number(k,"at",0);
                        if(ch.equals(k.get("channel").getAsString())&&t<=shift&&t>best){value=k.get("value").deepCopy();best=t;}}
                }
                EffectClipFrames.assign(props,ch,value);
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

    record Range(double start,double length){}
    static Range range(List<JsonObject> data,Set<Integer> selection){
        if(selection.isEmpty())return new Range(0,0);
        double first=Double.POSITIVE_INFINITY,last=Double.NEGATIVE_INFINITY;
        for(int i:selection){
            first=Math.min(first,start(data.get(i)));
            last=Math.max(last,end(data.get(i)));
        }
        return new Range(first,last-first);
    }

    // Plan on copies. Even a failure in the last lane must leave the draft and undo stack untouched.
    static Map<Integer,JsonObject> scaleSelection(ChartManifest chart,List<JsonObject> data,
            EffectTrackLayoutModel layout,Set<Integer> selection,double length){
        var range=range(data,selection);
        if(!Double.isFinite(length)||length<1e-7||range.length()<1e-7)
            throw new IllegalArgumentException("请输入大于 0 的拍长");
        if(range.start()+length>cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart)+1e-7)
            throw new IllegalArgumentException("调整后超出歌曲末尾");
        double ratio=length/range.length();
        var plan=new LinkedHashMap<Integer,JsonObject>();
        for(int i:selection){
            var original=data.get(i);
            double from=range.start()+(start(original)-range.start())*ratio;
            double until=from+span(original)*ratio;
            var lane=layout.position(i).trackId;
            for(int j=0;j<data.size();j++){
                if(!lane.equals(layout.position(j).trackId))continue;
                var other=selection.contains(j)?plan.get(j):data.get(j);
                if(other!=null&&intersects(from,until,other))
                    throw new IllegalArgumentException("调整后与同轨事件重叠");
            }
            var copy=span(original)>0?resizeEvent(chart,original,from,until,true,0):original.deepCopy();
            copy.addProperty("beat",from);
            compile(chart,copy);
            plan.put(i,copy);
        }
        return plan;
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
        if(t.equals("TIME")&&!original.has("startTime")&&(clock<0||clock>=24000))
            throw new IllegalArgumentException("请先明确世界初始时间，避免切分改变播放结果");
        for(var v:original.getAsJsonArray("frames")){
            var k=v.getAsJsonObject();
            if(t.equals("TIME")&&!Set.of("linear","step").contains(k.get("curve").getAsString())
                    ||!"step".equals(k.get("curve").getAsString())&&!t.equals("TIME")
                        &&!EffectClipFrames.studioCurve(t,k.get("channel").getAsString())&&start(original)+number(k,"at",0)>at)
                throw new IllegalArgumentException("切分可能改变插值或跟随关系，已取消");
        }
        var left=resize(chart,original,start(original),at,false,clock);
        var right=copy(resize(chart,original,at,end(original),false,clock),chart,used);
        detachCopy(right);
        if(t.equals("TITLE")){
            left.remove("fadeOutGrid");right.remove("fadeInGrid");
            left.getAsJsonObject("properties").addProperty("fadeIn",number(p,"fadeIn",0));
            left.getAsJsonObject("properties").addProperty("fadeOut",0);
            right.getAsJsonObject("properties").addProperty("fadeIn",0);
            right.getAsJsonObject("properties").addProperty("fadeOut",number(p,"fadeOut",0));
        }
        var id=UUID.randomUUID().toString();
        for(var d:List.of(left,right)){
            compile(chart,d);
            d.addProperty("cutId",id);
            if(!t.equals("TEXT_DISPLAY"))for(String field:List.of("trimKeys","trimBase","trimTimeStart","trimTimeEnd","trimTimeValue","trimTimeOrigin"))d.remove(field);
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
        return snap(beat,radius,head,grid,data,layout,origin,omit,Set.of(),true,true);
    }
    static Snap snap(double beat,double radius,double head,int grid,List<JsonObject> data,
                     EffectTrackLayoutModel layout,int origin,Set<Integer> omit,Set<JsonObject> selectedKeys,
                     boolean magnet,boolean quantize){
        return snap(beat,radius,head,grid,data,layout,origin,omit,selectedKeys,magnet,quantize,false);
    }
    static Snap snap(double beat,double radius,double head,int grid,List<JsonObject> data,
                     EffectTrackLayoutModel layout,int origin,Set<Integer> omit,Set<JsonObject> selectedKeys,
                     boolean magnet,boolean quantize,boolean resize){
        if(magnet&&Math.abs(beat-head)<=radius)return new Snap(head,"播放头");
        if(magnet){
            double[] distance={radius,radius,radius,radius},points=new double[4];
            int best=4;
            for(int i=0;i<data.size();i++){
                var d=data.get(i);
                if(!omit.contains(i)){
                    int rank=type(d).equals(type(data.get(origin)))?0:2;
                    double edge=Math.abs(beat-start(d))<=Math.abs(beat-end(d))?start(d):end(d);
                    if(Math.abs(edge-beat)<=distance[rank]){
                        distance[rank]=Math.abs(edge-beat);points[rank]=edge;best=Math.min(best,rank);
                    }
                }
                int rank=i==origin?1:3;
                if(rank>best||omit.contains(i)&&selectedKeys.isEmpty()&&!(resize&&i==origin)||!d.has("frames")
                        ||beat<start(d)-radius||beat>end(d)+radius)continue;
                for(var v:d.getAsJsonArray("frames")){
                    if(selectedKeys.contains(v))continue;
                    double key=start(d)+number(v.getAsJsonObject(),"at",0);
                    if(Math.abs(key-beat)<distance[rank]){
                        distance[rank]=Math.abs(key-beat);points[rank]=key;best=rank;
                    }
                }
            }
            if(best<4)return new Snap(points[best],best%2==0?"边界":"关键帧");
        }
        if(!quantize)return new Snap(beat,"");
        double tick=Math.abs(Math.round(beat)-beat)<=radius?Math.round(beat):Math.round(beat*grid)/(double)grid;
        return new Snap(tick,Math.abs(beat-tick)<=radius?"网格":"");
    }
}
