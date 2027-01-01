package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import org.joml.Vector3d;
import java.util.*;

public final class AutoAimRegression {
    private static final Vector3d EYE=new Vector3d(0,2,0);
    private static final Vector3d FRONT=new Vector3d(0,0,-1);
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static ChartManifest chart(){
        var c=new ChartManifest();c.id="trial";c.bpm=60;
        return c;
    }
    private static ChartManifest.Note add(ChartManifest c,double beat,double x,double y,int type){
        var n=new ChartManifest.Note();
        n.id="n"+c.notes.size();n.x=x;n.beat=beat;n.type=type;n.y=66+y;
        c.notes.add(n);return n;
    }
    private static PlayTest trial(ChartManifest c,double rate){
        var link=new PlayTest.Link(new PlayTest.Setup(true,0,1,rate,false,1,false),c.id,0);
        link.center=new Point(0,1.5,-5);
        return new PlayTest(c,link);
    }
    private static final class Player {
        final PlayTest game;
        Vector3d aim=new Vector3d(FRONT);
        double maxStep;
        Player(ChartManifest c,double rate){game=trial(c,rate);}
        void frame(double time,Vector3d eye){
            var next=game.steer(new PlayTest.View(eye,new Vector3d(),aim),time);
            check(next.isFinite()&&Math.abs(next.length()-1)<1e-6,"non-unit direction");
            maxStep=Math.max(maxStep,aim.angle(next));
            aim=next;
            var v=new PlayTest.View(eye,new Vector3d(),aim);
            game.autoClicks(v,time);game.update(v,time);
        }
        double x(){return -5*aim.x/aim.z;}
        double y(){return -5*aim.y/aim.z;}
    }
    public static void main(String[] args){
        chord();connectedLooks();continuous();rest();mixed();tiltedAndOverlapping();extremeStacks();stress();
        System.out.println("AutoAimRegression OK");
    }
    private static void chord(){
        for(int type=0;type<=1;type++){
            var c=chart();
            for(int x=0;x<2;x++)for(int y=0;y<2;y++)add(c,1,x,y,type);
            var p=new Player(c,1);
            for(int i=0;i<=100;i++)p.frame(i*.01,EYE);
            check(p.game.perfect==4,"common chord "+type+" "+p.game.perfect);
            check(Math.abs(p.x()-.5)<1e-6 && Math.abs(p.y()-.5)<1e-6,"common centre");
        }
        var c=chart();
        add(c,1,2,0,1);add(c,1.5,-3,0,1);add(c,1.5,-2,0,1);add(c,1.5,2,0,1);
        add(c,1.5,3,0,1);add(c,2,1,0,1);
        var p=new Player(c,1);
        for(int i=0;i<=200;i++){
            p.frame(i*.01,EYE);
            if(i==100)check(Math.abs(p.x()-2)<1e-5,"single centre before chord");
            if(i==150)check(Math.abs(p.x()-2.5)<1e-5,"chose wrong island "+p.x());
        }
        check(p.game.perfect==6,"one LOOK suffices");
    }
    private static void connectedLooks(){
        for (int n : new int[]{3, 4, 5, 9}) {
            var c = chart();
            for (int i = 0; i < n; i++) add(c, 1, i-(n-1)*.5, 0, 1);
            var p = new Player(c, 1);
            for (int i=0; i<=100; i++) p.frame(i*.01, EYE);
            check(Math.abs(p.x())<1e-5 && p.game.perfect==n, "whole LOOK row centre "+n+" x="+p.x());
        }
        var islands = chart();
        add(islands, 1, 3, 0, 1);
        for (int x : new int[]{-4,-3,-2,2,3,4}) add(islands, 1.5, x, 0, 1);
        add(islands, 2, 2.5, 0, 1);
        var q = new Player(islands, 1);
        for (int i=0;i<=150;i++) q.frame(i*.01, EYE);
        check(Math.abs(q.x()-3)<1e-5 && q.game.perfect==7, "whole adjacent island "+q.x());
        var ring = chart();
        for(int x=-1;x<=1;x++) for(int y=-1;y<=1;y++) if(x!=0||y!=0) add(ring,1,x,y,1);
        var r = new Player(ring, 1);
        for(int i=0;i<=100;i++)r.frame(i*.01,EYE);
        check(r.game.perfect==8 && Math.hypot(r.x(),r.y())>=.5, "aimed into hole");
    }

