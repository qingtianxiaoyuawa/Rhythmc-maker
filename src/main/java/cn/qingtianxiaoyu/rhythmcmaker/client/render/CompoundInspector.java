package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import imgui.ImGui;
import imgui.type.ImString;
import java.util.*;

final class CompoundInspector {
    static final int ACCENT=0xffff9a99;
    private JsonObject rename;
    void requestRename(JsonObject d){rename=d;}
    boolean renaming(JsonObject d){return rename!=null&&rename==d;}
    void cancelRename(){rename=null;}
    void refresh(JsonObject child){fields.remove(child);}
    private JsonObject owner;
    private ImString title;
    private final Map<JsonObject,ImString> fields=new IdentityHashMap<>();
    void render(JsonObject d,ClipInspector inspector,double beat,Runnable before,Runnable changed,Runnable enter){
        var meta=TextCompound.info(d);
        var p=d.getAsJsonObject("properties");
        if(owner!=d){
            owner=d;fields.clear();title=new ImString(TextCompound.name(d),Math.max(256,TextCompound.name(d).length()*4+8));
        }
        boolean focus=rename==d;
        rename=null;
        if(focus){ImGui.setScrollY(0);ImGui.setKeyboardFocusHere();}
        ImGui.setNextItemWidth(-1);
        if(ImGui.inputText("##name",title,imgui.flag.ImGuiInputTextFlags.AutoSelectAll)&&!title.get().isBlank()){
            before.run();meta.addProperty("name",title.get().strip());p.addProperty("text",title.get().strip());changed.run();
        }
        if(ImGui.isItemDeactivated()&&title.get().isBlank())title.set(TextCompound.name(d));
        boolean picture=CanvasPicture.is(d);
        if(ImGui.button(picture?"编辑画面":"进入复合片段",-1,0))enter.run();
        var panel=inspector.panel;
        panel.header(d,null,List.of());
        if(panel.motion()){
            if(panel.animations(d,beat,before))changed.run();
        }else if(panel.show("text")){
            ImGui.textDisabled("快速修改 · 图层初始文字");
            text(d,before,changed);
        }else if(panel.show("track")){
            boolean original=!meta.has("follow");
            if(!picture&&ImGui.checkbox("保留各图层跟随设置",original)){
                before.run();
                if(original)meta.addProperty("follow",-1);else meta.remove("follow");
                changed.run();
            }
            if(picture||meta.has("follow")){
                var value=panel.follow(original?-1:meta.get("follow").getAsInt());
                if(value!=null){before.run();meta.add("follow",value);changed.run();}
            }
        }else{
            for(String ch:List.of("position","rotation","scale","targetOpacity")){
                if(!panel.show(ch))continue;
                ImGui.pushID(ch);
                if(!inspector.fieldControls(d,ch,beat,before,changed)){
                    if(ch.equals("targetOpacity")){
                        var opacity=InspectorPanel.scalar(ch,p.get(ch).getAsInt(),0,255,true);
                        if(opacity!=null){before.run();p.addProperty(ch,Math.clamp(opacity.intValue(),0,255));changed.run();}
                    }else{
                        var v=InspectorPanel.vector(ch,p.getAsJsonArray(ch),false);
                        if(v!=null){before.run();p.add(ch,v);changed.run();}
                    }
                }
                ImGui.popID();
            }
        }
    }
    private void text(JsonObject d,Runnable before,Runnable changed){
        int i=0;
        var layout=TextCompound.layout(d);
        var locked=new HashSet<String>();
        for(var t:layout.tracks)if(t.locked)locked.add(t.id);
        var layers=TextCompound.children(d);
        var groups=new HashSet<String>();
        for(int j=0;j<layers.size();j++)if(locked.contains(layout.positions.get(j).trackId))
            groups.add(StudioEdit.group(layers.get(j)));
        groups.remove("");
        for(var child:layers){
            boolean readOnly=locked.contains(layout.positions.get(i).trackId)||groups.contains(StudioEdit.group(child));
            ImGui.beginDisabled(readOnly);
            ImGui.pushID(++i);
            if(TextCompound.is(child)){
                if(ImGui.treeNode(TextCompound.name(child))){text(child,before,changed);ImGui.treePop();}
            }else{
                var p=child.getAsJsonObject("properties");
                var f=fields.computeIfAbsent(child,k->new ImString(p.get("text").getAsString(),Math.max(4096,p.get("text").getAsString().length()*4+64)));
                ImGui.textDisabled("图层 "+i);
                ImGui.setNextItemWidth(-1);
                if(ImGui.inputTextMultiline("##text",f,-1,ImGui.getTextLineHeight()*2+10)){
                    before.run();p.addProperty("text",f.get());changed.run();
                }
            }
            ImGui.popID();ImGui.endDisabled();
        }
    }
}
