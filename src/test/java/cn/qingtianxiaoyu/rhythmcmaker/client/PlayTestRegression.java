package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import java.nio.file.*;
import java.util.*;
import org.joml.Vector3d;
import static cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest.*;

public final class PlayTestRegression {
    private static ChartManifest.Note note(int type,double beat,double x){
        var n=new ChartManifest.Note();
        n.id=UUID.randomUUID().toString();n.type=type;n.x=x;n.y=type==2?65:66;n.beat=beat;return n;
    }
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static PlayTest trial(ChartManifest chart,boolean auto){
        var link=new Link(new Setup(auto,0,1,1,false,1,false),chart.id,0);
        link.center=new Point(0,1,-5);
        return new PlayTest(chart,link);
    }
    public static void main(String[] args)throws Exception{
        check(tapGrade(-221)==MISS&&tapGrade(-220)==FAST&&tapGrade(-110)==FAST&&tapGrade(-109)==CRIT,"early bounds");
        check(tapGrade(109)==CRIT&&tapGrade(110)==LATE&&tapGrade(220)==LATE&&tapGrade(221)==MISS,"late bounds");
        check(acc(980,15,1000)==98.75&&acc(1,0,3)==33.334&&acc(0,0,0)==0,"accuracy");
        check(rank(99.5).equals("λ++")&&rank(70).equals("C+")&&clear(7,3,10,70).equals("FAILED"),"grade");
        var chart=new ChartManifest();chart.id="playtest";chart.bpm=60;chart.durationSeconds=6;
        var view=new View(new Vector3d(0,1.5,0),new Vector3d(),new Vector3d(0,0,-1));
        var other=note(1,2,2);other.trackId=1;
        var filler=note(2,3,0);filler.visualOnly=true;
        chart.notes.addAll(List.of(note(0,1,0),note(0,1,0),other,note(1,2,0),note(1,2.01,2),
                filler,note(2,3,0),note(2,3,2),note(3,4,0),note(3,5,2)));
        var game=trial(chart,false);
        check(game.click(view,.779)==null && game.click(view,.8)!=null && game.hits.size()==1,"one input");
        game.update(view,1.23);check(game.miss==1&&game.combo==0,"expired tap");
        game.update(view,2);check(game.perfect==2,"look cross track");
        game.update(view,2.01);check(game.miss==2,"different beats");
        game.update(view,3);check(game.perfect==4,"hold chain");
        game.update(view,4);check(game.hits.size()==7,"dodge contact");
        game.update(view,4.23);game.update(view,5);
        check(game.hits.size()==9&&game.total()==9&&game.miss==3,"dodge and visual only");
        var path=Files.createTempDirectory(Path.of("."),"trial-");
        try{
            var records=new PlayTestRecords(chart,path,null).load(null).join();
            var r=records.finish(game,false);
            check(r.best()&&records.best()==r,"personal best");
            records.save(r).join();records.saveOptions().join();
            var auto=trial(chart,true);
            check(!records.finish(auto,false).ranked()&&!records.finish(game,true).ranked(),"practice isolation");
            var loaded=new PlayTestRecords(chart,path,null).load(null).join();
            check(loaded.entries.size()==1 && loaded.best().timestamp()==r.timestamp() && loaded.best().issues().size()==4,"history roundtrip");
            chart.title="new";chart.selectedStartBeat=4;chart.editorActiveTrack=1;
            check(PlayTestRecords.fingerprint(chart,null,null).equals(records.version),"metadata excluded");
            chart.notes.getFirst().x=1;
            check(!PlayTestRecords.fingerprint(chart,null,null).equals(records.version),"note edit");
            chart.notes.clear();chart.notes.add(note(0,1,2));chart.notes.add(note(1,1.5,-2));
            auto=trial(chart,true);
            var v=view;
            for(int t=0;t<=150;t++){
                double now=t/100d;
                var dir=auto.steer(v,now);
                check(dir.isFinite()&&dir.angle(v.aim())<.2,"camera continuity");
                v=new View(v.eye(),v.feet(),dir);
                if(auto.dueTap(now))auto.click(v,now);
                auto.update(v,now);
            }
            check(auto.perfect==2,"automatic aim using real judge");
        }finally{
            PlayTestRecords.flush();
            try(var stream=Files.walk(path)){for(var file:stream.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}
        }
        System.out.println("Play test regression passed");
    }
}
