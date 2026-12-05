package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNoteFrame;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNotePool;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.PositionInterpolator;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.util.math.Vec3d;
import java.util.ArrayList;
import java.util.List;

public final class PlaybackFlowRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(java.nio.file.Path.of(PlaybackFlowRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(PlaybackFlowRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        SharedConstants.createGameVersion(); Bootstrap.initialize();
        var created = new ArrayList<BlockDisplayEntity>();
        var pool = new StageNotePool(168);
        require(pool.target() == 64 && new StageNotePool(0).target() == 0 && new StageNotePool(1).target() == 8, "warm target limits");
        for (int tick = 1; tick <= 8; tick++) {
            boolean complete = pool.warmStep(() -> { var d = display(); created.add(d); return d; });
            require(pool.size() == tick * 8 && complete == (tick == 8), "loading readiness/budget");
        }
        for (var expected : created) require(pool.take() == expected, "stage must consume the precreated identities");
        require(pool.take() == null, "spillover only after reserve exhaustion");
        created.forEach(pool::release); pool.release(display()); pool.trim();
        require(pool.size() == 64, "keep reserve across replays");
        pool.close(); require(created.stream().allMatch(BlockDisplayEntity::isRemoved), "owned entities discarded on exit");
        var partial = new StageNotePool(64); var first = display();
        try { partial.warmStep(() -> partial.size() == 0 ? first : null); throw new AssertionError("failed spawn counted as ready"); }
        catch (IllegalStateException expected) { partial.close(); require(first.isRemoved(), "cancel partially loaded reserve"); }

        var chart = new ChartManifest(); chart.bpm = 120; chart.tracks.add(new ChartManifest.Track(0));
        var score = new PlaybackScore(chart, 1); var note = new ChartManifest.Note(); note.y = 66; note.beat = 4;
        var center = new SceneManifest.Point(200, 66, 0); var server = display();
        var firstPose = StageNoteFrame.apply(server, score, note, 0, 40, center, null);
        require(server.getTeleportDuration() == 0, "first frame snaps");
        var clock = PlaybackRuntime.running(0, 1000, 1, List.of(), List.of(), 1);
        double time = clock.displaySeconds(1000, StageNoteFrame.MOVEMENT_TICKS), beat = score.beatAt(time);
        StageNoteFrame.apply(server, score, note, beat, score.travel(0, beat, 4), center, firstPose, score.track(0).poseAt(beat), StageNoteFrame.MOVEMENT_TICKS);
        require(server.getTeleportDuration() == 2 && Math.abs(server.getZ() + 38) < 1e-4, "stage target and horizon must agree");
        double[] old = missedUpdate(1, -39), smooth = missedUpdate(server.getTeleportDuration(), server.getZ());
        require(old[1] == old[0] && smooth[0] == -39 && smooth[1] == -38, "one delayed packet must not stall the second tick");
        clock.pause(50_001_000); require(clock.displaySeconds(200_001_000, 2) == clock.currentSeconds(200_001_000), "paused frame does not drift");
        System.out.println("64 warm identities in 8 batches; pool reuse, cancel/exit passed; one missed position update: old -39/-39, new -39/-38");
    }
    private static double[] missedUpdate(int ticks, double target) throws Exception {
        var client = display(); client.setPosition(200, 66.5, -40); client.setTeleportDuration(ticks);
        var lerp = client.getInterpolator(); lerp.refreshPositionAndAngles(new Vec3d(200, 66.5, target), 0, 0);
        // Worldless fixture: skip only collision correction for external movement (none here).
        var lastPos = PositionInterpolator.class.getDeclaredField("lastPos"); lastPos.setAccessible(true);
        lastPos.set(lerp, null); lerp.tick(); double z = client.getZ();
        lastPos.set(lerp, null); lerp.tick(); return new double[]{z, client.getZ()};
    }
    private static BlockDisplayEntity display() { return new BlockDisplayEntity(EntityType.BLOCK_DISPLAY, null); }
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}
