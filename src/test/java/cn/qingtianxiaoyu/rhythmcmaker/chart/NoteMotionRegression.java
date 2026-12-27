package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNoteFrame;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.PositionInterpolator;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.util.math.Vec3d;

public final class NoteMotionRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(java.nio.file.Path.of(NoteMotionRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(NoteMotionRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        SharedConstants.createGameVersion(); Bootstrap.initialize();
        var chart = new ChartManifest();
        chart.bpm = 120;
        var center = new SceneManifest.Point(200.5, 66, -1.5);
        var note = new ChartManifest.Note();
        note.y = 66;
        var server = display();
        var client = display();
        var last = PositionInterpolator.class.getDeclaredField("lastPos");
        last.setAccessible(true);
        for (int distance : new int[]{10, 25, 50}) for (int speed : new int[]{1, 5}) {
            var score = new PlaybackScore(chart, speed, distance);
            for (int type = 0; type <= 3; type++) {
                note.type = type;
                note.beat = (distance - .5) / (10 * speed);
                double start = score.entryTravel(note, -.1, 0, distance - .5);
                var pose = StageNoteFrame.apply(server, score, note, 0, start, center, null,
                        score.track(0).poseAt(0), StageNoteFrame.MOVEMENT_TICKS);
                StageNoteFrame.armMovement(server, StageNoteFrame.MOVEMENT_TICKS);
                require(Math.abs(center.z() - server.getZ() - distance) < 1e-6, "initial position");
                // First the client receives the entry position, then its tracked metadata.
                client.setPosition(server.getX(), server.getY(), server.getZ());
                client.setTeleportDuration(server.getTeleportDuration());
                double first = client.getZ();
                double beat = score.beatAt(.15);
                StageNoteFrame.apply(server, score, note, beat, score.travel(0, beat, note.beat), center,
                        pose, score.track(0).poseAt(beat), StageNoteFrame.MOVEMENT_TICKS);
                var lerp = client.getInterpolator();
                lerp.refreshPositionAndAngles(new Vec3d(server.getX(), server.getY(), server.getZ()), 0, 0);
                require(client.getZ() == first, "movement packet must not teleport before the next metadata");
                client.setTeleportDuration(server.getTeleportDuration());
                // Worldless entity: there is no collision correction for external movement.
                last.set(lerp, null);
                lerp.tick();
                require(client.getZ() > first && client.getZ() < server.getZ(), "first update has an intermediate position");
                last.set(lerp, null);
                lerp.tick();
                require(Math.abs(client.getZ() - server.getZ()) < 1e-6, "reach target after two steps");
            }
        }
        System.out.println("PASS initial movement packet and continuous interpolation");
    }
    private static BlockDisplayEntity display() { return new BlockDisplayEntity(EntityType.BLOCK_DISPLAY, null); }
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}
