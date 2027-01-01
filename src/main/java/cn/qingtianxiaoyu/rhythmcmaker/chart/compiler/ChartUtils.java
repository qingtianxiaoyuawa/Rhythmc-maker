// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, runtime/utils/ChartUtils.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;

public class ChartUtils {
    private static final double EPSILON = 1.0E-6;

    public record ConstantWindow(double value, double stableUntilBeat, boolean constant) {
    }

    public static double getTransformation(List<NumEvent> events, double beat) {
        return getTransformation(events, beat, 0d);
    }

    public static double getTransformation(List<NumEvent> events, double beat, double defaultValue) {
        double value = defaultValue;
        for (NumEvent ev : events) {
            if (ev.startBeat() > beat) break;
            var st = ev.startBeat();
            var et = ev.endBeat();

            if (beat >= et) {
                value = ev.endValue();
                continue;
            }

            // 插值
            var d = beat - st;
            var t = d / (et - st);
            value = EasingUtils.getEase(ev.startValue(), ev.endValue(), t, ev.easing());
            break;
        }
        return value;
    }

    public static double getDistance(List<NumEvent> speedEvents, double beat) {
        if (!speedEvents.isEmpty() && beat < speedEvents.getFirst().startBeat()) {
            NumEvent firstEvent = speedEvents.getFirst();
            return firstEvent.startValue() * (beat - firstEvent.startBeat());
        }

        double distance = 0d;
        for (NumEvent ev : speedEvents) {
            if (ev.startBeat() > beat) break;
            distance += getDistanceFromSingleEvent(ev, beat);
        }
        return distance;
    }

    public static double getDistance(List<NumEvent> speedEvents, double beat, double playerSpeed) {
        double distance = getDistance(speedEvents, beat);
        return distance * playerSpeed;
    }

    /**
     * 时间域距离（格）：{@code D(beat) = playerSpeed x ∫ SpeedEvent(β) x (60 / BPM(β)) dβ}。
     *
     * <p>SpeedEvent 单位 = 格/秒（与 BPM 无关）；事件按拍定位，BPM 只决定事件持续多少秒；
     * 积分按 BPM 变化点与事件边界分段。空档 / 空列表不产生位移，首个事件之前的区间
     * 按它的起始值恒定外推（与拍域版本行为一致）。</p>
     */
    public static double getDistanceTimeDomain(List<NumEvent> speedEvents, List<BPM> bpms,
                                               double beat, double playerSpeed) {
        if (speedEvents == null || speedEvents.isEmpty() || bpms == null || bpms.isEmpty()
                || !Double.isFinite(beat)) {
            return 0d;
        }
        double anchor = speedEvents.getFirst().startBeat();
        double integral = beat >= anchor
                ? speedAreaByBpm(speedEvents, bpms, anchor, beat)
                : -speedAreaByBpm(speedEvents, bpms, beat, anchor);
        return integral * playerSpeed;
    }

    /** {@code ∫_from^to SpeedEvent(β) x (60 / BPM(β)) dβ}（from < to；按 BPM 变化点分段）。 */
    private static double speedAreaByBpm(List<NumEvent> speedEvents, List<BPM> bpms,
                                         double from, double to) {
        double total = 0d;
        double cursor = from;
        int bpmIndex = 0;
        while (cursor < to) {
            while (bpmIndex + 1 < bpms.size() && bpms.get(bpmIndex + 1).beat() <= cursor) {
                bpmIndex++;
            }
            double next = to;
            if (bpmIndex + 1 < bpms.size()) {
                next = Math.min(to, bpms.get(bpmIndex + 1).beat());
            }
            if (next <= cursor) {
                break;
            }
            total += speedArea(speedEvents, cursor, next) * (60d / bpms.get(bpmIndex).bpm());
            cursor = next;
        }
        return total;
    }

