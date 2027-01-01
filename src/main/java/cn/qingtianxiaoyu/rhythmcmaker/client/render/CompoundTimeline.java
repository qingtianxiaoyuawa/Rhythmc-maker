package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound.*;

/** Plan replacements against a copy so a rejected edit cannot partially remove a selection. */
final class CompoundTimeline {
    private CompoundTimeline(){}
    record Change(List<JsonObject> data,EffectEditorLayout layout,int first){}
    static String reason(List<JsonObject> data,Set<Integer> selection,int depth){
        if(selection.isEmpty())return "请选择文本展示实体";
        int other=0;
        var groups=new HashSet<String>();
        for(int index:selection){
            var d=data.get(index);
            if(CanvasPicture.is(d))return "自定义画面已是独立片段，可使用组合一同移动";
            if(!TEXT.equals(EffectClips.type(d)))other++;
            if(d.has("editGroup"))groups.add(StudioEdit.group(d));
        }
        if(other>0)return "复合片段仅支持文本展示实体，含 "+other+" 个其他特效";
        for(int index:selection)if(tooDeep(data.get(index),depth+1))
            return "复合片段最多嵌套 "+LIMIT+" 层";
        for(int i=0;i<data.size();i++)if(groups.contains(StudioEdit.group(data.get(i)))&&!selection.contains(i))
            return "请选中整个组合或先取消组合";
        return "";
    }
    private static boolean tooDeep(JsonObject d,int depth){
        if(depth>LIMIT)return true;
        if(is(d))for(var child:children(d))if(tooDeep(child,depth+1))return true;
        return false;
    }
    static Change wrap(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel model,Set<Integer> selection,int depth){
        String why=reason(data,selection,depth);
        if(!why.isEmpty())throw new IllegalArgumentException(why);
        var range=StudioEdit.range(data,selection);
        var rows=new EffectEditorLayout();
        var layers=new ArrayList<JsonObject>();
        var byTrack=new HashMap<String,List<Integer>>();
        for(int i:selection)byTrack.computeIfAbsent(model.position(i).trackId,k->new ArrayList<>()).add(i);
        for(var track:model.tracks()){
            var indices=byTrack.get(track.id);
            if(indices==null)continue;
            indices.sort(Comparator.comparingDouble(i->StudioEdit.start(data.get(i))));
            if(track.locked)throw new IllegalArgumentException("所选轨道已锁定");
            rows.tracks.add(track.copy());
            for(int i:indices){
                var layer=data.get(i).deepCopy();StudioEdit.detach(layer);
                double at=StudioEdit.start(layer)-range.start();
                layer.addProperty("beat",at);
                layers.add(layer);
                rows.positions.add(new EffectEditorLayout.Position(track.id,at,model.position(i).denominator));
            }
        }
        var used=new HashSet<String>();
        for(var obj:data)if(is(obj))used.add(name(obj));
        int number=1;while(used.contains("复合片段 "+number))number++;
        var clip=create("复合片段 "+number,range.start(),range.length(),layers,rows);
        validate(clip,depth);
        var next=replace(chart,data,model,selection,List.of(clip),List.of(rows.tracks.getFirst().id),null);
        // Keep the owner's lane, remove only now-empty default lanes absorbed by the clip.
        var absorbed=new HashSet<String>();
        for(var row:rows.tracks)if(row.alias==null)absorbed.add(row.id);
        for(var pos:next.layout.positions)absorbed.remove(pos.trackId);
        next.layout.tracks.removeIf(t->absorbed.contains(t.id));
        return next;
    }
    static String unwrapReason(JsonObject d,boolean preserve){
        if(CanvasPicture.is(d))return "自定义画面仅支持在画布中编辑";
        if(!StudioEdit.group(d).isEmpty())return "请先取消组合，再解除复合片段";
        if(hasLockedLayer(d,preserve&&!unmodifiedWindow(d)))return "请先解锁片段内部轨道";
        return "";
    }
    private static boolean hasLockedLayer(JsonObject d,boolean recursive){
        var rows=layout(d);
        Set<String> locked=new HashSet<>();
        for(var t:rows.tracks)if(t.locked)locked.add(t.id);
        if(!locked.isEmpty())for(var p:rows.positions)if(locked.contains(p.trackId))return true;
        if(recursive)for(var child:children(d))if(is(child)&&hasLockedLayer(child,true))return true;
        return false;
    }
    private record Layer(JsonObject data,EffectEditorLayout.Position pos){}
    // Baking can drop entire layers outside the trim window. Match surviving text by
    // its entity id rather than assigning positions by the new, shorter list index.
    private static void sources(JsonObject d,Map<String,Layer> layers,EffectEditorLayout rows){
        var local=layout(d);
        rows.tracks.addAll(local.tracks);
        int i=0;
        for(var child:children(d)){
            if(is(child))sources(child,layers,rows);
            else layers.put(entity(child),new Layer(child,local.positions.get(i)));
            i++;
        }
    }
    private static String entity(JsonObject d){return d.getAsJsonObject("properties").get("id").getAsString();}
    static Change unwrap(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel model,int index,boolean preserve){
        var d=data.get(index);
        if(model.locked(model.position(index).trackId))throw new IllegalArgumentException("所选轨道已锁定");
        String why=unwrapReason(d,preserve);
        if(!why.isEmpty())throw new IllegalArgumentException(why);
        var parts=new ArrayList<JsonObject>();
        var rows=layout(d);
        if(preserve&&!unmodifiedWindow(d)){
            rows=new EffectEditorLayout();
            var sources=new HashMap<String,Layer>();
            sources(d,sources,rows);
            for(var copy:flatten(d)){
                var layer=sources.get(entity(copy));
                if(layer==null)throw new IllegalArgumentException("未找到原文本图层");
                if(layer.data.has("editGroup"))copy.add("editGroup",layer.data.get("editGroup"));
                rows.positions.add(layer.pos);
                parts.add(copy);
            }
        }else{
            for(var value:children(d)){
                var child=value.deepCopy();
                child.addProperty("beat",origin(d)+StudioEdit.start(child));
                parts.add(child);
            }
        }
        Map<String,String> groupIds=new HashMap<>();
        for(var child:parts){
            if(child.has("editGroup"))child.addProperty("editGroup",groupIds.computeIfAbsent(
                    StudioEdit.group(child),ignored->UUID.randomUUID().toString()));
            if(StudioEdit.start(child)<0||StudioEdit.end(child)>cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart)+1e-7)
                throw new IllegalArgumentException("还原后超出歌曲范围，请先移动片段");
            EffectClips.detachCopy(child);
        }
        return replace(chart,data,model,Set.of(index),parts,rows.positions.stream().map(p->p.trackId).toList(),rows);
    }
    private static Change replace(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel model,
                                  Set<Integer> selection,List<JsonObject> parts,List<String> preferred,EffectEditorLayout source){
        var next=new ArrayList<>(data);
        var plan=model.snapshot();
        if(source!=null){
            var wanted=new HashSet<>(preferred);
            int insert=plan.tracks.size();
            for(var t:source.tracks){
                if(!wanted.remove(t.id))continue;
                var existing=model.track(t.id);
                if(existing==null)plan.tracks.add(insert++,t.copy());
                else if(TEXT.equals(existing.type)){
                    for(int i=0;i<plan.tracks.size();i++)if(t.id.equals(plan.tracks.get(i).id)){insert=i+1;break;}
                }
            }
        }
        var rows=new EffectTrackLayoutModel(null,true);rows.restore(plan);
        for(int i:selection.stream().sorted(Comparator.reverseOrder()).toList()){
            next.remove(i);rows.removeEvent(i);
        }
        int first=next.size();
        for(var part:parts){
            EffectClips.compile(chart,part);
            int index=next.size()-first;
            var lanes=new LinkedHashSet<String>();
            if(index<preferred.size())lanes.add(preferred.get(index));
            if(source==null)for(var t:rows.tracks())if(TEXT.equals(t.type))lanes.add(t.id);
            String dest=null;
            search:for(String id:lanes){
                if(!rows.hasTrack(id,TEXT)||rows.locked(id)||rows.track(id).drawing())continue;
                for(int j=0;j<next.size();j++)if(id.equals(rows.position(j).trackId)
                        &&StudioEdit.intersects(StudioEdit.start(part),StudioEdit.end(part),next.get(j)))continue search;
                dest=id;break;
            }
            if(dest==null)dest=rows.addTrack(TEXT).id;
            int denominator=source==null?Math.clamp(chart.divisionsPerBeat,1,32):source.positions.get(index).denominator;
            rows.addEvent(TEXT,StudioEdit.start(part),denominator,dest);
            next.add(part);
        }
        return new Change(next,rows.snapshot(),first);
    }
}
