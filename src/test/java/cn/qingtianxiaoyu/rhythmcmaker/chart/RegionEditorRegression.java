package cn.qingtianxiaoyu.rhythmcmaker.chart;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import java.util.*;
import java.nio.file.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldGroupRules;

public final class RegionEditorRegression {
    private static void check(boolean ok,String detail){if(!ok)throw new AssertionError(detail);}
    private static void reject(Runnable action){
        try{action.run();throw new AssertionError("unexpected acceptance");}
        catch(IllegalArgumentException expected){}
    }

    private static final class PlanChecks {
        static void check(RegionNotes e,ChartManifest c,Bounds b,Settings s,Map<String,RegionNotes.Clip> library){
            var p=e.plan(c,b,s,new Feedback(),0,false,library);p.apply(c);e.accepted(s,p,1);
            RegionEditorRegression.check(c.notes.size()==4,"one point");
            s.selected=true;
            for(var op:List.of(Op.STACK,Op.TYPE,Op.MOVE,Op.REVERSE,Op.FLIP,Op.MIRROR,Op.SNAP,Op.SCALE,Op.ATTR,Op.REGENERATE)){
                s.op=op;
                var result=e.plan(c,b,s,new Feedback(),1,true,library);
                RegionEditorRegression.check(result!=null && !result.after().isEmpty() &&
                    result.after().values().stream().allMatch(n->RegionNotes.valid(b,n)),op.label);
            }
            s.op=Op.STORE;e.plan(c,b,s,new Feedback(),1,false,library);
            s.target=new Point(-1,66,-23);s.op=Op.LOAD;
            var copy=e.plan(c,b,s,new Feedback(),1,false,library);
            RegionEditorRegression.check(copy.after().size()==4 && copy.after().values().stream().allMatch(n->n.beat>=5),"preset");
            s.target=new Point(1,66,-23);reject(()->e.plan(c,b,s,new Feedback(),1,false,library));
            s.op=Op.STACK;s.span=false;s.step=100;reject(()->e.plan(c,b,s,new Feedback(),1,false,library));
            s.op=Op.MOVE;s.dy=-1;reject(()->e.plan(c,b,s,new Feedback(),1,false,library));
            RegionEditorRegression.check(c.notes.size()==4 && c.notes.getFirst().beat==0,"immutable preview");
        }
    }
    public static void main(String[] args)throws Exception{
        var box=new Bounds(new Point(-1,65,-194),new Point(1,68,-3),4,48,0,"test");
        var scene=new Bounds(new Point(472,-63,-128),new Point(727,192,127),0,0,-1,"scene");
        for(var b:List.of(box,scene)){
            var a=b.min();var z=b.max();
            check(b.valid(a)&&b.valid(z),"corners");
            for(int i=0;i<3;i++){
                check(!b.inside(a.x()-(i==0?1:0),a.y()-(i==1?1:0),a.z()-(i==2?1:0)),"min");
                check(!b.inside(z.x()+(i==0?1:0),z.y()+(i==1?1:0),z.z()+(i==2?1:0)),"max");
            }
            check(!b.inside(Double.NaN,66,-3),"NaN");
        }
        Settings s=new Settings();
        s.a=new Point(-1,66,-67);s.b=new Point(1,68,-99);s.target=s.a;
        check(s.copy().pattern==Pattern.LR,"codec");
        var chart=new ChartManifest();chart.durationSeconds=24;chart.bpm=120;
        var editor=new RegionNotes();
        var library=new HashMap<String,RegionNotes.Clip>();
        var f=new Feedback();var plan=editor.plan(chart,box,s,f,1,true,library);
        check(plan.after().size()==32 && chart.notes.isEmpty(),"preview");
        plan=editor.plan(chart,box,s,f,1,false,library);plan.apply(chart);editor.accepted(s,plan,2);
        for(int i=0;i<32;i++){
            var n=chart.notes.get(i);
            check(n.beat==16+i*.25 && n.x==(i%2==0?-1:1) && n.time==n.beat/2 && RegionNotes.valid(box,n),"generation");
        }
        reject(()->editor.plan(chart,box,s,new Feedback(),2,false,library));
        s.op=Op.MOVE;s.dx=1;s.skip=true;
        reject(()->editor.plan(chart,box,s,new Feedback(),2,false,library));
        check(chart.notes.size()==32&&chart.notes.getFirst().x==-1,"atomic");
        s.op=Op.COPY;editor.plan(chart,box,s,new Feedback(),2,false,library);
        s.op=Op.PASTE;s.target=new Point(-1,66,-3);
        var paste=editor.plan(chart,box,s,new Feedback(),2,false,library);
        check(paste.after().size()==32 && Collections.disjoint(plan.after().keySet(),paste.after().keySet()),"deep copy");
        s.op=Op.UNDO;var undo=editor.plan(chart,box,s,new Feedback(),2,false,library);undo.apply(chart);editor.accepted(s,undo,3);
        check(chart.notes.isEmpty(),"undo");
        s.op=Op.REDO;var redo=editor.plan(chart,box,s,new Feedback(),3,false,library);
        check(redo.after().size()==32,"redo");
        reject(()->editor.plan(chart,box,s,new Feedback(),4,false,library));
        s.op=Op.GENERATE;s.target=s.a;
        for(Pattern p:Pattern.values()){
            s.pattern=p;
            var notes=RegionGenerator.generate(s,box,0);
            check(!notes.isEmpty()&&notes.stream().allMatch(n->n.beat>=16&&n.beat<=24),p.label);
            var result=editor.plan(chart,box,s,new Feedback(),4,false,library);
            check(result.after().values().stream().allMatch(n->RegionNotes.valid(box,n)),p.label);
        }
        s.op=Op.CURVE;
        for(Curve c:Curve.values()){
            s.curve=c;
            var notes=RegionGenerator.generate(s,box,0);
            check(notes.size()==32 && notes.stream().allMatch(n->Double.isFinite(n.x+n.y)),c.label);
        }
        s.op=Op.GENERATE;s.pattern=Pattern.HOLD;s.skip=false;
        var hold=editor.plan(chart,box,s,new Feedback(),4,false,library);hold.apply(chart);editor.accepted(s,hold,5);
        check(HoldGroupRules.isValidGroup(chart,chart.notes.getFirst()),"hold");
        s.b=new Point(1,68,-68);s.op=Op.DELETE;
        reject(()->editor.plan(chart,box,s,new Feedback(),5,false,library));
        s.expand=true;check(editor.plan(chart,box,s,new Feedback(),5,false,library).before().size()>=2,"whole hold");
        s.op=Op.GENERATE;s.a=s.b=null;s.target=new Point(0,66,-193);
        reject(()->editor.plan(chart,box,s,new Feedback(),5,false,library));
        s.target=new Point(0,66,-3);s.hold=1;s.length=2;
        var half=new Bounds(box.min(),box.max(),4,.5,0,"half");
        s.skip=true;reject(()->editor.plan(chart,half,s,new Feedback(),5,false,library));
        s.pattern=Pattern.LR;s.length=4;
        f=new Feedback();plan=editor.plan(chart,half,s,f,5,false,library);
        check(f.out==13&&plan.after().size()==3,"song limit");
        s.length=Double.POSITIVE_INFINITY;reject(s::check);
        var clean=new ChartManifest();clean.bpm=120;clean.divisionsPerBeat=4;
        var actions=new RegionNotes();var step=new Settings();
        step.target=new Point(0,66,-3);step.length=1;
        PlanChecks.check(actions,clean,box,step,library);
        check(Files.exists(Path.of("src/main/resources/assets/rhythmc_maker/items/region_editor.json")),"item");
        System.out.println("RegionEditorRegression OK "+Pattern.values().length+" patterns, "+Curve.values().length+" curves");
    }
}
