// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/format/NoteType.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

public enum NoteType {
    TAP(0, 0, 25),
    LOOK(1, 0, 25),
    HOLD(2, 1, 25),
    DODGE(3, -2, 25);

    int getType() { return type; }
    int getZNear() { return zNear; }
    final int type, zNear, zFar;

    NoteType(int type, int zNear, int zFar) {
        this.type = type;
        this.zNear = zNear;
        this.zFar = zFar;
    }

    public static NoteType fromType(int type) {
        for (NoteType noteType : values()) {
            if (noteType.type == type) return noteType;
        }
        return LOOK;
    }
}
