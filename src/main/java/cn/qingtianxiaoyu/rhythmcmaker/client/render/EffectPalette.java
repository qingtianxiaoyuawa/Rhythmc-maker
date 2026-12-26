package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectGradient;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectGradient.Stop;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import com.google.gson.*;
import imgui.ImGui;
import imgui.flag.ImGuiColorEditFlags;
import imgui.type.ImInt;
import java.util.*;

final class EffectPalette {
    private final List<Stop> stops=new ArrayList<>(List.of(new Stop(0,0x56E6DB),new Stop(1,0xB19BFF)));
    private int selected;
    private boolean expanded;
    boolean expanded(){return expanded;}
    private final ImInt count=new ImInt(5);
    private static int channel(float f){return Math.clamp(Math.round(f*255),0,255);}
    private static int abgr(int rgb){return 0xff000000|(Integer.reverseBytes(rgb)>>>8);}
    static JsonArray color(JsonArray value){
        int n=value.size();
        if(n!=3&&n!=4)return null;
        var c=new float[4];
        for(int i=0;i<n;i++)c[i]=value.get(i).getAsFloat()/255f;
        ImGui.setNextItemWidth(-1);
        int flags=ImGuiColorEditFlags.Uint8|ImGuiColorEditFlags.DisplayRGB;
        if(!(n==4?ImGui.colorEdit4("##rgba",c,flags|ImGuiColorEditFlags.AlphaBar|ImGuiColorEditFlags.AlphaPreviewHalf)
                :ImGui.colorEdit3("##rgb",c,flags)))return null;
        var result=new JsonArray();
        for(int i=0;i<n;i++)result.add(channel(c[i]));
        return result;
    }
    static void preview(String text){
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=ImGui.getContentRegionAvailX();
        var draw=ImGui.getWindowDrawList();
        float h=ImGui.getTextLineHeight()+12;
        draw.addRectFilled(x,y,x+w,y+h,0xff1c1917,5);
        draw.pushClipRect(x,y,x+w,y+h,true);
        x+=7;
        for(var seg:EffectTextFormatter.getInstance().preview(text.lines().findFirst().orElse(""),0xffffff)){
            draw.addText(x,y+6,abgr(seg.color()),seg.text());
            var size=new imgui.ImVec2();ImGui.calcTextSize(size,seg.text());x+=size.x;
            if(x>ImGui.getCursorScreenPosX()+w)break;
        }
        draw.popClipRect();
        ImGui.dummy(w,h);
    }
    private void bar(){
        var draw=ImGui.getWindowDrawList();
        float x=ImGui.getCursorScreenPosX()+6,y=ImGui.getCursorScreenPosY(),w=Math.max(1,ImGui.getContentRegionAvailX()-12);
        for(int i=1;i<stops.size();i++){
            Stop a=stops.get(i-1),b=stops.get(i);
            int left=abgr(a.rgb()),right=abgr(b.rgb());
            draw.addRectFilledMultiColor(x+w*(float)a.at(),y,x+w*(float)b.at(),y+16,left,right,right,left);
        }
        ImGui.invisibleButton("##stops",w+12,31);
        double cursor=Math.clamp((ImGui.getMousePosX()-x)/w,0,1);
        if(ImGui.isItemClicked()){
            selected=0;
            for(int i=1;i<stops.size();i++)if(Math.abs(stops.get(i).at()-cursor)<Math.abs(stops.get(selected).at()-cursor))selected=i;
        }
        if(ImGui.isItemActive()&&ImGui.isMouseDragging(0)&&selected>0&&selected<stops.size()-1){
            double low=stops.get(selected-1).at()+.01,high=stops.get(selected+1).at()-.01;
            if(low<=high)stops.set(selected,new Stop(Math.clamp(cursor,low,high),stops.get(selected).rgb()));
        }
        if(ImGui.isItemHovered())ImGui.setTooltip("点选色标，拖动中间色标调整位置");
        for(int i=0;i<stops.size();i++){
            float pos=x+w*(float)stops.get(i).at();
            draw.addCircleFilled(pos,y+21,6,i==selected?0xffffffff:0xff635b53,16);
            draw.addCircleFilled(pos,y+21,4,abgr(stops.get(i).rgb()),16);
        }
        Stop s=stops.get(selected);
        ImGui.textUnformatted(Math.round(s.at()*100)+"%");
        ImGui.sameLine();
        float[] rgb={(s.rgb()>>16)/255f,((s.rgb()>>8)&255)/255f,(s.rgb()&255)/255f};
        ImGui.setNextItemWidth(-1);
        if(ImGui.colorEdit3("##stop",rgb))stops.set(selected,new Stop(s.at(),channel(rgb[0])<<16|channel(rgb[1])<<8|channel(rgb[2])));
        ImGui.beginDisabled(stops.size()>=8);
        if(ImGui.smallButton("添加色标")){
            int gap=1;
            for(int i=2;i<stops.size();i++)if(stops.get(i).at()-stops.get(i-1).at()>stops.get(gap).at()-stops.get(gap-1).at())gap=i;
            double at=(stops.get(gap-1).at()+stops.get(gap).at())/2;
            stops.add(gap,new Stop(at,EffectGradient.sample(stops,at)));selected=gap;
        }
        ImGui.endDisabled();ImGui.sameLine();
        ImGui.beginDisabled(selected==0||selected==stops.size()-1);
        if(ImGui.smallButton("移除色标"))stops.remove(selected--);
        ImGui.endDisabled();
    }
    String text(String value){
        expanded=ImGui.treeNode("文字渐变");
        if(!expanded)return null;
        try{
            bar();
            var result=EffectGradient.markup(value,stops);
            preview(result);
            if(ImGui.button("应用渐变"))return result;
            if(ImGui.isItemHovered())ImGui.setTooltip("为每行文字应用当前色标，替换原来的渐变");
            ImGui.sameLine();
            if(ImGui.button("清除颜色"))return EffectGradient.strip(value);
            return null;
        }finally{ImGui.treePop();}
    }
    JsonArray colors(){
        if(!ImGui.treeNode("渐变取色"))return null;
        try{
            bar();
            ImGui.setNextItemWidth(-1);
            ImGui.inputInt("##count",count);
            count.set(Math.clamp(count.get(),2,64));
            if(!ImGui.button("替换为 "+count.get()+" 个颜色"))return null;
            JsonArray result=new JsonArray();
            for(int i=0;i<count.get();i++){
                int color=EffectGradient.sample(stops,i/(count.get()-1d));
                JsonArray item=new JsonArray();
                for(int shift:new int[]{16,8,0})item.add((color>>shift)&255);
                result.add(item);
            }
            return result;
        }finally{ImGui.treePop();}
    }
}
