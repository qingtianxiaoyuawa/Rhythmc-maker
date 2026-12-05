package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import net.minecraft.entity.decoration.DisplayEntity;

/** Write the composed note-local and track pose to the actual stage entity. */
public final class StageNoteFrame {
    private StageNoteFrame() {}
    public static NotePlaybackPose apply(DisplayEntity.BlockDisplayEntity display, PlaybackScore score, ChartManifest.Note note,
                                         double seconds, double travel, SceneManifest.Point center, NotePlaybackPose previous) {
        double beat = score.beatAt(seconds);
        return apply(display, score, note, beat, travel, center, previous, score.track(note.trackId).poseAt(beat), 1);
    }
    // Two ticks cover a single late position update. Runtime targets the same horizon on the audio clock.
    public static final int MOVEMENT_TICKS = 2;
    public static NotePlaybackPose apply(DisplayEntity.BlockDisplayEntity display, PlaybackScore score, ChartManifest.Note note,
                                         double beat, double travel, SceneManifest.Point center, NotePlaybackPose previous,
                                         TrackPlayback.Pose track, int movementTicks) {
        var pose = NotePlaybackPose.sample(note, track, score.entrance(note, beat), travel);
        int ticks = previous == null ? 0 : movementTicks;
        display.setTeleportDuration(ticks);
        display.setPosition(center.x() + pose.offset().x, center.y() + (note.type == 2 ? -.5 : .5) + pose.offset().y, center.z() - pose.offset().z);
        if (previous == null || !pose.rotation().equals(previous.rotation()) || !pose.scale().equals(previous.scale())) {
            display.setInterpolationDuration(ticks);
            display.setTransformation(NoteGeometry.centeredTransform(pose.rotation(), pose.scale()));
            display.setStartInterpolation(0); // Force a new tracked interpolation epoch, even when the delay stays zero.
        }
        return pose;
    }
}
