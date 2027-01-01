// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/Track.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;

public record Track(
        int id,
        List<NumEvent> speedEvents,

        List<NumEvent> xTransformEvents,
        List<NumEvent> yTransformEvents,
        List<NumEvent> zTransformEvents,

        List<NumEvent> xRotateEvents,
        List<NumEvent> yRotateEvents,
        List<NumEvent> zRotateEvents,

        List<NumEvent> xScaleEvents,
        List<NumEvent> yScaleEvents,
        List<NumEvent> zScaleEvents,

        List<Note> notes,
        NoteAnimationBinding noteAnimation
) {
    /**
     * 动画编辑器展开时自动生成的内部 Track 从这个 id 起（玩家的 Track id 在 0..4095）。
     * 它们只存在于播放快照里：没有音符，只用来让文字展示经 SyncTrack 跟着走，编辑器的 Track 列表里看不到。
     */
    public static final int STUDIO_ID_BASE = 1_000_000;

    public boolean studioInternal() {
        return id >= STUDIO_ID_BASE;
    }

    public Track(int id, List<NumEvent> speedEvents,
                 List<NumEvent> xTransformEvents, List<NumEvent> yTransformEvents, List<NumEvent> zTransformEvents,
                 List<NumEvent> xRotateEvents, List<NumEvent> yRotateEvents, List<NumEvent> zRotateEvents,
                 List<NumEvent> xScaleEvents, List<NumEvent> yScaleEvents, List<NumEvent> zScaleEvents,
                 List<Note> notes) {
        this(id, speedEvents, xTransformEvents, yTransformEvents, zTransformEvents,
                xRotateEvents, yRotateEvents, zRotateEvents,
                xScaleEvents, yScaleEvents, zScaleEvents, notes, null);
    }
}
