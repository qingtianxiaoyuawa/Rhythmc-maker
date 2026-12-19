package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.JsonObject;
import imgui.ImGui;
import java.util.*;

final class StudioCurvePanel {
    private JsonObject target;
    private int axis=-1,drag=-1;
    private boolean dragRecorded;
    private int overlays;
    private long generation, cachedGeneration=-1;
    private int cachedMask=-1,cachedPrimary=-1;
    private final double[][] plot=new double[4][129];
    private String estimate="";
    private cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest chart;

    void revision(cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest chart,long generation){
        this.chart=chart;this.generation=generation;
    }
    private void calculate(JsonObject d,String ch,String[] axes,double first,double end,int primary,int mask,boolean vector){
        if(cachedGeneration==generation&&cachedMask==mask&&cachedPrimary==primary)return;
        cachedPrimary=primary;
        cachedGeneration=generation;cachedMask=mask;
        for(int i=0;i<4;i++){
            if((mask&(1<<i))==0)continue;
            double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
            boolean raw=i!=primary&&(!vector||i==3);
            for(int j=0;j<=128;j++){
                double t=j/128d;
                double value;
                if(raw){
                    String name=i==3?"targetOpacity":EffectClipFrames.base(ch)+"."+"XYZ".charAt(i);
                    value=EffectClipFrames.sample(d,name,first+(end-first)*t,0).getAsDouble();
                }else value=sample(axes[vector?i:0],t);
                plot[i][j]=value;lo=Math.min(lo,value);hi=Math.max(hi,value);
            }
            if(raw)for(int j=0;j<=128;j++)plot[i][j]=i==3?plot[i][j]/255:
                    (plot[i][j]-lo)/Math.max(1e-9,hi-lo);
        }
        try{
            estimate=chart==null?"":"预计 "+EffectClips.compile(chart,d).size()+" 个官方事件";
        }catch(IllegalArgumentException e){estimate=EffectClipFrames.label(ch)+" · "+e.getMessage();}
    }
    private static final int[] COLORS={0xff8585ff,0xff96df83,0xffffb75f,0xffff96ca};

    void open(JsonObject destination){
        cachedGeneration=-1;overlays=0;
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
        int primary=vector?Math.max(0,axis):EffectClipFrames.axis(ch);
        if(primary<0)primary=3;
        if(primary!=3){
            ImGui.sameLine();
            if(ImGui.smallButton("叠加"))ImGui.openPopup("叠加属性");
            if(ImGui.beginPopup("叠加属性")){
                for(int i=0;i<4;i++){
                    if(primary==i)continue;
                    var visible=new imgui.type.ImBoolean((overlays&(1<<i))!=0);
                    if(ImGui.checkbox(i==3?"不透明度":"XYZ".substring(i,i+1),visible))overlays^=1<<i;
                }
                ImGui.endPopup();
            }
        }
        int mask=overlays|(1<<primary);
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
        calculate(d,ch,axes,last,end,primary,mask,vector);
        ImGui.textDisabled(String.format(Locale.ROOT,"%.3f → %.3f beat · (%.2f, %.2f) (%.2f, %.2f) · %s",
                1+StudioEdit.start(d)+last,1+StudioEdit.start(d)+end,control.x1(),control.y1(),control.x2(),control.y2(),estimate));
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
        for(int i=0;i<4;i++){
            if((mask&(1<<i))==0)continue;
            float prev=y+h*(2-(float)plot[i][0])/3;
            for(int j=1;j<=128;j++){
                float ny=y+h*(2-(float)plot[i][j])/3;
                draw.addLine(x+w*(j-1)/128,prev,x+w*j/128,ny,COLORS[i],primary==i?2.4f:1.6f);
                prev=ny;
            }
        }
        draw.addCircleFilled(px,py,6,0xffffffff,16);draw.addCircleFilled(qx,qy,6,0xffffffff,16);
        float mx=ImGui.getMousePosX(),my=ImGui.getMousePosY();
        if(ImGui.isItemHovered()&&ImGui.isMouseClicked(0)){
            if(Math.hypot(mx-px,my-py)<12)drag=0;
            else if(Math.hypot(mx-qx,my-qy)<12)drag=1;
            dragRecorded=false;
        }
        if(!ImGui.isMouseDown(0))drag=-1;
        if(reset)set(StudioBezier.DEFAULT.encode(),axes,before,changed);
        else if(drag>=0&&ImGui.isMouseDragging(0)){
            double a=Math.clamp((mx-x)/w,0,1),b=Math.clamp(2-3*(my-y)/h,-1,2);
            var next=drag==0?new StudioBezier(Math.min(a,control.x2()),b,control.x2(),control.y2()):
                    new StudioBezier(control.x1(),control.y1(),Math.max(a,control.x1()),b);
            set(next.encode(),axes,()->{
                if(!dragRecorded){before.run();dragRecorded=true;}
            },changed);
        }
        return true;
    }
    private void set(String value,String[] axes,Runnable before,Runnable changed){
        if(axis>=0){axes[axis]=value;value="axes:"+String.join(";",axes);}
        if(value.equals(target.get("curve").getAsString()))return;
        before.run();target.addProperty("curve",value);cachedGeneration=-1;changed.run();
    }
}
