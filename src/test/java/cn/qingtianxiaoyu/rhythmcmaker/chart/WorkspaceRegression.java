package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackGuides;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioWave;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackDiagnostics;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackProfile;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Offline checks. The only project touched is a test-owned temporary directory. */
public final class WorkspaceRegression {
    private static int checks;
    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
        checks++;
    }
    private static ChartManifest chart(){
        var c=new ChartManifest();
        c.id="test";c.title="测试";c.artist="A";c.charter="B";c.difficulty="WD";
        c.audioFile="music.wav";c.durationSeconds=120;c.bpm=120;c.totalBeats=240;
        c.beatCount=241;c.trackLength=964;c.tracks.add(new ChartManifest.Track(0));
        return c;
    }
    private static Note note(String id,double beat){
        var n=new Note();n.id=id;n.x=0;n.y=66;n.z=-3-4*beat;n.beat=beat;n.time=beat*.5;
        return n;
    }
    private static void ranges(){
        var c=chart();c.offsetMillis=160;
        c.bpms.add(new ChartManifest.BpmEvent(0,120));
        c.bpms.add(new ChartManifest.BpmEvent(4,60));
        c.authoring.range(c,7.25,2.75);
        check(c.authoring.valid(c)&&c.authoring.in==2.75&&c.authoring.out==7.25,"ordered loop");
        check(Math.abs(Authoring.time(c,7.25)-5.41)<1e-6,"loop across BPM + offset");
        var beat=new Authoring.Mark(null,"拍点","",2,0,false,4,6);
        var time=new Authoring.Mark(null,"锁定时间","",3,0,true,2.16,4.16);
        check(Math.abs(time.end(c)-beat.end(c))<1e-6,"matching binding");
        c.bpms.getLast().bpm=120;
        check(Math.abs(time.end(c)-8)<1e-6&&beat.end(c)==6,"time binding survives BPM changes");
        check(time.move(0,c).until()-time.move(0,c).at()==2,"duration preserved");
        var d=new PlayTest.Practice(2,4,-1,65,true,0,105,0,true);
        check(d.includes(2)&&!d.includes(4)&&d.waitSeconds()==60&&d.target()==100&&d.attempts()==1,"practice bounds");
        var owner=UUID.randomUUID();
        var region=new PlaybackRegion(owner,"a",1,3,0,true);
        region.publish(21,4);
        check(PlaybackRegion.sample(owner,"b")==null&&PlaybackRegion.sample(UUID.randomUUID(),"a")==null,"session isolation");
        check(PlaybackRegion.sample(owner,"a").cycle()==21&&PlaybackRegion.sample(owner,"a").seconds()<3,"exclusive end");
        PlaybackRegion.clear();
        check(PlaybackRegion.sample(owner,"a")==null,"end transport");
        TrackGuides.open(owner,false);
        check(!TrackGuides.togglePath(owner,true)&&TrackGuides.togglePath(owner,false),"preview isolation");
        check(TrackGuides.requested(owner)==null&&TrackGuides.requestedPath(owner)!=null,"independent path");
        TrackGuides.toggle(owner,false);TrackGuides.togglePath(owner,false);
        check(TrackGuides.requested(owner)!=null&&TrackGuides.requestedPath(owner)==null,"independent outline");
        TrackGuides.close(owner);
    }
    private static void history(){
        var c=chart();var n=note("one",.25);c.notes.add(n);
        var h=new RegionNotes();
        var b=new Bounds(new Point(-1,65,-963),new Point(1,68,-3),4,240,0,"test");
        h.record("放置",List.of(),List.of(n),1);
        var s=new Settings();s.op=Op.DELETE;s.a=s.b=new Point(0,66,-4);
        var p=h.plan(c,b,s,new Feedback(),1,false,Map.of());
        check(p!=null&&p.before().size()==1,"region selects hand-placed note");
        p.apply(c);h.accepted(s,p,2);
        h.advanceUnchanged(2,10); // confirmed metadata save
        for(int i=0;i<4;i++){
            s.op=i<2?Op.UNDO:Op.REDO;
            var delta=h.plan(c,b,s,new Feedback(),10+i,false,Map.of());
            delta.apply(c);h.accepted(s,delta,11+i);
            check(c.notes.size()==(i%2==0?1:0),"combined undo/redo "+i);
        }
        check(h.rows().size()==2&&h.rows().stream().noneMatch(RegionNotes.Row::undone),"rows after redo");
        var draft=chart();var live=note("drag",.5);draft.notes.add(live);
        var edits=new RegionNotes();
        var start=NoteChanges.copy(live);
        live.scaleY=1.25;live.rotationX=20;live.animationDisabled=true;
        edits.record("拖动音符参数",List.of(start),List.of(live),3);
        edits.advanceUnchanged(3,4);
        var step=new Settings();step.op=Op.UNDO;
        var revert=edits.plan(draft,b,step,new Feedback(),4,false,Map.of());
        revert.apply(draft);edits.accepted(step,revert,5);
        check(draft.notes.getFirst().rotationX==0&&!draft.notes.getFirst().animationDisabled,"undo drag after effect save");
        edits.record("拖动归位",draft.notes,draft.notes,6);
        check(edits.rows().size()==1&&edits.rows().getFirst().undone(),"no-op retains redo");
        edits.advanceUnchanged(6,7);step.op=Op.REDO;
        var repeat=edits.plan(draft,b,step,new Feedback(),7,false,Map.of());
        repeat.apply(draft);edits.accepted(step,repeat,8);
        check(draft.notes.getFirst().scaleY==1.25&&draft.notes.getFirst().rotationX==20,"redo drag after track save");
        edits.advanceUnchanged(7,9);
        step.op=Op.UNDO;
        try{edits.plan(draft,b,step,new Feedback(),9,false,Map.of());throw new AssertionError("unexpected revision migrated");}
        catch(IllegalArgumentException expected){check(edits.rows().isEmpty(),"unobserved revision still invalidates");}
        s.op=Op.UNDO;
        h.advanceUnchanged(14,20);
        var delta=h.plan(c,b,s,new Feedback(),20,false,Map.of());delta.apply(c);h.accepted(s,delta,21);
        h.advanceUnchanged(21,22);
        c.notes.getFirst().scaleX=2;
        try{h.plan(c,b,s,new Feedback(),22,false,Map.of());throw new AssertionError("stale history");}
        catch(IllegalArgumentException expected){check(c.notes.getFirst().scaleX==2,"refuse stale history");}
        h.record("其他",List.of(),List.of(note("two",2)),23);
        check(h.rows().stream().noneMatch(RegionNotes.Row::undone),"redo branch cleared");
        c.tracks.add(new ChartManifest.Track(1));
        var outside=note("t",.375);outside.trackId=1;
        var snapped=note("t",.5);snapped.trackId=1;
        c.notes.add(snapped);
        h.recordSnap(List.of(c.notes.getFirst(),outside),c.notes,31);
        var all=h.plan(c,b,s,new Feedback(),31,false,Map.of());
        all.apply(c);h.accepted(s,all,32);
        check(c.notes.size()==2&&c.notes.getLast().trackId==1&&c.notes.getLast().beat==.375,"undo hidden track with global snap");
        s.op=Op.REDO;
        c.notes.add(note("new",1));
        try{h.plan(c,b,s,new Feedback(),33,false,Map.of());throw new AssertionError("stale whole-chart snap");}
        catch(IllegalArgumentException expected){check(c.notes.size()==3,"reject partial global snap");}
    }
    private static void diagnostics(){
        var c=chart();c.notes.add(note("a",2));c.notes.add(note("b",2));
        var altered=note("c",2);altered.sourceX=0.;c.notes.add(altered);
        for(int i=0;i<2;i++){
            var h=note("h"+i,2);h.type=2;h.y=65;c.notes.add(h);
        }
        var report=ChartInspection.inspect(c,null,0);
        check(report.duplicates()==1&&ChartInspection.duplicates(c,0).keySet().equals(Set.of("b")),"safe repair only");
        check(report.total()>=3&&report.hot().getFirst().notes()==5,"overlap report");
        c.notes.add(note("a",3));
        check(ChartInspection.duplicates(c,0).isEmpty(),"duplicate id is unsafe");
        c.notes.clear();c.durationSeconds=50001;
        for(int n=0;n<100000;n++)c.notes.add(note("n"+n,n));
        report=ChartInspection.inspect(c,null,0);
        check(report.notes()==100000&&report.total()==0&&report.hot().size()==48,"large chart");
        var dense=chart();
        for(int n=0;n<10005;n++)dense.notes.add(note("n"+n,n+300));
        var misplaced=note("last",5);misplaced.y=88;dense.notes.add(misplaced);
        var large=ChartInspection.inspect(dense,null,0);
        check(large.total()>10000&&large.issues().size()==10000&&large.issues().getFirst().severity()==0,"late errors take priority");
        var id=UUID.randomUUID();
        var p=new PlaybackProfile(c.id,id);
        var diags=new PlaybackDiagnostics();
        for(int i=1;i<=3701;i++)p.sample(i,0,i*250000000L,true,3,5,6,diags);
        var log=PlaybackProfile.report(c.id);
        check(log.size()==3600&&log.getLast().beat()==3701&&log.getFirst().beat()==102,"bounded telemetry");
        PlaybackProfile.clear();
        check(PlaybackProfile.report(c.id).isEmpty(),"world disconnect");
    }
    private static void nearPlane(){
        var c=chart();
        for(int i=0;i<15;i++){
            var look=note("look"+i,2+i*.1);look.type=1;look.y=i%2==0?68:66;look.x=(i%3)-1;
            c.notes.add(look);
            if(i==7||i==9){
                var tap=note("tap"+i,look.beat);tap.type=0;tap.y=68;tap.x=0;
                c.notes.add(tap);
            }
        }
        var hold=note("physical",2.2);hold.type=2;hold.x=1;hold.y=65;c.notes.add(hold);
        for(int fps:new int[]{30,60,144}){
            var setup=new PlayTest.Setup(true,0,1,1,false,1,false);
            var link=new PlayTest.Link(setup,c.id,0);
            link.center=new cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point(200.5,66,-1.5);
            var game=new PlayTest(c,link);
            var eye=new org.joml.Vector3d(200.5,67.62,.5);
            var view=new PlayTest.View(eye,eye,new org.joml.Vector3d(0,0,-1));
            double prev=0;
            for(int frame=1;frame<fps*3;frame++){
                double t=frame/(double)fps;
                if(t>.98&&t<(fps==30?2.52:1.55))continue; // long stall or a shorter one crossing a split chord
                game.advanceAim(view,eye,eye,prev,t);
                if(prev<1.1&&t>=1.1)check(!link.judged.contains("physical"),"body not judged by camera");
                view=new PlayTest.View(eye,eye,game.steer(view,t));
                game.autoClicks(view,t);game.update(view,t);prev=t;
            }
            check(game.counts[1][0]==15&&game.counts[0][0]==2,"near-plane chords at "+fps+" fps "+Arrays.deepToString(game.counts));
            check(game.counts[2][3]==1,"manual movement stays manual");
        }
        var manual=new PlayTest.Link(new PlayTest.Setup(false,0,1,1,false,1,false),c.id,0);
        var player=new PlayTest(c,manual);
        var eye=new org.joml.Vector3d(0,2,0);
        var view=new PlayTest.View(eye,eye,new org.joml.Vector3d(0,0,-1));
        check(player.advanceAim(view,eye,eye,.95,1.6)==0&&player.hits.isEmpty(),"manual input isolation");
    }
    private static void waveform(){
        // Synthetic impulses in one stereo channel exercise all peak and onset paths.
        int hz=48000;byte[] pcm=new byte[hz*4*120];
        for(int i=hz;i<hz+9600;i++){
            short v=(short)(i%48<24?22000:-22000);
            pcm[i*4+2]=(byte)v;pcm[i*4+3]=(byte)(v>>8);
        }
        pcm[pcm.length-1]=(byte)128;
        var w=AudioWave.build(pcm,2,hz);
        check(w.value(.1,.4,0)==0&&w.value(1.03,1.08,0)>.8,"right channel peak and silence");
        check(w.value(1.03,1.08,2)>w.value(1.03,1.08,1),"mid band");
        check(w.value(.9,1.2,4)==1&&Math.abs(w.nearest(1.03,.06)-1)<.025,"onset");
        check(w.value(0,120,0)==1&&w.value(119.9,120,0)==1&&w.value(121,122,0)==0,"pyramid and final sample");
        check(w.value(0,120,5+AudioWave.BANDS)==0,"spectrum guard");
    }
    private static void snapshots() throws IOException {
        Path temp=Files.createTempDirectory("maker-revisions-");
        try{
            var c=chart();var dir=temp.resolve("projects/test");
            Files.createDirectories(dir.resolve("audio"));
            var song=dir.resolve("audio/music.wav");Files.write(song,new byte[]{10,20,30});
            Files.createDirectories(dir.resolve("arenas"));
            var scene=dir.resolve("arenas/one.rma");Files.write(scene,new byte[]{40,50,60});
            c.authoring.marks.add(new Authoring.Mark(null,"测试书签","备注",3,0xff123456,false,3.5,6));
            c.authoring.ignored.add("abc");c.authoring.range(c,.5,8.25);
            c.notes.add(note("init",3.5));LocalProject.save(dir,c);
            var store=new RevisionStore(dir);var policy=new RevisionStore.Policy(1,0,1<<20);
            check(!store.enter()&&new RevisionStore(dir).enter(),"detect interrupted session");
            var a=store.capture(c,"基准",true,policy);
            var bytes=store.list().bytes();
            check(store.capture(c,"自动",false,policy).key().equals(a.key()),"unchanged save dedup");
            store.pin(a.key(),true);store.capture(c,"再次保存",true,policy);
            check(store.list().bytes()==bytes,"same bytes stored once");
            c.authoring.marks.clear();c.notes.clear();LocalProject.saveExisting(dir,c);
            store.capture(c,"更改",true,policy);
            check(store.list().items().size()==2&&store.list().items().getLast().pinned(),"retention protects pinned snapshot");
            String copy=store.copy(a.key());
            var clone=LocalProject.checked(dir.resolveSibling(copy));
            check(clone.id.equals(copy)&&!copy.equals(c.id)&&clone.authoring.marks.size()==1&&clone.authoring.ignored.contains("abc"),"copy and authoring");
            check(Files.mismatch(scene,dir.resolveSibling(copy).resolve("arenas/one.rma"))<0,"copy scene");
            Files.write(scene,new byte[]{60,50,40});
            try{store.restore(a.key(),policy);throw new AssertionError("restore changed assets");}
            catch(IOException expected){check(LocalProject.checked(dir).notes.isEmpty(),"different resource leaves original unchanged");}
            Files.write(scene,new byte[]{40,50,60});store.restore(a.key(),policy);
            var restored=LocalProject.checked(dir);
            check(restored.notes.size()==1&&restored.authoring.out==8.25&&restored.authoring.marks.getFirst().at()==3.5,"in-place restore");
            check(store.list().items().getFirst().name().equals("恢复前"),"automatic fallback");
            var blob=temp.resolve(".revisions/test/objects").resolve(a.files().get("audio/music.wav"));
            Files.write(blob,new byte[]{1,2,3});
            try{store.copy(a.key());throw new AssertionError("accepted damaged bytes");}
            catch(IOException expected){check(LocalProject.checked(dir).notes.size()==1&&Files.size(song)==3,"damaged copy is isolated");}
            store.close();
            check(!store.enter(),"normal close");store.close();
        } finally {ChartStorage.deleteTree(temp);}
    }
    public static void main(String[] args) throws Exception {
        ranges();history();diagnostics();waveform();nearPlane();snapshots();
        System.out.println("Maker workspace checks passed: "+checks);
    }
}
