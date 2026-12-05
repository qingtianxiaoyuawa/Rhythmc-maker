package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import net.minecraft.util.math.AffineTransformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class NoteEditAnimation {
    private static final long DURATION_NANOS = 75_000_000L;
    private Pose from;
    private Pose target;
    private long started;

    NoteEditAnimation(Pose pose) { from = target = pose; }

    void retarget(Pose pose, long now) {
        if (pose.equals(target)) return;
        from = at(now);
        target = pose;
        started = now;
    }

    boolean settled(long now) { return from.equals(target) || now - started >= DURATION_NANOS; }

    Pose at(long now) {
        if (settled(now)) return target;
        double remaining = 1.0 - Math.max(0.0, (now - started) / (double) DURATION_NANOS);
        double eased = 1.0 - remaining * remaining * remaining;
        return new Pose(mix(from.x, target.x, eased), mix(from.y, target.y, eased), mix(from.z, target.z, eased),
                mix(from.sx, target.sx, eased), mix(from.sy, target.sy, eased), mix(from.sz, target.sz, eased),
                mix(from.rx, target.rx, eased), mix(from.ry, target.ry, eased), mix(from.rz, target.rz, eased));
    }

    private static double mix(double from, double to, double t) { return from + (to - from) * t; }

    record Pose(double x, double y, double z, double sx, double sy, double sz, double rx, double ry, double rz) {
        static Pose from(ChartManifest.Note note) {
            return new Pose(note.x, note.y, note.z, note.scaleX, note.scaleY, note.scaleZ,
                    note.rotationX, note.rotationY, note.rotationZ);
        }

        AffineTransformation transform() {
            return NoteGeometry.centeredTransform(new Quaternionf().rotationXYZ((float) Math.toRadians(rx),
                    (float) Math.toRadians(ry), (float) Math.toRadians(rz)), new Vector3f((float) sx, (float) sy, (float) sz));
        }
    }
}