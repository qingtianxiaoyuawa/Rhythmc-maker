package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackDisplayInterpolation;

public final class PlaybackDisplayInterpolationRegression {
    public static void main(String[] args) {
        require(PlaybackDisplayInterpolation.ticksForUpdateInterval(1) == 1,
                "one-tick server updates interpolate over one client tick instead of snapping");
        require(PlaybackDisplayInterpolation.ticksForUpdateInterval(2) == 2,
                "two-tick server updates retain matching client interpolation");
        require(PlaybackDisplayInterpolation.ticksForUpdateInterval(0) == 1,
                "display interpolation never disables smoothing");
        require(Math.abs(PlaybackDisplayInterpolation.displaySongTime(10.0, 1.0, 1) - 10.05) < 1.0e-9,
                "one render-lead tick must compensate the one-tick display interpolation delay");
        require(Math.abs(PlaybackDisplayInterpolation.displaySongTime(10.0, 2.0, 1) - 10.10) < 1.0e-9,
                "render lead must scale with playback rate");
        require(PlaybackDisplayInterpolation.displaySongTime(Double.NaN, 1.0, 1) == 0.0,
                "invalid source time must fall back deterministically");
        System.out.println("Playback display interpolation regression passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
