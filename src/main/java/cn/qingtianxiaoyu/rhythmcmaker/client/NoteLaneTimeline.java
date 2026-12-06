package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.Item;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteKind;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EditorTimelineControls;
import imgui.ImGui;
import imgui.flag.ImGuiMouseCursor;
import java.util.*;
import java.util.function.DoubleConsumer;

/** A simultaneous chord still has one selectable point per note; overlapping Hold groups get sub-rows. */
final class NoteLaneTimeline {
    private static final int[] COLOR={0xFF55D8FF,0xFF55D8FF,0xFFF0A052,0xFF595AEF,0xFFF0A052};
    final TimelineRange range=new TimelineRange();
    private record Mark(Item item,int level) {}
    private final List<Mark> marks=new ArrayList<>();
    private final int[] levels=new int[5];
    private List<Item> choices=List.of();
    private boolean box,drag,ruler,pan,moved; private float anchorX,anchorY; private double delta,grab;
    void reset(List<Item> items){
        marks.clear(); Arrays.fill(levels,1); cancel(); choices=List.of();
        var ends=new EnumMap<NoteKind,List<Double>>(NoteKind.class);
        for(var item:items){var slots=ends.computeIfAbsent(item.kind(),k->new ArrayList<>());int level=0;
            while(level<slots.size()&&slots.get(level)>=item.start())level++;
            if(level==slots.size())slots.add(item.end());else slots.set(level,item.end());
            marks.add(new Mark(item,level));levels[item.kind().ordinal()]=Math.max(levels[item.kind().ordinal()],level+1);
        }
    }
    boolean interacting(){return drag || box || pan || ruler;}
    void cancel(){box=drag=ruler=pan=moved=false;delta=0;}
    void draw(double total,int div,double head,Set<String> selected,boolean editable,DoubleConsumer seek,DoubleConsumer shift){
        if(!editable)cancel();
        float left=ImGui.getCursorScreenPosX(),top=ImGui.getCursorScreenPosY(),width=Math.max(1,ImGui.getContentRegionAvailX());
        float axis=left+Math.min(width*.24f,138),right=left+width,header=30,footer=20, bottom=top+header;
        float[] row=new float[5];for(int i=0;i<5;i++){row[i]=bottom;bottom+=Math.max(24,levels[i]*13+6);}
        double start=range.left()*total,span=range.span()*total;float unit=(float)Math.max(.000001,(right-axis)/span);
        ImGui.invisibleButton("##note-grid",width,bottom+footer-top);
        boolean hover=ImGui.isItemHovered();var draw=ImGui.getWindowDrawList();float mx=ImGui.getMousePosX(),my=ImGui.getMousePosY();
        draw.addRectFilled(left,top,right,bottom,0xFF171D25);draw.addRectFilled(left,top,right,top+header,0xFF222A34);
        for(var kind:NoteKind.values()){int i=kind.ordinal();float y=row[i];draw.addText(left+6,y+4,COLOR[i],kind==NoteKind.HOLD_GROUP?"HOLD 组":kind.name());draw.addLine(left,y,right,y,0xFF3F4855);}
        double step=Math.max(1d/div,Math.ceil(EditorTimelineControls.majorStep(span,right-axis)*div)/div);
        draw.pushClipRect(axis,top,right,bottom,true);
        double minor=Math.max(1d/div,Math.ceil(step*div/4)/div);
        for(double b=Math.ceil(start/minor)*minor;b<=start+span;b+=minor){float x=axis+(float)(b-start)*unit;draw.addLine(x,top+header,x,bottom,0xFF2C333D);}
        for(double b=Math.ceil(start/step)*step;b<=start+span;b+=step){float x=axis+(float)(b-start)*unit;draw.addLine(x,top,x,bottom,0xFF4A5562);draw.addText(x+3,top+7,0xFFE0E6F0,label(b,div));}
        var hits=new ArrayList<Item>(); var boxed=new LinkedHashSet<String>();
        for(var mark:marks){var item=mark.item;boolean on=selected.contains(item.id()); double offset=drag&&on?delta:0;
            if(item.end()+offset<start-.2/unit || item.start()+offset>start+span+.2/unit)continue;
            float x=axis+(float)(item.start()+offset-start)*unit, end=axis+(float)(item.end()+offset-start)*unit;
            int k=item.kind().ordinal(),color=COLOR[k]; float y=row[k]+12+13*mark.level;
            float l=x-5,r=x+5;
            if(item.kind()==NoteKind.HOLD_GROUP){l=x;r=Math.max(x+3,end);draw.addRectFilled(l,y-5,r,y+5,color,3);
                if(on)draw.addRect(l-1,y-6,r+1,y+6,0xFFFFFFFF,3,0,2);
            }else{draw.addCircleFilled(x,y,5,color,16);if(on)draw.addCircle(x,y,7,0xFFFFFFFF,16,2);}
            if(hover && mx>=axis && mx>=l-2 && mx<=r+2 && Math.abs(my-y)<=7)hits.add(item);
            if(box && l<=Math.max(anchorX,mx)&&r>=Math.min(anchorX,mx)&&y-5<=Math.max(anchorY,my)&&y+5>=Math.min(anchorY,my))boxed.add(item.id());
        }
        if(box){draw.addRectFilled(Math.min(anchorX,mx),Math.min(anchorY,my),Math.max(anchorX,mx),Math.max(anchorY,my),0x445C9EFF);draw.addRect(Math.min(anchorX,mx),Math.min(anchorY,my),Math.max(anchorX,mx),Math.max(anchorY,my),0xFFFFFFFF);}
        float h=axis+(float)(head-start)*unit;draw.addLine(h,top+7,h,bottom,0xFFFFFFFF);draw.addTriangleFilled(h-5,top,h+5,top,h,top+8,0xFFFFFFFF);draw.popClipRect();
        draw.addRectFilled(axis,bottom+6,right,bottom+13,0xFF343E49);draw.addRectFilled(axis+(float)range.left()*(right-axis),bottom+4,axis+(float)(range.left()+range.span())*(right-axis),bottom+15,0xFFB78853);
        if(!editable)return;
        var io=ImGui.getIO(); double frac=(mx-axis)/Math.max(1,right-axis);
        if(hover&&mx>=axis&&io.getKeyCtrl() && io.getMouseWheel()!=0 && !drag && !box){range.zoom(frac,io.getMouseWheel(),total*div);io.setMouseWheel(0);}
        Item hit=hits.stream().filter(it->selected.contains(it.id())).findFirst().orElse(hits.isEmpty()?null:hits.getLast());
        if(hit!=null&&!drag&&!box){ImGui.setMouseCursor(ImGuiMouseCursor.Hand);ImGui.setTooltip(hit.kind().label()+" · "+label(hit.start(),div)+(hits.size()>1?"\n右键选择重叠音符":""));}
        if(hover && ImGui.isMouseClicked(1)&&hits.size()>1){choices=List.copyOf(hits);ImGui.openPopup("##same-beat-notes");}
        if(ImGui.beginPopup("##same-beat-notes")){for(var it:choices)if(ImGui.menuItem(it.kind().name()+"  X="+it.head().x+" Y="+it.head().y+"  "+label(it.start(),div)+"##"+it.id())){if(!io.getKeyCtrl())selected.clear();selected.add(it.id());}ImGui.endPopup();}
        if(hover&&mx>=axis&&ImGui.isMouseClicked(0)){
            anchorX=mx;anchorY=my;delta=0;moved=false;
            if(my<top+header)ruler=true;
            else if(my>=bottom){pan=true;grab=frac>=range.left()&&frac<=range.left()+range.span()?frac-range.left():range.span()/2;}
            else if(hit==null){if(!io.getKeyCtrl())selected.clear();box=true;}
            else if(io.getKeyCtrl()){if(!selected.remove(hit.id()))selected.add(hit.id());}
            else {if(!selected.contains(hit.id())){selected.clear();selected.add(hit.id());}drag=true;}
        }
        if(ImGui.isMouseDown(0)){
            if(ruler)seek.accept(Math.clamp(Math.round((start+(mx-axis)/unit)*div)/(double)div,0,total));
            if(pan)range.pan(frac-grab);
            if(drag&&ImGui.isMouseDragging(0)){delta=Math.rint((mx-anchorX)/unit*div)/div;moved=true;}
        }else{
            if(box)selected.addAll(boxed);if(drag&&moved&&delta!=0)shift.accept(delta);
            else if(drag&&!moved&&hit!=null){selected.clear();selected.add(hit.id());}
            cancel();
        }
    }
    static String label(double beat,int div){return new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout.Position("",beat,div).label();}
}
