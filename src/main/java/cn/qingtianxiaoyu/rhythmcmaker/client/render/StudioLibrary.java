package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.StudioPresetFiles;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import com.google.gson.*;
import imgui.ImGui;
import imgui.type.ImString;
import java.util.*;
import java.io.IOException;
import java.util.function.Consumer;

/** Per-screen UI state. Dragging computes a detached plan, never mutates the live timeline. */
final class StudioLibrary {
    private final ImString filter=new ImString(100),name=new ImString(128);
    private JsonObject local,dragging,pending;
    private List<JsonObject> factory;
    private final Map<Integer,Integer> tracks=new LinkedHashMap<>();
    private final Map<String,ImString> arenas=new LinkedHashMap<>();
    private boolean presets,seconds,loaded,cancelledDrag;
    EffectClipboard.Paste preview(){return preview;}
    private String message="",previousRow;
    private double previousBeat=-1;
    private long previousRevision;
    private EffectClipboard.Paste preview;
    private String previewError;
    private Consumer<String> notify;

    private void load(ChartManifest chart){
        if(loaded)return;
        loaded=true;
        factory=StudioPresets.builtins(chart);
        try{
            var library=StudioPresetFiles.load();
            for(var entry:library.entrySet())StudioPresets.check(entry.getValue().getAsJsonObject(),chart);
            local=library;
        }catch(IOException|RuntimeException invalid){message="本地预设库不可读，已停止写入";}
    }
    private void save(JsonObject value,String replace,ChartManifest chart){
        if(local==null)return;
        var next=local.deepCopy();
        if(replace!=null)next.remove(replace);
        if(value!=null){
            String title=value.get("name").getAsString().strip();
            if(title.isEmpty()||title.length()>48||next.has(title))throw new IllegalArgumentException("名称为空、超过 48 字或已存在");
            StudioPresets.check(value,chart);
            value.addProperty("name",title);next.add(title,value);
        }
        try{
            StudioPresetFiles.store(next);local=next;message="本地预设已更新";
        }catch(IOException e){message="未保存："+e.getMessage();}
    }

    boolean matches(String type,String title){
        String query=filter.get().strip().toLowerCase(Locale.ROOT);
        return query.isEmpty()||(type+" "+title).toLowerCase(Locale.ROOT).contains(query);
    }
    boolean dragging(){return dragging!=null;}
    boolean cancel(){
        if(dragging==null&&pending==null)return false;
        cancelledDrag=dragging!=null;dragging=null;pending=null;preview=null;return true;
    }

    private void placement(JsonObject preset,boolean byTime){
        pending=preset;seconds=byTime;
        arenas.clear();tracks.clear();
        for(var v:preset.getAsJsonArray("strips")){
            var d=v.getAsJsonObject().getAsJsonObject("data");
            var p=d.getAsJsonObject("properties");
            if(p.has("arena")){
                String a=p.get("arena").getAsString();
                arenas.put(a,new ImString(a,Math.max(256,a.length()*4+8)));
            }
            if(p.has("track"))binding(p.get("track").getAsInt());
            if(p.has("tracks"))for(var id:p.getAsJsonArray("tracks"))binding(id.getAsInt());
            if(d.has("frames"))for(var item:d.getAsJsonArray("frames")){
                var k=item.getAsJsonObject();
                if("track".equals(k.get("channel").getAsString()))binding(k.get("value").getAsInt());
            }
        }
    }
    private void binding(int id){if(id>=0)tracks.put(id,id);}

    private void panel(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,
                       double head,Consumer<EffectClipboard.Paste> apply){
        if(pending==null)return;
        boolean mapped=!tracks.isEmpty()||!arenas.isEmpty();
        if(mapped){
            ImGui.separator();
            ImGui.textWrapped("确认预设绑定 · "+pending.get("name").getAsString());
            for(var binding:tracks.entrySet()){
                if(ImGui.beginCombo("原 "+binding.getKey(),"Track "+binding.getValue())){
                    for(var t:chart.tracks)if(ImGui.selectable("Track "+t.id,t.id==binding.getValue()))binding.setValue(t.id);
                    ImGui.endCombo();
                }
            }
            int i=0;
            for(var e:arenas.entrySet()){
                ImGui.textWrapped("原场景 · "+e.getKey());
                ImGui.inputText("场景##"+i++,e.getValue());
            }
            if(ImGui.smallButton("取消")){pending=null;return;}
            ImGui.sameLine();if(!ImGui.smallButton("放置到播放头"))return;
        }
        var map=new HashMap<String,String>();
        arenas.forEach((id,value)->map.put(id,value.get()));
        try{
            var source=StudioPresets.prepare(pending,chart,head,seconds,tracks,map);
            apply.accept(source.plan(chart,data,layout,head,null));
            pending=null;message="";
        }catch(RuntimeException invalid){
            if(!mapped)pending=null;
            message="未放置："+invalid.getMessage();
        }
    }

