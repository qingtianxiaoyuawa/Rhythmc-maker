package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.Item;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditRules;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteKind;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EditorTimelineControls;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.TimelineDot;
import imgui.ImGui;
import imgui.flag.ImGuiMouseCursor;
import java.util.*;
import java.util.function.DoubleConsumer;

/** A simultaneous chord still has one selectable point per note; overlapping Hold groups get sub-rows. */
final class NoteLaneTimeline {
    double songEnd=1_000_000;
    private static int height(int i){return i==NoteKind.HOLD_GROUP.ordinal()?34:24;}
    private static final int[] COLOR={0xFF55D8FF,0xFF55D8FF,0xFFF0A052,0xFF595AEF,0xFFF0A052};
    final TimelineRange range=new TimelineRange();
    private record Mark(Item item,int level) {}
    private final List<Mark> marks=new ArrayList<>();
    private final Map<String,Mark> byId=new HashMap<>();
    private final int[] levels=new int[5];
    private final BitSet[] selectedLanes={new BitSet(),new BitSet(),new BitSet(),new BitSet(),new BitSet()};
    private List<Item> choices=List.of();
    Map<String,cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note> overlay=Map.of();
    @FunctionalInterface interface HoldResize {
        void update(Note endpoint, EditorBeat beat, boolean commit);
    }
    private record SelectedDot(float x, float y, int color) {}
    private final List<SelectedDot> selectedDots = new ArrayList<>();
    private Item sizing;
    private boolean headEdge;
    private EditorBeat stretchBeat;
    private float stretchUnit;
    private int stretchDiv;
    private boolean box,drag,ruler,pan,moved; private float anchorX,anchorY; private double delta,grab;
    private EditorTrackLayout layout;
    private float scroll;
    private boolean scrollDrag;
    private float scrollGrab;
    double dragOffset(){return drag ? delta : 0;}
    void reset(List<Item> items){reset(items,null);}
    void reset(List<Item> items, EditorTrackLayout grid){
        layout=grid; marks.clear();byId.clear(); Arrays.fill(levels,1); choices=List.of();
        if(grid!=null)for(var kind:NoteKind.values())levels[kind.ordinal()]=kind==NoteKind.HOLD_GROUP?0:kind==NoteKind.HOLD?grid.laneCount():grid.laneCount()*grid.trackHeight();
        var ends=new EnumMap<NoteKind,List<Double>>(NoteKind.class);
        for(var item:items){int level;
            if(grid==null || item.kind()==NoteKind.HOLD_GROUP){
                var slots=ends.computeIfAbsent(item.kind(),k->new ArrayList<>()); level=0;
                while(level<slots.size()&&(item.kind()==NoteKind.HOLD_GROUP?slots.get(level)>item.start():slots.get(level)>=item.start()))level++;
                if(level==slots.size())slots.add(item.end());else slots.set(level,item.end());
                levels[item.kind().ordinal()]=Math.max(levels[item.kind().ordinal()],level+1);
            }else level=positionRow(item,grid);
            var m=new Mark(item,level);marks.add(m);byId.put(item.id(),m);
        }
    }
    static int positionRow(Item item,EditorTrackLayout g){
        int x=(int)Math.clamp(Math.round(item.head().x)+g.halfWidth(),0,g.laneCount()-1);
        int y=item.kind()==NoteKind.HOLD?0:(int)Math.clamp(Math.round(NoteEditRules.editorRelativeY(item.head().y,item.head().type)),0,g.trackHeight()-1);
        return y*g.laneCount()+x;
    }
    int rowCount(NoteKind kind){return levels[kind.ordinal()];}
    int rowOf(String id){return marks.stream().filter(m->m.item.id().equals(id)).findFirst().orElseThrow().level;}
    private String rowName(NoteKind kind,int n){
        if(kind==NoteKind.HOLD_GROUP)return "HOLD 组 · "+(n+1);
        return "X="+(n%layout.laneCount()-layout.halfWidth())+(kind==NoteKind.HOLD?"":"  Y="+(n/layout.laneCount()));
    }
    boolean interacting(){return drag || box || pan || ruler || sizing!=null;}
    void cancel(){box=drag=ruler=pan=moved=scrollDrag=false;delta=0;sizing=null;stretchBeat=null;}
    void draw(double total,int div,double head,Set<String> selected,boolean editable,DoubleConsumer seek,DoubleConsumer shift){
        draw(total,div,head,selected,editable,seek,shift,null);
    }
    void draw(double total,int div,double head,Set<String> selected,boolean editable,DoubleConsumer seek,DoubleConsumer shift,HoldResize resize){
        if(!editable){if(sizing!=null && resize!=null)resize.update(headEdge?sizing.head():sizing.tail(),null,false);cancel();}
        float left=ImGui.getCursorScreenPosX(),top=ImGui.getCursorScreenPosY(),width=Math.max(1,ImGui.getContentRegionAvailX());
        boolean spatial=layout!=null; float axis=left+Math.min(width*.24f,spatial?240:138),right=left+width-(spatial?12:0),header=spatial?34:30,footer=20,rowsTop=top+header;
        float bottom=spatial?Math.max(rowsTop+1,top+ImGui.getContentRegionAvailY()-footer):rowsTop;
        float[] row=new float[5];float content=0;
        for(int i=0;i<5;i++){row[i]=content;content+=spatial?21+levels[i]*height(i):Math.max(24,levels[i]*height(i));}
        if(!spatial)bottom+=content;
        float limit=spatial?Math.max(0,content-24):0;
        scroll=Math.clamp(scroll,0,limit);
        double start=range.left()*total,span=range.span()*total;float unit=(float)Math.max(.000001,(right-axis)/span);
        ImGui.invisibleButton("##note-grid",width,bottom+footer-top);
        boolean hover=ImGui.isItemHovered();var draw=ImGui.getWindowDrawList();float mx=ImGui.getMousePosX(),my=ImGui.getMousePosY();
        var io=ImGui.getIO();
        if(drag && ImGui.isMouseDown(0) && ImGui.isMouseDragging(0)){delta=Math.rint((mx-anchorX)/unit*div)/div;moved=true;}
        if(sizing!=null && resize!=null && (ImGui.isMouseDragging(0) || moved && ImGui.isMouseReleased(0))){
            moved=true;
            var endpoint=headEdge?sizing.head():sizing.tail();
            var target=stretchTarget(sizing,headEdge,(mx-anchorX)/stretchUnit,stretchDiv);
            if(target!=null&&target.value()>songEnd+1e-7&&target.value()>endpoint.beat)target=null;
            if(!Objects.equals(stretchBeat,target)){stretchBeat=target;resize.update(endpoint,target,false);}
        }
        if(hover && !io.getKeyCtrl() && (io.getKeyShift()||io.getKeyAlt()) && sizing==null && !drag && !box && io.getMouseWheel()!=0){
            seek.accept(head+Math.copySign(io.getKeyAlt()?10.0:1.0,-io.getMouseWheel()));
            io.setMouseWheel(0);
        }
        if(hover && spatial && !io.getKeyCtrl() && sizing==null && !drag && !box && io.getMouseWheel()!=0){scroll=Math.clamp(scroll-io.getMouseWheel()*72,0,limit);io.setMouseWheel(0);}
        EditorTimelineControls.canvas(draw,left,top,axis,rowsTop,right,bottom);
        if(songEnd<start+span)draw.addRectFilled(Math.max(axis,axis+(float)(songEnd-start)*unit),top,right,bottom,0x85070707);
        if(hover&&ImGui.isMouseDragging(2))range.pan(range.left()-io.getMouseDeltaX()/Math.max(1,right-axis)*range.span());
        if(hover&&my>=bottom&&ImGui.isMouseDoubleClicked(0))range.zoom(0,-100,1);
        draw.pushClipRect(left,rowsTop,right,bottom,true);
        if (spatial) {
            for (var lanes : selectedLanes) lanes.clear();
            for (var id : selected) {
                var mark = byId.get(id); if (mark == null) continue;
                var item = mark.item; int lane = mark.level;
                var note = overlay.get(id);
                if (note != null) {
                    item = new Item(note, overlay.getOrDefault(item.tail().id, item.tail()), NoteKind.of(note));
                    if (item.kind() != NoteKind.HOLD_GROUP) lane = positionRow(item, layout);
                }
                selectedLanes[item.kind().ordinal()].set(lane);
            }
        }
        for(var kind:NoteKind.values()){int i=kind.ordinal();row[i]+=rowsTop-scroll;float y=row[i];
            String title=kind==NoteKind.HOLD_GROUP?"HOLD 组":kind.name();
            if(spatial){EditorTimelineControls.group(draw,left,y,axis,right,21,title,COLOR[i]);row[i]+=21;
                int h=height(i);
                for(int n=0;n<levels[i];n++){float yy=row[i]+n*h;if(yy+h<rowsTop||yy>bottom)continue;
                    if ((n&1)==0) draw.addRectFilled(left,yy,right,yy+h,0x552F231B);
                    boolean active = selectedLanes[i].get(n);
                    if (active) { draw.addRectFilled(left,yy,right,yy+h,0x32FFB055); draw.addRectFilled(left,yy+2,left+3,yy+h-2,COLOR[i]); }
                    draw.pushClipRect(left,yy,axis,yy+h,true);
                    draw.addText(left+20,yy+(h-ImGui.getTextLineHeight())/2,active ? 0xFFFFFFFF : 0xFFCAD2DB,rowName(kind,n));
                    draw.popClipRect(); draw.addLine(left,yy+h,right,yy+h,EditorTimelineControls.RULE);
                }
            }else draw.addText(left+6,y+4,COLOR[i],title);
        }
        draw.popClipRect();
        double step=Math.max(1d/div,Math.ceil(EditorTimelineControls.majorStep(span,right-axis)*div)/div);
        draw.pushClipRect(axis,top,right,bottom,true);
        double minor=Math.max(1d/div,Math.ceil(step*div/4)/div);
        for(double b=Math.ceil(start/minor)*minor;b<=start+span;b+=minor){float x=axis+(float)(b-start)*unit;draw.addLine(x,top+header,x,bottom,EditorTimelineControls.GRID);}
        for(double b=Math.ceil(start/step)*step;b<=start+span;b+=step){float x=axis+(float)(b-start)*unit;draw.addLine(x,top,x,bottom,EditorTimelineControls.RULE);
            draw.pushClipRect(x+2,top,x+(float)(step*unit)-2,rowsTop,true);draw.addText(x+3,top+7,0xFFE0E6F0,label(b,div));draw.popClipRect();}
        draw.popClipRect();draw.pushClipRect(axis-12,rowsTop,right+12,bottom,true);
        var hits=new ArrayList<Item>(); var boxed=new LinkedHashSet<String>();
        selectedDots.clear();
        for(var mark:marks){var item=mark.item;int level=mark.level;
            if(!overlay.isEmpty()&&overlay.containsKey(item.id())){var h=overlay.get(item.id());item=new Item(h,overlay.getOrDefault(item.tail().id,item.tail()),NoteKind.of(h));if(spatial&&item.kind()!=NoteKind.HOLD_GROUP)level=positionRow(item,layout);}
            boolean on=selected.contains(item.id()); double offset=drag&&on?delta:0;
            if(item.end()+offset<start-.2/unit || item.start()+offset>start+span+.2/unit)continue;
            float x=axis+(float)(item.start()+offset-start)*unit, end=axis+(float)(item.end()+offset-start)*unit;
            int k=item.kind().ordinal(),color=COLOR[k]; float y=row[k]+height(k)*(.5f+level); if(y+12<rowsTop||y-12>bottom)continue;
            float l=x-9,r=x+9;
            if(item.kind()==NoteKind.HOLD_GROUP){
                l=x;r=Math.max(x+3,end);
                boolean over=hover&&mx>=l-2&&mx<=r+2&&Math.abs(my-y)<=14;
                draw.addRectFilled(l,y-13,r,y+13,over?0xffb76936:0xff905128,5);
                draw.addRect(l,y-13,r,y+13,on?0xffffffff:color,5,0,on?2:1);
                if(r-l>54){
                    draw.pushClipRect(l+7,y-12,r-7,y+12,true);
                    draw.addText(l+9,y-ImGui.getTextLineHeight()/2,0xffffffff,
                            r-l>145?String.format(Locale.ROOT,"HOLD  ·  %.2f Beat",item.end()-item.start()):"HOLD");
                    draw.popClipRect();
                }
                if((on||over)&&r-l>=12){draw.addLine(l+4,y-6,l+4,y+6,0xffffffff,2);draw.addLine(r-4,y-6,r-4,y+6,0xffffffff,2);}
            }else{
                if (on) selectedDots.add(new SelectedDot(x,y,color));
                else TimelineDot.note(draw,x,y,color,false,marks.size());
            }
            boolean hold = item.kind()==NoteKind.HOLD_GROUP;
            if(hover && my>=rowsTop && my<bottom && mx>=axis-12 && mx<=right+12
                    && (hold ? mx>=l-2 && mx<=r+2 && Math.abs(my-y)<=14 : Math.hypot(mx-x,my-y)<=TimelineDot.HIT))hits.add(item);
            if(box && l<=Math.max(anchorX,mx)&&r>=Math.min(anchorX,mx)&&y-(hold?13:9)<=Math.max(anchorY,my)&&y+(hold?13:9)>=Math.min(anchorY,my))boxed.add(item.id());
        }
        // Draw the white selection ring above unselected notes on dense or overlapping beats.
        for (var dot : selectedDots) TimelineDot.note(draw,dot.x,dot.y,dot.color,true,marks.size());
        if(box){draw.addRectFilled(Math.min(anchorX,mx),Math.min(anchorY,my),Math.max(anchorX,mx),Math.max(anchorY,my),0x445C9EFF);draw.addRect(Math.min(anchorX,mx),Math.min(anchorY,my),Math.max(anchorX,mx),Math.max(anchorY,my),0xFFFFFFFF);}
        draw.popClipRect();draw.pushClipRect(axis,top,right,bottom,true);
        float h=axis+(float)(head-start)*unit;EditorTimelineControls.playhead(draw,h,top,bottom);draw.popClipRect();
        EditorTimelineControls.rangeBar(draw,left,axis,right,bottom,bottom+footer,axis+(float)range.left()*(right-axis),axis+(float)(range.left()+range.span())*(right-axis));
        draw.addText(left+8,bottom+3,0xFFDBCBBA,String.format(Locale.ROOT,"%.0f%%",100/range.span()));
        if(!editable)return;
        if(spatial && limit>0){float track=bottom-rowsTop, thumb=Math.min(track,Math.max(16,track*track/(track+limit))), travel=Math.max(1,track-thumb),sy=rowsTop+travel*scroll/limit;
            draw.addRectFilled(right+2,rowsTop,left+width,bottom,0xFF231A12,5);
            draw.addRectFilled(right+3,sy,left+width-1,sy+thumb,scrollDrag?0xFFDFAA63:0xFF6A5340,5);
            if(hover&&mx>right&&my>=rowsTop&&my<bottom&&ImGui.isMouseClicked(0)){scrollDrag=true;scrollGrab=my>=sy&&my<=sy+thumb?my-sy:thumb/2;}
            if(scrollDrag){if(ImGui.isMouseDown(0))scroll=Math.clamp((my-rowsTop-scrollGrab)/travel*limit,0,limit);else scrollDrag=false;return;}
        }
        double frac=(mx-axis)/Math.max(1,right-axis);
        if(hover&&mx>=axis&&io.getKeyCtrl() && io.getMouseWheel()!=0 && sizing==null && !drag && !box){range.zoom(frac,io.getMouseWheel(),total*div);io.setMouseWheel(0);}
        Item hit=hits.stream().filter(it->selected.contains(it.id())).findFirst().orElse(hits.isEmpty()?null:hits.getLast());
        int edge=0;
        if(resize!=null && hit!=null && hit.kind()==NoteKind.HOLD_GROUP && hit.tail()!=hit.head() && !io.getKeyCtrl() && (selected.size()<=1||!selected.contains(hit.id()))){
            float l=axis+(float)(hit.start()-start)*unit,r=Math.max(l+3,axis+(float)(hit.end()-start)*unit);
            float grip=Math.min(7,(r-l)*.45f);
            if(l>=axis && mx<=l+grip)edge=-1;
            else if(r<=right && mx>=r-grip)edge=1;
        }
        if(sizing!=null)ImGui.setMouseCursor(ImGuiMouseCursor.ResizeEW);
        if(hit!=null&&!drag&&!box&&sizing==null){ImGui.setMouseCursor(edge==0?ImGuiMouseCursor.Hand:ImGuiMouseCursor.ResizeEW);ImGui.setTooltip(hit.kind().label()+" · "+label(hit.start(),div)+(hits.size()>1?"\n右键选择重叠音符":""));}
        if(hover && ImGui.isMouseClicked(1)&&hits.size()>1){choices=List.copyOf(hits);ImGui.openPopup("##same-beat-notes");}
        if(ImGui.beginPopup("##same-beat-notes")){for(var it:choices)if(ImGui.menuItem(it.kind().name()+"  X="+it.head().x+" Y="+it.head().y+"  "+label(it.start(),div)+"##"+it.id())){if(!io.getKeyCtrl())selected.clear();selected.add(it.id());}ImGui.endPopup();}
        if(hover&&mx>=axis-12&&mx<=right&&ImGui.isMouseClicked(0)){
            anchorX=mx;anchorY=my;delta=0;moved=false;
            if(my<top+header)ruler=true;
            else if(my>=bottom){pan=true;grab=frac>=range.left()&&frac<=range.left()+range.span()?frac-range.left():range.span()/2;}
            else if(hit==null){if(!io.getKeyCtrl())selected.clear();box=true;}
            else if(io.getKeyCtrl()){if(!selected.remove(hit.id()))selected.add(hit.id());}
            else {if(!selected.contains(hit.id())){selected.clear();selected.add(hit.id());}
                if(edge!=0){sizing=hit;headEdge=edge<0;stretchUnit=unit;stretchDiv=div;stretchBeat=null;}
                else drag=true;}
        }
        if(ImGui.isMouseDown(0)){
            if(ruler)seek.accept(Math.clamp(Math.round((start+(mx-axis)/unit)*div)/(double)div,0,total));
            if(pan)range.pan(frac-grab);
        }else{
            if(box)selected.addAll(boxed);
            if(sizing!=null && moved && resize!=null)resize.update(headEdge?sizing.head():sizing.tail(),stretchBeat,true);
            else if(drag&&moved&&delta!=0)shift.accept(delta);
            else if(drag&&!moved&&hit!=null){selected.clear();selected.add(hit.id());}
            cancel();
        }
    }
    static EditorBeat stretchTarget(Item item,boolean head,double delta,int div){
        if(delta==0)return null;
        double original=head?item.start():item.end();
        long min=head?0:(long)Math.floor(item.start()*div)+1;
        long max=head?(long)Math.ceil(item.end()*div)-1:1_000_000L*div;
        if(min>max)return null;
        long tick=Math.clamp(Math.round((original+delta)*div),min,max);
        if(Math.abs(original-tick/(double)div)<1e-10)return null;
        return new EditorBeat((int)(tick/div),(int)(tick%div),div);
    }
    static String label(double beat,int div){return new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout.Position("",beat,div).label();}
}
