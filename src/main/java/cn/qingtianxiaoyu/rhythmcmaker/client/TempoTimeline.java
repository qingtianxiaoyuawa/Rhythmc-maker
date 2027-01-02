package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.BpmEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.TimelineDot;
import imgui.ImGui;
import imgui.ImDrawList;
import imgui.type.ImDouble;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** Local-only transaction. Never change the shared tempo packet or the playing chart while dragging. */
final class TempoTimeline {
    private static final int PURPLE=0xffee9bc1;
    private static List<BpmEvent> clipboard=List.of();
    private final Deque<List<BpmEvent>> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private final Set<BpmEvent> selected=new LinkedHashSet<>();
    private final ImDouble field=new ImDouble(), value=new ImDouble();
    private List<BpmEvent> original, points;
    private ChartTiming.Prepared timing, source;
    double draftBeat(double original){return timing.secondsToBeat(source.beatToSeconds(original));}
    double sourceBeat(double draft){return source.secondsToBeat(timing.beatToSeconds(draft));}
    private double pick, anchor, delta;
    private float boxX, boxY;
    private boolean boxing, moving;
    private String notice="";
    private BpmEvent editing;

    static List<BpmEvent> copy(Collection<BpmEvent> data) {
        var result=new ArrayList<BpmEvent>(data.size());
        for(var p:data) result.add(new BpmEvent(p.beat,p.bpm));
        return result;
    }
    void open(List<BpmEvent> data) {
        original=copy(data); source=ChartTiming.prepare(original,original.getFirst().bpm); undo.clear();redo.clear();notice="";
        restore(copy(data)); select(points.getFirst());
        int delta=EditSessions.restore("BPM",key(data),undo,redo);
        while(delta<0&&!undo.isEmpty()){history(true);delta++;}
        while(delta>0&&!redo.isEmpty()){history(false);delta--;}
    }
    private static Object key(List<BpmEvent> data){
        return data.stream().map(p->List.of(p.beat,p.bpm)).toList();
    }
    void acknowledged(){EditSessions.saved("BPM",key(points),undo,redo);}
    private void restore(List<BpmEvent> data) {
        points=data;selected.clear();editing=null;moving=boxing=false;delta=0;
        timing=ChartTiming.prepare(data,data.getFirst().bpm);
    }
    List<BpmEvent> data(){return points;}
    boolean matches(List<BpmEvent> data){
        if(data.size()!=points.size())return false;
        for(int i=0;i<points.size();i++) if(points.get(i).beat!=data.get(i).beat||points.get(i).bpm!=data.get(i).bpm)return false;
        return true;
    }
    boolean dirty(){return !matches(original);}
    double end(){
        var c=ClientChartAccess.activeChart();
        return c==null||c.durationSeconds<=0 ? 1_000_000 : timing.secondsToBeat(Math.max(0,c.durationSeconds-c.offsetMillis*.001));
    }
    double canvas(){
        var c=ClientChartAccess.activeChart();
        return Math.max(points.getLast().beat,Math.max(1,c!=null&&c.durationSeconds>0?end()*1.1:EditorSongRange.canvas(c,1)));
    }
    private void select(BpmEvent p){selected.clear();if(p!=null)selected.add(p);editing=null;}
    private void commit(List<BpmEvent> next,Collection<BpmEvent> active){
        next.sort(Comparator.comparingDouble(p->p.beat));
        if(next.isEmpty()||next.getFirst().beat!=0||next.size()>2048){notice="必须保留起点，最多 2048 个点";return;}
        double last=-1;
        for(var p:next){
            if(!Double.isFinite(p.beat)||p.beat-last<1e-7||p.beat>1_000_000||!Double.isFinite(p.bpm)||p.bpm<=0){
                notice="数值无效或同拍冲突，未应用";return;
            }
            last=p.beat;
        }
        undo.push(points);if(undo.size()>80)undo.removeLast();
        redo.clear();restore(next);selected.addAll(active);notice="";
    }
    private void history(boolean back){
        var from=back?undo:redo;
        if(from.isEmpty())return;
        (back?redo:undo).push(points);restore(from.pop());notice="";
    }
    private void insert(double at,boolean paste) {
        if(!paste)for(var p:points)if(Math.abs(p.beat-at)<1e-7){select(p);return;}
        if(paste&&clipboard.isEmpty())return;
        var add=paste?copy(clipboard):List.of(new BpmEvent(0,ChartTempoEdit.current(points,at)));
        for(var p:add){p.beat+=at;if(p.beat>end()+1e-7){notice="超出歌曲末尾";return;}}
        var next=new ArrayList<>(points);next.addAll(add);commit(next,add);
    }
    private void remove(){
        var next=new ArrayList<>(points);
        if(next.removeIf(p->p.beat>0&&selected.contains(p)))commit(next,List.of());
    }
    private void duplicate(){
        if(selected.isEmpty())return;
        clipboard=copy(selected);double first=clipboard.stream().mapToDouble(p->p.beat).min().orElseThrow();
        for(var p:clipboard)p.beat-=first;
        notice="已复制 "+clipboard.size()+" 个 BPM 点";
    }
    boolean key(int key,boolean ctrl,boolean shift,double head){
        if(ctrl)switch(key){
            case GLFW.GLFW_KEY_Z -> history(!shift);
            case GLFW.GLFW_KEY_Y -> history(false);
            case GLFW.GLFW_KEY_C -> duplicate();
            case GLFW.GLFW_KEY_V -> insert(head,true);
            case GLFW.GLFW_KEY_A -> selected.addAll(points);
            default -> {return false;}
        } else if(key==GLFW.GLFW_KEY_DELETE||key==GLFW.GLFW_KEY_BACKSPACE)remove();
        else return false;
        return true;
    }
    void toolbar(Runnable save,Runnable leave,boolean busy) {
        ImGui.beginDisabled(busy);
        ImGui.beginDisabled(undo.isEmpty());if(ImGui.button("撤销"))history(true);ImGui.endDisabled();
        ImGui.sameLine();ImGui.beginDisabled(redo.isEmpty());if(ImGui.button("恢复"))history(false);ImGui.endDisabled();
        ImGui.sameLine();ImGui.beginDisabled(!dirty());if(ImGui.button("保存 BPM"))save.run();ImGui.endDisabled();
        ImGui.sameLine();if(ImGui.button("返回"))leave.run();
        ImGui.endDisabled();
    }
    void inspector(){
        ImGui.textColored(PURPLE,"全谱 BPM");
        ImGui.textWrapped("其他 BPM 点保持拍位。保存后全谱音符和事件保持音乐时间。");
        if(dirty()){
            ImGui.textColored(0xff74dafa,"草稿尚未应用");
            ImGui.textWrapped("入场动画保留起始时间；同轨时长不一致时按最短值统一。");
        }
        if(!notice.isEmpty())ImGui.textWrapped(notice);
        ImGui.separator();
        if(selected.size()!=1){
            ImGui.text("已选 "+selected.size()+" 个点");
            if(!selected.isEmpty()&&ImGui.button("删除所选（保留起点）"))remove();
            return;
        }
        var p=selected.iterator().next();
        if(editing!=p){editing=p;field.set(p.beat+1);value.set(p.bpm);}
        ImGui.text(p.beat==0?"固定起点 · 第 1 拍":"生效拍");
        ImGui.beginDisabled(p.beat==0);ImGui.setNextItemWidth(-1);
        ImGui.inputDouble("##bpm-beat",field,0,0,"%.9g");
        boolean change=ImGui.isItemDeactivatedAfterEdit();ImGui.endDisabled();
        ImGui.text(p.beat==0?"基础 BPM":"BPM");ImGui.setNextItemWidth(-1);
        ImGui.inputDouble("##bpm-value",value,0,0,"%.9g");
        change |= ImGui.isItemDeactivatedAfterEdit();
        var c=ClientChartAccess.activeChart();
        ImGui.text(String.format(Locale.ROOT,"音乐时间  %.3f s",timing.beatToSeconds(p.beat)+(c==null?0:c.offsetMillis*.001)));
        if(change){
            double at=p.beat==0?0:field.get()-1;
            if(at!=p.beat && at>end()){notice="超出歌曲末尾";editing=null;return;}
            if(at!=p.beat||value.get()!=p.bpm){
                var next=new ArrayList<>(points);
                var edited=new BpmEvent(at,value.get());next.set(next.indexOf(p),edited);
                editing=null;commit(next,List.of(edited));return;
            }
        }
        if(p.beat!=0&&ImGui.button("删除 BPM 点"))remove();
    }
    void row(ImDrawList draw,float left,float axis,float right,float top,float bottom,double start,
             float unit,double beat,boolean hovered,boolean create,int div){
        float y=top+Math.min(32,Math.max(12,(bottom-top)*.5f)),mx=ImGui.getMousePosX(),my=ImGui.getMousePosY();
        draw.addRectFilled(left,Math.max(top,y-20),right,Math.min(bottom,y+20),0x66544142,4);
        draw.addText(left+11,y-9,PURPLE,"全谱 BPM");
        boolean over=hovered&&my>=top&&my<bottom&&mx>=axis-12&&mx<=right+12;
        BpmEvent hit=null; double nearest=12;
        draw.pushClipRect(axis-12,top,right+12,bottom,true);
        for(int i=0;i<points.size();i++){
            var p=points.get(i);
            float x=axis+(float)(p.beat-start+(moving&&p.beat!=0&&selected.contains(p)?delta:0))*unit;
            if(x<axis-12||x>right+12)continue;
            if(boxing&&x>=Math.min(mx,boxX)&&x<=Math.max(mx,boxX)&&y>=Math.min(my,boxY)&&y<=Math.max(my,boxY))selected.add(p);
            TimelineDot.draw(draw,x,y,PURPLE,selected.contains(p),p.beat==0);
            float next=i+1==points.size()?right+12:axis+(float)(points.get(i+1).beat-start)*unit;
            TimelineDot.label(draw,x,y,next,java.math.BigDecimal.valueOf(p.bpm).stripTrailingZeros().toPlainString());
            double d=Math.hypot(mx-x,my-y);
            if(over&&d<=nearest){hit=p;nearest=d;}
        }
        if(boxing)draw.addRectFilled(Math.min(mx,boxX),Math.min(my,boxY),Math.max(mx,boxX),Math.max(my,boxY),0x55ee9bc1);
        draw.popClipRect();
        if(hit!=null&&!moving){
            var c=ClientChartAccess.activeChart();
            ImGui.setTooltip(String.format(Locale.ROOT,"BPM %.8g · 第 %.9g 拍 · %.3f s",hit.bpm,hit.beat+1,
                    timing.beatToSeconds(hit.beat)+(c==null?0:c.offsetMillis*.001)));
        }
        if(over&&create){if(hit!=null)select(hit);else insert(beat,false);}
        if(over&&ImGui.isMouseClicked(1)){
            pick=beat;if(hit==null||!selected.contains(hit))select(hit);
            ImGui.openPopup("##tempo-menu");
        }
        if(ImGui.beginPopup("##tempo-menu")){
            if(selected.isEmpty()&&ImGui.menuItem("新增 BPM 点"))insert(pick,false);
            if(!selected.isEmpty()&&ImGui.menuItem("复制"))duplicate();
            if(!clipboard.isEmpty()&&ImGui.menuItem("在此粘贴"))insert(pick,true);
            if(selected.stream().anyMatch(p->p.beat!=0)&&ImGui.menuItem("删除所选"))remove();
            ImGui.endPopup();
        }
        if(over&&ImGui.isMouseClicked(0)){
            if(hit==null&&ImGui.isMouseDoubleClicked(0)){boxing=false;insert(beat,false);}
            else if(hit==null){boxing=true;boxX=mx;boxY=my;select(null);}
            else if(ImGui.getIO().getKeyCtrl()){if(!selected.remove(hit))selected.add(hit);}
            else{
                if(!selected.contains(hit))select(hit);
                moving=hit.beat!=0;anchor=mx;delta=0;
            }
        }
        if(boxing){if(ImGui.isMouseDown(0))selected.clear();else boxing=false;}
        if(moving){
            if(ImGui.isMouseDown(0))delta=Math.round((mx-anchor)/unit*div)/(double)div;
            else {
                moving=false;
                if(delta==0)return;
                var next=new ArrayList<>(points);var active=new ArrayList<BpmEvent>();
                for(var p:selected)if(p.beat>0){
                    double at=p.beat+delta;
                    if(at<=0||at>end()+1e-7){notice="不能移至起点或曲尾之外";return;}
                    var changed=new BpmEvent(at,p.bpm);next.set(next.indexOf(p),changed);active.add(changed);
                }
                commit(next,active);
            }
        }
    }
}
