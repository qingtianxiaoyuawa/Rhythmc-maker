package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNoteFrame;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity;
import org.joml.Vector3fc;

public final class StageEntranceRegression {
    public static void main(String[] args) throws Exception {
        // Vanilla's remapped registry bootstrap needs Fabric's package-access fixes.
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(java.nio.file.Path.of(StageEntranceRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(StageEntranceRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() {
        var chart = new ChartManifest(); chart.bpm = 220;
        var track = new ChartManifest.Track(0); chart.tracks.add(track);
        track.entrance = new ChartManifest.TrackEntrance(); track.entrance.preset = "rise";
        var note = new ChartManifest.Note(); note.id = "tap"; note.beat = 5; note.y = 66;
        var score = new PlaybackScore(chart, 2);
        double middle = 1.5, travel = score.travel(0, middle, note.beat);
        require(travel > 25 && score.stageVisible(note, score.secondsAt(middle), travel, 25),
                "stage omitted the moving rise frame at " + travel + " blocks");
        require(score.stageVisible(note,score.secondsAt(2.1),score.travel(0,2.1,5),25),"must not disappear between entrance and normal approach");
        require(!score.stageVisible(note,score.secondsAt(.99),10,25),"authored hide before start");
        note.animationDisabled = true;
        require(!score.stageVisible(note,score.secondsAt(middle),travel,25),"opted-out note uses normal distance");
        note.animationDisabled = false; note.animationDelayBeats = .5;
        require(!score.stageVisible(note,score.secondsAt(1.25),10,25),"per-note delay");
        note.animationDelayBeats = 0;
        require(!score.stageVisible(note,score.secondsAt(5)+.221,0,25),"judgement expiry");
        require(!score.stageVisible(note,score.secondsAt(1.5),10000,25),"bounded stage demand");
        track.entrance.lead = 100; require(new PlaybackScore(chart,2).lastDemandBeat(0,15)>=100,"long entrance beyond normal seconds lookahead");
        var longScore = new PlaybackScore(chart, 2);
        note.beat = 95;
        require(longScore.inDemandWindow(note, 0, 55), "own long lead extends demand");
        note.animationDisabled = true;
        require(!longScore.inDemandWindow(note, 0, 55), "another note's lead must not extend an opted-out note");
        note.animationDisabled = false; note.beat = 5; track.entrance.lead = 4;
        SharedConstants.createGameVersion(); Bootstrap.initialize();
        var display = new DisplayEntity.BlockDisplayEntity(EntityType.BLOCK_DISPLAY, null);
        var center = new SceneManifest.Point(200.5,66,-100.5);
        var first = StageNoteFrame.apply(display,score,note,score.secondsAt(1),score.travel(0,1,5),center,null);
        near(display.getY(),64.5); near(display.getZ(),center.z()-43.6363636); require(display.getTeleportDuration()==0,"first frame must snap");
        display.getDataTracker().getDirtyEntries();
        var next = StageNoteFrame.apply(display,score,note,score.secondsAt(middle),travel,center,first);
        near(display.getY(),66); near(display.getZ(),center.z()-travel);
        var changes = display.getDataTracker().getDirtyEntries();
        require(changes != null && changes.stream().anyMatch(e -> e.value() instanceof Vector3fc s && Math.abs(s.x()-.9)<1e-4 && Math.abs(s.y()-.9)<1e-4),"no interpolated scale sent to client tracker");
        require(display.getInterpolationDuration()==1 && display.getTeleportDuration()==1,"stage entity interpolation");
        StageNoteFrame.apply(display,score,note,score.secondsAt(1),score.travel(0,1,5),center,null); near(display.getY(),64.5);
        track.xTransformEvents.add(new ChartManifest.NumEvent(0,4,0,8,0));
        track.yRotateEvents.add(new ChartManifest.NumEvent(0,4,0,90,0));
        track.zScaleEvents.add(new ChartManifest.NumEvent(0,4,1,3,0));
        track.speedEvents.add(new ChartManifest.NumEvent(0,10,2,2,0));
        score = new PlaybackScore(chart,2); var distance=score.travel(0,2,5);
        var transformed = StageNoteFrame.apply(display,score,note,score.secondsAt(2),distance,center,next);
        near(distance,65.45454545); near(display.getX(),center.x()+4+Math.sqrt(.5)*distance);
        near(display.getZ(),center.z()-Math.sqrt(.5)*distance); near(transformed.scale().z,2);
        require(display.getDataTracker().getDirtyEntries().stream().anyMatch(e -> e.value() instanceof org.joml.Quaternionfc q && Math.abs(q.y())>.1),"rotation not sent to display tracker");
        System.out.println("Stage entrance, pause/seek pose and tracked entity translation/rotation/scale/speed passed");
    }
    private static void near(double a,double b) { require(Math.abs(a-b)<1e-4,a+" != "+b); }
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}
