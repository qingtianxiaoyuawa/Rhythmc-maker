package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

public final class AudioPlaybackTiming {
    private static final double REPORTED_CLOCK_LEAD_TOLERANCE_SECONDS = 0.2;

    private final long startedAtNanos;
    private final double startSongSeconds;
    private final double pitchRate;

    private AudioPlaybackTiming(long startedAtNanos, double startSongSeconds, double pitchRate) {
        this.startedAtNanos = startedAtNanos;
        this.startSongSeconds = startSongSeconds;
        this.pitchRate = pitchRate;
    }

    public static AudioPlaybackTiming at(long startedAtNanos, double startSongSeconds, double pitchRate) {
        return new AudioPlaybackTiming(startedAtNanos, startSongSeconds, pitchRate);
    }

    public boolean started() {
        return startedAtNanos > 0L;
    }

    public double startSongSeconds() {
        return startSongSeconds;
    }

    public double rate() { return pitchRate; }

    public double elapsedWallSeconds(long nowNanos) {
        if (startedAtNanos <= 0L) return 0.0;
        return Math.max(0.0, (nowNanos - startedAtNanos) / 1_000_000_000.0);
    }

    public double songTimeAtNanos(long nowNanos) {
        return startSongSeconds + elapsedWallSeconds(nowNanos) * pitchRate;
    }

    public double anchoredSongTime(double reportedSongSeconds, long nowNanos) {
        if (!Double.isFinite(reportedSongSeconds)) return songTimeAtNanos(nowNanos);
        double predicted = songTimeAtNanos(nowNanos);
        return Math.min(reportedSongSeconds, predicted + REPORTED_CLOCK_LEAD_TOLERANCE_SECONDS);
    }
}