    private static void continuous(){
        var c=chart();
        for(int k=-3;k<=3;k++)add(c,1+.25*(k+3),k,0,1);
        var p=new Player(c,1);
        double slow=100,fast=0;
        for(int i=0;i<=500;i++){
            double old=p.x();
            p.frame(i/200d,EYE);
            if(i>=252 && i<=448){
                double speed=(p.x()-old)*200;
                slow=Math.min(speed,slow);fast=Math.max(speed,fast);
            }
            if(i>=200 && i%50==0)check(Math.abs(p.x()-(i/50-7))<1e-5,"centre at "+i+" x="+p.x());
        }
        check(p.game.perfect==7 && slow>2 && fast<6,"stops or overshoot "+slow+".."+fast);
        System.out.printf(Locale.ROOT,"Continuous path %.3f..%.3f blocks/s%n",slow,fast);
    }
    private static void rest(){
        var c=chart();
        var t=new ChartManifest.Track(7);
        t.yRotateEvents.add(new ChartManifest.NumEvent(0,10,25,25,0));
        c.tracks.add(t);
        add(c,1,0,0,1).trackId=7;
        var p=new Player(c,1);
        var eye=new Vector3d(1,3.7,0);
        for(int i=0;i<=200;i++){
            p.frame(i*.01,eye);
            if(i==25)check(p.aim.angle(FRONT)<1e-6,"downward rest");
        }
        check(p.game.perfect==1,"rotated target");
        check(Math.abs(p.aim.y)<1e-5 && Math.abs(p.aim.x-Math.sin(Math.toRadians(25)))<1e-4,"last track heading "+p.aim);
    }
    private static void mixed(){
        var c=chart();
        add(c,1,-.5,0,1);add(c,1,.5,0,0);add(c,1.4,1,0,0);add(c,1.4,-1,0,0);
        var p=new Player(c,1);
        for(int i=0;i<=180;i++)p.frame(i*.01,EYE);
        check(p.game.perfect==4,"disjoint TAP path "+p.game.hits);
        var two=chart();
        add(two,1,0,0,1);add(two,1,3,0,1);add(two,1,4,0,1);
        var q=new Player(two,1);
        for(int i=0;i<=100;i++)q.frame(i*.01,EYE);
        check(Math.abs(q.x()-3.5)<1e-5,"prefer adjacent LOOKs");
    }
    private static void tiltedAndOverlapping(){
        var c=chart();
        var t=new ChartManifest.Track(3);
        t.xRotateEvents.add(new ChartManifest.NumEvent(0,12,30,30,0));
        t.yRotateEvents.add(new ChartManifest.NumEvent(0,12,12,12,0));
        c.tracks.add(t);
        var note=add(c,1,.65,.4,1);note.trackId=3;
        var p=new Player(c,1);
        p.aim=new Vector3d(0,0,1);
        for(int i=0;i<=170;i++){
            p.frame(i*.01,EYE);
            if(i==100){
                var center=p.game.particlePoint(note,1).sub(EYE).normalize();
                check(p.aim.angle(center)<1e-5,"visual centre on a tilted track");
            }
        }
        check(p.game.perfect==1 && Math.abs(p.aim.y)<1e-8,"level idle after tilted track");
        check(p.maxStep<.181,"opposite direction interpolated");
        var split=chart();
        add(split,1,0,0,0);add(split,1,2,0,0);
        var q=new Player(split,1);
        for(int i=0;i<=130;i++){
            int before=q.game.perfect;
            q.frame(i*.01,EYE);
            if(q.game.perfect>before)check(Math.abs(q.x()-(before==0?0:2))<.001,"TAP clicked before reaching centre "+q.x());
        }
        check(q.game.perfect==2,"both split taps");
        var crowded=chart();
        for(int i=0;i<20000;i++)add(crowded,1,i%2,0,1);
        long start=System.nanoTime();
        var r=new Player(crowded,1);
        for(int i=0;i<=65;i++)r.frame(i/60d,EYE);
        check(r.game.perfect==20000,"duplicate LOOK judgement");
        System.out.println("Duplicate chord 20000 in "+(System.nanoTime()-start)/1_000_000+" ms");
        check(Double.doubleToLongBits(PlayTest.acc(0,0,1))==0,"negative zero accuracy");
    }
    private static void extremeStacks(){
        var all=chart();
        for(int i=0;i<100000;i++)add(all,1,i%2,0,1);
        var p=new Player(all,1);
        long start=System.nanoTime();
        for(int i=0;i<=60;i++)p.frame(i/60d,EYE);
        check(p.game.perfect==100000 && Math.abs(p.x()-.5)<1e-5,"unbounded or duplicated chord");
        System.out.println("100000 co-located LOOKs in "+(System.nanoTime()-start)/1000000+" ms");
        var dense=chart();
        for(int i=0;i<500;i++)add(dense,1,(i+2)*2.0,0,1);
        add(dense,1,0,0,1);add(dense,1,1,0,1);
        var q=new Player(dense,1);
        for(int i=0;i<=60;i++)q.frame(i/60d,EYE);
        check(q.game.perfect==502 && Math.abs(q.x()-.5)<1e-5,"later near targets were dropped");
        var hold=chart();
        var t=new ChartManifest.Track(5);
        t.yRotateEvents.add(new ChartManifest.NumEvent(0,12,15,15,0));
        hold.tracks.add(t);
        for(int i=0;i<2500;i++)add(hold,1+i/5000d,0,0,2).trackId=5;
        var h=new Player(hold,1);
        for(int i=0;i<=240;i++)h.frame(i/120d,EYE);
        check(h.game.hits.size()==2500 && Math.abs(h.aim.x-Math.sin(Math.toRadians(15)))<1e-5,"body-only idle heading");
        var changing=chart();
        add(changing,1,1,0,1);
        for(int i=0;i<100;i++)add(changing,1.1+i*.002,0,0,2);
        add(changing,1.5,0,0,3);add(changing,1.5,2,0,1);
        var b=new Player(changing,1);
        for(int i=0;i<=150;i++)b.frame(i*.01,EYE);
        check(Math.abs(b.x()-2)<1e-5,"mixed HOLD/DODGE run hid next LOOK");
    }

    private static void stress(){
        int total=0;
        for(int fps:new int[]{30,60,144,240})for(double rate:new double[]{.5,1,1.5,2}){
            var c=chart();
            for(int k=0;k<48;k++)add(c,1+k*.18,2*Math.sin(k*.55),.8*Math.cos(k*.34),k%3==0?0:1);
            var p=new Player(c,rate);
            for(int i=0;i<=11*fps/rate;i++){
                double t=i*rate/fps;
                p.frame(t,new Vector3d(.9*Math.sin(t*2),2+.15*Math.sin(t*4),.4*Math.cos(t)));
            }
            check(p.game.miss==0&&p.game.hits.size()==48,"motion "+fps+" at "+rate+" misses "+p.game.miss);
            check(p.maxStep<15d/fps,"moving eye discontinuity "+p.maxStep);
            total+=p.game.perfect;
        }
        System.out.println("Moving-eye CRIT "+total+"/768");
    }
}