    /** {@code ∫_from^to SpeedEvent(β) dβ}（拍域；空档 = 0；首事件前按首值恒定外推）。 */
    private static double speedArea(List<NumEvent> speedEvents, double from, double to) {
        double area = 0d;
        NumEvent first = speedEvents.getFirst();
        if (from < first.startBeat()) {
            area += first.startValue() * (Math.min(to, first.startBeat()) - from);
        }
        for (NumEvent event : speedEvents) {
            if (event.endBeat() <= from) {
                continue;
            }
            if (event.startBeat() >= to) {
                break;
            }
            double segFrom = Math.max(from, event.startBeat());
            double segTo = Math.min(to, event.endBeat());
            if (segTo > segFrom) {
                area += speedAreaFromStart(event, segTo) - speedAreaFromStart(event, segFrom);
            }
        }
        return area;
    }

    /** {@code ∫_startBeat^x speedEvent(β) dβ}（x 截断到 [startBeat, endBeat]）。 */
    private static double speedAreaFromStart(NumEvent event, double x) {
        double st = event.startBeat();
        double et = event.endBeat();
        if (st == et || x <= st) {
            return 0d;
        }
        double startValue = event.startValue();
        double delta = event.endValue() - startValue;
        if (x >= et) {
            return (startValue + delta * EasingUtils.getEaseIntegral(1d, event.easing())) * (et - st);
        }
        double t = (x - st) / (et - st);
        return (startValue * t + delta * EasingUtils.getEaseIntegral(t, event.easing())) * (et - st);
    }

    public static double mapToMinecraftDistance(double base, double value) {
        return value + base;
    }

    public static ConstantWindow getConstantTransformationWindow(List<NumEvent> events, double beat, double defaultValue) {
        NumEvent previous = null;
        for (NumEvent event : events) {
            if (beat < event.startBeat()) {
                double value = previous == null ? defaultValue : previous.endValue();
                return new ConstantWindow(value, event.startBeat(), true);
            }

            if (beat <= event.endBeat()) {
                if (event.startBeat() == event.endBeat()) {
                    return new ConstantWindow(event.endValue(), event.endBeat(), true);
                }
                if (isNearlyEqual(event.startValue(), event.endValue())) {
                    return new ConstantWindow(event.startValue(), event.endBeat(), true);
                }
                double progress = (beat - event.startBeat()) / (event.endBeat() - event.startBeat());
                double value = EasingUtils.getEase(event.startValue(), event.endValue(), progress, event.easing());
                return new ConstantWindow(value, beat, false);
            }

            previous = event;
        }

        double value = previous == null ? defaultValue : previous.endValue();
        return new ConstantWindow(value, Double.POSITIVE_INFINITY, true);
    }

    public static ConstantWindow getConstantSpeedWindow(List<NumEvent> speedEvents, double beat) {
        for (int i = 0; i < speedEvents.size(); i++) {
            NumEvent event = speedEvents.get(i);
            if (beat < event.startBeat()) {
                double speed = i == 0 ? event.startValue() : 0d;
                return new ConstantWindow(speed, event.startBeat(), true);
            }

            if (beat <= event.endBeat()) {
                if (event.startBeat() == event.endBeat()) {
                    return new ConstantWindow(event.endValue(), event.endBeat(), true);
                }
                if (isNearlyEqual(event.startValue(), event.endValue())) {
                    return new ConstantWindow(event.startValue(), event.endBeat(), true);
                }
                double progress = (beat - event.startBeat()) / (event.endBeat() - event.startBeat());
                double value = EasingUtils.getEase(event.startValue(), event.endValue(), progress, event.easing());
                return new ConstantWindow(value, beat, false);
            }
        }

        return new ConstantWindow(0d, Double.POSITIVE_INFINITY, true);
    }

    private static boolean isNearlyEqual(double left, double right) {
        return Math.abs(left - right) < EPSILON;
    }

    private static double getDistanceFromSingleEvent(NumEvent event, double beat) {
        var st = event.startBeat();
        var et = event.endBeat();

        if (st == et) return 0d;
        if (beat < st) return 0d;
        if (beat > et) {
            double fullArea = event.startValue()
                    + (event.endValue() - event.startValue())
                    * EasingUtils.getEaseIntegral(1d, event.easing());
            return fullArea * (et - st);
        }

        // 插值
        var d = beat - st;
        var t = d / (et - st);
        double normalizedArea = event.startValue() * t
                + (event.endValue() - event.startValue())
                * EasingUtils.getEaseIntegral(t, event.easing());
        return normalizedArea * (et - st);
    }
}
