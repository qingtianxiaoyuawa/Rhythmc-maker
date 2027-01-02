package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import org.joml.Vector3d;
import java.util.HashSet;

public final class AutoHoldRegression {
    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }
    private static PlayTest trial(int count,double yaw,boolean auto){
        var c=new ChartManifest();c.bpm=60;c.id="hold-test";
        var track=new ChartManifest.Track(7);
        track.yRotateEvents.add(new ChartManifest.NumEvent(0,100000,yaw,yaw,0));
        c.tracks.add(track);
        for(int i=0;i<count;i++){
            var n=new ChartManifest.Note();
            n.id="hold-"+i;n.trackId=7;n.beat=1+i*.0625;n.y=65;n.x=i%2==0?2:-2;n.type=2;
            c.notes.add(n);
        }
        var link=new PlayTest.Link(new PlayTest.Setup(auto,0,1,1,false,1,false),c.id,0);
        link.center=new Point(0,1.5,-5);
        return new PlayTest(c,link);
    }
    public static void main(String[] args){
        var ring=NotePhrases.PRESETS.getLast();
        check(ring.name().equals("大B圈")&&ring.notes().size()==8,"ring size");
        var cells=new HashSet<String>();
        int i=0;
        for(var n:ring.notes()){
            check(n.type()==1&&n.beat()==i++*.25&&Math.abs(n.x())<=1&&Math.abs(n.y()-1)<=1,"ring order");
            check((n.x()!=0||n.y()!=1)&&cells.add(n.x()+"/"+n.y()),"ring centre or duplicate");
        }
        var delayed=trial(6,0,true);
        var moves=new java.util.ArrayList<Double>();
        delayed.followHolds(0,1.4,x->{moves.add(x);return x;},0);
        check(delayed.perfect==6&&moves.size()==6&&moves.getLast()==-2,"crossed frames");
        var blocked=trial(1,0,true);
        blocked.followHolds(0,1,x->0,0);
        check(blocked.miss==1,"actual position after collision");
        var manual=trial(1,0,false);
        check(manual.assistedX(1,-1)==-1&&!manual.assistingHold(),"manual input");
        var game=trial(1,0,true);
        check(game.assistedX(.1,-1)==-1&&!game.assistingHold(),"rest");
        game.assistedX(.6,-1);
        check(Math.abs(game.assistedX(.8,-1)-.5)<1e-6,"smooth entry");
        check(game.assistedX(1,0)==2,"centre");
        game.update(new PlayTest.View(new Vector3d(2,1,0),new Vector3d(),new Vector3d(0,0,-1)),1);
        check(game.perfect==1&&game.assistedX(1.1,2)==2&&game.assistedX(2,-.7)==-.7&&!game.assistingHold(),"release");
        for(double yaw:new double[]{0,45,89.99,90,180}){
            var g=trial(10000,yaw,true);
            double x=0;
            for(int j=0;j<g.total();j++){
                double time=1+j*.0625;
                x=g.assistedX(time,x);
                check(Math.abs(x-(j%2==0?2:-2)*Math.cos(Math.toRadians(yaw)))<1e-5,"rotation "+yaw);
                g.update(new PlayTest.View(new Vector3d(x,1,0),new Vector3d(x,0,0),new Vector3d(0,0,-1)),time+.01);
            }
            check(g.perfect==g.total(),"dense hold");
        }
        System.out.println("216 PASS 50000 hold contacts plus manual, release and LOOK ring");
    }
}
