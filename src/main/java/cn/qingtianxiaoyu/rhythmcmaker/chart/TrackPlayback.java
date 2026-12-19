package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.Comparator;
import java.util.List;

/** Runtime evaluation of RhythMC 3.0 track curves. */
public final class TrackPlayback {
    private static final int INTEGRAL_STEPS = 2048;
    private static final double[][] EASING_INTEGRALS = buildEasingIntegrals();

    private TrackPlayback() {}

    public static Prepared prepare(ChartManifest.Track track, List<ChartManifest.SpeedEvent> legacySpeedEvents) {
        return new Prepared(track, legacySpeedEvents, null);
    }

    public record Pose(double distance, double x, double y, double z,
                       double rotationX, double rotationY, double rotationZ,
                       double scaleX, double scaleY, double scaleZ) {
        public org.joml.Quaternionf rotation() {
            return new org.joml.Quaternionf().rotationXYZ((float) Math.toRadians(rotationX),
                    (float) Math.toRadians(rotationY), (float) Math.toRadians(rotationZ));
        }
        public org.joml.Vector3f noteOffset(double localX, double localY, double localZ, double travel) {
            var offset = rotation().transform(new org.joml.Vector3f((float) (localX * scaleX),
                    (float) (localY * scaleY), (float) (travel + localZ * scaleZ)));
            return offset.add((float) x, (float) y, (float) z);
        }
    }

    public static final class PoseBuffer {
        private double x;
        private double y;
        private double z;
        private double rotationX;
        private double rotationY;
        private double rotationZ;
        private double scaleX;
        private double scaleY;
        private double scaleZ;
        private long evaluationId = Long.MIN_VALUE;

        public boolean isEvaluated(long evaluationId) { return this.evaluationId == evaluationId; }
        public void markEvaluated(long evaluationId) { this.evaluationId = evaluationId; }

        public void set(double x, double y, double z, double rotationX, double rotationY, double rotationZ,
                        double scaleX, double scaleY, double scaleZ) {
            this.x = x; this.y = y; this.z = z;
            this.rotationX = rotationX; this.rotationY = rotationY; this.rotationZ = rotationZ;
            this.scaleX = scaleX; this.scaleY = scaleY; this.scaleZ = scaleZ;
        }

        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        public double rotationX() { return rotationX; }
        public double rotationY() { return rotationY; }
        public double rotationZ() { return rotationZ; }
        public double scaleX() { return scaleX; }
        public double scaleY() { return scaleY; }
        public double scaleZ() { return scaleZ; }
    }

    public static final class Prepared {
        private final List<ChartManifest.NumEvent> speed;
        private final MotionCurve xTransform;
        private final MotionCurve yTransform;
        private final MotionCurve zTransform;
        private final MotionCurve xRotate;
        private final MotionCurve yRotate;
        private final MotionCurve zRotate;
        private final MotionCurve xScale;
        private final MotionCurve yScale;
        private final MotionCurve zScale;
        private final boolean unitSpeedInGaps;
        private final double[] speedPrefix;
        private final double[] latestEnd;
        private final java.util.function.DoubleUnaryOperator distance;

        Prepared(ChartManifest.Track track, List<ChartManifest.SpeedEvent> legacySpeedEvents, ChartTiming.Prepared timing) {
            var preparedSpeed = events(track == null ? null : track.speedEvents, legacySpeedEvents);
            unitSpeedInGaps = track != null && track.unitSpeedInGaps;
            if (unitSpeedInGaps)
                preparedSpeed =
                        cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage.through(
                                preparedSpeed, 0);
            speed = preparedSpeed.isEmpty() && track != null
                    ? List.of(new ChartManifest.NumEvent(0, 1_000_000, 1, 1, 0)) : preparedSpeed;
            xTransform = new MotionCurve(track == null ? null : track.xTransformEvents);
            yTransform = new MotionCurve(track == null ? null : track.yTransformEvents);
            zTransform = new MotionCurve(track == null ? null : track.zTransformEvents);
            xRotate = new MotionCurve(track == null ? null : track.xRotateEvents);
            yRotate = new MotionCurve(track == null ? null : track.yRotateEvents);
            zRotate = new MotionCurve(track == null ? null : track.zRotateEvents);
            xScale = new MotionCurve(track == null ? null : track.xScaleEvents);
            yScale = new MotionCurve(track == null ? null : track.yScaleEvents);
            zScale = new MotionCurve(track == null ? null : track.zScaleEvents);
            speedPrefix = buildSpeedPrefix(speed);
            latestEnd = ends(speed);
            distance = timing == null || speed.isEmpty() ? this::beatArea : timing.timeIntegral(this::beatArea, speed.getFirst().startBeat);
        }

