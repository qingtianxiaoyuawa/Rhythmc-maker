package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import imgui.ImGui;
import imgui.type.ImString;
import java.util.*;
import org.joml.Vector3d;
import org.joml.Quaterniond;

final class CompoundInspector {
    static final int ACCENT=0xffff9a99;
    private JsonObject rename;
    void requestRename(JsonObject d){rename=d;}
    boolean renaming(JsonObject d){return rename!=null&&rename==d;}
    void cancelRename(){rename=null;}
    private JsonObject owner;
    private ImString title;
    private final Map<JsonObject,ImString> fields=new IdentityHashMap<>();
    private float yaw=.55f,pitch=.35f;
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
        if(ImGui.button("进入复合片段",-1,0))enter.run();
        var panel=inspector.panel;
        panel.header(d,null,List.of());
        if(panel.motion()){
            if(panel.animations(d,beat,before))changed.run();
        }else if(panel.show("text")){
            ImGui.textDisabled("快速修改 · 图层初始文字");
            text(d,before,changed);
        }else if(panel.show("track")){
            boolean original=!meta.has("follow");
            if(ImGui.checkbox("保留各图层跟随设置",original)){
                before.run();
                if(original)meta.addProperty("follow",-1);else meta.remove("follow");
                changed.run();
            }
            if(meta.has("follow")){
                var value=panel.follow(meta.get("follow").getAsInt());
                if(value!=null){before.run();meta.add("follow",value);changed.run();}
            }
        }else{
            if(panel.show("position")){
                diagram(d,beat);
                ImGui.textDisabled("旋转与缩放中心");
                ImGui.setNextItemWidth(-1);
                if(ImGui.beginCombo("##pivot","选取中心…")){
                    var parts=TextCompound.children(d);
                    for(int i=-1;i<parts.size();i++){
                        String label=i<0?"内容中心":(i==0?"首图层":"图层 "+(i+1))+" · "+label(parts.get(i));
                        if(ImGui.selectable(label+"##pivot"+i)){
                            before.run();TextCompound.pivot(d,TextCompound.center(d,i));changed.run();
                        }
                    }
                    ImGui.endCombo();
                }
                if(ImGui.treeNode("自定义中心")){
                    var pivot=InspectorPanel.vector("pivot",meta.getAsJsonArray("pivot"),false);
                    if(pivot!=null){before.run();TextCompound.pivot(d,pivot);changed.run();}
                    ImGui.treePop();
                }
            }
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
    private static String label(JsonObject d){
        String text=TextCompound.is(d)?TextCompound.name(d):d.getAsJsonObject("properties").get("text").getAsString();
        return text.lines().findFirst().orElse("空文本");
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
    private static Vector3d vec(JsonElement v){
        var a=v.getAsJsonArray();
        return new Vector3d(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
    }
    // Pivot-relative orthographic view. Independent of the in-game camera.
    private void diagram(JsonObject d,double beat){
        float w=Math.max(1,ImGui.getContentRegionAvailX()),h=112,x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##diagram",w,h);
        if(ImGui.isItemActive()){
            yaw+=ImGui.getIO().getMouseDeltaX()*.012f;pitch=Math.clamp(pitch+ImGui.getIO().getMouseDeltaY()*.012f,-1.54f,1.54f);
        }
        if(ImGui.isItemHovered())ImGui.setTooltip("左键拖动旋转视图 · 圆点为图层位置，十字为旋转中心");
        var draw=ImGui.getWindowDrawList();
        draw.addRectFilled(x,y,x+w,y+h,0xff252220,5);
        double at=Math.clamp(beat-StudioEdit.start(d),0,EffectClips.span(d));
        var angles=vec(EffectClipFrames.sample(d,"rotation",at,0));
        var scale=vec(EffectClipFrames.sample(d,"scale",at,0));
        var pivot=vec(TextCompound.info(d).get("pivot"));
        var q=new Quaterniond().rotationX(pitch).rotateY(yaw).rotateXYZ(angles.x,angles.y,angles.z);
        var points=new ArrayList<Vector3d>();
        double radius=1;
        for(var child:TextCompound.children(d)){
            double local=at+EffectClips.number(TextCompound.info(d),"in",0)-StudioEdit.start(child);
            var point=vec(EffectClipFrames.sample(child,"position",Math.clamp(local,0,EffectClips.span(child)),0));
            if(TextCompound.is(child))point.add(vec(TextCompound.info(child).get("pivot")));
            point.sub(pivot).mul(scale).rotate(q);points.add(point);radius=Math.max(radius,point.length());
        }
        float cx=x+w*.56f,cy=y+h*.5f,k=(float)(Math.min(w*.34,h*.4)/radius);
        for(var point:points)draw.addCircleFilled(cx+k*(float)point.x,cy-k*(float)point.y,4,ACCENT);
        draw.addLine(cx-6,cy,cx+6,cy,0xffffffff);draw.addLine(cx,cy-6,cx,cy+6,0xffffffff);
        int[] colors={0xff8984ff,0xff9ee586,0xffffba86};
        for(int i=0;i<3;i++){
            var axis=new Vector3d().setComponent(i,1).rotate(q);
            float a=x+26+16*(float)axis.x,b=y+h-28-16*(float)axis.y;
            draw.addLine(x+26,y+h-28,a,b,colors[i],2);
            draw.addText(a-4,b-7,colors[i],"XYZ".substring(i,i+1));
        }
    }
}
