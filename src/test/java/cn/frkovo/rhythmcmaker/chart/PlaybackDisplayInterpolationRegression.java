package cn.frkovo.rhythmcmaker.chart;

import cn.frkovo.rhythmcmaker.client.playback.PlaybackDisplayInterpolation;

public final class PlaybackDisplayInterpolationRegression {
    public static void main(String[] args) {
        require(PlaybackDisplayInterpolation.ticksForUpdateInterval(1) == 1,
                "one-tick server updates interpolate over one client tick instead of snapping");
        require(PlaybackDisplayInterpolation.ticksForUpdateInterval(0) == 1,
                "display interpolation never disables smoothing");
        System.out.println("Playback display interpolation regression passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