    private void tile(String label,JsonObject preset,boolean own,ChartManifest chart,List<JsonObject> data,
                      EffectTrackLayoutModel layout,Set<Integer> selected){
        String type=StudioPresets.icon(preset);
        if(!matches(type,label))return;
        ImGui.pushID(label);
        try{
            EffectLibraryTile.draw(type,label,true);
            if(ImGui.isItemHovered()){
                ImGui.setTooltip(label+" · 双击插入 / 拖到时间轴 / 右键更多");
                if(ImGui.isMouseDoubleClicked(0))placement(preset,false);
                if(ImGui.isMouseClicked(1))ImGui.openPopup("预设操作");
            }
            if(!cancelledDrag&&ImGui.isItemActive()&&ImGui.isMouseDragging(0)&&dragging==null){
                dragging=preset;previousBeat=-1;preview=null;previewError=null;
            }
            if(ImGui.beginPopup("预设操作")){
                try{
                    if(ImGui.menuItem("按拍插入"))placement(preset,false);
                    if(ImGui.menuItem("按原秒数插入"))placement(preset,true);
                    if(ImGui.menuItem("导出 JSON"))StudioPresetFiles.export(preset.deepCopy(),notify);
                    if(own){
                        if(ImGui.menuItem("用名称栏重命名")){
                            var copy=preset.deepCopy();copy.addProperty("name",name.get());save(copy,label,chart);
                        }
                        if(ImGui.menuItem("用所选事件更新"))save(StudioPresets.capture(label,chart,data,layout,selected),label,chart);
                        if(ImGui.menuItem(preset.has("pinned")?"取消置顶":"置顶")){
                            var copy=preset.deepCopy();
                            if(copy.has("pinned"))copy.remove("pinned");else copy.addProperty("pinned",true);
                            save(copy,label,chart);
                        }
                        if(ImGui.beginMenu("删除")){
                            if(ImGui.menuItem("确认删除本地预设"))save(null,label,chart);
                            ImGui.endMenu();
                        }
                    }
                }catch(RuntimeException invalid){message="未修改："+invalid.getMessage();}
                finally{ImGui.endPopup();}
            }
        }finally{ImGui.popID();}
    }

    boolean render(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,Set<Integer> selected,
                   double head,Consumer<EffectClipboard.Paste> apply,Consumer<String> notice){
        notify=notice;
        if(!ImGui.isMouseDown(0))cancelledDrag=false;
        if(ImGui.smallButton("特效"))presets=false;
        ImGui.sameLine();if(ImGui.smallButton("预设"))presets=true;
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-50));
        ImGui.inputText("搜索",filter);
        if(!presets)return false;
        load(chart);
        if(local!=null){
            ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-50));
            ImGui.inputText("名称",name);
            if(ImGui.smallButton("保存所选")){
                try{save(StudioPresets.capture(name.get(),chart,data,layout,selected),null,chart);}
                catch(RuntimeException invalid){message="未保存："+invalid.getMessage();}
            }
            ImGui.sameLine();
            if(ImGui.smallButton("导入"))StudioPresetFiles.open(value->save(value,null,chart),notice);
        }
        panel(chart,data,layout,head,apply);
        if(!message.isBlank())ImGui.textWrapped(message);
        if(local!=null&&!local.entrySet().isEmpty()){
            ImGui.textDisabled("我的预设");
            ImGui.pushID("local");
            for(boolean pinned:new boolean[]{true,false})for(var e:local.entrySet()){
                var value=e.getValue().getAsJsonObject();
                if(value.has("pinned")==pinned)tile(e.getKey(),value,true,chart,data,layout,selected);
            }
            ImGui.popID();
        }
        ImGui.textDisabled("内置预设");
        for(var p:factory)tile(p.get("name").getAsString(),p,false,chart,data,layout,selected);
        return true;
    }

    void drop(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,double beat,String row,
              Consumer<EffectClipboard.Paste> apply){
        if(dragging==null)return;
        if(beat!=previousBeat||!Objects.equals(row,previousRow)||layout.revision()!=previousRevision){
            previousBeat=beat;previousRow=row;previousRevision=layout.revision();
            preview=null;previewError=null;
            if(beat>=0)try{
                preview=StudioPresets.prepare(dragging,chart,beat,false,Map.of(),Map.of()).plan(chart,data,layout,beat,row);
            }catch(RuntimeException invalid){previewError=invalid.getMessage();}
        }
        if(beat>=0){
            float x=ImGui.getMousePosX()+12,y=ImGui.getMousePosY()-27;
            int added=preview==null?0:preview.layout().tracks.size()-layout.tracks().size();
            var draw=ImGui.getForegroundDrawList();
            draw.addRectFilled(x,y-14,x+96,y+14,preview==null?0xcc504ac8:0xccdf9040,5);
            draw.addText(x+6,y-8,0xffffffff,preview==null?"不可放置":added>0?"新增 "+added+" 轨":"放置");
            if(previewError!=null)ImGui.setTooltip(previewError);
        }
        if(!ImGui.isMouseDown(0)){
            if(ImGui.isMouseReleased(0)&&preview!=null&&beat>=0)apply.accept(preview);
            else if(previewError!=null)notify.accept(previewError);
            dragging=null;preview=null;
        }
    }
}
