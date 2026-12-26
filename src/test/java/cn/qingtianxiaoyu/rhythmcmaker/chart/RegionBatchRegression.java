package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.HashMap;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;

public final class RegionBatchRegression {
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
    }
    private static void reject(Runnable job){
        try{job.run();throw new AssertionError("invalid plan accepted");}
        catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args){
        var b=new Bounds(new Point(-1,65,-195),new Point(1,68,-3),4,48,0,"track");
        var c=new ChartManifest();c.bpm=120;c.divisionsPerBeat=4;
        var e=new RegionNotes();
        var library=new HashMap<String,RegionNotes.Clip>();
        var s=new Settings();
        s.a=new Point(-1,66,-3);s.b=new Point(1,68,-7);
        var p=e.plan(c,b,s,new Feedback(),0,false,library);p.apply(c);e.accepted(s,p,1);
        s.range=0;s.b=s.a;s.op=Op.ATTR;
        s.attributes=255;s.scales=new double[]{.5,1.5,2};s.rotations=new double[]{90,-90,30};s.disable=true;s.delay=.25;
        p=e.plan(c,b,s.copy(),new Feedback(),1,false,library);
        check(p.after().size()==1,"only current A/B");
        p.apply(c);e.accepted(s,p,2);
        s.attributes=4;s.scales=new double[]{1,1,3};s.rotations=new double[3];s.disable=false;
        p=e.plan(c,b,s,new Feedback(),2,false,library);
        var changed=p.after().values().iterator().next();
        check(changed.scaleX==.5 && changed.scaleY==1.5 && changed.scaleZ==3,"per-axis scale");
        check(changed.rotationX==90 && changed.rotationY==-90 && changed.rotationZ==30,"preserve rotation");
        check(changed.animationDisabled && changed.animationDelayBeats==.25,"preserve entrance");
        s.scales[0]=Double.NaN;reject(s::check);s.scales[0]=1;
        s.rotations[2]=181;reject(s::check);s.rotations[2]=0;
        s.op=Op.SWAP;
        var swap=e.plan(c,b,s,new Feedback(),2,true,library).after().values().iterator().next();
        check(swap.x==-1 && swap.y==66,"swap relative to center");
        s.op=Op.TYPE;s.type=2;
        p=e.plan(c,b,s,new Feedback(),2,false,library);p.apply(c);e.accepted(s,p,3);
        check(p.after().values().stream().allMatch(n->n.y==65 && n.type==2 && n.sourceY==0),"dedicated HOLD row");
        check(RegionNotes.countSelected(c,b,s)==0,"converted note left box");
        s.op=Op.DELETE;reject(()->e.plan(c,b,s,new Feedback(),3,false,library));
        s.a=s.b=new Point(-1,65,-3);s.op=Op.MOVE;s.dy=2;
        check(e.plan(c,b,s,new Feedback(),3,true,library).after().values().iterator().next().y==65,"HOLD cannot move vertically");
        s.a=s.b=new Point(1,66,-4);s.op=Op.MIRROR;
        var mirror=e.plan(c,b,s,new Feedback(),3,true,library).after().values().iterator().next();
        check(mirror.x==-1 && mirror.beat==.25,"new selection after edit");
        s.op=Op.MOVE;s.dx=1;reject(()->e.plan(c,b,s,new Feedback(),3,false,library));
        s.a=null;reject(()->e.plan(c,b,s,new Feedback(),3,false,library));
        System.out.println("RegionBatchRegression OK");
    }
}
