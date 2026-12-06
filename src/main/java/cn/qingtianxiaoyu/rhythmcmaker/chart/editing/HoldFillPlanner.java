package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;

import java.util.List;

public final class HoldFillPlanner {
    public static final double MIN_GAP = 0.1;
    public static final int MAX_PER_PAIR = 256;

    private HoldFillPlanner() {}

    public static int fillCount(double span, double scaleStart, double scaleEnd) {
        double blockLength = (Math.abs(scaleStart) + Math.abs(scaleEnd)) * 0.5;
        if (!(blockLength > 0.0) || !(span - blockLength >= MIN_GAP)) return 0;
        int count = (int) Math.ceil(span / blockLength - 1.0E-9) - 1;
        return Math.max(0, Math.min(MAX_PER_PAIR, count));
    }

    public static double interpolate(double start, double end, double progress) {
        return start + (end - start) * progress;
    }

    public record Sample(ChartManifest.Note note, double distance) {}

    public static List<Sample> samples(HoldInterval interval, PlaybackScore score) {
        List<ChartManifest.Note> members = interval.members();
        if (members.isEmpty()) return List.of();
        List<Sample> visualNotes = new java.util.ArrayList<>();
        for (int pairIndex = 0; pairIndex + 1 < members.size(); pairIndex++) {
            ChartManifest.Note start = members.get(pairIndex);
            ChartManifest.Note end = members.get(pairIndex + 1);
            double head = score.position(interval.trackId(), start.beat);
            visualNotes.add(new Sample(start, head));
            double travel = score.travel(interval.trackId(), start.beat, end.beat);
            double startOffset = start.sourceZ == null ? 0.0 : start.sourceZ;
            double endOffset = end.sourceZ == null ? 0.0 : end.sourceZ;
            double span = Math.abs(travel + endOffset - startOffset);
            int fillCount = fillCount(span, start.scaleZ, end.scaleZ);
            for (int fillIndex = 1; fillIndex <= fillCount; fillIndex++) {
                double progress = (double) fillIndex / (fillCount + 1);
                ChartManifest.Note fill = new ChartManifest.Note();
                fill.type = start.type; fill.trackId = start.trackId;
                fill.rotationX = start.rotationX; fill.rotationY = start.rotationY; fill.rotationZ = start.rotationZ;
                fill.id = interval.id() + ":fill:" + pairIndex + ":" + fillIndex;
                fill.holdGroup = -1;
                fill.beat = interpolate(start.beat, end.beat, progress);
                fill.x = interpolate(start.x, end.x, progress);
                fill.y = interpolate(start.y, end.y, progress);
                fill.sourceX = interpolateNullable(start.sourceX, end.sourceX, progress);
                fill.sourceY = interpolateNullable(start.sourceY, end.sourceY, progress);
                fill.sourceZ = interpolateNullable(start.sourceZ, end.sourceZ, progress);
                fill.scaleX = interpolate(start.scaleX, end.scaleX, progress);
                fill.scaleY = interpolate(start.scaleY, end.scaleY, progress);
                fill.scaleZ = interpolate(start.scaleZ, end.scaleZ, progress);
                inheritEntrance(fill, start, end, progress);
                visualNotes.add(new Sample(fill, head + travel * progress));
            }
        }
        visualNotes.add(new Sample(members.getLast(), score.position(interval.trackId(), members.getLast().beat)));
        return List.copyOf(visualNotes);
    }
    public static void inheritEntrance(ChartManifest.Note fill, ChartManifest.Note from, ChartManifest.Note to, double progress) {
        fill.animationDisabled = from.animationDisabled && to.animationDisabled;
        fill.animationDelayBeats = interpolate(from.animationDelayBeats, to.animationDelayBeats, progress);
    }
    private static Double interpolateNullable(Double start, Double end, double progress) {
        if (start == null && end == null) return null;
        double startValue = start == null ? end : start;
        double endValue = end == null ? start : end;
        return interpolate(startValue, endValue, progress);
    }
}