        public double distanceAt(double beat) {
            return distance.applyAsDouble(beat);
        }

        private double beatArea(double beat) {
            if (speed.isEmpty()) return 0.0;
            int index = upperBound(speed, beat) - 1;
            if (index < 0) {
                ChartManifest.NumEvent first = speed.getFirst();
                return first.startValue * (beat - first.startBeat);
            }
            ChartManifest.NumEvent event = speed.get(index);
            double area = speedPrefix[index] + eventDistance(event, beat);
            // Overlapping speed curves add, but their unplayed tails do not.
            for (int i = index - 1; i >= 0 && latestEnd[i] > beat; i--) {
                var previous = speed.get(i);
                if (previous.endBeat > beat) area -= eventDistance(previous, previous.endBeat) - eventDistance(previous, beat);
            }
            if (unitSpeedInGaps && beat > latestEnd[index])
                area += (beat - latestEnd[index]) * (event.pointDivision == null ? 1 : event.endValue);
            return area;
        }

        public Pose poseAt(double beat) {
            return new Pose(distanceAt(beat),
                    xTransform.at(beat, 0.0), yTransform.at(beat, 0.0), zTransform.at(beat, 0.0),
                    xRotate.at(beat, 0.0), yRotate.at(beat, 0.0), zRotate.at(beat, 0.0),
                    xScale.at(beat, 1.0), yScale.at(beat, 1.0), zScale.at(beat, 1.0));
        }

        double scaleZAt(double beat) { return zScale.at(beat, 1.0); }

        public void fillPoseAt(double beat, PoseBuffer target) {
            target.set(xTransform.at(beat, 0.0), yTransform.at(beat, 0.0), zTransform.at(beat, 0.0),
                    xRotate.at(beat, 0.0), yRotate.at(beat, 0.0), zRotate.at(beat, 0.0),
                    xScale.at(beat, 1.0), yScale.at(beat, 1.0), zScale.at(beat, 1.0));
        }
    }

    private static List<ChartManifest.NumEvent> events(List<ChartManifest.NumEvent> source, List<ChartManifest.SpeedEvent> legacy) {
        java.util.ArrayList<ChartManifest.NumEvent> result = new java.util.ArrayList<>();
        if (source != null) result.addAll(source.stream().filter(TrackPlayback::valid).toList());
        if (result.isEmpty() && legacy != null) for (ChartManifest.SpeedEvent event : legacy) {
            if (event != null && Double.isFinite(event.startBeat) && Double.isFinite(event.endBeat)
                    && Double.isFinite(event.startValue) && Double.isFinite(event.endValue)) {
                result.add(new ChartManifest.NumEvent(event.startBeat, event.endBeat, event.startValue, event.endValue, event.easing));
            }
        }
        result.sort(Comparator.comparingDouble(event -> event.startBeat));
        return List.copyOf(result);
    }

    private static boolean valid(ChartManifest.NumEvent event) {
        return event != null && Double.isFinite(event.startBeat) && Double.isFinite(event.endBeat)
                && Double.isFinite(event.startValue) && Double.isFinite(event.endValue);
    }

