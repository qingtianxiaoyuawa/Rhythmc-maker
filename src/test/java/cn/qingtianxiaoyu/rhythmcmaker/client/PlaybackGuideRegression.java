package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackGuides;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import java.util.UUID;
import org.joml.Vector3d;

public final class PlaybackGuideRegression {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        var owner = UUID.randomUUID();
        var chart = new ChartManifest();
        chart.bpm = 120;
        chart.laneCount = 9;
        chart.trackHeight = 5;
        var moving = new ChartManifest.Track(2);
        chart.tracks.add(new ChartManifest.Track(0));
        chart.tracks.add(new ChartManifest.Track(1));
        chart.tracks.add(moving);
        moving.xTransformEvents.add(new ChartManifest.NumEvent(0,2,0,4,0));
        moving.yRotateEvents.add(new ChartManifest.NumEvent(0,2,0,90,0));
        var score = new PlaybackScore(chart,1,37);
        var center = new Point(.5,65,3.5);
        check(!TrackGuides.toggle(owner,false),"outside playback");
        TrackGuides.open(owner,true);
        check(!TrackGuides.toggle(owner,false) && TrackGuides.requested(owner)==null,"mode guard");
        check(TrackGuides.toggle(owner,true),"preview");
        var session = TrackGuides.requested(owner);
        session.sample(chart,score,center,-1,0,2,11);
        var frame = TrackGuides.frame(owner);
        check(frame.guides().size()==2 && frame.guides().getFirst().label().contains(" / 1"),"coincident guides");
        var box = TrackGuideRenderer.corners(frame,frame.guides().getFirst().span(),0);
        check(box[0].x==-4 && box[0].y==65 && box[3].x==5 && box[3].y==70,"9x5");
        check(box[7].z==-33.5,"appearance distance");
        var mid = TrackGuideRenderer.corners(frame,frame.guides().getLast().span(),.5f);
        var expected = score.track(2).poseAt(1).noteOffset(4.5,4.5,0,37);
        check(mid[7].squaredDistanceTo(.5+expected.x,65.5+expected.y,3.5-expected.z)<1e-8,"rotated guide");
        session.sample(chart,score,center,2,1,1,22);
        check(TrackGuides.frame(owner).guides().size()==1 && TrackGuides.frame(owner).nanos()==0,"paused solo");
        TrackGuides.toggle(owner,true);
        check(TrackGuides.frame(owner)==null,"hidden");
        TrackGuides.close(owner);
        check(!TrackGuides.toggle(owner,true),"leak");
        for (int fps : new int[]{30,60,144}) splitChord(fps);
        System.out.println("PlaybackGuideRegression passed");
    }

    private static void splitChord(int fps) {
        var chart = new ChartManifest();
        chart.bpm = 120;
        for(int[] data : new int[][]{{0,1,-1,1},{0,0,-1,2},{0,0,1,0},{1,1,-1,0},{1,1,-1,1}}) {
            var note = new ChartManifest.Note();
            note.id = "n"+chart.notes.size();
            note.beat = 2+data[0]*.1;
            note.type = data[1];
            note.x = data[2];
            note.y = 66+data[3];
            chart.notes.add(note);
        }
        var link = new PlayTest.Link(new PlayTest.Setup(true,0,1,1,false,1,false),"guide",0);
        link.center = new Point(0,1.5,-5);
        var game = new PlayTest(chart,link);
        var ray = new Vector3d(0,0,-1);
        for(int i=0;i<=fps*1.4;i++) {
            double time = i/(double)fps;
            var eye = new Vector3d(.25*Math.sin(time),2,0);
            ray = game.steer(new PlayTest.View(eye,eye,ray),time);
            var camera = new PlayTest.View(eye,eye,ray);
            game.autoClicks(camera,time);
            game.update(camera,time);
        }
        check(game.perfect==5,"split TAP/LOOK at "+fps+": "+game.hits);
    }
}
