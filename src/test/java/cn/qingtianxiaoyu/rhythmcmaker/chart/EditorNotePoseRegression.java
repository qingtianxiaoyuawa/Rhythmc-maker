package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.List;
import org.joml.Vector3f;

public final class EditorNotePoseRegression {
    public static void main(String[] args) {
        var chart = new ChartManifest(); chart.bpm = 120;
        var saved = new ChartManifest.Track(3); chart.tracks.add(saved);
        var draft = new ChartManifest.Track(3);
        draft.speedEvents.add(constant(2));
        draft.xTransformEvents.add(constant(3)); draft.yTransformEvents.add(constant(2)); draft.zTransformEvents.add(constant(-1));
        draft.yRotateEvents.add(constant(90));
        draft.xScaleEvents.add(constant(2)); draft.yScaleEvents.add(constant(3)); draft.zScaleEvents.add(constant(4));
        draft.entrance = new ChartManifest.TrackEntrance(); draft.entrance.preset = "drop";
        var note = new ChartManifest.Note(); note.type = 0; note.trackId = 3; note.beat = 8; note.y = 67; note.x = 1; note.sourceZ = .5;
        var preview = new PlaybackScore(chart, 1, List.of(draft));
        var savedScore = new PlaybackScore(chart, 1);
        near(savedScore.travel(3, 4.5, 8), 35); near(preview.travel(3, 4.5, 8), 70);
        var middle = sample(preview, note, 4.5);
        vector(middle.offset(), 75, 6.5, -3); vector(middle.scale(), 1.8, 2.7, 3.6);
        vector(middle.rotation().transform(new Vector3f(0,0,1)), 1,0,0);
        vector(sample(preview, note, 3).scale(), 0,0,0);
        vector(sample(preview, note, 5).scale(), 2,3,4);
        vector(sample(preview, note, 4.5).offset(), 75, 6.5, -3); // reverse seek, not an accumulated transform
        note.animationDisabled = true;
        vector(sample(preview, note, 4.5).scale(), 2,3,4);
        vector(sample(savedScore, note, 4.5).offset(), 1,1,35.5);
        System.out.println("Draft playback pose, speed, entrance, seek and saved-score isolation passed");
    }
    private static ChartManifest.NumEvent constant(double v) { return new ChartManifest.NumEvent(0, 10, v, v, 0); }
    private static NotePlaybackPose sample(PlaybackScore score, ChartManifest.Note note, double beat) {
        return NotePlaybackPose.sample(note, score.track(note.trackId).poseAt(beat), score.entrance(note, beat), score.travel(note.trackId, beat, note.beat));
    }
    private static void vector(Vector3f v, double x, double y, double z) { near(v.x,x); near(v.y,y); near(v.z,z); }
    private static void near(double a, double b) { if (Math.abs(a-b) > 1e-4) throw new AssertionError(a + " != " + b); }
}
