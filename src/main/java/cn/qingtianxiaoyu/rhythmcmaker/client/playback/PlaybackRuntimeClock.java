package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

/**
 * Authoritative clock and lifecycle state for one playback runtime.
 *
 * <p>Formal playback and effect preview use the same play/pause/seek/display
 * lead rules through this interface instead of keeping separate ad-hoc anchor
 * fields.</p>
 */
public final class PlaybackRuntimeClock {
    private enum State {
        RUNNING,
        PAUSED,
        STOPPED
    }

    private State state;
    private double anchorSongSeconds;
    private long anchorNanos;
    private double pausedSongSeconds;
    private final double rate;

    private PlaybackRuntimeClock(State state, double songSeconds, long nanos, double rate) {
        this.state = state;
        this.anchorSongSeconds = finiteNonNegative(songSeconds);
        this.anchorNanos = nanos;
        this.pausedSongSeconds = this.anchorSongSeconds;
        this.rate = Double.isFinite(rate) && rate > 0.0 ? rate : 1.0;
    }

    public static PlaybackRuntimeClock running(double songSeconds, long startNanos, double rate) {
        return new PlaybackRuntimeClock(State.RUNNING, songSeconds, startNanos, rate);
    }

    public static PlaybackRuntimeClock stopped(double songSeconds, double rate) {
        return new PlaybackRuntimeClock(State.STOPPED, songSeconds, Long.MAX_VALUE, rate);
    }

    public synchronized double currentSeconds(long nowNanos) {
        if (state != State.RUNNING) return pausedSongSeconds;
        return PlaybackTimelineClock.songTimeAtNanos(anchorSongSeconds, anchorNanos, nowNanos, rate);
    }

    public synchronized double displaySeconds(long nowNanos, int renderLeadTicks) {
        double current = currentSeconds(nowNanos);
        return state == State.PAUSED
                ? current
                : PlaybackDisplayInterpolation.displaySongTime(current, rate, renderLeadTicks);
    }

    public synchronized boolean hasStarted(long nowNanos) {
        return state != State.STOPPED && (state == State.PAUSED || nowNanos >= anchorNanos);
    }

    public synchronized boolean isRunning() {
        return state == State.RUNNING;
    }

    public synchronized boolean isPaused() {
        return state == State.PAUSED;
    }

    public synchronized double rate() {
        return rate;
    }

    public synchronized double pause(long nowNanos) {
        if (state == State.RUNNING) {
            pausedSongSeconds = currentSeconds(nowNanos);
            state = State.PAUSED;
        }
        return pausedSongSeconds;
    }

    public synchronized boolean resume(long nowNanos) {
        if (state != State.PAUSED) return false;
        anchorSongSeconds = pausedSongSeconds;
        anchorNanos = nowNanos;
        state = State.RUNNING;
        return true;
    }

    public synchronized void seekPaused(double songSeconds) {
        pausedSongSeconds = finiteNonNegative(songSeconds);
        anchorSongSeconds = pausedSongSeconds;
        anchorNanos = Long.MAX_VALUE;
        state = State.PAUSED;
    }

    public synchronized void rebase(double songSeconds, long nowNanos) {
        anchorSongSeconds = finiteNonNegative(songSeconds);
        pausedSongSeconds = anchorSongSeconds;
        if (state == State.RUNNING) anchorNanos = nowNanos;
    }

    public synchronized void stop() {
        pausedSongSeconds = currentSeconds(System.nanoTime());
        state = State.STOPPED;
    }

    private static double finiteNonNegative(double value) {
        return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
    }
}
