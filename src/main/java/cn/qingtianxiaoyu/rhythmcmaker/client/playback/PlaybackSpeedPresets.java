package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import java.util.List;

public final class PlaybackSpeedPresets {
    public static final List<Double> VALUES = List.of(25.0, 50.0, 100.0, 200.0);
    public static final double MINIMUM = 5.0;
    public static final double MAXIMUM = 500.0;

    private PlaybackSpeedPresets() {
    }

    public static double normalize(double requested) {
        double finite = Double.isFinite(requested) ? requested : 100.0;
        return Math.max(MINIMUM, Math.min(MAXIMUM, Math.round(finite / 5.0) * 5.0));
    }
}
