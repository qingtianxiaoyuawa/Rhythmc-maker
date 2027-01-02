package cn.qingtianxiaoyu.rhythmcmaker.client.render;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.*;
import com.google.gson.*;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiDataType;
import imgui.flag.ImGuiSliderFlags;
import imgui.type.*;
import java.util.*;

final class InspectorPanel {
    static final int MINT=0xffcbe969, DIM=0xff968d87;
    private String tab="";
    private cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest chart;
    private final SortedSet<Integer> tracks=new TreeSet<>();
    void bind(cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest next){
        if(chart==next)return;
        chart=next;
        tracks.clear();tracks.add(0);
        if(chart!=null && chart.tracks!=null)for(var t:chart.tracks)if(t!=null)tracks.add(t.id);
    }
    int divisions(){return chart==null?4:Math.max(1,chart.divisionsPerBeat);}
    JsonElement follow(int selected){
        JsonElement choice=null;
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()));
        if(ImGui.beginCombo("##follow",selected<0?"不跟随":(tracks.contains(selected)?"轨道 ":"轨道已移除 ")+selected)){
            if(ImGui.selectable("不跟随",selected<0))choice=new JsonPrimitive(-1);
            for(int id:tracks)if(ImGui.selectable("轨道 "+id,selected==id))choice=new JsonPrimitive(id);
            ImGui.endCombo();
        }
        return choice;
    }
    static double snap(double value,boolean whole){
        return whole?Math.rint(value):Math.rint(value*10)/10;
    }

    // Preserve exact typed/keyframed values. Only dragging quantizes the stored number.
    static String precision(double value,boolean whole){
        if(Math.abs(value-snap(value,whole))<=1e-6)return whole?"%.0f":"%.1f";
        // Old slider values came from floats (e.g. 2.8800001). Keep their hundredths
        // visible without displaying binary noise or changing the chart on load.
        if(Math.abs(value-Math.rint(value*100)/100)<=1e-6)return "%.2f";
        return "%.8g";
    }

    // The slider has a convenient working interval. Typing retains the full numeric range.
    static Double scalar(String id,double value,double low,double high,boolean whole){
        ImGui.pushID(id);
        try {
            float w=ImGui.getContentRegionAvailX(),gap=ImGui.getStyle().getItemSpacingX();
            float input=w<155?w:Math.clamp(w*.31f,70,124);
            var drag=new ImDouble(Math.clamp(value,low,high));
            ImGui.setNextItemWidth(Math.max(1,w>=155?w-input-gap:w));
            ImGui.beginDisabled(low==high);
            boolean dragged=ImGui.sliderScalar("##slide",ImGuiDataType.Double,drag,low,high,"",ImGuiSliderFlags.NoInput);
            ImGui.endDisabled();
            if(w>=155)ImGui.sameLine();
            double current=dragged?Math.clamp(snap(drag.get(),whole),low,high):value;
            var text=new ImDouble(current);
            ImGui.setNextItemWidth(Math.max(1,input));
            boolean typed=ImGui.inputDouble("##entry",text,0,0,precision(current,whole));
            if(typed&&Double.isFinite(text.get()))return text.get();
            return dragged?current:null;
        }finally{ImGui.popID();}
    }
    static JsonArray vector(String name,JsonArray values,boolean radians){
        boolean angle=name.equals("rotation"),scale=name.equals("scale");
        JsonArray copy=null;
        for(int i=0;i<values.size();i++){
            double v=values.get(i).getAsDouble();
            float width=ImGui.getContentRegionAvailX(),left=ImGui.getCursorPosX();
            ImGui.alignTextToFramePadding();
            ImGui.textColored(switch(i){case 0->0xffa4a4fb;case 1->MINT;default->0xffffcf94;},
                    "XYZ".substring(i,i+1)+(angle?" °":""));
            if(width>=203)ImGui.sameLine(left+34,0);
            var next=scalar("axis"+i,radians?Math.toDegrees(v):v,angle?-180:scale?0:-10,angle?180:scale?5:10,angle);
            if(next==null)continue;
            if(copy==null)copy=values.deepCopy();
            copy.set(i,new JsonPrimitive(radians?Math.toRadians(next):scale?Math.max(0,next):next));
        }
        return copy;
    }
    Double duration(String id,String label,double beats){
        int n=divisions();
        ImGui.textDisabled(label);
        if(ImGui.getContentRegionAvailX()>224)ImGui.sameLine();
        ImGui.textColored(MINT,java.math.BigDecimal.valueOf(beats*n).setScale(5,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+" / "+n+" beat");
        double units=beats*n;
        var result=scalar(id,units,1,10d*n,true);
        if(result==null||result<=0)return null;
        return result/n;
    }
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
        int rows=Math.max(1,Math.ceilDiv(labels.length,columns));
        columns=Math.max(1,Math.ceilDiv(labels.length,rows));
        for(int i=0;i<labels.length;i++){
            int rowCount=Math.min(columns,labels.length-(i/columns)*columns);
            float slot=Math.max(1,(w+gap)/rowCount-gap);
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
        if(TextCompound.is(d)){
            if(key==null)names=new LinkedHashSet<>(CanvasPicture.is(d)?List.of("变换","外观","跟随","动画"):List.of("变换","外观","跟随","动画","内容"));
        }else if(text)names=new LinkedHashSet<>(List.of("内容","变换","外观","跟随","动画"));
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
        ImGui.textDisabled(label);
        double range=field.equals("amount")?Math.max(2,Math.abs(Preset.valueOf(b.get("preset").getAsString()).amount)*2):10;
        double min=field.equals("amount")?-range:low;
        double max=field.equals("amount")||field.equals("period")?range:high;
        boolean degrees=field.equals("amount") && Preset.valueOf(b.get("preset").getAsString()).unit().equals("度");
        boolean timing=field.equals("start")||field.equals("end");
        if(timing){
            max=Math.floor(high);
            min=Math.ceil(low);
            if(min>max)min=max=high; // Shorter than a beat. Keep the input editable.
        }
        var value=scalar(field,b.get(field).getAsDouble(),min,max,degrees||timing);
        if(value==null)return false;
        before.run();b.addProperty(field,Math.clamp(value,low,high));return true;
    }
    static void setDuration(JsonObject d,JsonObject b,double beats){
        double span=EffectClips.span(d);
        if(beats>span)d.addProperty("span",beats);
        b.addProperty("start",0);
        b.addProperty("end",beats);
        TextMotion.alignEdges(d);
    }

    private static String beatLabel(JsonObject motion,String field){
        return java.math.BigDecimal.valueOf(EffectClips.number(motion,field,0))
                .setScale(5,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    // Loading an older layered clip is non-destructive. Only an explicit choice
    // replaces that phase, as one undoable operation, keeping its timing.
    static void chooseMotion(JsonObject d,Preset kind,int selected,int divisions){
        var list=d.has("motions")?d.getAsJsonArray("motions"):new JsonArray();
        var next=kind.create(EffectClips.span(d));
        if(selected>=0){
            var previous=list.get(selected).getAsJsonObject();
            if(previous.get("preset").getAsString().equals(kind.name()))next=previous;
            else for(String key:List.of("start","end","enabled"))next.add(key,previous.get(key));
            list.set(selected,next);
            for(int i=list.size()-1;i>=0;i--){
                if(i!=selected && Preset.valueOf(list.get(i).getAsJsonObject().get("preset").getAsString()).group()==kind.group())
                    list.remove(i);
            }
        }else{
            list.add(next);
            d.add("motions",list);
            if(kind.group()!=Group.LOOP)setDuration(d,next,Math.min(EffectClips.span(d),1d/divisions));
        }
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
        if(indices.size()>1)ImGui.textWrapped("此旧片段叠加了多种动画。重新选择后，本类仅保留一种，可撤销。");
        for(int i=0;indices.size()>1&&i<indices.size();i++){
            var b=list.get(indices.get(i)).getAsJsonObject();
            var kind=Preset.valueOf(b.get("preset").getAsString());
            String label=(b.get("enabled").getAsBoolean()?"开启":"关闭")+"  "+kind.label;
            if(kind.group()==Group.LOOP)label+="   "+beatLabel(b,"start")+" – "+beatLabel(b,"end")+" 拍";
            ImGui.pushStyleColor(ImGuiCol.Text,b.get("enabled").getAsBoolean()?tint(group):DIM);
            if(ImGui.selectable(label+"##item"+i,index==i))index=i;
            hint.hover(kind,b,d);
            ImGui.popStyleColor();
        }
        int selected=indices.isEmpty()?-1:indices.get(index);
        Preset current=selected<0?null:Preset.valueOf(list.get(selected).getAsJsonObject().get("preset").getAsString());
        ImGui.beginDisabled(selected<0 && list.size()>=32);
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()));
        if(ImGui.beginCombo("##add",current==null?"选择"+GROUPS[group]+"动画":current.label)){
            try{
                for(var kind:Preset.values())if(kind.group().ordinal()==group){
                    if(TextCompound.is(d)&&kind==Preset.TYPEWRITER)continue;
                    boolean add=ImGui.selectable(kind.label,kind==current);
                    if(ImGui.isItemHovered())hint.hover(kind,kind.create(kind.group()==Group.LOOP?span:Math.min(span,1d/divisions())),d);
                    if(add && (kind!=current || indices.size()>1)){
                        before.run();
                        chooseMotion(d,kind,selected,divisions());
                        index=0;
                        return true;
                    }
                }
            }finally{ImGui.endCombo();ImGui.endDisabled();}
        }else ImGui.endDisabled();
        if(current!=null && ImGui.isItemHovered())hint.hover(current,list.get(selected).getAsJsonObject(),d);
        if(indices.isEmpty())ImGui.textWrapped("每类可选一种动画，可与关键帧同时使用。");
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
                if(kind.group()==Group.LOOP){
                    changed|=number(b,"start","开始（拍）",0,Math.max(0,Math.min(span,b.get("end").getAsDouble())-eps),before);
                    changed|=number(b,"end","结束（拍）",Math.min(span,b.get("start").getAsDouble()+eps),span,before);
                }else{
                    var value=duration("length","持续时长",b.get("end").getAsDouble()-b.get("start").getAsDouble());
                    if(value!=null){before.run();setDuration(d,b,value);changed=true;}
                }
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
