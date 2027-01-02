package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioWave;
import imgui.*;
import imgui.type.*;
import java.util.*;
import java.util.function.*;

/** Shared waveform in musical coordinates. Editors supply their local-to-song mapping. */
public final class WaveStrip {
    private static final String[] MODES={"波形","分频","频谱","瞬态"};
    private static final int[] COLORS={0xffe6ad64,0xffc4df7b,0xff74c6ff};
    private static final int[] HEAT=new int[256];
    static{
        for(int i=0;i<256;i++){
            float v=i/255f;
            HEAT[i]=0xff000000|((int)(40+130*Math.sin(Math.PI*v))<<16)
                    |((int)(24+200*v)<<8)|(int)(15+240*v*v);
        }
    }
    private int mode,drag=-1;
    private boolean closed,onset,bookSnap;
    private float height=48;
    private double anchor,left,span=1,mouseBeat;
    private String song;
    public boolean doubleClicked,changed,scrollFocus;
    public double pick;
    private boolean rangeDrag;
    public static String label(ChartManifest c,double b){
        double bpm=c.bpm,last=-1;
        if(c.bpms!=null)for(var event:c.bpms)if(event!=null&&event.beat<=b&&event.beat>last){bpm=event.bpm;last=event.beat;}
        return Workstation.number(1+b)+" Beat    "+Workstation.clock(Authoring.time(c,b))+"    "+Workstation.number(bpm)+" BPM";
    }
    public void modes(){
        var n=new ImInt(mode);
        ImGui.setNextItemWidth(89);
        if(ImGui.combo("##waveMode",n,MODES))mode=n.get();
    }
    private void options(){
        if(ImGui.beginPopup("wave-display")){
            ImGui.textDisabled("音频显示");
            for(int i=0;i<MODES.length;i++)if(ImGui.menuItem(MODES[i],"",mode==i))mode=i;
            ImGui.separator();
            if(ImGui.menuItem("吸附音乐瞬态","",onset))onset=!onset;
            if(ImGui.menuItem("吸附书签","",bookSnap))bookSnap=!bookSnap;
            float[] v={height};
            ImGui.setNextItemWidth(135);
            if(ImGui.sliderFloat("高度",v,24,120,"%.0f"))height=v[0];
            ImGui.endPopup();
        }
    }
    public void paint(ImDrawList draw,ChartManifest c,float x,float y,float w,float h,double from,double to,
                      double head,DoubleUnaryOperator source,DoubleUnaryOperator local){
        if(w<2||h<2||!(to>from))return;
        float bottom=y+h,mid=y+h/2;
        draw.pushClipRect(x,y,x+w,bottom,true);
        draw.addRectFilled(x,y,x+w,bottom,0xff241b15,4);
        draw.addLine(x,mid,x+w,mid,0x88464032);
        var wave=AudioWave.active();var timing=ChartTiming.prepare(c);double offset=c.offsetMillis*.001;
        if(wave!=null){
            int pixels=Math.max(1,Math.min((int)w,mode==2?476:2048));
            double step=(to-from)/pixels;
            float thick=w/pixels;
            double sec=timing.beatToSeconds(source.applyAsDouble(from))+offset;
            float lastTick=Float.NEGATIVE_INFINITY;
            boolean atPeak=false;
            for(int i=0;i<pixels;i++){
                double end=timing.beatToSeconds(source.applyAsDouble(from+(i+1)*step))+offset;
                float a=x+i*thick,b=a+thick+.18f;
                if(mode==2){
                    for(int j=0;j<AudioWave.BANDS;j++){
                        int v=(int)(wave.value(sec,end,j+5)*255);
                        if(v<8)continue;
                        draw.addRectFilled(a,bottom-h*(j+1)/AudioWave.BANDS,b,bottom-h*j/AudioWave.BANDS+.1f,HEAT[v]);
                    }
                }else if(mode==1){
                    for(int j=0;j<3;j++){
                        float base=bottom-j*h/3;
                        draw.addRectFilled(a,base-wave.value(sec,end,j+1)*h*.32f,b,base,COLORS[j]);
                    }
                }else{
                    float amp=wave.value(sec,end,0)*h*.445f;
                    if(amp>0)draw.addRectFilled(a,mid-amp,b,mid+amp,mode==3?0xff82654e:0xffd5b378);
                    if(mode==3){
                        // Decimate the visible markers only. Snapping still consults every audio bin.
                        boolean hit=wave.value(sec,end,4)>0;
                        if(hit&&!atPeak&&a-lastTick>=6){
                            float t=mid-Math.max(amp,3);
                            draw.addLine(a,y+2,a,bottom-2,0x6875c8ff);
                            draw.addLine(a,Math.max(t,y+2),a,mid+Math.max(amp,3),0xff75c8ff,1.35f);
                            lastTick=a;
                        }
                        atPeak=hit;
                    }
                }
                sec=end;
            }
        }else draw.addText(x+9,mid-8,0xffc7b8a7,AudioWave.failed()?"音频分析失败":"正在准备波形…");
        double unit=w/(to-from);
        var d=Workstation.data(c);
        if(d.in!=null||d.out!=null||Workstation.looping(c)||rangeDrag){
            float lo=x+(float)((local.applyAsDouble(d.start(c))-from)*unit);
            float hi=x+(float)((local.applyAsDouble(d.end(c))-from)*unit);
            int color=Workstation.looping(c)?0xffb0e36d:0xffc9ae6a;
            if(hi>lo){
                draw.addRectFilled(lo,y,hi,bottom,(color&0xffffff)|0x26000000);
                draw.addRectFilled(lo,y,hi,y+2,color);
            }
            for(float edge:new float[]{lo,hi}){
                draw.addLine(edge,y,edge,bottom,color,1.6f);
                draw.addRectFilled(edge-3,y,edge+3,y+10,color,2);
            }
        }
        float prior=Float.NEGATIVE_INFINITY;
        for(var mark:d.marks){
            float pos=x+(float)((local.applyAsDouble(mark.start(c))-from)*unit);
            float tail=x+(float)((local.applyAsDouble(mark.end(c))-from)*unit);
            if(pos>x+w||tail<x)continue;
            if(tail>pos+.5f)draw.addRectFilled(pos,bottom-3,tail,bottom,mark.color());
            draw.addTriangleFilled(pos-4,y+2,pos+4,y+2,pos,y+9,mark.color());
            if(pos-x>=0&&pos>prior+12&&h>=34){
                String name=mark.name();
                var measured=new ImVec2();ImGui.calcTextSize(measured,name);float tw=measured.x;
                draw.addRectFilled(pos+3,y+1,pos+10+tw,y+ImGui.getTextLineHeight()+3,0xdb221a13,2);
                draw.addText(pos+6,y+1,mark.color(),name);prior=pos+tw;
            }
        }
        float p=x+(float)((head-from)*unit);
        draw.addLine(p,y,p,bottom,0xff7fceff,1.7f);
        draw.popClipRect();
    }

