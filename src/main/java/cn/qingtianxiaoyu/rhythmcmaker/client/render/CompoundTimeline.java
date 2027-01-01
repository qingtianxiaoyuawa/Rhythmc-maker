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
            if(!TEXT.equals(EffectClips.type(d)))other++;
            if(d.has("editGroup"))groups.add(StudioEdit.group(d));
        }
        if(other>0)return "复合片段仅支持文本展示实体，含 "+other+" 个其他特效";
        if(depth>=LIMIT)return "复合片段最多嵌套 8 层";
        for(int i=0;i<data.size();i++)if(groups.contains(StudioEdit.group(data.get(i)))&&!selection.contains(i))
            return "请选中整个组合或先取消组合";
        return "";
    }
    static Change wrap(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel model,Set<Integer> selection,int depth){
        String why=reason(data,selection,depth);
        if(!why.isEmpty())throw new IllegalArgumentException(why);
        var range=StudioEdit.range(data,selection);
        var rows=new EffectEditorLayout();
        var layers=new ArrayList<JsonObject>();
        for(var track:model.tracks()){
            var indices=selection.stream().filter(i->track.id.equals(model.position(i).trackId))
                    .sorted(Comparator.comparingDouble(i->StudioEdit.start(data.get(i)))).toList();
            if(indices.isEmpty())continue;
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
        var next=replace(chart,data,model,selection,List.of(clip),List.of(rows.tracks.getFirst().id));
        // Keep the owner's lane, remove only now-empty default lanes absorbed by the clip.
        for(var row:rows.tracks)if(row.alias==null&&next.layout.positions.stream().noneMatch(p->row.id.equals(p.trackId)))
            next.layout.tracks.removeIf(t->row.id.equals(t.id));
        return next;
    }
    static Change unwrap(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel model,int index,boolean preserve){
        var d=data.get(index);
        var parts=new ArrayList<JsonObject>();
        var preferred=new ArrayList<String>();
        var rows=layout(d);
        if(preserve&&!unmodifiedWindow(d)){
            var flattened=flatten(d);
            if(children(d).stream().noneMatch(TextCompound::is)&&flattened.size()==children(d).size()){
                for(int i=0;i<flattened.size();i++){
                    var copy=flattened.get(i);
                    var source=children(d).get(i);
                    if(source.has("editGroup"))copy.add("editGroup",source.get("editGroup"));
                    parts.add(copy);preferred.add(rows.positions.get(i).trackId);
                }
            }else parts.addAll(flattened);
        }else{
            for(var value:children(d)){
                var child=value.deepCopy();
                child.addProperty("beat",origin(d)+StudioEdit.start(child));
                preferred.add(rows.positions.get(parts.size()).trackId);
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
        return replace(chart,data,model,Set.of(index),parts,preferred);
    }
    private static Change replace(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel model,
                                  Set<Integer> selection,List<JsonObject> parts,List<String> preferred){
        var next=new ArrayList<>(data);
        var rows=new EffectTrackLayoutModel(null,true);rows.restore(model.snapshot());
        for(int i:selection.stream().sorted(Comparator.reverseOrder()).toList()){
            next.remove(i);rows.removeEvent(i);
        }
        int first=next.size();
        for(var part:parts){
            EffectClips.compile(chart,part);
            int index=next.size()-first;
            var lanes=new LinkedHashSet<String>();
            if(index<preferred.size())lanes.add(preferred.get(index));
            for(var t:rows.tracks())if(TEXT.equals(t.type))lanes.add(t.id);
            String dest=null;
            search:for(String id:lanes){
                if(!rows.hasTrack(id,TEXT)||rows.locked(id))continue;
                for(int j=0;j<next.size();j++)if(id.equals(rows.position(j).trackId)
                        &&StudioEdit.intersects(StudioEdit.start(part),StudioEdit.end(part),next.get(j)))continue search;
                dest=id;break;
            }
            if(dest==null)dest=rows.addTrack(TEXT).id;
            rows.addEvent(TEXT,StudioEdit.start(part),Math.clamp(chart.divisionsPerBeat,1,32),dest);
            next.add(part);
        }
        return new Change(next,rows.snapshot(),first);
    }
}
