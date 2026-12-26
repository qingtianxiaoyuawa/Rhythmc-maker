package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectTypeRegistry;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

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
            if(!Set.of("eventType","beat","properties","span","frames","editGroup","clearEnd","startTime","initialState","motions","degreeTransforms","trimBase","trimOrigin","trimKeys").containsAll(d.keySet()))
                throw new IllegalArgumentException("预设含未知编辑元数据");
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

    static List<JsonObject> builtins(ChartManifest chart){
        var list=new ArrayList<JsonObject>();
        for(String name:List.of("文字淡入","文字淡出","上浮","下落","文字飞入","缩放入场","弹性放大","旋转入场",
                "标准提示","短暂提示","日出","日落","昼夜切换","标准开场","章节标题","结束字幕")){
            String t=switch(name){
                case "标准提示","短暂提示"->"HOLOGRAM";
                case "日出","日落","昼夜切换"->"TIME";
                case "标准开场","章节标题","结束字幕"->"TITLE";
                default->"TEXT_DISPLAY";
            };
            var d=event(t,0,EffectParameterCodec.getInstance().createDefaults(t));
            initialize(d,chart,List.of());
            var p=d.getAsJsonObject("properties");
            if(t.equals("TITLE")){
                p.addProperty("title",name.equals("标准开场")?"欢迎":name.equals("章节标题")?"第一章":"感谢观看");
                p.addProperty("subtitle",name.equals("章节标题")?"序幕":"");
                d.addProperty("span",name.equals("结束字幕")?8:4);
            }
            if(t.equals("HOLOGRAM")){
                p.add("contents",JsonParser.parseString("[\"提示\"]"));
                d.addProperty("span",name.equals("短暂提示")?1:4);
            }
            if(t.equals("TIME")){
                d.addProperty("startTime",name.equals("日出")?22000:name.equals("日落")?11000:6000);
                p.addProperty("time",name.equals("日出")?1000:name.equals("日落")?14000:18000);
                d.addProperty("span",4);
            }
            if(t.equals("TEXT_DISPLAY")){
                p.addProperty("text","文字");
                String ch=switch(name){
                    case "文字飞入"->"position.X";case "上浮","下落"->"position.Y";
                    case "缩放入场","弹性放大"->"scale";case "旋转入场"->"rotation.Z";default->"targetOpacity";
                };
                JsonElement target=EffectClipFrames.initial(p,ch);
                switch(ch){
                    case "position.X","position.Y"->EffectClipFrames.assign(p,ch,new JsonPrimitive(target.getAsDouble()+(name.equals("下落")?3:-3)));
                    case "rotation.Z"->target=new JsonPrimitive(Math.PI*2);
                    case "scale"->p.add(ch,JsonParser.parseString("[0.1,0.1,0.1]"));
                    default->{
                        boolean fadeIn=name.equals("文字淡入");
                        p.addProperty(ch,fadeIn?0:255);target=new JsonPrimitive(fadeIn?255:0);
                    }
                }
                var k=new JsonObject();k.addProperty("at",1.5);k.addProperty("channel",ch);
                k.addProperty("curve",name.equals("弹性放大")?"studio:26":"studio:2");k.add("value",target);
                d.getAsJsonArray("frames").add(k);
            }
            var model=new EffectTrackLayoutModel(null,true);
            model.restoreEvent(t,0,4,null);
            var preset=capture(name,chart,List.of(d),model,Set.of(0));
            if(Set.of("缩放入场","弹性放大","旋转入场").contains(name))preset.addProperty("category","文字变换");
            list.add(preset);
        }
        return list;
    }
}
