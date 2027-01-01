// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/Note.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

public record Note(
        NoteType noteType,
        double beat,
        double posX,
        double posY,
        double posZ,

        float scaleX,
        float scaleY,
        float scaleZ,
        float rotationX,
        float rotationY,
        float rotationZ,

        /** Hold group ID. Notes with the same holdGroup (>= 0) on the same track form one hold.
         *  -1 means this note is not part of any hold group. */
        int holdGroup,
        NoteAnimationOverride animation
) {
    public Note(NoteType noteType, double beat, double posX, double posY, double posZ,
                float scaleX, float scaleY, float scaleZ,
                float rotationX, float rotationY, float rotationZ, int holdGroup) {
        this(noteType, beat, posX, posY, posZ, scaleX, scaleY, scaleZ,
                rotationX, rotationY, rotationZ, holdGroup, null);
    }
}
