// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/ChartSim.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.ArrayList;
import java.util.List;

/**
 * 共享仿真核心：拍 ↔ 毫秒 ↔ tick、音符可见窗口、Track / 音符位姿。规则与 Reborn 播放一致：
 * 可见 = {@code near ≤ dis < 25}（TAP/LOOK 0、HOLD 1、DODGE −2），离屏幕中心超过 48 格不显示，
 * 判定窗 ±220ms。距离只有时间域。
 */
public final class ChartSim {
    public static final double TICK_MS = 50;
    public static final double FAR = 25;
    public static final double TRACKING_RADIUS = 48;
    public static final double JUDGE_GREAT_MS = 220;
    public static final double DEFAULT_SPEED = 20;
    /** 往前找可见窗口最多找这么多 tick（2 分钟）。 */
    static final int MAX_SCAN_TICKS = 2400;

    private final List<BPM> bpms;
    private final double[] startBeat;
    private final double[] startMs;

    public ChartSim(List<BPM> bpms) {
        this.bpms = bpms == null || bpms.isEmpty() ? List.of(new BPM(0, 120)) : List.copyOf(bpms);
        int n = this.bpms.size();
        startBeat = new double[n];
        startMs = new double[n];
        for (int i = 0; i < n; i++) {
            startBeat[i] = this.bpms.get(i).beat();
            startMs[i] = i == 0 ? 0 : startMs[i - 1] + (startBeat[i] - startBeat[i - 1]) * 60000 / this.bpms.get(i - 1).bpm();
        }
    }

    public List<BPM> bpms() {
        return bpms;
    }

    /** 拍 → 毫秒（相对第 0 个 BPM 点；不含音频偏移，只用于时长与 tick）。 */
    public double ms(double beat) {
        int i = segment(beat);
        return startMs[i] + (beat - startBeat[i]) * 60000 / bpms.get(i).bpm();
    }

    public double beat(double ms) {
        int i = 0;
        while (i + 1 < startMs.length && startMs[i + 1] <= ms) i++;
        return startBeat[i] + (ms - startMs[i]) * bpms.get(i).bpm() / 60000;
    }

    public double beatAfterMs(double beat, double ms) {
        return beat(ms(beat) + ms);
    }

    /** 两拍之间的 tick 数（至少 1）。 */
    public int ticksBetween(double from, double to) {
        return (int) Math.max(1, Math.round((ms(to) - ms(from)) / TICK_MS));
    }

    private int segment(double beat) {
        int i = 0;
        while (i + 1 < startBeat.length && startBeat[i + 1] <= beat) i++;
        return i;
    }

    /** 可见窗口（拍）；{@code from > to} 表示从来看不见。 */
    public record Window(double from, double to) {
        public boolean empty() {
            return !(to >= from);
        }

        public double lengthBeats() {
            return empty() ? 0 : to - from;
        }
    }

    public static double near(NoteType type) {
        return type.getZNear();
    }

    /**
     * 音符在流速 {@code playerSpeed} 下的可见窗口：从判定窗末端往前逐 tick 扫，直到音符离开 25 格外（或扫到头）。
     * 被 48 格追踪半径挡住的 tick 不算可见。
     */
    public Window visible(Track track, Note note, double playerSpeed) {
        double judgeEnd = beatAfterMs(note.beat(), JUDGE_GREAT_MS);
        double noteDistance = PoseMath.distance(track, bpms, note.beat(), playerSpeed);
        double from = Double.NaN, to = Double.NaN;
        double ms = ms(judgeEnd);
        double prevDis = Double.NaN;
        for (int k = 0; k < MAX_SCAN_TICKS; k++, ms -= TICK_MS) {
            double b = beat(ms);
            if (b < -8) break;
            PoseMath.NotePose pose = PoseMath.note(track, bpms, note, noteDistance, b, playerSpeed);
            boolean inRange = pose.dis() >= near(note.noteType()) && pose.dis() < FAR;
            boolean tracked = Math.sqrt(pose.x() * pose.x() + pose.y() * pose.y() + pose.z() * pose.z()) <= TRACKING_RADIUS;
            if (inRange && tracked) {
                if (Double.isNaN(to)) to = b;
                from = b;
            } else if (pose.dis() >= FAR && (!Double.isNaN(to) || pose.dis() >= prevDis)) {
                // 已在 25 格外且往前越来越远：再往前也看不见（没出现过的音符同样停止扫描）
                break;
            }
            prevDis = pose.dis();
        }
        return Double.isNaN(to) ? new Window(1, 0) : new Window(from, to);
    }

    /** 窗口里均匀取最多 {@code count} 个拍（含两端）。 */
    public static List<Double> samples(Window w, int count) {
        List<Double> list = new ArrayList<>();
        if (w.empty()) return list;
        if (count <= 1 || w.to() - w.from() < 1e-9) {
            list.add(w.from());
            return list;
        }
        for (int i = 0; i < count; i++) list.add(w.from() + (w.to() - w.from()) * i / (count - 1));
        return list;
    }

    public PoseMath.NotePose pose(Track track, Note note, double noteDistance, double beat, double playerSpeed) {
        return PoseMath.note(track, bpms, note, noteDistance, beat, playerSpeed);
    }

    public double distance(Track track, double beat, double playerSpeed) {
        return PoseMath.distance(track, bpms, beat, playerSpeed);
    }

    public PoseMath.TrackPose trackPose(Track track, double beat) {
        return PoseMath.track(track, bpms, beat, DEFAULT_SPEED);
    }
}
