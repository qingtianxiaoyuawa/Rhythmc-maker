package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes;
import java.util.Collections;
import java.util.HashMap;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;

public final class RegionPlacementRegression {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void rejected(Runnable action){
        try{action.run();throw new AssertionError("unsafe placement");}
        catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args){
        var forward=RegionPlacement.direction(.1,.15,-.9);
        var right=RegionPlacement.direction(.99,.1,-.01);
        var down=RegionPlacement.direction(0,-1,0);
        var place=new RegionPlacement(Op.DUPLICATE,0,0,0);
        var shifted=place.step(forward,13).step(right,-1).step(down,-2).step(forward,-1);
        check(shifted.x()==-1 && shifted.y()==2 && shifted.z()==-12,"push, pull and turn");
        check(place.origin() && shifted.step(right,1).step(down,2).step(forward,-12).origin(),"reversible");
        var scene=new Bounds(new Point(0,0,0),new Point(255,255,255),0,0,-1,"scene");
        var s=new Settings();s.moveAbsolute=true;s.shift=99;s.absolute=true;
        var blocks=shifted.request(s,scene);
        check(blocks.dx==-1 && blocks.dy==2 && blocks.dz==-12 && blocks.shift==0,"scene coordinates");
        check(s.moveAbsolute && s.shift==99 && !blocks.moveAbsolute && !blocks.absolute,"manual settings separate");
        var b=new Bounds(new Point(-1,65,-195),new Point(1,68,-3),12,16,0,"notes");
        check(shifted.request(s,b).shift==1 && place.step(forward,-1).request(s,b).shift==-1.0/12,"beat sign");
        var c=new ChartManifest();c.bpm=120;c.divisionsPerBeat=12;
        var editor=new RegionNotes();
        var presets=new HashMap<String,RegionNotes.Clip>();
        s.a=new Point(-1,65,-3);s.b=new Point(1,68,-15);
        s.pattern=Pattern.HOLD;s.hold=1;
        var p=editor.plan(c,b,s,new Feedback(),1,false,presets);
        p.apply(c);editor.accepted(s,p,2);
        var duplicate=place.step(forward,24).request(s,b);
        var copy=editor.plan(c,b,duplicate,new Feedback(),2,true,presets);
        check(copy.before().isEmpty() && c.notes.size()==p.after().size(),"immutable preview");
        check(Collections.disjoint(copy.after().keySet(),p.after().keySet()),"independent ids");
        int group=c.notes.getFirst().holdGroup;
        check(copy.after().values().stream().allMatch(n->n.holdGroup!=group && n.y==65 && n.beat>=2),"independent HOLD");
        rejected(()->editor.plan(c,b,place.request(s,b),new Feedback(),2,false,presets));
        var move=new RegionPlacement(Op.MOVE,0,0,12).request(s,b);
        move.skip=true;
        rejected(()->editor.plan(c,b,move,new Feedback(),2,false,presets));
        check(c.notes.size()==p.after().size(),"failed move preserved original");
        var applied=editor.plan(c,b,duplicate,new Feedback(),2,false,presets);
        applied.apply(c);editor.accepted(duplicate,applied,3);
        check(c.notes.size()==2*p.after().size(),"duplicate keeps original");
        s.op=Op.UNDO;
        editor.plan(c,b,s,new Feedback(),3,false,presets).apply(c);
        check(c.notes.size()==p.after().size() && c.notes.getFirst().holdGroup==group,"single undo");
        System.out.println("RegionPlacementRegression OK");
    }
}
