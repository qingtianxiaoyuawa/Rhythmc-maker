package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioPlaybackReconciliation;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioPlaybackTiming;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackSpeedPresets;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackTimelineClock;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackFrameScheduler;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntimeClock;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.WeatherOptions;

public final class PlaybackWeatherTimeRegression {
    public static void main(String[] args) {
        verifyAudioClockGate();
        verifyWeatherOptions();
        verifyChartTimePolicy();
        verifySpeedPresets();
        verifySharedPlaybackClock();
        verifyPlaybackRuntimeClock();
        verifyPlaybackRuntimeFacade();
        verifyOrderedPlaybackScheduler();
        System.out.println("PlaybackWeatherTimeRegression passed");
    }

    private static void verifyAudioClockGate() {
        long start = 1_000_000_000L;
        AudioPlaybackTiming timing = AudioPlaybackTiming.at(start, 5.0, 1.0);
        require(timing.songTimeAtNanos(start + 500_000_000L) == 5.5,
                "audio clock must use the monotonic timeline anchor");
        AudioPlaybackReconciliation reconciliation = new AudioPlaybackReconciliation();
        reconciliation.reset(start);
        require(reconciliation.observe(5.0, 5.2, start + 100_000_000L) == 0.0,
                "settle window must suppress early audio correction");
        require(reconciliation.observe(5.0, 5.2, start + 200_000_000L) < -0.08,
                "settled drift must request a correction");
    }

    private static void verifyWeatherOptions() {
        require(WeatherOptions.VALUES.size() == 5, "weather effect options must match initial-state weather options");
        require(WeatherOptions.labels().equals(java.util.List.of("不设置", "晴朗", "降雨", "雷暴", "降雪")),
                "weather labels are incomplete");
        WeatherOptions.Option snow = WeatherOptions.parse("降雪");
        require(snow != null && "SNOW".equals(snow.code()) && snow.snow() && snow.precipitating(),
                "snow weather parsing or particle eligibility is incorrect");
        require(!WeatherOptions.UNSET.configured(), "unset weather must not clear the active weather state");
        require("RAIN".equals(WeatherOptions.parse("RAIN").code()) && "THUNDER".equals(WeatherOptions.parse("雷暴").code()),
                "weather code and legacy label parsing are inconsistent");
    }

    private static void verifyChartTimePolicy() {
        require(!ChartTimePolicy.advancesNaturally(true), "chart dimensions must not overwrite time effects by natural ticking");
        require(ChartTimePolicy.advancesNaturally(false), "normal worlds must retain natural time");
    }

    private static void verifySpeedPresets() {
        require(PlaybackSpeedPresets.VALUES.equals(java.util.List.of(25.0, 50.0, 100.0, 200.0)),
                "playback speed shortcuts are incorrect");
        require(PlaybackSpeedPresets.normalize(201.0) == 200.0, "speed presets and slider normalization diverged");
    }

    private static void verifySharedPlaybackClock() {
        require(PlaybackTimelineClock.songTimeAtNanos(10.0, 1_000_000_000L, 1_500_000_000L, 2.0) == 11.0,
                "shared playback clock must advance from the seek anchor using wall time and rate");
        require(PlaybackTimelineClock.songTimeAtNanos(10.0, Long.MAX_VALUE, 1_500_000_000L, 2.0) == 10.0,
                "unstarted playback must remain frozen at the seek anchor");
    }

    private static void verifyPlaybackRuntimeClock() {
        long start = 1_000_000_000L;
        PlaybackRuntimeClock clock = PlaybackRuntimeClock.running(10.0, start, 2.0);
        require(clock.currentSeconds(start + 500_000_000L) == 11.0,
                "runtime clock must advance using its immutable start anchor and rate");
        require(clock.displaySeconds(start + 250_000_000L, 1) == 10.6,
                "runtime display time must apply one rate-scaled tick of lead");
        require(clock.pause(start + 500_000_000L) == 11.0 && clock.currentSeconds(start + 2_000_000_000L) == 11.0,
                "paused runtime clock must freeze at the paused source time");
        require(clock.resume(start + 2_000_000_000L)
                        && clock.currentSeconds(start + 2_250_000_000L) == 11.5,
                "resumed runtime clock must continue from the frozen source time");
        clock.seekPaused(30.0);
        require(clock.isPaused() && clock.currentSeconds(Long.MAX_VALUE) == 30.0,
                "seek while paused must update the frozen source position");
        clock.resume(start + 3_000_000_000L);
        clock.rebase(29.0, start + 3_250_000_000L);
        require(clock.currentSeconds(start + 3_500_000_000L) == 29.5,
                "runtime rebase must establish one authoritative correction anchor");
    }

    private static void verifyPlaybackRuntimeFacade() {
        long start = 1_000_000_000L;
        PlaybackRuntime runtime = PlaybackRuntime.running(10.0, start, 1.0,
                java.util.List.of(10.5, 11.0), java.util.List.of(10.25, 10.75), 1);
        require(Math.abs(runtime.displaySeconds(start + 500_000_000L) - 10.55) < 1.0e-9,
                "runtime facade must expose rate-scaled display time");
        PlaybackRuntime.Step step = runtime.advance(start + 800_000_000L, 1, 10);
        require(step.sourceSeconds() == 10.8 && Math.abs(step.displaySeconds() - 10.85) < 1.0e-9,
                "runtime step must expose one consistent source/display snapshot");
        require(step.frame().effectIndexes().equals(java.util.List.of(0))
                        && step.frame().noteIndexes().equals(java.util.List.of(0, 1)),
                "runtime facade must consume effect and note cursors with independent budgets");
        runtime.seekPaused(20.0);
        require(runtime.isPaused() && runtime.currentSeconds(Long.MAX_VALUE) == 20.0,
                "runtime seek must freeze the clock and reset its frame position");
        runtime.resetEvents(20.0);
        require(runtime.noteDemandIndex() == 2, "runtime seek must rebuild the note cursor");
    }

    private static void verifyOrderedPlaybackScheduler() {
        PlaybackFrameScheduler scheduler = new PlaybackFrameScheduler(
                java.util.List.of(1.0, 2.0, 5.0), java.util.List.of(1.5, 3.0));
        PlaybackFrameScheduler.Frame first = scheduler.advance(2.0, 8);
        require(first.effectIndexes().equals(java.util.List.of(0, 1)),
                "effects must be consumed once in source order");
        require(first.noteIndexes().equals(java.util.List.of(0)),
                "notes must be consumed once in source order");
        require(scheduler.advance(2.0, 8).effectIndexes().isEmpty(),
                "already consumed effects must not replay on the next frame");
        scheduler.reset(4.0);
        require(scheduler.advance(5.0, 8).effectIndexes().equals(java.util.List.of(2)),
                "seek must rebuild the event cursor from the target time");
        scheduler.resetAfterEffectState(2.0);
        require(scheduler.advance(2.0, 8).effectIndexes().isEmpty(),
                "effects already folded into persistent state must not replay at the seek frame");
        require(scheduler.noteDemandIndex() == 1,
                "note demand cursor must remain independently aligned to the seek time");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
