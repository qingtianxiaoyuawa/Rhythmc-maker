package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.JsonObject;
import imgui.ImGui;
import java.util.*;

final class StudioCurvePanel {
    private JsonObject target;
    private int axis=-1,drag=-1;
    private boolean overlay;
    private static final int[] COLORS={0xff8585ff,0xff96df83,0xffffb75f,0xffff96ca};

    void open(JsonObject destination){
        target=destination;axis=destination.get("curve").getAsString().startsWith("axes:")?0:-1;drag=-1;
    }
    boolean cancel(){if(target==null)return false;close();return true;}
    void close(){target=null;drag=-1;}
    private static double sample(String code,double t){
        if(code.equals("step"))return t<1?0:1;
        return EffectClipFrames.eased(t,code);
    }
    boolean render(JsonObject d, Runnable before,Runnable changed){
        if(target==null||d==null||!d.has("frames")||d.getAsJsonArray("frames").asList().stream().noneMatch(k->k==target)){
            close();return false;
        }
        var ch=target.get("channel").getAsString();
        boolean vector=target.get("value").isJsonArray();
        var curve=target.get("curve").getAsString();
        String[] axes=EffectClipFrames.axes(curve);
        if(ImGui.smallButton("返回时间轴")){close();return false;}
        ImGui.sameLine();ImGui.textDisabled(EffectClipFrames.label(ch));
        if(vector){
            for(int i=-1;i<3;i++){
                ImGui.sameLine();
                if(ImGui.smallButton((axis==i?"[":"")+(i<0?"联动":"XYZ".substring(i,i+1))+(axis==i?"]":"")))axis=i;
            }
        }
        if(vector&&ImGui.getContentRegionAvailX()>185){
            ImGui.sameLine();if(ImGui.smallButton(overlay?"隐藏透明度":"叠加透明度"))overlay=!overlay;
        }
        String current=axes[Math.max(0,axis)];
        var control=current.startsWith("cubic:")?StudioBezier.parse(current):StudioBezier.DEFAULT;
        double last=0,end=EffectClips.number(target,"at",0);
        for(var item:d.getAsJsonArray("frames")){
            var key=item.getAsJsonObject();
            double t=EffectClips.number(key,"at",0);
            if(t<end&&key.get("channel").equals(target.get("channel")))last=Math.max(last,t);
        }
        ImGui.sameLine();
        boolean reset=ImGui.smallButton("重置");
        ImGui.sameLine();
        if(ImGui.smallButton("线性")){set("studio:0",axes,before,changed);return true;}
        if(end-last>512){ImGui.textDisabled("区间过长，请先分段");return true;}
        try{
            int count=control.samples(end-last).size();
            ImGui.textDisabled(String.format(Locale.ROOT,"%.3f → %.3f beat  ·  (%.2f, %.2f) (%.2f, %.2f)  ·  贝塞尔采样 %d",
                    StudioEdit.start(d)+last,StudioEdit.start(d)+end,control.x1(),control.y1(),control.x2(),control.y2(),count));
        }catch(IllegalArgumentException e){ImGui.textDisabled(e.getMessage());}
        float x=ImGui.getCursorScreenPosX()+10,y=ImGui.getCursorScreenPosY()+5;
        float w=Math.max(10,ImGui.getContentRegionAvailX()-20),h=Math.max(10,ImGui.getContentRegionAvailY()-14);
        ImGui.invisibleButton("##curve-plot",w+20,h+10);
        var draw=ImGui.getWindowDrawList();
        draw.addRectFilled(x-9,y-4,x+w+9,y+h+4,0xff211911,6);
        for(int i=0;i<=8;i++)draw.addLine(x+i*w/8,y,x+i*w/8,y+h,0xff403127);
        for(int i=0;i<=6;i++)draw.addLine(x,y+h*i/6,x+w,y+h*i/6,i==2||i==4?0xff7e6651:0xff403127);
        float px=x+w*(float)control.x1(),py=y+h*(2-(float)control.y1())/3;
        float qx=x+w*(float)control.x2(),qy=y+h*(2-(float)control.y2())/3;
        draw.addLine(x,y+h*2/3,px,py,0xffbba997,1.5f);
        draw.addLine(x+w,y+h/3,qx,qy,0xffbba997,1.5f);
        for(int i=0;i<(vector?3:1);i++){
            float prev=y+h*2/3;
            for(int j=1;j<=128;j++){
                float ny=y+h*(2-(float)sample(axes[i],j/128d))/3;
                draw.addLine(x+w*(j-1)/128,prev,x+w*j/128,ny,COLORS[vector?i:3],axis==i||axis==-1?2.4f:1);
                prev=ny;
            }
        }
        if(vector&&overlay){
            float prev=0;
            for(int j=0;j<=128;j++){
                double at=last+(end-last)*j/128d;
                double alpha=EffectClipFrames.sample(d,"targetOpacity",at,0).getAsDouble()/255;
                float ny=y+h*(2-(float)alpha)/3;
                if(j>0)draw.addLine(x+w*(j-1)/128,prev,x+w*j/128,ny,COLORS[3],1.6f);
                prev=ny;
            }
        }
        draw.addCircleFilled(px,py,6,0xffffffff,16);draw.addCircleFilled(qx,qy,6,0xffffffff,16);
        float mx=ImGui.getMousePosX(),my=ImGui.getMousePosY();
        if(ImGui.isItemHovered()&&ImGui.isMouseClicked(0)){
            if(Math.hypot(mx-px,my-py)<12)drag=0;
            else if(Math.hypot(mx-qx,my-qy)<12)drag=1;
            if(drag>=0)before.run();
        }
        if(!ImGui.isMouseDown(0))drag=-1;
        if(reset)set(StudioBezier.DEFAULT.encode(),axes,before,changed);
        else if(drag>=0){
            double a=Math.clamp((mx-x)/w,0,1),b=Math.clamp(2-3*(my-y)/h,-1,2);
            var next=drag==0?new StudioBezier(Math.min(a,control.x2()),b,control.x2(),control.y2()):
                    new StudioBezier(control.x1(),control.y1(),Math.max(a,control.x1()),b);
            set(next.encode(),axes,()->{},changed);
        }
        return true;
    }
    private void set(String value,String[] axes,Runnable before,Runnable changed){
        if(axis>=0){axes[axis]=value;value="axes:"+String.join(";",axes);}
        if(value.equals(target.get("curve").getAsString()))return;
        before.run();target.addProperty("curve",value);changed.run();
    }
}
