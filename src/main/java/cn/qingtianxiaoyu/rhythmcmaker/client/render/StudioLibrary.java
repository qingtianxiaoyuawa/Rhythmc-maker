package cn.qingtianxiaoyu.rhythmcmaker.client.render;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;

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
    boolean textOnly;
    private final ImString filter=new ImString(100),name=new ImString(128);
    private JsonObject local,dragging,pending;
    private List<JsonObject> factory;
    private final Map<Integer,Integer> tracks=new LinkedHashMap<>();
    private final Map<String,ImString> arenas=new LinkedHashMap<>();
    private boolean presets,seconds,loaded,cancelledDrag;
    EffectClipboard.Paste preview(){return preview;}
    // Show rejected strips and the proposed extra lanes even before a real row exists.
    void previewOverlay(float left,float width,float top,float bottom,double lo,double hi,int count,
                        EffectTrackLayoutModel model){
        if(dragging==null||previousBeat<0)return;
        var draw=ImGui.getForegroundDrawList();
        float unit=(float)(width/(hi-lo));
        int index=0;
        var extra=new LinkedHashMap<String,Integer>();
        draw.pushClipRect(left,top,left+width,bottom,true);
        try{
            for(var value:dragging.getAsJsonArray("strips")){
                var strip=value.getAsJsonObject();
                var d=strip.getAsJsonObject("data");
                double at=previousBeat+StudioEdit.start(d);
                String id=EffectClips.type(d)+":"+strip.get("lane").getAsInt();
                if(preview!=null){
                    var pos=preview.layout().positions.get(count+index++);
                    if(model.track(pos.trackId)!=null)continue;
                    at=pos.beat;id=pos.trackId;
                }
                int lane=extra.computeIfAbsent(id,key->extra.size());
                float y=preview==null?ImGui.getMousePosY()+lane*22:bottom-13-lane*22;
                float x=left+(float)(at-lo)*unit;
                float end=x+Math.max(9,unit*(float)EffectClips.span(d));
                draw.addRectFilled(x,y-9,end,y+9,preview==null?0x885850dd:0x88ee9d41,4);
                draw.addRect(x,y-9,end,y+9,preview==null?0xff8074ff:0xffffd997,4);
                if(preview!=null){
                    String t=EffectClips.type(d);
                    var def=cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectTypeRegistry.getInstance().find(t);
                    int number=0;
                    for(var row:preview.layout().tracks)if(t.equals(row.type)){number++;if(row.id.equals(id))break;}
                    draw.addText(left+5,y-8,0xffffd997,"+ "+(def==null?t:def.displayName())+" · "+number);
                }
            }
        }finally{draw.popClipRect();}
    }
    private String message="",previousRow;
    private double previousBeat=-1;
    private long previousRevision;
    private EffectClipboard.Paste preview;
    private String previewError;
    private Consumer<String> notify;

    private void load(ChartManifest chart){
        if(loaded)return;
        loaded=true;
        factory=StudioPresets.catalog(chart);fetchScenes();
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
            if(textOnly&&!StudioPresets.textOnly(value))throw new IllegalArgumentException("片段内部只能导入文本展示实体预设");
            value.addProperty("name",title);next.add(title,value);
        }
        try{
            StudioPresetFiles.store(next);local=next;message="本地预设已更新";
        }catch(IOException e){message="未保存："+e.getMessage();}
    }

    static final String SAVE_SELECTION="保存所选为预设";
    private String saveError="";
    void saveDialog(boolean request,boolean dismiss,ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,Set<Integer> selection){
        if(request){
            load(chart);
            saveError="";
            ImGui.openPopup(SAVE_SELECTION);
        }
        if(!ImGui.beginPopupModal(SAVE_SELECTION,imgui.flag.ImGuiWindowFlags.AlwaysAutoResize))return;
        if(dismiss){ImGui.closeCurrentPopup();ImGui.endPopup();return;}
        if(local==null)ImGui.textDisabled("本地预设库不可读，已停止写入");
        else{
            ImGui.textDisabled("保存 "+selection.size()+" 个事件，保留相对拍点和组合关系");
            if(ImGui.isWindowAppearing())ImGui.setKeyboardFocusHere();
            ImGui.inputText("名称",name);
            ImGui.inputText("分类（可选）",categoryName);
            if(!saveError.isEmpty())ImGui.textWrapped(saveError);
            if(ImGui.button("保存")){
                try{
                    var item=StudioPresets.capture(name.get().strip(),chart,data,layout,selection);
                    categorize(item,categoryName.get());
                    var before=local;
                    save(item,null,chart);
                    if(local==before)saveError=message;
                    else{notify.accept("预设已保存");ImGui.closeCurrentPopup();}
                }catch(IllegalArgumentException invalid){saveError=invalid.getMessage();}
            }
            ImGui.sameLine();
        }
        if(ImGui.button("取消"))ImGui.closeCurrentPopup();
        ImGui.endPopup();
    }

    record Browser(boolean presets,String filter){}
    Browser browser(){return new Browser(presets,filter.get());}
    void restoreBrowser(Browser state){
        presets=state.presets();filter.set(state.filter());message="";
    }

    boolean matches(String type,String title){
        String query=filter.get().strip().toLowerCase(Locale.ROOT);
        return query.isEmpty()||(type+" "+title).toLowerCase(Locale.ROOT).contains(query);
    }
    boolean dragging(){return dragging!=null;}
    boolean cancel(){
        if(dragging==null&&pending==null)return false;
        if(mapping){cancelMapping=true;return true;}
        cancelledDrag=dragging!=null;dragging=null;pending=null;preview=null;return true;
    }

    private void placement(JsonObject preset,boolean byTime){
        pending=preset;seconds=byTime;placementBeat=Double.NaN;placementRow=null;mapping=false;
        arenas.clear();tracks.clear();
        for(var v:preset.getAsJsonArray("strips")){
            var d=v.getAsJsonObject().getAsJsonObject("data");
            var p=d.getAsJsonObject("properties");
            if(p.has("arena")){
                String a=p.get("arena").getAsString();
                arenas.put(a,new ImString(a,Math.max(256,a.length()*4+8)));
            }
            if(TextCompound.is(d))StudioPresets.bindLayers(d,id->{binding(id.getAsInt());return id.getAsInt();},false);
            if(p.has("track"))binding(p.get("track").getAsInt());
            if(p.has("tracks"))for(var id:p.getAsJsonArray("tracks"))binding(id.getAsInt());
            if(d.has("frames"))for(var item:d.getAsJsonArray("frames")){
                var k=item.getAsJsonObject();
                if("track".equals(k.get("channel").getAsString()))binding(k.get("value").getAsInt());
            }
        }
    }
    private void binding(int id){if(id>=0)tracks.put(id,id);}

    private final ImString categoryName=new ImString(96);
    private List<StudioPresetFiles.Scene> scenes=List.of();
    private Set<String> validScenes=Set.of();
    private boolean loadingScenes,mapping,cancelMapping;
    private double placementBeat;
    private String placementRow;
    private static final LinkedHashSet<String> recent=new LinkedHashSet<>();
    private static final Set<String> favorites=new HashSet<>();

    private static String ref(JsonObject p){return p.get("name").getAsString()+"#"+StudioPresets.icon(p);}
    private static void remember(JsonObject p){
        recent.remove(ref(p));recent.addFirst(ref(p));
        if(recent.size()>12)recent.removeLast();
    }
    private static void categorize(JsonObject p,String field){
        String value=field.strip();
        if(!value.isEmpty())p.addProperty("category",value);
    }

    private void fetchScenes(){
        loadingScenes=true;
        StudioPresetFiles.choices(list->{
            scenes=list;var counts=new HashMap<String,Integer>();
            for(var s:list){
                counts.merge(s.id(),1,Integer::sum);
                if(!s.id().equals(s.name()))counts.merge(s.name(),1,Integer::sum);
            }
            counts.values().removeIf(n->n!=1);
            validScenes=Set.copyOf(counts.keySet());
            loadingScenes=false;previousBeat=-1;
        },error->{message=error;loadingScenes=false;previousBeat=-1;});
    }
    private boolean missing(ChartManifest chart){
        for(int id:tracks.values())if(chart.tracks.stream().noneMatch(t->t.id==id))return true;
        for(var e:arenas.values()){
            String name=e.get();
            String target=chart.arenaBindings==null?name:chart.arenaBindings.getOrDefault(name,name);
            if(!validScenes.contains(target))return true;
        }
        return false;
    }

    private void panel(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,
                       double head,Consumer<EffectClipboard.Paste> apply){
        if(pending==null)return;
        if(Double.isNaN(placementBeat))placementBeat=head;
        if(!arenas.isEmpty()&&loadingScenes){ImGui.textDisabled("正在检查场景引用…");return;}
        boolean mapped=mapping||missing(chart);
        if(mapped){
            if(!mapping){ImGui.openPopup("预设引用映射");mapping=true;}
            if(!ImGui.beginPopupModal("预设引用映射",imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)){
                pending=null;mapping=false;cancelMapping=false;return;
            }
            boolean confirm=false;
            try{
                if(cancelMapping){cancelMapping=false;pending=null;mapping=false;ImGui.closeCurrentPopup();return;}
                ImGui.text(String.format(Locale.ROOT,"目标 Beat %.5f · 请指定缺失引用",placementBeat));
                ImGui.beginChild("##links",Math.min(430,ImGui.getIO().getDisplaySizeX()*.7f),
                        Math.min(280,ImGui.getIO().getDisplaySizeY()*.45f),false);
                for(var binding:tracks.entrySet()){
                    boolean known=chart.tracks.stream().anyMatch(t->t.id==binding.getValue());
                    if(ImGui.beginCombo("原 Track "+binding.getKey(),known?"Track "+binding.getValue():"未匹配")){
                        for(var t:chart.tracks)if(ImGui.selectable("Track "+t.id,t.id==binding.getValue()))binding.setValue(t.id);
                        ImGui.endCombo();
                    }
                }
                int i=0;
                for(var e:arenas.entrySet()){
                    ImGui.textWrapped("原场景 · "+e.getKey());
                    if(ImGui.beginCombo("场景##"+i++,e.getValue().get())){
                        for(var s:scenes)if(ImGui.selectable(s.name()+"##"+s.id(),s.id().equals(e.getValue().get())))e.getValue().set(s.id());
                        ImGui.endCombo();
                    }
                }
                ImGui.endChild();
                if(ImGui.button("取消")){pending=null;mapping=false;ImGui.closeCurrentPopup();}
                ImGui.sameLine();ImGui.beginDisabled(missing(chart));
                if(ImGui.button("确认放置")){confirm=true;mapping=false;ImGui.closeCurrentPopup();}
                ImGui.endDisabled();
            }finally{ImGui.endPopup();}
            if(!confirm)return;
        }
        var map=new HashMap<String,String>();
        arenas.forEach((id,value)->map.put(id,value.get()));
        try{
            var source=StudioPresets.prepare(pending,chart,placementBeat,seconds,tracks,map);
            source.sceneChoices(validScenes);
            apply.accept(source.plan(chart,data,layout,placementBeat,placementRow));
            remember(pending);message="";
        }catch(RuntimeException invalid){message="未放置："+invalid.getMessage();}
        pending=null;
    }

    private void cards(String section,List<JsonObject> items,ChartManifest chart,List<JsonObject> data,
                       EffectTrackLayoutModel layout,Set<Integer> selection){
        if(items.isEmpty())return;
        ImGui.pushID(section);
        ImGui.setNextItemOpen(true,imgui.flag.ImGuiCond.Once);
        if(ImGui.treeNode(section)){
            int index=0;
            for(var p:items){
                ImGui.pushID(index++);
                var title=p.get("name").getAsString();
                tile(title,p,local!=null&&local.get(title)==p,chart,data,layout,selection);
                ImGui.popID();
            }
            ImGui.treePop();
        }
        ImGui.popID();
    }


    private void tile(String label,JsonObject preset,boolean own,ChartManifest chart,List<JsonObject> data,
                      EffectTrackLayoutModel layout,Set<Integer> selected){
        String type=StudioPresets.icon(preset);
        ImGui.pushID(label);
        try{
            EffectLibraryTile.draw(type,label,true);
            if(ImGui.isItemHovered()){
                if(!ImGui.isMouseClicked(1)&&!ImGui.isPopupOpen("预设操作"))
                    ImGui.setTooltip(label+" · 双击插入 / 拖到时间轴 / 右键更多");
                if(ImGui.isMouseDoubleClicked(0))placement(preset,false);
                if(ImGui.isMouseClicked(1))ImGui.openPopup("预设操作");
            }
            if(!cancelledDrag&&ImGui.isItemActive()&&ImGui.isMouseDragging(0)&&dragging==null){
                dragging=preset;previousBeat=-1;preview=null;previewError=null;
            }
            if(ImGui.beginPopup("预设操作")){
                try{
                    if(ImGui.menuItem("导出 JSON"))StudioPresetFiles.export(preset.deepCopy(),notify);
                    if(local!=null&&ImGui.menuItem("按名称栏另存为")){
                        var copy=preset.deepCopy();copy.addProperty("name",name.get());categorize(copy,categoryName.get());save(copy,null,chart);
                    }
                    if(!own&&ImGui.menuItem(favorites.contains(ref(preset))?"取消收藏":"收藏")){
                        if(!favorites.remove(ref(preset)))favorites.add(ref(preset));
                    }
                    if(own){
                        if(ImGui.menuItem("使用分类栏修改分类")){
                            var copy=preset.deepCopy();copy.remove("category");categorize(copy,categoryName.get());save(copy,label,chart);
                        }
                        if(ImGui.menuItem("用名称栏重命名")){
                            var copy=preset.deepCopy();copy.addProperty("name",name.get());save(copy,label,chart);
                        }
                        if(ImGui.menuItem("用所选事件更新")){
                            var update=StudioPresets.capture(label,chart,data,layout,selected);
                            for(String field:List.of("category","pinned"))if(preset.has(field))update.add(field,preset.get(field));
                            save(update,label,chart);
                        }
                        if(ImGui.menuItem(preset.has("pinned")?"取消收藏":"收藏")){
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
            ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-50));
            ImGui.inputText("分类",categoryName);
            if(ImGui.smallButton("保存所选")){
                try{var item=StudioPresets.capture(name.get(),chart,data,layout,selected);
                    categorize(item,categoryName.get());save(item,null,chart);}
                catch(RuntimeException invalid){message="未保存："+invalid.getMessage();}
            }
            ImGui.sameLine();
            if(ImGui.smallButton("导入"))StudioPresetFiles.open(value->save(value,null,chart),notice);
        }
        panel(chart,data,layout,head,apply);
        if(!message.isBlank())ImGui.textWrapped(message);
        var sections=new LinkedHashMap<String,List<JsonObject>>();
        var all=new ArrayList<JsonObject>();
        if(local!=null)for(var e:local.entrySet())all.add(e.getValue().getAsJsonObject());
        all.addAll(factory);
        if(textOnly)all.removeIf(p->!StudioPresets.textOnly(p));
        if(!filter.get().isBlank()){
            // A collapsed category must not hide matches. Do not change its saved open state.
            ImGui.pushID("preset-search");
            int matches=0;
            for(var preset:all){
                String title=preset.get("name").getAsString();
                if(!matches(StudioPresets.icon(preset),title+" "+StudioPresets.category(preset)))continue;
                boolean own=local!=null&&local.get(title)==preset;
                ImGui.pushID(own?"local":"builtin");
                tile(title,preset,own,chart,data,layout,selected);
                ImGui.popID();
                matches++;
            }
            if(matches==0)ImGui.textDisabled("没有匹配的预设");
            ImGui.popID();
            return true;
        }
        var used=new ArrayList<JsonObject>();
        for(String id:recent)for(var p:all)if(id.equals(ref(p)))used.add(p);
        cards("最近使用",used,chart,data,layout,selected);
        cards("收藏",all.stream().filter(p->p.has("pinned")||favorites.contains(ref(p))).toList(),chart,data,layout,selected);
        for(var p:all){
            String prefix=factory.stream().anyMatch(item->item==p)?"内置 · ":"我的 · ";
            sections.computeIfAbsent(prefix+StudioPresets.category(p),k->new ArrayList<>()).add(p);
        }
        for(var e:sections.entrySet())cards(e.getKey(),e.getValue(),chart,data,layout,selected);
        return true;
    }

    void drop(ChartManifest chart,List<JsonObject> data,EffectTrackLayoutModel layout,double beat,String row,
              Consumer<EffectClipboard.Paste> apply){
        if(dragging==null)return;
        if(beat!=previousBeat||!Objects.equals(row,previousRow)||layout.revision()!=previousRevision){
            previousBeat=beat;previousRow=row;previousRevision=layout.revision();
            preview=null;previewError=null;
            if(beat>=0)try{
                var source=StudioPresets.prepare(dragging,chart,beat,false,Map.of(),Map.of());
                source.sceneChoices(validScenes);
                preview=source.plan(chart,data,layout,beat,row);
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
            if(ImGui.isMouseReleased(0)&&beat>=0){
                if(preview!=null){apply.accept(preview);remember(dragging);}
                else{
                    placement(dragging,false);placementBeat=beat;placementRow=row;
                    if(!missing(chart)){pending=null;notify.accept(Objects.toString(previewError,"未放置"));}
                }
            }
            dragging=null;preview=null;
        }
    }
}
