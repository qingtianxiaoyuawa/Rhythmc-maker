package cn.frkovo.rhythmcmaker.client.playback;

public final class PlaybackDisplayInterpolation {
    private PlaybackDisplayInterpolation() {}

    public static int ticksForUpdateInterval(int updateIntervalTicks) {
        return Math.max(1, updateIntervalTicks);
    }
}
