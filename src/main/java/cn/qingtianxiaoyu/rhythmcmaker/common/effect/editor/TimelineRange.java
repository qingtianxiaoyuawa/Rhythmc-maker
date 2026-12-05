package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

/** A normalized viewport over the whole timeline, independent of the rendered event shape. */
public final class TimelineRange {
    private double left, span = 1;

    public double left() { return left; }
    public double span() { return span; }

    public void pan(double fraction) { left = Math.clamp(fraction, 0, 1 - span); }

    public void zoom(double cursor, double wheel, double totalBeats) {
        double pivot = left + span * Math.clamp(cursor, 0, 1);
        span = Math.clamp(span * Math.pow(.8, wheel), Math.min(1, 1 / Math.max(1, totalBeats)), 1);
        pan(pivot - span * Math.clamp(cursor, 0, 1));
    }

    public void reveal(double beat, double totalBeats) {
        double fraction = Math.clamp(beat / Math.max(1, totalBeats), 0, 1);
        if (fraction < left || fraction > left + span) pan(fraction - span * .5);
    }
}