    private static final class MotionCurve {
        private final List<ChartManifest.NumEvent> keys;
        private final double[] maxEnd;

        MotionCurve(List<ChartManifest.NumEvent> source) {
            keys = events(source, null);
            maxEnd = ends(keys);
        }

        double at(double beat, double fallback) {
            int last = upperBound(keys, beat) - 1;
            if (last < 0) return fallback;
            // Charter evaluates the first still-active transform, or the last completed one.
            int first = 0;
            while (first < last) {
                int mid = (first + last) >>> 1;
                if (maxEnd[mid] > beat) last = mid; else first = mid + 1;
            }
            var key = keys.get(first);
            if (beat >= key.endBeat) return key.endValue;
            return interpolate(key, (beat - key.startBeat) / (key.endBeat - key.startBeat));
        }
    }

    private static double[] ends(List<ChartManifest.NumEvent> keys) {
        double[] result = new double[keys.size()];
        double latest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < result.length; i++) result[i] = latest = Math.max(latest, keys.get(i).endBeat);
        return result;
    }

    private static int upperBound(List<ChartManifest.NumEvent> events, double beat) {
        int low = 0;
        int high = events.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (events.get(middle).startBeat <= beat) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private static double[] buildSpeedPrefix(List<ChartManifest.NumEvent> events) {
        double[] prefix = new double[events.size()];
        double distance = 0.0;
        for (int index = 0; index < events.size(); index++) {
            prefix[index] = distance;
            ChartManifest.NumEvent event = events.get(index);
            distance += eventDistance(event, event.endBeat);
        }
        return prefix;
    }

    private static double eventDistance(ChartManifest.NumEvent event, double beat) {
        if (beat < event.startBeat) return 0.0;
        if (event.endBeat <= event.startBeat) return 0.0;
        double duration = Math.min(beat, event.endBeat) - event.startBeat;
        double progress = duration / (event.endBeat - event.startBeat);
        double integral = normalizedIntegral(progress, event.easingType);
        return (event.startValue * progress + (event.endValue - event.startValue) * integral)
                * (event.endBeat - event.startBeat);
    }

    private static double interpolate(ChartManifest.NumEvent event, double progress) {
        return event.startValue + (event.endValue - event.startValue) * easingProgress(progress, event.easingType);
    }

    public static double easingProgress(double progress, int easingType) {
        double value = Math.max(0.0, Math.min(1.0, progress));
        return switch (Math.max(0, Math.min(33, easingType))) {
            case 1 -> 1 - Math.cos(value * Math.PI / 2);
            case 2 -> Math.sin(value * Math.PI / 2);
            case 3 -> -(Math.cos(Math.PI * value) - 1) / 2;
            case 4 -> value * value;
            case 5 -> 1 - Math.pow(1 - value, 2);
            case 6 -> value < 0.5 ? 2 * value * value : 1 - Math.pow(-2 * value + 2, 2) / 2;
            case 7 -> value * value * value;
            case 8 -> 1 - Math.pow(1 - value, 3);
            case 9 -> value < 0.5 ? 4 * value * value * value : 1 - Math.pow(-2 * value + 2, 3) / 2;
            case 10 -> Math.pow(value, 4);
            case 11 -> 1 - Math.pow(1 - value, 4);
            case 12 -> value < 0.5 ? 8 * Math.pow(value, 4) : 1 - Math.pow(-2 * value + 2, 4) / 2;
            case 13 -> Math.pow(value, 5);
            case 14 -> 1 - Math.pow(1 - value, 5);
            case 15 -> value < 0.5 ? 16 * Math.pow(value, 5) : 1 - Math.pow(-2 * value + 2, 5) / 2;
            case 16 -> value == 0 ? 0 : Math.pow(2, 10 * value - 10);
            case 17 -> value == 1 ? 1 : 1 - Math.pow(2, -10 * value);
            case 18 -> value == 0 ? 0 : value == 1 ? 1 : value < 0.5 ? Math.pow(2, 20 * value - 10) / 2 : (2 - Math.pow(2, -20 * value + 10)) / 2;
            case 19 -> 1 - Math.sqrt(1 - value * value);
            case 20 -> Math.sqrt(1 - Math.pow(value - 1, 2));
            case 21 -> value < 0.5 ? (1 - Math.sqrt(1 - Math.pow(2 * value, 2))) / 2 : (Math.sqrt(1 - Math.pow(-2 * value + 2, 2)) + 1) / 2;
            case 22 -> 2.70158 * value * value * value - 1.70158 * value * value;
            case 23 -> 1 + 2.70158 * Math.pow(value - 1, 3) + 1.70158 * Math.pow(value - 1, 2);
            case 24 -> value < 0.5 ? (Math.pow(2 * value, 2) * ((1.70158 * 1.525 + 1) * 2 * value - 1.70158 * 1.525)) / 2 : (Math.pow(2 * value - 2, 2) * ((1.70158 * 1.525 + 1) * (value * 2 - 2) + 1.70158 * 1.525) + 2) / 2;
            case 25 -> value == 0 || value == 1 ? value : -Math.pow(2, 10 * value - 10) * Math.sin((value * 10 - 10.75) * (2 * Math.PI / 3));
            case 26 -> value == 0 || value == 1 ? value : Math.pow(2, -10 * value) * Math.sin((value * 10 - 0.75) * (2 * Math.PI / 3)) + 1;
            case 27 -> value == 0 || value == 1 ? value : value < 0.5 ? -(Math.pow(2, 20 * value - 10) * Math.sin((20 * value - 11.125) * (2 * Math.PI / 4.5))) / 2 : Math.pow(2, -20 * value + 10) * Math.sin((20 * value - 11.125) * (2 * Math.PI / 4.5)) / 2 + 1;
            case 28 -> 1 - bounce(1 - value);
            case 29 -> bounce(value);
            case 30 -> value < 0.5 ? (1 - bounce(1 - 2 * value)) / 2 : (1 + bounce(2 * value - 1)) / 2;
            case 31 -> 0;
            case 32 -> value <= 0 ? 0 : 1;
            case 33 -> value < 0.5 ? 0 : 1;
            default -> value;
        };
    }

    private static double bounce(double value) {
        if (value < 1 / 2.75) return 7.5625 * value * value;
        if (value < 2 / 2.75) return 7.5625 * Math.pow(value - 1.5 / 2.75, 2) + 0.75;
        if (value < 2.5 / 2.75) return 7.5625 * Math.pow(value - 2.25 / 2.75, 2) + 0.9375;
        return 7.5625 * Math.pow(value - 2.625 / 2.75, 2) + 0.984375;
    }

    private static double normalizedIntegral(double progress, int easingType) {
        double value = Math.max(0.0, Math.min(1.0, progress));
        int id = Math.max(0, Math.min(33, easingType));
        if (id == 31) return 0.0;
        if (id == 32) return value;
        if (id == 33) return Math.max(0.0, value - 0.5);
        double[] table = EASING_INTEGRALS[id];
        double position = value * INTEGRAL_STEPS;
        int lower = (int) position;
        int upper = Math.min(lower + 1, INTEGRAL_STEPS);
        double fraction = position - lower;
        return table[lower] * (1.0 - fraction) + table[upper] * fraction;
    }

    private static double[][] buildEasingIntegrals() {
        double[][] result = new double[34][INTEGRAL_STEPS + 1];
        for (int easing = 0; easing < result.length; easing++) {
            double total = 0.0;
            double previous = easingProgress(0.0, easing);
            for (int index = 1; index <= INTEGRAL_STEPS; index++) {
                double current = easingProgress(index / (double) INTEGRAL_STEPS, easing);
                total += (previous + current) * 0.5 / INTEGRAL_STEPS;
                result[easing][index] = total;
                previous = current;
            }
        }
        return result;
    }
}
