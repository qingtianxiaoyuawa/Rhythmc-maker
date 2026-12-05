package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

public final class PlaybackDisplayInterpolation {
    private PlaybackDisplayInterpolation() {}

    public static int ticksForUpdateInterval(int updateIntervalTicks) {
        return Math.max(1, updateIntervalTicks);
    }

    /**
     * Display entities interpolate one tick on the client. Positioning them
     * against a slightly advanced source time makes the model arrive at the
     * judge plane on the musical beat instead of one tick later.
     */
    public static double displaySongTime(double sourceSongTime, double playbackRate, int renderLeadTicks) {
        if (!Double.isFinite(sourceSongTime) || !Double.isFinite(playbackRate) || playbackRate <= 0.0) {
            return Double.isFinite(sourceSongTime) ? sourceSongTime : 0.0;
        }
        int lead = Math.max(0, Math.min(4, renderLeadTicks));
        return sourceSongTime + lead * 0.05 * playbackRate;
    }
}
