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
    private boolean closed,onset;
    private float height=48;
    private double left,span=1,mouseBeat,visibleFrom,visibleTo;
    private String song;
    public boolean doubleClicked,changed,scrollFocus;
    public double pick;
    private boolean managing;
    private Authoring.Mark snapped,moving;
    private long indexed=-1;
    private List<Authoring.Mark> sorted=List.of();
    private ChartManifest indexedChart;
    private double moveTo;
    private float wheelX,wheelY,wheelW,wheelH,wheel;
    private int frame=-2;
    void captureWheel(){
        if(bookmarkActive()){wheel=0;return;}
        var io=ImGui.getIO();wheel=0;
        if(frame!=ImGui.getFrameCount()||io.getMouseWheel()==0)return;
        float dx=ImGui.getMousePosX()-wheelX,dy=ImGui.getMousePosY()-wheelY;
        if(dx>=0&&dy>=0&&dx<wheelW&&dy<wheelH){
            wheel=io.getMouseWheel();io.setMouseWheel(0);
        }
    }
    private void bounds(float x,float y,float w,float h){
        wheelX=x;wheelY=y;wheelW=w;wheelH=h;frame=ImGui.getFrameCount();
    }
    public List<Authoring.Mark> marks(ChartManifest c){
        var data=Workstation.data(c);
        if(indexedChart!=c||indexed!=Workstation.generation){
            sorted=data.marks.stream().sorted(Comparator.comparingDouble(m->m.start(c))).toList();
            indexedChart=c;indexed=Workstation.generation;
        }
        return sorted;
    }
    private int first(ChartManifest c,double beat){
        var items=marks(c);
        int l=0,r=items.size();
        while(l<r){int mid=(l+r)>>>1;if(items.get(mid).start(c)<beat)l=mid+1;else r=mid;}
        return l;
    }
    void center(ChartManifest c,double beat){
        left=Math.clamp(beat/Authoring.last(c)-span/2,0,1-span);
    }
    void resetView(){left=0;span=1;}
    double viewStart(){return visibleFrom;}
    double viewEnd(){return visibleTo;}
    Double addAt;
    void manage(boolean on){managing=on;}
    // Both editors work in local beats. Bookmarks are always stored on the song.
    private SongNavigator editor;
    private boolean requestMenu, menuVisible, dismissMenu;
    private List<Authoring.Mark> targets=List.of();

    public boolean bookmarkActive(){
        return requestMenu||menuVisible||editor!=null&&editor.dialogActive();
    }
    public boolean bookmarkKey(net.minecraft.client.input.KeyInput key){
        if(!bookmarkActive())return false;
        if(key.isEscape()){
            if(editor!=null&&editor.dialogActive())editor.key(key.key());
            else dismissMenu=true;
        }
        return true;
    }
    private void request(ChartManifest c,double at,double radius){
        var near=new ArrayList<Authoring.Mark>();
        for(int i=first(c,at-radius);i<sorted.size();i++){
            var m=sorted.get(i);
            if(m.start(c)>at+radius)break;
            near.add(m);
        }
        near.sort(Comparator.comparingDouble(m->Math.abs(at-m.start(c))));
        targets=near;
        requestMenu=true;
    }
    private void actions(ChartManifest c,Authoring.Mark m){
        if(ImGui.menuItem("编辑书签"))editor.open(c,m,m.start(c));
        if(ImGui.menuItem("删除书签"))editor.delete(m);
    }
    public void bookmarkMenu(ChartManifest c){
        if(c==null||!bookmarkActive())return;
        if(editor==null)editor=new SongNavigator();
        String id="##timeline-bookmarks";
        if(requestMenu){ImGui.openPopup(id);requestMenu=false;}
        menuVisible=ImGui.isPopupOpen(id);
        if(ImGui.beginPopup(id)){
            if(dismissMenu)ImGui.closeCurrentPopup();
            else{
                if(ImGui.menuItem("在此添加书签"))editor.open(c,null,mouseBeat);
                if(!targets.isEmpty())ImGui.separator();
                for(var m:targets){
                    ImGui.pushID(m.id());
                    if(targets.size()==1){
                        ImGui.textUnformatted(m.name());
                        actions(c,m);
                    }else if(ImGui.beginMenu(m.name()+" · "+Workstation.number(m.start(c)+1)+" Beat")){
                        actions(c,m);
                        ImGui.endMenu();
                    }
                    ImGui.popID();
                }
            }
            ImGui.endPopup();
        }
        dismissMenu=false;
        if(editor.dialogActive())editor.dialog(c);
    }
    public double snapMark(ChartManifest c,double raw,double fallback,double pixelsPerBeat,
                           DoubleUnaryOperator source,DoubleUnaryOperator local){
        if(c==null||pixelsPerBeat<=0||!ClientChartAccess.config().snapBookmarks||ImGui.getIO().getKeyAlt())return fallback;
        int index=first(c,source.applyAsDouble(raw));
        double best=8.00001;
        for(int i=Math.max(0,index-1);i<Math.min(index+1,sorted.size());i++){
            double b=local.applyAsDouble(sorted.get(i).start(c));
            double distance=Math.abs(b-raw)*pixelsPerBeat;
            if(b>=0&&distance<best){best=distance;fallback=b;}
        }
        return fallback;
    }
    public void ruler(ChartManifest c,float x,float y,float w,float h,float bottom,double from,double to,
                      DoubleUnaryOperator source,DoubleUnaryOperator local,boolean interactive){
        if(c==null||w<=1||!(to>from))return;
        double unit=w/(to-from);
        var draw=ImGui.getWindowDrawList();
        draw.pushClipRect(x,y,x+w,bottom,true);
        float previous=x-5;
        for(int i=first(c,source.applyAsDouble(from));i<sorted.size();i++){
            var m=sorted.get(i);
            float px=x+(float)((local.applyAsDouble(m.start(c))-from)*unit);
            if(px>x+w)break;
            if(px<previous+3)continue;
            previous=px;
            draw.addLine(px,y+h,px,bottom,(m.color()&0xffffff)|0x55000000);
            draw.addTriangleFilled(px-5,y+h-8,px+5,y+h-8,px,y+h,m.color());
        }
        draw.popClipRect();
        if(!interactive||bookmarkActive()||!ImGui.isWindowHovered()||!ImGui.isMouseHoveringRect(x,y,x+w,y+h,true))return;
        double raw=from+(ImGui.getMousePosX()-x)/unit;
        double pos=source.applyAsDouble(raw);
        double radius=Math.abs(source.applyAsDouble(raw+8/unit)-pos);
        if(ImGui.isMouseClicked(1)){
            double fallback=ClientChartAccess.config().snapGrid&&!ImGui.getIO().getKeyAlt()?grid(pos,Authoring.last(c),c.divisionsPerBeat):pos;
            mouseBeat=Authoring.finite(source.applyAsDouble(snapMark(c,raw,local.applyAsDouble(fallback),unit,source,local)),Authoring.last(c));
            request(c,pos,radius);
        }
    }
    public void display(ChartManifest c,float indent,float width,float maxHeight,double from,double to,double head,
                        double offset,DoubleConsumer seek,boolean enabled){
        if(c==null||width<=indent+1||maxHeight<16||!(to>from))return;
        float x=ImGui.getCursorScreenPosX()+indent,y=ImGui.getCursorScreenPosY(),h=Math.min(maxHeight,48);
        ImGui.invisibleButton("##effect-wave",width,h);
        DoubleUnaryOperator source=b->b+offset,local=b->b-offset;
        paint(ImGui.getWindowDrawList(),c,x,y,width-indent,h,from,to,head,source,local);
        changed=false;
        if(enabled&&!bookmarkActive()){
            interact(c,ImGui.isItemHovered()&&ImGui.getMousePosX()>=x,x,width-indent,from,to,source,local,false,true);
            if(changed)seek.accept(pick-offset);
        }else drag=-1;
    }
    public static String label(ChartManifest c,double b){
        double bpm=c.bpm,last=-1;
        if(c.bpms!=null)for(var event:c.bpms)if(event!=null&&event.beat<=b&&event.beat>last){bpm=event.bpm;last=event.beat;}
        return Workstation.number(1+b)+" Beat    "+Workstation.clock(Authoring.time(c,b))+"    "+Workstation.number(bpm)+" BPM";
    }
    public static boolean header(String title,boolean open){
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        float w=Math.max(1,ImGui.getContentRegionAvailX()),h=ImGui.getFrameHeight()+6;
        boolean click=ImGui.invisibleButton("##fold"+title,w,h);
        var draw=ImGui.getWindowDrawList();
        if(ImGui.isItemHovered())draw.addRectFilled(x,y,x+w,y+h,0x185fbcff,4);
        float mid=y+h/2;
        if(open)draw.addTriangleFilled(x+4,mid-3,x+14,mid-3,x+9,mid+3,0xffefc888);
        else draw.addTriangleFilled(x+6,mid-5,x+6,mid+5,x+12,mid,0xffefc888);
        draw.pushClipRect(x,y,x+w,y+h,true);
        draw.addText(x+22,mid-ImGui.getTextLineHeight()/2,0xfff7eee2,title);
        draw.popClipRect();
        return click;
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
        {
            float prior=x-200;
            int i=first(c,source.applyAsDouble(from));
            while(i<sorted.size()){
                var mark=sorted.get(i++);
                float pos=x+(float)((local.applyAsDouble(mark.start(c))-from)*unit);
                if(pos>x+w)break;
                int count=1;
                while(i<sorted.size()&&x+(local.applyAsDouble(sorted.get(i).start(c))-from)*unit<pos+8){count++;i++;}
                int color=mark==snapped?0xff72eeff:mark.color();
                draw.addLine(pos,y,pos,bottom,0x6689a9ef);
                draw.addTriangleFilled(pos-4,y+2,pos+4,y+2,pos,y+10,color);
                if(pos>prior+10&&h>=34){
                    String name=count>1?"×"+count:mark.name();
                    var size=new ImVec2();ImGui.calcTextSize(size,name);
                    if(pos+size.x+10>x+w)continue;
                    draw.addRectFilled(pos+4,y,pos+10+size.x,y+ImGui.getTextLineHeight()+3,0xe6221a13,2);
                    draw.addText(pos+7,y+1,color,name);prior=pos+size.x;
                }
            }
        }
        if(!Double.isFinite(head)){draw.popClipRect();return;}
        float p=x+(float)((head-from)*unit);
        draw.addLine(p,y,p,bottom,0xffffffff,1.5f);
        draw.popClipRect();
    }

    static float menuHeight(){
        return Math.clamp(ImGui.getIO().getDisplaySizeY()*.12f,72,116);
    }
    double practiceIn,practiceOut;
    void practice(ChartManifest c,double a,double b){
        practiceIn=a;practiceOut=b;
        overview(c,Double.NaN,menuHeight(),true);
    }
    /** Menus use beat coordinates with a zoomable full-song viewport. */
    public void overview(ChartManifest c,double at,float h,boolean handles){
        if(!Objects.equals(c.id,song)){left=0;span=1;song=c.id;drag=-1;moving=null;}
        double max=Authoring.last(c);
        double begin=max*left,finish=max*(left+span);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=Math.max(1,ImGui.getContentRegionAvailX());
        bounds(x,y,w,h);
        ImGui.invisibleButton("##audioOverview",w,h);
        scrollFocus=ImGui.isItemHovered();changed=doubleClicked=false;pick=at;
        visibleFrom=begin;visibleTo=finish;
        var draw=ImGui.getWindowDrawList();
        paint(draw,c,x,y,w,h,begin,finish,at,b->b,b->b);
        draw.pushClipRect(x,y,x+w,y+h,true);
        draw.addRectFilled(x,y+h-ImGui.getTextLineHeight()-6,x+w,y+h,0xe2241b15);
        double tick=Math.pow(2,Math.ceil(Math.log((finish-begin)*120/w)/Math.log(2)));
        for(double b=Math.ceil(begin/tick)*tick;b<finish&&b+tick>b;b+=tick){
            float px=x+(float)((b-begin)*w/(finish-begin));
            draw.addLine(px,y+22,px,y+h,0x33555555);
            if(px+78<x+w)draw.addText(px+4,y+h-ImGui.getTextLineHeight()-3,0xffdfd2c4,Workstation.number(b+1)+" Beat");
        }
        if(handles){
            float a=x+(float)((practiceIn-begin)*w/(finish-begin)),b=x+(float)((practiceOut-begin)*w/(finish-begin));
            if(a<b){
                draw.addRectFilled(x,y,Math.max(x,a),y+h,0x690f0c09);
                draw.addRectFilled(Math.min(x+w,b),y,x+w,y+h,0x690f0c09);
                draw.addRectFilled(a,y,b,y+h,0x249f8541);
            }
            draw.addLine(a,y,a,y+h,0xff9ce86a,3);
            draw.addLine(b,y,b,y+h,0xff66bbff,3);
        }
        draw.popClipRect();
        var io=ImGui.getIO();
        if(scrollFocus){
            double frac=Math.clamp((ImGui.getMousePosX()-x)/w,0,1);
            float delta=wheel+io.getMouseWheel();
            if(delta!=0){
                double size=Math.clamp(span*Math.pow(.76,delta),Math.min(1,.25/max),1);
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
        bounds(x+pad,y,w,h);
        ImGui.invisibleButton("##waveTime",w,h);
        boolean hot=editable&&ImGui.isItemHovered();
        if(!closed)paint(draw,c,x+pad,y,w,h,from,to,head,source,local);
        else draw.addLine(x+pad,y+8,x+width,y+8,0xff44372d);
        changed=doubleClicked=false;
        if(hot&&wheel+ImGui.getIO().getMouseWheel()!=0){
            zoom.accept((double)Math.clamp((ImGui.getMousePosX()-x-pad)/w,0,1),wheel+ImGui.getIO().getMouseWheel());
            ImGui.getIO().setMouseWheel(0);
        }
        if(editable&&!bookmarkActive())interact(c,hot,x+pad,w,from,to,source,local,false,true);
        else drag=-1;
        if(changed)seek.accept(local.applyAsDouble(pick));
        options();
        ImGui.popID();
    }
    static double grid(double raw,double max,int divisions){
        int n=Math.max(1,divisions);
        return raw>=max-1e-8?max:Authoring.finite(Math.round(raw*n)/(double)n,max);
    }
    private void interact(ChartManifest c,boolean hot,float x,float w,double lo,double hi,
                          DoubleUnaryOperator src,DoubleUnaryOperator local,boolean handles,boolean editor){
        double at=lo+Math.clamp((ImGui.getMousePosX()-x)/w,0,1)*(hi-lo);
        double max=Authoring.last(c),raw=Authoring.finite(src.applyAsDouble(at),max),beat=raw;
        var cfg=ClientChartAccess.config();
        var prior=snapped;snapped=null;
        if(!hot&&drag<0)snapped=null;
        if((hot||drag>=0)&&!ImGui.getIO().getKeyAlt()){
            int n=Math.max(1,c.divisionsPerBeat);
            if(cfg.snapGrid)beat=grid(raw,max,n);
            if(editor&&onset&&AudioWave.active()!=null)beat=Authoring.fromTime(c,AudioWave.active().nearest(Authoring.time(c,raw),.045));
            if(cfg.snapBookmarks&&(editor||managing||raw>1e-8&&raw<max-1e-8)){
                int index=first(c,raw);
                double distance=Double.POSITIVE_INFINITY;
                for(int i=Math.max(0,index-2);i<Math.min(sorted.size(),index+2);i++){
                    var m=sorted.get(i);
                    if(m==moving)continue;
                    double delta=Math.abs(local.applyAsDouble(m.start(c))-at)*w/(hi-lo);
                    if(delta<distance&&delta<=(m==prior?11:8)){
                        distance=delta;snapped=m;beat=m.start(c);
                    }
                }
            }
        }
        beat=Authoring.finite(beat,max);
        if(hot){
            String hint=handles?"左键起点 · 右键终点":editor?"单击定位播放头 · 右键管理书签":"双击传送";
            ImGui.setTooltip((snapped==null?"":snapped.name().replace("%","%%")+"  ·  ")+label(c,beat)+"\n"+hint+" · Alt 暂停吸附");
            float px=x+(float)((local.applyAsDouble(beat)-lo)*w/(hi-lo));
            ImGui.getWindowDrawList().addLine(px,ImGui.getItemRectMinY(),px,ImGui.getItemRectMaxY(),0xff87eaff,1.4f);
            if(ImGui.isMouseClicked(0)){
                drag=0;doubleClicked=ImGui.isMouseDoubleClicked(0);
                if(managing&&snapped!=null&&!doubleClicked&&ImGui.getMousePosY()<ImGui.getItemRectMinY()+22){
                    moving=snapped;moveTo=beat;
                }
            }else if(ImGui.isMouseClicked(1)){
                if(handles)drag=1;
                else if(editor){
                    mouseBeat=beat;
                    request(c,raw,Math.abs(src.applyAsDouble(at+8*(hi-lo)/w)-src.applyAsDouble(at)));
                }else if(managing){mouseBeat=beat;ImGui.openPopup("wave-mark");}
            }
        }
        if(managing&&ImGui.beginPopup("wave-mark")){
            if(ImGui.menuItem("在此添加书签")){
                addAt=mouseBeat;
            }
            ImGui.endPopup();
        }
        if(drag<0)return;
        if(!ImGui.isMouseDown(drag)&&!ImGui.isMouseClicked(drag)){
            if(moving!=null){
                var data=Workstation.data(c);int i=data.marks.indexOf(moving);
                if(i>=0&&moveTo!=moving.start(c)){data.marks.set(i,moving.move(moveTo,c));Workstation.save(c);}
                moving=null;
            }
            drag=-1;return;
        }
        if(!editor&&span<1&&ImGui.isMouseDragging(drag)){
            double direction=ImGui.getMousePosX()<x+5?-1:ImGui.getMousePosX()>x+w-5?1:0;
            left=Math.clamp(left+direction*span*ImGui.getIO().getDeltaTime()*.7,0,1-span);
        }
        if(moving!=null){
            if(!ImGui.isMouseDragging(0)){pick=moveTo;changed=true;return;}
            moveTo=beat;
        }
        if(handles){
            if(drag==0&&beat<practiceOut)practiceIn=beat;
            else if(drag==1&&beat>practiceIn)practiceOut=beat;
            else return;
            changed=true;
        }
        else{pick=beat;changed=true;}
    }
}
