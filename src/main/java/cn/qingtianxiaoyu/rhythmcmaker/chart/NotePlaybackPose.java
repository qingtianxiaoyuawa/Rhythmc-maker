package cn.qingtianxiaoyu.rhythmcmaker.chart;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Local pose relative to the judgement line, shared by playback and editor rendering. */
public record NotePlaybackPose(Vector3f offset, Quaternionf rotation, Vector3f scale) {
    public static NotePlaybackPose sample(ChartManifest.Note note, TrackPlayback.Pose pose, NoteEntranceAnimation.Pose entrance, double travel) {
        var offset = entrance.position();
        var local = pose.noteOffset(note.x + offset[0], note.y - (note.type == 2 ? 65 : 66) + offset[1],
                (note.sourceZ == null ? 0 : note.sourceZ) + offset[2], travel);
        var angles = entrance.rotation();
        Quaternionf rotation = pose.rotation().mul(new Quaternionf().rotationXYZ((float)Math.toRadians(note.rotationX + angles[0]),
                (float)Math.toRadians(note.rotationY + angles[1]), (float)Math.toRadians(note.rotationZ + angles[2])));
        var growth = entrance.scale();
        Vector3f scale = new Vector3f((float)(note.scaleX * pose.scaleX() * growth[0]),
                (float)(note.scaleY * pose.scaleY() * growth[1]), (float)(note.scaleZ * pose.scaleZ() * growth[2]));
        if (entrance.hidden()) scale.zero();
        return new NotePlaybackPose(local, rotation, scale);
    }
}
