package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectTypeRegistry;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset.*;

/** Portable presets contain only the selected strips and relative offsets; never a chart or resource paths. */
final class StudioPresets {
    static JsonObject capture(String name,ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,Set<Integer> selection){
        if(selection.isEmpty()||selection.size()>128)throw new IllegalArgumentException("请选择 1–128 个特效");
        var timing=ChartTiming.prepare(chart);
        double first=selection.stream().mapToDouble(i->StudioEdit.start(data.get(i))).min().orElseThrow();
        double zero=timing.beatToSeconds(first);
        var result=new JsonObject();result.addProperty("format",1);result.addProperty("name",name);
        JsonArray strips=new JsonArray();
        Map<String,Integer> lanes=new LinkedHashMap<>();
        for(int i:selection){
            var d=data.get(i).deepCopy();
            StudioEdit.detach(d);
            for(String field:List.of("_effectEditorSlot","hideLane","trimTimeStart","trimTimeEnd","trimTimeOrigin","trimTimeValue"))d.remove(field);
            var strip=new JsonObject();
            strip.addProperty("lane",lanes.computeIfAbsent(layout.position(i).trackId,k->lanes.size()));
            double start=StudioEdit.start(d);
            strip.addProperty("seconds",timing.beatToSeconds(start)-zero);
            strip.addProperty("until",timing.beatToSeconds(start+span(d))-zero);
            var offsets=new JsonArray();
            if(d.has("frames"))for(var key:d.getAsJsonArray("frames"))
                offsets.add(timing.beatToSeconds(start+number(key.getAsJsonObject(),"at",0))-zero);
            strip.add("keys",offsets);
            if(d.has("motions")){
                var times=new JsonArray();
                for(var item:d.getAsJsonArray("motions")){
                    var b=item.getAsJsonObject();
                    double from=start+number(b,"start",0);
                    times.add(timing.beatToSeconds(from)-zero);
                    times.add(timing.beatToSeconds(start+number(b,"end",0))-zero);
                    times.add(timing.beatToSeconds(from+number(b,"period",1))-zero);
                }
                strip.add("motionSeconds",times);
            }
            // Off-screen handles define the visible curve. Other trimmed content is not part of a preset.
            if(d.has("trimKeys")){
                var times=new JsonArray();
                var hidden=d.getAsJsonArray("trimKeys");
                hidden.asList().removeIf(v->!EffectClipFrames.studioCurve(type(d),v.getAsJsonObject().get("channel").getAsString()));
                for(var v:hidden)times.add(timing.beatToSeconds(start+number(v.getAsJsonObject(),"at",0))-zero);
                if(hidden.isEmpty())d.remove("trimKeys");else strip.add("trimSeconds",times);
            }
            if(d.has("trimBase")){
                var base=d.getAsJsonObject("trimBase");
                base.keySet().removeIf(ch->!EffectClipFrames.studioCurve(type(d),ch));
                if(base.size()==0)d.remove("trimBase");
            }
            if(d.has("trimOrigin"))strip.addProperty("originSeconds",timing.beatToSeconds(start+number(d,"trimOrigin",0))-zero);
            d.addProperty("beat",start-first);
            strip.add("data",d);strips.add(strip);
        }
        result.add("strips",strips);
        return result;
    }
    private static void validateValue(String channel,JsonElement value){
        if(value==null||value.isJsonNull())throw new IllegalArgumentException("属性值为空");
        boolean valid=switch(channel){
            case "contents"->value.isJsonArray()&&value.getAsJsonArray().asList().stream().allMatch(e->e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString());
            case "title","text","subtitle"->value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString();
            case "shadowed","glowing"->value.isJsonPrimitive()&&value.getAsJsonPrimitive().isBoolean();
            case "location","position","scale","rotation","color"->value.isJsonArray()&&value.getAsJsonArray().size()==(channel.equals("color")?4:3)
                    &&value.getAsJsonArray().asList().stream().allMatch(e->e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber()
                    &&Double.isFinite(e.getAsDouble())&&(!channel.equals("scale")||e.getAsDouble()>=0));
            default->value.isJsonPrimitive()&&value.getAsJsonPrimitive().isNumber()&&Double.isFinite(value.getAsDouble());
        };
        if(!valid)throw new IllegalArgumentException("属性值无效："+channel);
    }
    static void check(JsonObject preset,ChartManifest chart){
        String name=preset.get("name").getAsString();
        if(name.isBlank()||name.length()>48||name.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("预设名称无效");
        if(preset.has("category")&&(!preset.get("category").isJsonPrimitive()||category(preset).length()>24))throw new IllegalArgumentException("预设分类无效");
        if (preset.get("format").getAsInt()!=1)throw new IllegalArgumentException("不兼容的预设版本");
        var array=preset.getAsJsonArray("strips");
        if(array.isEmpty()||array.size()>128)throw new IllegalArgumentException("无效的预设数量");
        int generated=0;
        for(var entry:array){
            var strip=entry.getAsJsonObject();
            var d=strip.getAsJsonObject("data");
            String t=type(d);
            if(!libraryEntry(t)||EffectTypeRegistry.getInstance().find(t)==null||!SPANS.contains(t)&&d.has("span"))
                throw new IllegalArgumentException("预设含不支持的特效");
            if(d.has("clearEnd")&&!d.get("clearEnd").isJsonPrimitive()||d.has("startTime")&&(!d.get("startTime").isJsonPrimitive()||!d.getAsJsonPrimitive("startTime").isNumber()))
                throw new IllegalArgumentException("长条配置无效");
            if(!d.has("properties")||!d.get("properties").isJsonObject()||!d.has("beat")
                    ||!SPANS.contains(t)&&d.has("frames")||d.has("editGroup")&&!d.get("editGroup").isJsonPrimitive())
                throw new IllegalArgumentException("片段结构无效");
            if(!Set.of("eventType","beat","properties","span","frames","editGroup","clearEnd","startTime","initialState","motions","fadeInGrid","fadeOutGrid","degreeTransforms","trimBase","trimOrigin","trimKeys").containsAll(d.keySet()))
                throw new IllegalArgumentException("预设含未知编辑元数据");
            for(String grid:List.of("fadeInGrid","fadeOutGrid"))
                if(d.has(grid)&&(!t.equals("TITLE")||!d.get(grid).isJsonPrimitive()||!d.getAsJsonPrimitive(grid).isNumber()
                        ||!Double.isFinite(number(d,grid,-1))||number(d,grid,-1)<0||number(d,grid,-1)>span(d)+1e-8))
                    throw new IllegalArgumentException("标题淡化时长无效");
            if(!Double.isFinite(strip.get("seconds").getAsDouble())||!Double.isFinite(strip.get("until").getAsDouble())
                    ||strip.get("seconds").getAsDouble()<0||strip.get("lane").getAsInt()<0)
                throw new IllegalArgumentException("预设时间或轨道无效");
            if(d.has("motions")){
                if(!t.equals("TEXT_DISPLAY")||!strip.has("motionSeconds")
                        ||strip.getAsJsonArray("motionSeconds").size()!=3*d.getAsJsonArray("motions").size())
                    throw new IllegalArgumentException("动画时间数量不匹配");
                for(var time:strip.getAsJsonArray("motionSeconds"))if(!Double.isFinite(time.getAsDouble()))
                    throw new IllegalArgumentException("动画时间无效");
            }
            if(d.has("frames")){
                if(d.getAsJsonArray("frames").size()!=strip.getAsJsonArray("keys").size())throw new IllegalArgumentException("预设帧时间数量不匹配");
                if(!EffectClipFrames.canAuthorKeys(t)&&!d.getAsJsonArray("frames").isEmpty())throw new IllegalArgumentException("该类型不支持关键帧");
                for(var time:strip.getAsJsonArray("keys")){
                    double sec=time.getAsDouble();
                    if(!Double.isFinite(sec)||sec<=strip.get("seconds").getAsDouble()||sec>=strip.get("until").getAsDouble())
                        throw new IllegalArgumentException("关键帧秒数必须在长条内");
                }
                for(var item:d.getAsJsonArray("frames")){
                    var k=item.getAsJsonObject();
                    if(!k.has("at")||number(k,"at",0)<=0||number(k,"at",0)>=span(d))throw new IllegalArgumentException("预设关键帧必须在长条内部");
                    validateValue(k.get("channel").getAsString(),k.get("value"));
                }
            }
            if(d.has("trimBase")||d.has("trimKeys")||d.has("trimOrigin")){
                if(!"TEXT_DISPLAY".equals(t)||!d.has("frames"))throw new IllegalArgumentException("无效的裁剪片段");
                if(d.has("trimOrigin")&&(!(number(d,"trimOrigin",0)<0)||!Double.isFinite(d.get("trimOrigin").getAsDouble())
                        ||!Double.isFinite(strip.get("originSeconds").getAsDouble())||strip.get("originSeconds").getAsDouble()>=strip.get("seconds").getAsDouble()))
                    throw new IllegalArgumentException("无效的裁剪起点");
                if(d.has("trimBase"))for(var e:d.getAsJsonObject("trimBase").entrySet()){
                    if(!EffectClipFrames.studioCurve(t,e.getKey()))throw new IllegalArgumentException("无效的裁剪属性");
                    validateValue(e.getKey(),e.getValue());
                }
                if(d.has("trimKeys")){
                    var times=strip.getAsJsonArray("trimSeconds");
                    var hidden=d.getAsJsonArray("trimKeys");
                    if(times.size()!=hidden.size()||hidden.size()>1024)throw new IllegalArgumentException("裁剪帧数量无效");
                    for(int i=0;i<hidden.size();i++){
                        var k=hidden.get(i).getAsJsonObject();
                        String ch=k.get("channel").getAsString();
                        double at=k.get("at").getAsDouble(),sec=times.get(i).getAsDouble();
                        if(!EffectClipFrames.studioCurve(t,ch)||!Double.isFinite(at)||!Double.isFinite(sec)
                                ||!(at<=1e-8&&sec<=strip.get("seconds").getAsDouble()+1e-7
                                ||at>=span(d)-1e-8&&sec>=strip.get("until").getAsDouble()-1e-7))
                            throw new IllegalArgumentException("无效的裁剪帧");
                        validateValue(ch,k.get("value"));
                    }
                }
            }
            var errors=EffectParameterCodec.getInstance().validateEvent(d);
            if(!errors.isEmpty())throw new IllegalArgumentException(errors.getFirst());
            if(d.has("frames")&&d.getAsJsonArray("frames").size()>1024)throw new IllegalArgumentException("预设关键帧过多");
            var copy=d.deepCopy();
            if(copy.has("span"))StudioEdit.fitFade(chart,copy);
            generated+=compile(chart,copy).size();
            if(generated>16384)throw new IllegalArgumentException("预设展开过大");
        }
    }
    static String icon(JsonObject preset){
        return type(preset.getAsJsonArray("strips").get(0).getAsJsonObject().getAsJsonObject("data"));
    }

    static EffectClipboard prepare(JsonObject preset,ChartManifest chart,double beat,boolean seconds,
                                   Map<Integer,Integer> tracks,Map<String,String> arenas){
        var timing=ChartTiming.prepare(chart);
        double zero=timing.beatToSeconds(beat);
        List<JsonObject> data=new ArrayList<>();
        var layout=new EffectTrackLayoutModel(null,true);
        var rows=new LinkedHashMap<String,String>();
        Set<Integer> all=new LinkedHashSet<>();
        for(var entry:preset.getAsJsonArray("strips")){
            var strip=entry.getAsJsonObject();
            var d=strip.getAsJsonObject("data").deepCopy();
            var p=d.getAsJsonObject("properties");
            if(p.has("track"))p.addProperty("track",mapped(tracks,p.get("track")));
            if(p.has("tracks")){
                JsonArray mapped=new JsonArray();
                for(var id:p.getAsJsonArray("tracks"))mapped.add(mapped(tracks,id));
                p.add("tracks",mapped);
            }
            if(p.has("arena")){
                String name=p.get("arena").getAsString();
                p.addProperty("arena",arenas.getOrDefault(name,name));
            }
            double at=seconds?timing.secondsToBeat(zero+strip.get("seconds").getAsDouble()):beat+StudioEdit.start(d);
            d.addProperty("beat",at);
            if(seconds&&d.has("span"))d.addProperty("span",timing.secondsToBeat(zero+strip.get("until").getAsDouble())-at);
            if(d.has("frames")){
                int i=0;
                for(var frame:d.getAsJsonArray("frames")){
                    var k=frame.getAsJsonObject();
                    if("track".equals(k.get("channel").getAsString()))k.addProperty("value",mapped(tracks,k.get("value")));
                    if(seconds)k.addProperty("at",timing.secondsToBeat(zero+strip.getAsJsonArray("keys").get(i++).getAsDouble())-at);
                }
            }
            if(seconds&&d.has("motions")){
                var times=strip.getAsJsonArray("motionSeconds").iterator();
                for(var item:d.getAsJsonArray("motions")){
                    var block=item.getAsJsonObject();
                    double from=timing.secondsToBeat(zero+times.next().getAsDouble());
                    block.addProperty("start",from-at);
                    block.addProperty("end",timing.secondsToBeat(zero+times.next().getAsDouble())-at);
                    block.addProperty("period",Math.max(1d/64,timing.secondsToBeat(zero+times.next().getAsDouble())-from));
                }
            }
            if(seconds&&d.has("trimOrigin"))d.addProperty("trimOrigin",timing.secondsToBeat(zero+strip.get("originSeconds").getAsDouble())-at);
            if(seconds&&d.has("trimKeys")){
                int i=0;
                for(var frame:d.getAsJsonArray("trimKeys"))
                    frame.getAsJsonObject().addProperty("at",timing.secondsToBeat(zero+strip.getAsJsonArray("trimSeconds").get(i++).getAsDouble())-at);
            }
            String row=rows.computeIfAbsent(type(d)+":"+strip.get("lane").getAsInt(),ignored->layout.addTrack(type(d)).id);
            for(int j=0;j<data.size();j++)if(row.equals(layout.position(j).trackId)&&StudioEdit.intersects(at,StudioEdit.end(d),data.get(j)))
                throw new IllegalArgumentException("预设内部同轨片段重叠");
            StudioEdit.fitFade(chart,d);
            all.add(data.size());data.add(d);
            layout.addEvent(type(d),at,chart.divisionsPerBeat,row);
        }
        var clipboard=new EffectClipboard(true);
        clipboard.copy(chart,data,layout,all,List.of());
        clipboard.external();
        return clipboard;
    }
    private static int mapped(Map<Integer,Integer> tracks,JsonElement v){
        return tracks.getOrDefault(v.getAsInt(),v.getAsInt());
    }

    static String category(JsonObject p){
        if(p.has("category")&&p.get("category").isJsonPrimitive()&&!p.get("category").getAsString().isBlank())
            return p.get("category").getAsString();
        if(p.getAsJsonArray("strips").size()>1)return "组合特效";
        return switch(icon(p)){
            case "TEXT_DISPLAY"->"文字动画";case "HOLOGRAM"->"全息文字";
            case "TITLE"->"标题";case "TIME","ARENA","WEATHER"->"环境";
            default->"其他";
        };
    }

    private record Caption(String name,String text,TextMotion.Preset in,TextMotion.Preset accent,TextMotion.Preset out){}
    private static void key(JsonObject d,String channel,double beat,double value){
        var k=new JsonObject();
        k.addProperty("at",beat);k.addProperty("channel",channel);
        k.addProperty("curve","studio:2");k.addProperty("value",value);
        d.getAsJsonArray("frames").add(k);
    }
    private static JsonObject builtin(ChartManifest chart,String name,JsonObject d){
        var model=new EffectTrackLayoutModel(null,true);
        model.restoreEvent(type(d),0,Math.max(1,chart.divisionsPerBeat),null);
        return capture(name,chart,List.of(d),model,Set.of(0));
    }
    static List<JsonObject> builtins(ChartManifest chart){
        var list=new ArrayList<JsonObject>();
        for(var caption:List.of(
                new Caption("微光浮现","&b晨光",RISE_IN,BREATHE,FADE_OUT),
                new Caption("星尘落幕","&f星尘",DROP_IN,BOB,SINK_OUT),
                new Caption("逐字回响","&b听见回声",TYPEWRITER,PULSE,STRETCH_OUT),
                new Caption("左右穿梭","&e穿梭",SLIDE_IN,SWAY,SLIDE_OUT_RIGHT),
                new Caption("反向滑步","&a逆流",SLIDE_IN_RIGHT,BOB,SLIDE_OUT),
                new Caption("节拍弹跳","&e节拍",BOUNCE_IN,PULSE,SHRINK_OUT),
                new Caption("纵深呼吸","&b深海",ZOOM_IN,BREATHE,ZOOM_OUT),
                new Caption("翻页告别","&f终章",SWIVEL_IN,SWAY,SWIVEL_OUT),
                new Caption("旋转升空","&d升空",SPIN_IN,BOB,RISE_OUT),
                new Caption("霓虹脉冲","&d霓虹",STRETCH_IN,FLASH,SPIN_OUT))){
            var d=event("TEXT_DISPLAY",0,EffectParameterCodec.getInstance().createDefaults("TEXT_DISPLAY"));
            initialize(d,chart,List.of());
            d.addProperty("span",4);
            var p=d.getAsJsonObject("properties");
            p.addProperty("text",caption.text);
            var motions=new JsonArray();
            double edge=caption.in==TYPEWRITER?1.5:.75;
            for(var kind:List.of(caption.in,caption.accent,caption.out)){
                var block=kind.create(4);
                block.addProperty("start",kind==caption.in?0:kind==caption.out?3.25:edge);
                block.addProperty("end",kind==caption.in?edge:kind==caption.out?4:3.25);
                motions.add(block);
            }
            d.add("motions",motions);
            if(caption.in==RISE_IN){
                p.addProperty("targetOpacity",0);
                key(d,"targetOpacity",.75,255);
            }
            if(caption.accent==BOB||caption.in==ZOOM_IN){
                double z=EffectClipFrames.initial(p,"position.Z").getAsDouble();
                key(d,"position.Z",2,z-.6);
                key(d,"position.Z",3.25,z);
            }
            var item=builtin(chart,caption.name,d);
            item.addProperty("category",caption.in==SPIN_IN||caption.in==SWIVEL_IN||caption.in==ZOOM_IN?"空间变换":"文字动画");
            list.add(item);
        }
        for(String name:List.of("节拍倒数","双行指引","破晓","暮色","午夜","开场序曲","章节转场","谢幕")){
            String t=switch(name){
                case "节拍倒数","双行指引"->"HOLOGRAM";
                case "破晓","暮色","午夜"->"TIME";
                default->"TITLE";
            };
            var d=event(t,0,EffectParameterCodec.getInstance().createDefaults(t));
            initialize(d,chart,List.of());
            var p=d.getAsJsonObject("properties");
            d.addProperty("span",name.equals("谢幕")||name.equals("破晓")?8:4);
            switch(t){
                case "TITLE"->{
                    p.addProperty("title",name.equals("开场序曲")?"&b序曲":name.equals("章节转场")?"第一章":"感谢观看");
                    p.addProperty("subtitle",name.equals("开场序曲")?"准备开始":name.equals("章节转场")?"破晓":"&7下次再见");
                    setFade(chart,d,"fadeIn",name.equals("谢幕")?2:.5);
                    setFade(chart,d,"fadeOut",name.equals("谢幕")?2:1);
                }
                case "HOLOGRAM"->{
                    var lines=new JsonArray();
                    if(name.equals("节拍倒数")){
                        lines.add("&b3");
                        for(String label:List.of("&b2","&e1","&a开始")){
                            var k=new JsonObject();var value=new JsonArray();value.add(label);
                            k.addProperty("at",1+d.getAsJsonArray("frames").size());
                            k.addProperty("channel","contents");k.add("value",value);
                            k.addProperty("curve","step");d.getAsJsonArray("frames").add(k);
                        }
                    }else{lines.add("&b准备");lines.add("&f跟随节拍");}
                    p.add("contents",lines);
                }
                case "TIME"->{
                    d.addProperty("startTime",name.equals("破晓")?22000:name.equals("暮色")?11000:14000);
                    p.addProperty("time",name.equals("破晓")?1000:name.equals("暮色")?14000:18000);
                }
            }
            list.add(builtin(chart,name,d));
        }
        return list;
    }
}
