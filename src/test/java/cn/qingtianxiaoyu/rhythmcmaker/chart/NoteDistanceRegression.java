package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNotePool;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import java.util.List;

public final class NoteDistanceRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(java.nio.file.Path.of(NoteDistanceRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(NoteDistanceRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        SharedConstants.createGameVersion(); Bootstrap.initialize();
        var pool = new StageNotePool(1);
        var old = new BlockDisplayEntity(EntityType.BLOCK_DISPLAY, null);
        pool.release(old, 42);
        require(pool.take(42) == null && pool.take(43) == null, "no reuse before the client resets interpolation");
        require(pool.take(44) == old, "reuse after reset");
        pool.release(old, 50);
        pool.close();
        require(old.isRemoved(), "shutdown during cooldown");

        var c = new ChartManifest();
        c.bpm = 120;
        var n = new ChartManifest.Note();
        n.beat = 8;
        require(new RhythmcMakerConfig().noteAppearDistance == 25, "default");
        require(new PlaybackScore(c, 1, -50).appearDistance() == 10, "lower bound");
        require(new PlaybackScore(c, 1, 100).appearDistance() == 50, "upper bound");
        for (int far : new int[]{10, 25, 50}) {
            var score = new PlaybackScore(c, 5, far);
            var window = new PlaybackApproach(score, List.of(n));
            double beat = n.beat - (far - 3) / 50d;
            double prev = beat - .1;
            require(window.lastBeat(score, prev, false) < n.beat, "outside");
            require(window.lastBeat(score, beat, false) == n.beat, "inside");
            for (int type = 0; type <= 3; type++) {
                n.type = type;
                require(!score.playbackVisible(n, score.secondsAt(beat), far), "strict far edge");
                require(score.playbackVisible(n, score.secondsAt(beat), far - 3), "visible");
                require(score.entryTravel(n, prev, beat, far - 3) == far, "crossing at high speed");
                require(score.entryTravel(n, Double.NaN, beat, far - 3) == far - 3, "seek stays inside");
                require(score.entryTravel(n, beat - .01, beat, far - 3) == far - 3, "unhidden stays inside");
            }
            n.sourceZ = 1d;
            require(score.entryTravel(n, prev, beat, far - 3) == far - 1, "local depth counted once");
            n.sourceZ = null;
        }
        System.out.println("PASS note distance, reuse, high speed, seeks and local Z");
    }
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}
