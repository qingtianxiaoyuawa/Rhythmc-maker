package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole.*;

/** Single-anchor placement, atomic group filtering and independent probability trials. */
public final class RegionPlacementRulesRegression {
    private static final Bounds BOX=new Bounds(new Point(-1,65,-99),new Point(1,68,-3),12,8,0,"track");
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static void reject(Runnable action){
        try{action.run();throw new AssertionError("operation should fail");}
        catch(IllegalArgumentException expected){}
    }
    private static Tone tap(double x,double beat){
        return new Tone(x,0,beat,0,-1,SINGLE,1,1,1,0,0,0,false,0);
    }
    private static void config(){
        var chart=new ChartManifest();chart.bpm=120;chart.divisionsPerBeat=12;
        var e=new RegionNotes();var s=new Settings();s.op=Op.CONFIG;
        s.a=new Point(1,67,-87);s.interval=.25;
        s.phrase=new Phrase(1,"mixed",2,.25,List.of(tap(0,0),tap(1,.25),tap(-2,.5),
                new Tone(0,-1,.5,2,1,HEAD,1,1,1,0,0,0,false,0),
                new Tone(0,-1,1.5,2,1,TAIL,1,1,1,0,0,0,false,0)));
        reject(()->e.plan(chart,BOX,s,new Feedback(),0,false,Map.of()));
        s.skip=true;
        Feedback f=new Feedback();
        var plan=e.plan(chart,BOX,s,f,0,false,Map.of());
        check(f.skipped==3 && f.changed==2 && plan.after().size()==2,"skip incomplete hold and outside tap");
        plan.apply(chart);e.accepted(s,plan,1);
        check(chart.notes.getFirst().beat==7 && chart.notes.getFirst().x==0,"anchor only sets time");
        chart.notes.getFirst().animationDisabled=true;
        s.replace=true;
        f=new Feedback();plan=e.plan(chart,BOX,s,f,2,false,Map.of());
        check(f.replaced==1 && f.clash==1 && f.changed==1,"skip plus replace");
        plan.apply(chart);
        check(chart.notes.size()==2 && chart.notes.getFirst().animationDisabled,"manual edit protected");
        s.phrase=new Phrase(1,"outside",1,.25,List.of(tap(3,0)));
        reject(()->e.plan(chart,BOX,s,new Feedback(),3,false,Map.of()));
        check(chart.notes.size()==2,"empty replacement preserves source");
        s.op=Op.SELECT;s.b=new Point(1,67,-99);f=new Feedback();
        e.plan(chart,BOX,s,f,3,true,Map.of());
        check(f.selected==2 && f.disabled==1,"mixed selection");
    }
    private static void random(){
        var s=new Settings();s.op=Op.RANDOM;s.a=BOX.max();s.b=BOX.min();s.seed=997;
        s.simultaneous=-1;s.minCount=2;s.maxCount=5;s.interval=.25;s.chance=50;
        for(var mode:Noise.values()){
            s.noise=mode;
            var map=RegionRandom.preview(s,BOX);
            var notes=RegionGenerator.generate(s.copy(),BOX,0);
            int hits=0;boolean partial=false;
            for(int i=0;i<map.flags().length;i++){
                int picked=0,placed=0;
                for(int j=0;j<map.rows().size();j++){
                    byte state=map.flags()[i][j];
                    if(state!=0)picked++;
                    if(state==2){
                        var cell=map.rows().get(j);double beat=i*s.interval;
                        check(notes.stream().anyMatch(n->n.x==cell.x() && n.y==cell.y() && n.beat==beat),"noise preview");
                        placed++;
                    }
                }
                check(picked>=2 && picked<=5,"random bounds");
                partial|=placed>0 && placed<picked;
                hits+=placed;
            }
            check(partial && hits==notes.size(),"independent gates");
        }
        s.chance=0;reject(()->RegionGenerator.generate(s,BOX,0));
        s.chance=100;s.simultaneous=3;
        check(RegionGenerator.generate(s,BOX,0).size()==96,"fixed count");
        s.simultaneous=0;reject(s::check);
        s.simultaneous=-1;s.maxCount=1;reject(s::check);
    }
    public static void main(String[] args){config();random();}
}
