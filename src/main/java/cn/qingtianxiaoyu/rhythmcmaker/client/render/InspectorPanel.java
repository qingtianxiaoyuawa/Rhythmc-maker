package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.*;
import com.google.gson.*;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.type.*;
import java.util.*;

final class InspectorPanel {
    static final int MINT=0xffcbe969, DIM=0xff968d87;
    private String tab="";
    private JsonObject owner,focused;
    private int group,index;
    private final MotionHint hint=new MotionHint();
    private static final String[] GROUPS={"入场","强调","出场"};
    static int tint(int i){return new int[]{MINT,0xff7cceff,0xffe9a7cf}[i];}
    static String section(String ch){
        return switch(EffectClipFrames.base(ch)){
            case "text","title","subtitle","contents" -> "内容";
            case "fadeIn","fadeOut" -> "淡化";
            case "position","location","locations","rotation","scale" -> "变换";
            case "color","colors","fadeColors","flicker","trail","glowing","shadowed","targetOpacity" -> "外观";
            case "noteTypes","tracks","effects" -> "范围";
            case "track" -> "跟随";
            default -> "基础";
        };
    }
    boolean show(String ch){return tab.equals(section(ch));}
    boolean motion(){return tab.equals("动画");}
    static boolean toggle(String id,ImBoolean state){
        ImGui.pushStyleColor(ImGuiCol.Text,state.get()?MINT:DIM);
        ImGui.pushStyleColor(ImGuiCol.CheckMark,MINT);
        boolean changed=ImGui.checkbox((state.get()?"已启用":"未启用")+"###"+id,state);
        ImGui.popStyleColor(2);
        return changed;
    }
    static int tabs(String id,String[] labels,int current){
        ImGui.pushID(id);
        float w=ImGui.getContentRegionAvailX(),gap=4;
        int columns=Math.max(1,Math.min(labels.length,(int)((w+gap)/(ImGui.getTextLineHeight()*2+17))));
        float slot=Math.max(1,(w+gap)/columns-gap);
        for(int i=0;i<labels.length;i++){
            if(i%columns!=0)ImGui.sameLine(0,gap);
            boolean active=current==i;
            ImGui.pushStyleColor(ImGuiCol.Button,active?0xff464738:0xff302b28);
            ImGui.pushStyleColor(ImGuiCol.Text,active?MINT:0xffc6bfba);
            if(ImGui.button(labels[i],slot,0))current=i;
            ImGui.popStyleColor(2);
            if(active){
                var a=ImGui.getItemRectMin();var b=ImGui.getItemRectMax();
                ImGui.getWindowDrawList().addLine(a.x+4,b.y-1,b.x-4,b.y-1,MINT,2);
            }
        }
        ImGui.popID();
        return current;
    }
    void header(JsonObject d,JsonObject key,Collection<String> categories){
        var names=new LinkedHashSet<>(categories);
        boolean text=EffectClips.type(d).equals("TEXT_DISPLAY");
        if(text)names=new LinkedHashSet<>(List.of("内容","变换","外观","跟随","动画"));
        if(owner!=d){owner=d;tab="";index=group=0;focused=null;}
        if(key!=null&&key!=focused)tab=section(key.get("channel").getAsString());
        focused=key;
        if(names.isEmpty())return;
        if(!names.contains(tab))tab=names.getFirst();
        var labels=names.toArray(String[]::new);
        if(labels.length>1)tab=labels[tabs("categories",labels,Arrays.asList(labels).indexOf(tab))];
    }
    private static void range(JsonObject d,JsonArray list,double playhead){
        double span=EffectClips.span(d);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=ImGui.getContentRegionAvailX();
        var draw=ImGui.getWindowDrawList();
        for(int i=0;i<3;i++)draw.addRectFilled(x,y+i*9,x+w,y+i*9+6,0xff37332e,3);
        for(var e:list){
            var b=e.getAsJsonObject();
            int lane=Preset.valueOf(b.get("preset").getAsString()).group().ordinal();
            float a=(float)Math.clamp(EffectClips.number(b,"start",0)/span,0,1);
            float z=(float)Math.clamp(EffectClips.number(b,"end",0)/span,0,1);
            if(z>a)draw.addRectFilled(x+w*a,y+lane*9,x+w*z,y+lane*9+6,b.get("enabled").getAsBoolean()?tint(lane):DIM,3);
        }
        float cursor=x+w*(float)Math.clamp((playhead-StudioEdit.start(d))/span,0,1);
        draw.addLine(cursor,y-2,cursor,y+27,0xffffffff,1.5f);
        ImGui.dummy(w,27);
        if(ImGui.isItemHovered())ImGui.setTooltip("入场 / 强调 / 出场   白线为播放头，时间从片段起点算起");
    }
    private static boolean number(JsonObject b,String field,String label,double low,double high,Runnable before){
        var value=new ImDouble(b.get(field).getAsDouble());
        float w=ImGui.getContentRegionAvailX();
        ImGui.textDisabled(label);
        if(w>175)ImGui.sameLine(114);
        ImGui.setNextItemWidth(-1);
        if(!ImGui.inputDouble("##"+field,value,0,0,"%.5g")||!Double.isFinite(value.get()))return false;
        before.run();b.addProperty(field,Math.clamp(value.get(),low,high));return true;
    }
    boolean animations(JsonObject d,double playhead,Runnable before){
        var list=d.has("motions")?d.getAsJsonArray("motions"):new JsonArray();
        double span=EffectClips.span(d);
        int old=group;
        group=tabs("groups",GROUPS,group);
        if(group!=old)index=0;
        range(d,list,playhead);
        List<Integer> indices=new ArrayList<>();
        for(int i=0;i<list.size();i++)if(Preset.valueOf(list.get(i).getAsJsonObject().get("preset").getAsString()).group().ordinal()==group)indices.add(i);
        index=Math.clamp(index,0,Math.max(0,indices.size()-1));
        for(int i=0;i<indices.size();i++){
            var b=list.get(indices.get(i)).getAsJsonObject();
            var kind=Preset.valueOf(b.get("preset").getAsString());
            String label=String.format(Locale.ROOT,"%s  %s   %.2f – %.2f 拍",b.get("enabled").getAsBoolean()?"开启":"关闭",
                    kind.label,EffectClips.number(b,"start",0),EffectClips.number(b,"end",0));
            ImGui.pushStyleColor(ImGuiCol.Text,b.get("enabled").getAsBoolean()?tint(group):DIM);
            if(ImGui.selectable(label+"##item"+i,index==i))index=i;
            hint.hover(kind,b,d);
            ImGui.popStyleColor();
        }
        ImGui.beginDisabled(list.size()>=32);
        ImGui.setNextItemWidth(-1);
        if(ImGui.beginCombo("##add","添加"+GROUPS[group]+"动画")){
            try{
                for(var kind:Preset.values())if(kind.group().ordinal()==group){
                    boolean add=ImGui.selectable(kind.label);
                    if(ImGui.isItemHovered())hint.hover(kind,kind.create(span),d);
                    if(add){
                        before.run();list.add(kind.create(span));d.add("motions",list);index=indices.size();return true;
                    }
                }
            }finally{ImGui.endCombo();ImGui.endDisabled();}
        }else ImGui.endDisabled();
        if(indices.isEmpty())ImGui.textWrapped("添加动画后会叠加在关键帧上，关闭即可查看原效果。");
        if(indices.isEmpty())return false;
        ImGui.separator();
        var b=list.get(indices.get(index)).getAsJsonObject();
        var kind=Preset.valueOf(b.get("preset").getAsString());
        ImGui.pushID(indices.get(index));
        try{
            var enabled=new ImBoolean(b.get("enabled").getAsBoolean());
            boolean changed=toggle("enabled",enabled);
            if(ImGui.isItemHovered())ImGui.setTooltip("关闭动画可查看原关键帧效果");
            if(changed){before.run();b.addProperty("enabled",enabled.get());}
            if(ImGui.getContentRegionAvailX()>160)ImGui.sameLine();
            if(ImGui.smallButton("移除动画")){
                before.run();list.remove((int)indices.get(index));if(list.isEmpty())d.remove("motions");return true;
            }
            ImGui.beginDisabled(!enabled.get());
            try{
                double eps=Math.min(span/2,1e-4);
                changed|=number(b,"start","起点偏移 (拍)",0,Math.max(0,Math.min(span,b.get("end").getAsDouble())-eps),before);
                changed|=number(b,"end","结束位置 (拍)",Math.min(span,b.get("start").getAsDouble()+eps),span,before);
                if(kind.amount!=0)changed|=number(b,"amount","幅度 ("+kind.unit()+")",-36000,36000,before);
                if(kind.group()==Group.LOOP)changed|=number(b,"period","周期 (拍)",1d/64,1e6,before);
                if(kind.easeable()){
                    int ease=b.get("ease").getAsInt();
                    ImGui.textDisabled("缓动");
                    ImGui.setNextItemWidth(-1);
                    if(ImGui.beginCombo("##ease",ClipInspector.labelForCurve(ease))){
                        for(int i=0;i<=33;i++)if(ImGui.selectable(ClipInspector.labelForCurve(i),i==ease)){
                            before.run();ease=i;b.addProperty("ease",i);changed=true;
                        }
                        ImGui.endCombo();
                    }
                    ClipInspector.sketch("studio:"+ease);
                }
            }finally{ImGui.endDisabled();}
            return changed;
        }finally{ImGui.popID();}
    }
}
