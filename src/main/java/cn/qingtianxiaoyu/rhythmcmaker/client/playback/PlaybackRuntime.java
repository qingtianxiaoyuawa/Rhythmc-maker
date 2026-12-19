package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import java.util.List;

/**
 * Runtime facade for one chart playback instance.
 *
 * <p>It owns the authoritative source clock and ordered effect/note cursors.
 * Callers receive both audio time and render-leading display time from the same
 * frame, so seeking and state rebuilds cannot rebase them independently.</p>
 */
public final class PlaybackRuntime {
    private PlaybackRuntimeClock clock;
    private final PlaybackFrameScheduler scheduler;
    private final int renderLeadTicks;
    private long lastCorrectionNanos;

    private PlaybackRuntime(PlaybackRuntimeClock clock, List<Double> effectTimes, List<Double> noteTimes,
                            int renderLeadTicks) {
        this.clock = clock;
        this.scheduler = new PlaybackFrameScheduler(effectTimes, noteTimes);
        this.renderLeadTicks = Math.max(0, Math.min(4, renderLeadTicks));
    }

    public static PlaybackRuntime running(double songSeconds, long startNanos, double rate,
                                          List<Double> effectTimes, List<Double> noteTimes, int renderLeadTicks) {
        PlaybackRuntime runtime = new PlaybackRuntime(
                PlaybackRuntimeClock.running(songSeconds, startNanos, rate),
                effectTimes, noteTimes, renderLeadTicks);
        runtime.scheduler.reset(songSeconds);
        return runtime;
    }

    public static PlaybackRuntime stopped(double songSeconds, double rate,
                                          List<Double> effectTimes, List<Double> noteTimes, int renderLeadTicks) {
        PlaybackRuntime runtime = new PlaybackRuntime(
                PlaybackRuntimeClock.stopped(songSeconds, rate),
                effectTimes, noteTimes, renderLeadTicks);
        runtime.scheduler.reset(songSeconds);
        return runtime;
    }

    public synchronized void start(double songSeconds, long startNanos, double rate) {
        clock = PlaybackRuntimeClock.running(songSeconds, startNanos, rate);
        scheduler.reset(songSeconds);
    }

    public synchronized boolean hasStarted(long nowNanos) {
        return clock.hasStarted(nowNanos);
    }

    public synchronized boolean isRunning() {
        return clock.isRunning();
    }

    public synchronized boolean isPaused() {
        return clock.isPaused();
    }

    public synchronized double currentSeconds(long nowNanos) {
        return clock.currentSeconds(nowNanos);
    }

    public synchronized double displaySeconds(long nowNanos) {
        return clock.displaySeconds(nowNanos, renderLeadTicks);
    }

    /** Visual-only horizon; reads the same rate/anchor as judgment and freezes on pause. */
    public synchronized double displaySeconds(long nowNanos, int horizonTicks) {
        return clock.displaySeconds(nowNanos, horizonTicks);
    }

    public synchronized Step advance(long nowNanos, int maxEffects, int maxNotes) {
        double sourceSeconds = currentSeconds(nowNanos);
        return new Step(sourceSeconds, clock.displaySeconds(nowNanos, renderLeadTicks),
                scheduler.advance(sourceSeconds, maxEffects, maxNotes));
    }

    public synchronized double pause(long nowNanos) {
        return clock.pause(nowNanos);
    }

    public synchronized boolean resume(long nowNanos) {
        return clock.resume(nowNanos);
    }

    public synchronized void seekPaused(double songSeconds) {
        clock.seekPaused(songSeconds);
        scheduler.reset(songSeconds);
    }

    public synchronized boolean resumeAt(double audibleSeconds, long nowNanos, double rate) {
        if (!clock.isPaused()) return false;
        clock = PlaybackRuntimeClock.running(audibleSeconds, nowNanos, rate);
        lastCorrectionNanos = nowNanos;
        return true;
    }

    /** Small drift only moves the anchor; a discontinuity also needs a world-state rebuild. */
    public synchronized boolean reconcile(double sourceSeconds, long nowNanos) {
        if (!clock.isRunning() || !clock.hasStarted(nowNanos) || !Double.isFinite(sourceSeconds)
                || (lastCorrectionNanos != 0 && nowNanos - lastCorrectionNanos < 100_000_000L)) return false;
        double target = Math.max(0.0, sourceSeconds);
        double current = clock.currentSeconds(nowNanos);
        double delta = target - current;
        lastCorrectionNanos = nowNanos;
        boolean discontinuity = Math.abs(delta) >= 0.15;
        clock.rebase(target, nowNanos);
        return discontinuity;
    }

    public synchronized boolean rebase(double songSeconds, long nowNanos) {
        boolean discontinuity = Math.abs(Math.max(0.0, songSeconds) - clock.currentSeconds(nowNanos)) >= 0.15;
        clock.rebase(songSeconds, nowNanos);
        return discontinuity;
    }

    public synchronized void replaceEffects(List<Double> times, double now) {
        scheduler.replaceEffects(times, now);
    }

    public synchronized void resetEvents(double songSeconds) {
        scheduler.reset(songSeconds);
    }

    public synchronized void resetEventsAfterEffectState(double songSeconds) {
        scheduler.resetAfterEffectState(songSeconds);
    }

    public synchronized int noteDemandIndex() {
        return scheduler.noteDemandIndex();
    }

    public synchronized int claimNoteDemand() {
        return scheduler.claimNoteDemand();
    }

    public record Step(double sourceSeconds, double displaySeconds, PlaybackFrameScheduler.Frame frame) {
    }
}
