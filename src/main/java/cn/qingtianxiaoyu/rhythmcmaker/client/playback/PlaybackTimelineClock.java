package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

public final class PlaybackTimelineClock {
    private PlaybackTimelineClock() {}

    public static double songTimeAfterWallMillis(double startSongTime, long durationMillis, double playbackRate) {
        if (durationMillis <= 0L || playbackRate <= 0.0) return startSongTime;
        return startSongTime + durationMillis * playbackRate / 1000.0;
    }

    public static double songTimeAtNanos(double startSongTime, long startNanos, long nowNanos, double playbackRate) {
        if (!Double.isFinite(startSongTime) || playbackRate <= 0.0 || startNanos == Long.MAX_VALUE) return startSongTime;
        long elapsedNanos = Math.max(0L, nowNanos - startNanos);
        return startSongTime + elapsedNanos / 1_000_000_000.0 * playbackRate;
    }
}
