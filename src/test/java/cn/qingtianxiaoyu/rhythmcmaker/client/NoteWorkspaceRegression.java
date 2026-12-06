package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackNoteFootprint;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import java.util.*;

public final class NoteWorkspaceRegression {
    private static double[] identity(){return new double[]{1,1,1,0,0,0};}
    private static Note note(String id,int kind,double beat){var n=new Note();n.id=id;n.type=kind;n.y=kind==2?65:66;n.beat=beat;n.z=-3-beat*4;n.time=beat/2;return n;}
    private static Note find(ChartManifest c,String id){return c.notes.stream().filter(n->n.id.equals(id)).findFirst().orElseThrow();}
    private static void test(boolean v,String m){if(!v)throw new AssertionError(m);}
    private static void near(double a,double b){test(Math.abs(a-b)<1e-8,a+" != "+b);}
    private static Edit change(List<String> ids,double dx,double dy,double dz,double shift,double[] t){return new Edit(ids,0,dx,dy,dz,shift,null,t,0,false);}
    private static void reject(Runnable op){try{op.run();throw new AssertionError("expected rejection");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        var c=new ChartManifest();c.bpm=120;c.trackHeight=5;c.laneCount=5;c.divisionsPerBeat=4;
        var a=note("tap",0,2);var l=note("look",1,3);var h=note("hold",2,4);var d=note("dodge",3,5);
        var head=note("head",2,6);var middle=note("mid",2,8);var tail=note("tail",2,10);var foreign=note("foreign",0,4);foreign.trackId=1;
        for(var n:List.of(head,middle,tail))n.holdGroup=7;head.holdRole=HoldRole.HEAD;middle.holdRole=HoldRole.MEMBER;tail.holdRole=HoldRole.TAIL;
        a.editorBeat=new EditorBeat(2,0,7);c.notes.addAll(List.of(a,l,h,d,head,middle,tail,foreign));HoldGroupModel.getInstance().reconcileGroup(c,0,7);
        var items=NoteWorkspace.items(c.notes,0);test(items.size()==5 && items.stream().map(Item::kind).distinct().count()==5,"five categories, fills excluded");
        test(items.getLast().head()==head && items.getLast().tail()==tail,"correct Hold endpoints");
        reject(()->NoteWorkspace.plan(c,0,Action.SHIFT,change(List.of("foreign"),0,0,0,1,null)));
        reject(()->NoteWorkspace.plan(c,0,Action.SHIFT,change(List.of("head","tap"),0,0,0,-3,null)));near(head.beat,6);near(a.beat,2);
        var t=identity();t[0]=1.5;t[4]=30;
        reject(()->NoteWorkspace.plan(c,0,Action.TRANSFORM,change(List.of("tap","head"),.5,1,0,0,t)));near(a.x,0);
        var p=NoteWorkspace.plan(c,0,Action.TRANSFORM,change(List.of("tap","head"),.5,0,.25,0,t));near(a.x,0);p.apply(c);
        for(String id:List.of("tap","head","mid","tail")){var n=find(c,id);near(n.x,.5);near(n.sourceZ,.25);near(n.scaleX,1.5);near(n.rotationY,30);}
        test(find(c,"tap").editorBeat.denominator()==7,"unrelated fraction preserved");near(foreign.x,0);near(l.scaleX,1);
        var move=NoteWorkspace.plan(c,0,Action.SHIFT,change(List.of("head","tap"),0,0,0,64.25,null));
        var oldFootprint=new TrackNoteFootprint(c);move.apply(c);var newFootprint=new TrackNoteFootprint(c);
        test(!newFootprint.chunks(0,0,false).equals(oldFootprint.chunks(0,0,false)),"remote chunks included");
        near(find(c,"mid").beat,72.25);near(find(c,"tail").beat-find(c,"head").beat,4);near(find(c,"tap").time,33.125);
        near(find(c,"tap").z,PlaybackCoordinates.editorWorldZAtBeat(c,66.25)-.5);
        var exact=new EditorBeat(68,1,3);var edit=new Edit(List.of("tap"),1,1,1,0,0,exact,identity(),.25,true);
        NoteWorkspace.plan(c,0,Action.SET,edit).apply(c);var modified=find(c,"tap");test(modified.type==1 && modified.animationDisabled && modified.editorBeat.equals(exact),"single type/beat/entrance");near(modified.animationDelayBeats,.25);near(modified.y,67);
        var end=new Edit(List.of("tail"),2,.5,0,0,0,new EditorBeat(78,1,4),new double[]{1.5,1,1,0,30,0},0,false);
        NoteWorkspace.plan(c,0,Action.SET,end).apply(c);near(find(c,"head").beat,70.25);near(find(c,"mid").beat,74.25);near(find(c,"tail").beat,78.25);
        reject(()->NoteWorkspace.plan(c,0,Action.SET,new Edit(List.of("head"),2,.5,0,0,0,new EditorBeat(79,0,1),identity(),0,false)));
        NoteWorkspace.plan(c,0,Action.DELETE,change(List.of("tail"),0,0,0,0,null)).apply(c);
        test(c.notes.stream().noneMatch(n->n.trackId==0 && n.holdGroup==7),"delete whole group including fills");test(c.notes.contains(foreign),"foreign notes untouched");
        if(System.getProperty("os.name").startsWith("Windows"))new MouseProbe().run(items);
        System.out.println("Note workspace: five categories, endpoint edits, atomic multi transforms, fractions, whole-group timing, remote footprint and delete passed");
    }
    private static final class MouseProbe {
        final NoteLaneTimeline lane=new NoteLaneTimeline();final Set<String> selected=new LinkedHashSet<>();float axis,y,unit;double shifted;
        void frame(){ImGui.newFrame();ImGui.setNextWindowPos(10,10);ImGui.setNextWindowSize(800,450);ImGui.begin("probe",ImGuiWindowFlags.NoTitleBar);
            float w=ImGui.getContentRegionAvailX();axis=ImGui.getCursorScreenPosX()+Math.min(w*.24f,138);y=ImGui.getCursorScreenPosY()+42;unit=(ImGui.getCursorScreenPosX()+w-axis)/16;
            lane.draw(16,4,0,selected,true,b->{},d->shifted=d);ImGui.end();ImGui.render();}
        void mouse(double beat,int row,boolean down){var io=ImGui.getIO();io.setMousePos(axis+(float)beat*unit,y+24*row);io.setMouseDown(0,down);frame();}
        void run(List<Item> items){ImGui.createContext();try{var io=ImGui.getIO();io.setIniFilename(null);io.setDisplaySize(1200,820);io.setDeltaTime(1f/60f);io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());lane.reset(items);frame();frame();
            mouse(1,0,true);mouse(3.5,1,true);mouse(3.5,1,false);test(selected.equals(Set.of("tap","look")),"native box select two kinds");
            mouse(2,0,true);mouse(3.27,0,true);mouse(3.27,0,false);near(shifted,1.25);
            mouse(8,4,true);mouse(8,4,false);test(selected.equals(Set.of("head")),"native Hold body resolves to whole group");
            System.out.println("Native ImGui note timeline: box, multi drag and Hold strip hit passed");}finally{ImGui.destroyContext();}}
    }
}
