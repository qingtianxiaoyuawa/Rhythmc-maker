package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

public final class AudioPlaybackReconciliation {
    private static final long SETTLE_NANOS = 150_000_000L;
    private static final double CORRECTION_THRESHOLD_SECONDS = 0.08;
    private long settleSinceNanos;
    private double lastCorrection;

    public void reset(long nowNanos) {
        settleSinceNanos = nowNanos;
        lastCorrection = 0.0;
    }

    public double observe(double sourceSeconds, double audioSeconds, long nowNanos) {
        if (!Double.isFinite(sourceSeconds) || !Double.isFinite(audioSeconds)) return 0.0;
        if (settleSinceNanos == 0L) settleSinceNanos = nowNanos;
        if (nowNanos - settleSinceNanos < SETTLE_NANOS) return 0.0;
        double delta = sourceSeconds - audioSeconds;
        if (Math.abs(delta) <= CORRECTION_THRESHOLD_SECONDS) return 0.0;
        lastCorrection = delta;
        settleSinceNanos = nowNanos;
        return delta;
    }

    public double lastCorrection() {
        return lastCorrection;
    }
}