    double practiceIn,practiceOut;
    void practice(ChartManifest c,double a,double b){
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=Math.max(1,ImGui.getContentRegionAvailX());
        float h=ImGui.getIO().getDisplaySizeY()<820?48:64;
        ImGui.invisibleButton("##practice",w,h);
        var draw=ImGui.getWindowDrawList();double end=Authoring.last(c);
        paint(draw,c,x,y,w,h,0,end,a,v->v,v->v);
        float p=x+(float)(a/end*w),q=x+(float)(b/end*w);
        draw.addRectFilled(p,y,Math.max(p,q),y+h,0x3692ef72);
        draw.addRect(p,y,Math.max(p,q),y+h,0xff9adf79);
        double at=Math.clamp((ImGui.getMousePosX()-x)/w,0,1)*end;
        if(!ImGui.getIO().getKeyAlt())at=Math.min(end,Math.round(at*c.divisionsPerBeat)/(double)Math.max(1,c.divisionsPerBeat));
        if(ImGui.isItemHovered())ImGui.setTooltip(label(c,at)+"\n拖动选择测试范围，不改变全局循环区间");
        if(ImGui.isItemClicked(0)){anchor=at;drag=4;}
        changed=false;
        if(!ImGui.isMouseDown(0))drag=-1;
        if(drag==4&&Math.abs(at-anchor)>.000001){
            practiceIn=Math.min(at,anchor);practiceOut=Math.max(at,anchor);changed=true;
        }
    }
    /** Menus use beat coordinates with a zoomable full-song viewport. */
    public void overview(ChartManifest c,double at,float h,boolean handles){
        if(!Objects.equals(c.id,song)){left=0;span=1;song=c.id;}
        double max=Authoring.last(c);
        double begin=max*left,finish=max*(left+span);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=Math.max(1,ImGui.getContentRegionAvailX());
        ImGui.invisibleButton("##audioOverview",w,h);
        scrollFocus=ImGui.isItemHovered();changed=doubleClicked=false;pick=at;
        paint(ImGui.getWindowDrawList(),c,x,y,w,h,begin,finish,at,b->b,b->b);
        var io=ImGui.getIO();
        if(scrollFocus){
            double frac=Math.clamp((ImGui.getMousePosX()-x)/w,0,1);
            if(io.getMouseWheel()!=0){
                double size=Math.clamp(span*Math.pow(.76,io.getMouseWheel()),Math.min(1,.25/max),1);
                left=Math.clamp(left+frac*(span-size),0,1-size);span=size;io.setMouseWheel(0);
            }
            if(ImGui.isMouseDragging(2))left=Math.clamp(left-io.getMouseDeltaX()/w*span,0,1-span);
            if(ImGui.isMouseDoubleClicked(2)){left=0;span=1;}
        }
        interact(c,scrollFocus,x,w,begin,finish,b->b,b->b,handles,false);
    }
    public void timeline(ChartManifest c,float indent,float width,float maxHeight,double from,double to,double head,
                         DoubleUnaryOperator source,DoubleUnaryOperator local,DoubleConsumer seek,BiConsumer<Double,Float> zoom,boolean editable){
        if(c==null||width<70||maxHeight<16||!(to>from))return;
        ImGui.pushID("waveformStrip");
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        float h=Math.min(closed?18:height,maxHeight),pad=Math.max(0,Math.min(indent,width-42));
        ImGui.invisibleButton("##display",Math.max(1,pad),h);
        if(ImGui.isItemClicked(0))closed=!closed;
        if(ImGui.isItemClicked(1))ImGui.openPopup("wave-display");
        if(ImGui.isItemHovered())ImGui.setTooltip("单击收起或展开，右键设置样式和高度");
        var draw=ImGui.getWindowDrawList();
        draw.pushClipRect(x,y,x+pad,y+h,true);
        draw.addText(x+6,y+Math.max(0,(h-ImGui.getTextLineHeight())*.5f),0xffdfc08c,(closed?">  ":"v  ")+MODES[mode]);
        draw.popClipRect();
        ImGui.sameLine(0,0);
        float w=width-pad;
        ImGui.invisibleButton("##waveTime",w,h);
        boolean hot=editable&&ImGui.isItemHovered();
        if(!closed)paint(draw,c,x+pad,y,w,h,from,to,head,source,local);
        else draw.addLine(x+pad,y+8,x+width,y+8,0xff44372d);
        changed=doubleClicked=false;
        if(hot&&ImGui.getIO().getMouseWheel()!=0){
            zoom.accept((double)Math.clamp((ImGui.getMousePosX()-x-pad)/w,0,1),ImGui.getIO().getMouseWheel());
            ImGui.getIO().setMouseWheel(0);
        }
        if(editable&&!closed)interact(c,hot,x+pad,w,from,to,source,local,true,true);
        else drag=-1;
        if(changed)seek.accept(local.applyAsDouble(pick));
        options();
        ImGui.popID();
    }
    private void interact(ChartManifest c,boolean hot,float x,float w,double lo,double hi,
                          DoubleUnaryOperator src,DoubleUnaryOperator local,boolean handles,boolean editor){
        var d=Workstation.data(c);
        double at=lo+Math.clamp((ImGui.getMousePosX()-x)/w,0,1)*(hi-lo);
        double beat=Authoring.finite(src.applyAsDouble(at),Authoring.last(c));
        double tol=(hi-lo)/w*6;
        if(hot){
            ImGui.setTooltip(label(c,beat)+(editor?"\nShift 拖动设区间 · Alt 暂停吸附 · 右键打开书签和区间菜单":"\n滚轮缩放 · 中键拖动平移 · 双击中键复位\n右键打开书签和区间菜单"));
            if(ImGui.isMouseClicked(1)){
                mouseBeat=beat;ImGui.openPopup("wave-mark");
            }
            if(ImGui.isMouseClicked(0)){
                drag=0;
                if(handles&&ImGui.getIO().getKeyShift())drag=3;
                else if(handles&&(d.in!=null||d.out!=null||Workstation.looping(c))){
                    if(Math.abs(local.applyAsDouble(d.start(c))-at)<tol)drag=1;
                    else if(Math.abs(local.applyAsDouble(d.end(c))-at)<tol)drag=2;
                }
                doubleClicked=ImGui.isMouseDoubleClicked(0);
            }
        }
        if(ImGui.beginPopup("wave-mark")){
            if(ImGui.menuItem("在此添加书签"))Workstation.mark(c,mouseBeat);
            if(ImGui.menuItem("设为入点")){d.in=mouseBeat;if(d.end(c)<=mouseBeat)d.out=null;Workstation.save(c);}
            if(ImGui.menuItem("设为出点")){d.out=mouseBeat;if(d.start(c)>=mouseBeat)d.in=0.;Workstation.save(c);}
            if(d.valid(c)&&ImGui.menuItem(Workstation.looping(c)?"关闭循环":"循环播放此区间"))Workstation.enable(c,!Workstation.looping(c));
            ImGui.endPopup();
        }
        if(drag<0)return;
        if(!ImGui.isMouseDown(0)){
            if(drag>0)Workstation.save(c);
            rangeDrag=false;drag=-1;return;
        }
        if(!ImGui.getIO().getKeyAlt()){
            if(handles)beat=Math.rint(beat*Math.max(1,c.divisionsPerBeat))/Math.max(1,c.divisionsPerBeat);
            if(onset&&AudioWave.active()!=null)beat=Authoring.fromTime(c,AudioWave.active().nearest(Authoring.time(c,beat),.045));
            if(bookSnap)for(var m:d.marks)if(Math.abs(m.start(c)-beat)<tol)beat=m.start(c);
        }
        beat=Authoring.finite(beat,Authoring.last(c));
        if(drag==3&&ImGui.isMouseClicked(0))anchor=beat;
        rangeDrag=drag>0;
        if(drag==3)d.range(c,anchor,beat);
        else if(drag==1)d.in=Math.max(0,Math.min(beat,d.end(c)-.001));
        else if(drag==2)d.out=Math.min(Authoring.last(c),Math.max(beat,d.start(c)+.001));
        else{pick=beat;changed=true;}
    }
}
