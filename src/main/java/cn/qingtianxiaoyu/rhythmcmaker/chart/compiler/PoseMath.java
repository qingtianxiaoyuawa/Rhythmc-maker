// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/chart/PoseMath.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;

/**
 * 运行时位姿算法的公开门面（只转发，不改行为）：导出器的仿真 / 检查 / 等价验证用它，保证与播放同一套公式。
 * 坐标相对渲染原点 (0,0,0)；距离按 Reborn 的时间域（TIME_DOMAIN）。
 */
public final class PoseMath {
    private PoseMath() {
    }

    /** Track 在某拍的状态。 */
    public record TrackPose(double distance, double tx, double ty, double tz,
                            float rx, float ry, float rz, float sx, float sy, float sz) {
    }

    /** 音符的世界位姿（不含视觉遮罩、簇收缩、入场动画）；{@code dis} 是到判定面的视觉距离。 */
    public record NotePose(double x, double y, double z, float qx, float qy, float qz, float qw,
                           double sx, double sy, double sz, double dis) {
    }

    public static TrackPose track(Track track, List<BPM> bpms, double beat, double playerSpeed) {
        return new TrackPose(distance(track, bpms, beat, playerSpeed),
                ChartUtils.getTransformation(track.xTransformEvents(), beat),
                ChartUtils.getTransformation(track.yTransformEvents(), beat),
                ChartUtils.getTransformation(track.zTransformEvents(), beat),
                (float) ChartUtils.getTransformation(track.xRotateEvents(), beat),
                (float) ChartUtils.getTransformation(track.yRotateEvents(), beat),
                (float) ChartUtils.getTransformation(track.zRotateEvents(), beat),
                (float) ChartUtils.getTransformation(track.xScaleEvents(), beat, 1),
                (float) ChartUtils.getTransformation(track.yScaleEvents(), beat, 1),
                (float) ChartUtils.getTransformation(track.zScaleEvents(), beat, 1));
    }

    /** Track 在某拍的流动距离（格）：{@code P × ∫ speed × 60/BPM dβ}。 */
    public static double distance(Track track, List<BPM> bpms, double beat, double playerSpeed) {
        return ChartUtils.getDistanceTimeDomain(track.speedEvents(), bpms, beat, playerSpeed);
    }

    /**
     * 音符在 {@code beat} 时的位姿。
     *
     * @param noteDistance 音符自身拍的流动距离（{@link #distance}，可缓存）
     */
    public static NotePose note(Track track, List<BPM> bpms, Note note, double noteDistance,
                                double beat, double playerSpeed) {
        var s = track(track, bpms, beat, playerSpeed);
        double dis = noteDistance - s.distance() + note.posZ() * s.sz();
        var p = new org.joml.Vector3d(note.posX() * s.sx(), note.posY() * s.sy(), dis)
                .rotateZ(Math.toRadians(s.rz())).rotateY(Math.toRadians(s.ry())).rotateX(Math.toRadians(s.rx()));
        var q = new org.joml.Quaternionf().rotationXYZ(rad(s.rx()), rad(s.ry()), rad(s.rz()))
                .rotateXYZ(rad(note.rotationX()), rad(note.rotationY()), rad(note.rotationZ())).normalize();
        return new NotePose(p.x+s.tx(), p.y+s.ty(), -p.z-s.tz(), q.x, q.y, q.z, q.w,
                note.scaleX()*s.sx(), note.scaleY()*s.sy(), note.scaleZ()*s.sz(), dis);
    }

    private static float rad(float degrees) { return (float) Math.toRadians(degrees); }
}
