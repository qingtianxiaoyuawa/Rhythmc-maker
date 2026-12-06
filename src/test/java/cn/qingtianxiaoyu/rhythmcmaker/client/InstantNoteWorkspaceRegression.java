package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import java.util.*;

public final class InstantNoteWorkspaceRegression {
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    private static void near(double a,double b){check(Math.abs(a-b)<1e-8,a+" != "+b);}
    private static Note note(String id,int type,double x,double y,double beat){var n=new Note();n.id=id;n.type=type;n.x=x;n.y=y;n.beat=beat;n.z=-3-beat*4;return n;}
    private static Edit adjust(List<String> ids,double scale,double angle){return new Edit(ids,0,0,0,0,0,null,new double[]{scale,0,0,angle,0,0},0,false);}
    public static void main(String[] args){
        var chart=new ChartManifest();chart.laneCount=3;chart.trackHeight=4;chart.bpm=120;chart.divisionsPerBeat=4;
        var a=note("a",0,.3,67,2);a.scaleX=.8;var b=note("b",0,-1,66,2);b.scaleX=1.5;chart.notes.addAll(List.of(a,b));
        for(int i=0;i<3;i++){double start=new double[]{8,12,10}[i];var h=note("h"+i,2,0,65,start);var t=note("t"+i,2,0,65,start+4);h.holdRole=HoldRole.HEAD;t.holdRole=HoldRole.TAIL;h.holdGroup=t.holdGroup=i;chart.notes.addAll(List.of(h,t));}
        var view=new NoteWorkspaceView();view.load(chart,0,chart.notes);var lane=new NoteLaneTimeline();lane.reset(view.items(),EditorTrackLayout.of(chart));
        for(var kind:List.of(NoteKind.TAP,NoteKind.LOOK,NoteKind.DODGE))check(lane.rowCount(kind)==12,"3x4 position rows");
        check(lane.rowCount(NoteKind.HOLD)==3 && lane.rowCount(NoteKind.HOLD_GROUP)==2,"physical Hold rows, interval coloring");
        check(lane.rowOf("h0")==lane.rowOf("h1") && lane.rowOf("h2")!=lane.rowOf("h0"),"touching groups share a row");
        check(lane.rowOf("a")==4 && lane.rowOf("b")==0,"fractional x/y buckets");near(a.x,.3);
        var e=adjust(List.of("a","b"),.2,.1);var plan=view.plan(Action.ADJUST,e);var history=new NoteGestureHistory();var token=UUID.randomUUID();history.add(token,plan);view.patch(plan);
        near(view.notes.get("a").scaleX,1);near(view.notes.get("b").scaleX,1.7);near(view.notes.get("b").rotationX,.1);
        var undo=history.recall(true,token,view.notes.values(),0);view.patch(undo);history.advance(true);near(view.notes.get("a").scaleX,.8);
        var redo=history.recall(false,token,view.notes.values(),0);view.patch(redo);history.advance(false);near(view.notes.get("b").scaleX,1.7);
        view.notes.get("a").x+=.1;try{history.recall(true,token,view.notes.values(),0);throw new AssertionError("overwrote a peer's edit");}catch(IllegalArgumentException expected){}
        check(view.expand(Set.of("h0")).contains("t0") && view.expand(Set.of("h0")).size()>2,"Hold highlight covers endpoints and fills");
        var big=new ArrayList<Note>();for(int i=0;i<6500;i++)big.add(note("n"+i,i%4,i%3-1,i%4==2?65:66+i%4,i*.125));view.load(chart,0,big);
        chart.notes=big;chart.notes.getFirst().editorBeat=new EditorBeat(0,0,7);chart.comments=new ArrayList<>(List.of("unchanged"));
        var json=new com.google.gson.Gson();var saved=NoteEditorDraft.liveSnapshot(chart);
        check(json.toJsonTree(saved).equals(json.toJsonTree(NoteEditorDraft.snapshot(chart))) && saved.notes.getFirst().editorBeat.equals(chart.notes.getFirst().editorBeat),"save snapshot changed chart or beat precision");
        saved.notes.getFirst().x=100;saved.comments.clear();check(chart.notes.getFirst().x!=100 && !chart.comments.isEmpty(),"save snapshot alias");
        long[] saveTimes=new long[32];for(int i=0;i<32;i++){long st=System.nanoTime();NoteEditorDraft.liveSnapshot(chart);saveTimes[i]=System.nanoTime()-st;}Arrays.sort(saveTimes);
        System.out.printf(Locale.ROOT,"6500 notes detached persistence snapshot p95 %.3f ms%n",saveTimes[30]/1e6);
        long[] previews=new long[256],commits=new long[256];var one=adjust(List.of("n3999"),.1,.1);
        for(int i=-24;i<256;i++){long st=System.nanoTime();var p=view.plan(Action.ADJUST,one);long mid=System.nanoTime();view.patch(p);lane.reset(view.items(),EditorTrackLayout.of(chart));long end=System.nanoTime();view.patch(NoteWorkspace.reverse(p));if(i>=0){previews[i]=mid-st;commits[i]=end-st;}}
        Arrays.sort(previews);Arrays.sort(commits);System.out.printf(Locale.ROOT,"6500 notes local model p95: drag sample %.3f ms; commit+row reindex %.3f ms%n",previews[243]/1e6,commits[243]/1e6);
        if(System.getProperty("os.name").startsWith("Windows"))scrollTest(lane);
        System.out.println("Position lanes, overlap, additive tenths, undo/redo and conflict guards passed");
    }
    private static double sought=-1;
    private static void draw(NoteLaneTimeline lane){ImGui.newFrame();ImGui.setNextWindowPos(10,10);ImGui.setNextWindowSize(800,280);ImGui.begin("grid",ImGuiWindowFlags.NoTitleBar|ImGuiWindowFlags.NoScrollWithMouse|ImGuiWindowFlags.NoScrollbar);
        lane.draw(820,4,50,Set.of("n3999"),true,b->sought=b,d->{});ImGui.end();ImGui.render();check(ImGui.getDrawData().getTotalVtxCount()>0,"draw data missing");}
    private static void scrollTest(NoteLaneTimeline lane){ImGui.createContext();try{var io=ImGui.getIO();io.setIniFilename(null);io.setDisplaySize(1200,820);io.setDeltaTime(1f/60f);io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());draw(lane);draw(lane);
        io.setMousePos(450,120);io.setMouseWheel(-10);draw(lane);io.setMousePos(450,32);io.setMouseDown(0,true);draw(lane);io.setMouseDown(0,false);draw(lane);check(sought>0,"ruler disappeared after vertical scrolling");
        long[] samples=new long[128];for(int i=-20;i<128;i++){long start=System.nanoTime();draw(lane);if(i>=0)samples[i]=System.nanoTime()-start;}Arrays.sort(samples);System.out.printf(Locale.ROOT,"Native ImGui scrolled grid CPU draw p95 %.3f ms; pinned ruler still receives seek%n",samples[121]/1e6);
    }finally{ImGui.destroyContext();}}
}
