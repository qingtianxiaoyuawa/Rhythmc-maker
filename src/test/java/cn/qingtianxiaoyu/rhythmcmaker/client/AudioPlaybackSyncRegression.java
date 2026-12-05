package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioPlaybackReconciliation;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioPlaybackTiming;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.InternalAudioEngine;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackFrameScheduler;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TimeStretcher;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

public final class AudioPlaybackSyncRegression {
    private AudioPlaybackSyncRegression() {
    }

    public static void main(String[] args) {
        long start = 1_000_000_000L;
        AudioPlaybackTiming timing = AudioPlaybackTiming.at(start, 12.5, 1.0);
        require(Math.abs(timing.songTimeAtNanos(start + 2_000_000_000L) - 14.5) < 0.000001,
                "timeline must be driven by monotonic time");
        require(Math.abs(InternalAudioEngine.sourceFramesAtOutputFrames(1_000, 2.0) - 2_000) < 0.000001,
                "double-rate output frames must map to source sample frames");
        require(Math.abs(InternalAudioEngine.sourceFramesAtOutputFrames(1_000, 0.5) - 500) < 0.000001,
                "half-rate output frames must map to source sample frames");
        require(Math.abs(InternalAudioEngine.audibleSourceFrame(10_000L, 8_379L, 1.0) - 1_621L) < 0.000001,
                "device-buffered output frames must be excluded from the audible source position");
        require(Math.abs(InternalAudioEngine.gainDecibels(1.0)) < 0.000001,
                "normal music volume must use zero gain");
        require(InternalAudioEngine.gainDecibels(0.5) < -6.0,
                "half music volume must attenuate the internal audio clip");
        require(InternalAudioEngine.gainDecibels(2.0) > 6.0,
                "double music volume must amplify the internal audio clip");
        verifyBeatToSampleFrameRoundTrip();
        cn.qingtianxiaoyu.rhythmcmaker.chart.CharterScoreRegression.run();
        verifyWsolaPreservesPitch();
        verifyPreviewSeekHandoff();
        verifyAudioAuthoritativePlaybackTime();
        verifyPauseResumeUsesAudibleClock();
        verifyHudTimeRemainsOnAudioAfterPauseSeek();
        verifyHudProgressAnimation();
        verifyEditorHudTimeIncludesChartOffset();
        verifyHudVisualResources();
        verifyHudScaleLeavesEnoughRoomForText();
        verifyDenseChartEventBudgets();
        AudioPlaybackReconciliation reconciliation = new AudioPlaybackReconciliation();
        reconciliation.reset(start);
        require(reconciliation.observe(10.0, 10.2, start + 100_000_000L) == 0.0,
                "settle window must suppress early correction");
        require(reconciliation.observe(10.0, 10.2, start + 200_000_000L) < -0.08,
                "settled large drift must request correction");
        require(reconciliation.observe(10.0, 10.04, start + 400_000_000L) == 0.0,
                "small drift must not request correction");
        if (args.length > 0) verifyRealAudioStartup(Path.of(args[0]));
        System.out.println("Audio playback sync regression passed");
    }

    private static void verifyDenseChartEventBudgets() {
        var effects = java.util.Collections.nCopies(4_992, 12.0);
        var notes = java.util.List.of(12.0, 12.0, 12.0);
        var scheduler = new PlaybackFrameScheduler(effects, notes);
        var frame = scheduler.advance(12.0, 8_192, 256);
        require(frame.effectIndexes().size() == 4_992,
                "dense same-time effects must not remain queued across playback ticks");
        require(frame.noteIndexes().size() == 3,
                "note event processing must remain independently budgeted");
    }
    private static void verifyBeatToSampleFrameRoundTrip() {
        ChartManifest chart = new ChartManifest();
        chart.bpm = 120.0;
        chart.offsetMillis = 125L;
        chart.bpms.add(new ChartManifest.BpmEvent(0.0, 120.0));
        chart.bpms.add(new ChartManifest.BpmEvent(4.0, 180.0));
        chart.bpms.add(new ChartManifest.BpmEvent(8.0, 90.0));
        ChartTiming.Prepared timing = ChartTiming.prepare(chart);
        float sampleRate = 44_100.0f;
        for (double beat : new double[]{0.0, 3.5, 4.0, 7.75, 12.5, 31.0}) {
            double songSeconds = PlaybackCoordinates.songTimeAtBeat(chart, timing, beat);
            long frame = InternalAudioEngine.frameAtSeconds(songSeconds, sampleRate);
            double decodedSeconds = InternalAudioEngine.secondsAtFrame(frame, sampleRate);
            double decodedBeat = PlaybackCoordinates.beatAtSongTime(chart, timing, decodedSeconds);
            // One 44.1 kHz frame at the chart's fastest BPM is well below 0.0001 beat.
            require(Math.abs(decodedBeat - beat) < 0.0001,
                    "beat to source-frame round trip diverged at beat " + beat
                            + ": frame=" + frame + ", seconds=" + decodedSeconds + ", decodedBeat=" + decodedBeat);
            PlaybackFrameScheduler scheduler = new PlaybackFrameScheduler(
                    java.util.List.of(), java.util.List.of(songSeconds));
            require(scheduler.advance(decodedSeconds - 1.0 / sampleRate, 1).noteIndexes().isEmpty(),
                    "note fired before its source sample at beat " + beat);
            require(scheduler.advance(decodedSeconds + 1.0 / sampleRate, 1)
                            .noteIndexes().equals(java.util.List.of(0)),
                    "note did not fire within one source sample at beat " + beat);
            for (double rate : new double[]{0.5, 1.0, 2.0}) {
                long outputFrames = 4_410L;
                long advancedFrame = frame + Math.round(
                        InternalAudioEngine.sourceFramesAtOutputFrames(outputFrames, rate));
                double advancedSeconds = InternalAudioEngine.secondsAtFrame(advancedFrame, sampleRate);
                long replayFrame = InternalAudioEngine.frameAtSeconds(advancedSeconds, sampleRate);
                require(Math.abs(replayFrame - advancedFrame) <= 1L,
                        "source-frame transport must be reversible at rate " + rate);
            }
        }
    }

    private static void verifyPreviewSeekHandoff() {
        var runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.stopped(0.0, 1.0,
                java.util.List.of(), java.util.List.of(1.0, 7.0, 7.02, 8.0), 1);
        runtime.seekPaused(12.0);
        runtime.seekPaused(7.0);
        long now = 1_000_000_000L;
        require(runtime.displaySeconds(now) == 7.0, "scrubbing must freeze without render lead");
        require(runtime.resumeAt(7.03, now, 2.0), "audible handoff rejected");
        require(runtime.advance(now, 8, 8).frame().noteIndexes().equals(java.util.List.of(1, 2)),
                "resume must preserve the seek cursor, including hits since audible startup");
        require(!runtime.resumeAt(0.0, now, 1.0) && runtime.advance(now, 8, 8).frame().noteIndexes().isEmpty(),
                "duplicate resume must not restart playback or repeat hits");
        require(Math.abs(runtime.currentSeconds(now + 250_000_000L) - 7.53) < 1e-8, "wrong resume rate");
        require(!runtime.reconcile(7.55, now + 250_000_000L), "small drift must not rebuild the chart");
        require(Math.abs(runtime.currentSeconds(now + 250_000_000L) - 7.55) < 1e-8,
                "small drift must still align the chart clock to audio time");
        require(runtime.reconcile(2.0, now + 500_000_000L), "backward discontinuity must rebuild");
        require(runtime.currentSeconds(now + 500_000_000L) == 2.0, "discontinuity did not re-anchor");
        runtime.seekPaused(3.0);
        require(!runtime.reconcile(9.0, now + 800_000_000L) && runtime.currentSeconds(now) == 3.0,
                "late audio reports must not move a paused chart");
    }

    private static void verifyPauseResumeUsesAudibleClock() {
        long startedAt = 3_000_000_000L;
        var runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.running(
                12.0, startedAt, 1.0, java.util.List.of(), java.util.List.of(), 0);
        double pausedAt = runtime.pause(startedAt + 250_000_000L);
        require(Math.abs(pausedAt - 12.25) < 1e-9, "pause must capture the current chart time");
        require(runtime.currentSeconds(startedAt + 5_000_000_000L) == pausedAt,
                "paused chart time must remain frozen while audio output is restarting");
        require(!runtime.rebase(pausedAt + 0.02, startedAt + 5_000_000_000L),
                "pause alignment must not request a full display rebuild");
        long audibleStart = startedAt + 5_000_000_000L;
        double audibleTime = pausedAt + 0.04;
        require(runtime.resumeAt(audibleTime, audibleStart, 1.5),
                "resume must accept the first audible audio timestamp");
        require(Math.abs(runtime.currentSeconds(audibleStart) - audibleTime) < 1e-9,
                "chart clock must start at the first audible sample, not the resume-button time");
        require(Math.abs(runtime.currentSeconds(audibleStart + 100_000_000L) - (audibleTime + 0.15)) < 1e-9,
                "resumed chart clock must advance at the audio playback rate");
        require(runtime.rebase(audibleTime + 1.0, audibleStart + 100_000_000L),
                "a deliberate seek must request display-state reconstruction");
    }

    private static void verifyHudTimeRemainsOnAudioAfterPauseSeek() {
        double initialBeatSeconds = 1.5;
        double soughtAudioSeconds = 8.5;
        var pausedSeekTiming = AudioPlaybackTiming.at(0L, soughtAudioSeconds, 1.0);
        require(!pausedSeekTiming.started(), "a paused seek must wait for a new audible clock anchor");
        require(RhythmcMakerClient.selectPlaybackSongTime(pausedSeekTiming.started(), true,
                        soughtAudioSeconds, initialBeatSeconds) == soughtAudioSeconds,
                "paused seek HUD must use the audio position instead of the initial beat");
        require(RhythmcMakerClient.selectPlaybackSongTime(false, true, soughtAudioSeconds, initialBeatSeconds)
                        == soughtAudioSeconds,
                "resume HUD must keep the seek position until the first audible timestamp");
        require(RhythmcMakerClient.selectPlaybackSongTime(false, false, soughtAudioSeconds, initialBeatSeconds)
                        == initialBeatSeconds,
                "inactive playback must retain the configured start beat");
    }

    private static void verifyHudProgressAnimation() {
        double firstFrame = RhythmcMakerClient.easeHudProgress(0.0, 1.0, 1.0 / 60.0);
        require(firstFrame > 0.0 && firstFrame < 1.0, "HUD progress must ease instead of jumping");
        double nextFrame = RhythmcMakerClient.easeHudProgress(firstFrame, 1.0, 1.0 / 60.0);
        require(nextFrame > firstFrame && nextFrame < 1.0, "HUD progress easing must remain smooth and monotonic");
        require(RhythmcMakerClient.easeHudProgress(Double.NaN, 0.75, 1.0 / 60.0) == 0.75,
                "HUD progress must initialize directly to a finite target");
    }

    private static void verifyEditorHudTimeIncludesChartOffset() {
        ChartManifest chart = new ChartManifest();
        chart.bpm = 120.0;
        chart.offsetMillis = 375L;
        chart.bpms.add(new ChartManifest.BpmEvent(0.0, 120.0));
        double songTime = PlaybackCoordinates.songTimeAtBeat(chart, ChartTiming.prepare(chart), 8.0);
        require(Math.abs(songTime - 4.375) < 1e-9,
                "editor HUD song time must include the chart offset");
    }

    private static void verifyHudVisualResources() {
        String[] resources = {
                "/assets/rhythmc_maker/textures/gui/hud_card.png",
                "/assets/rhythmc_maker/textures/gui/hud_wave.png"
        };
        for (String resource : resources) {
            try (var stream = AudioPlaybackSyncRegression.class.getResourceAsStream(resource)) {
                require(stream != null, "HUD visual resource is missing: " + resource);
                require(stream.read() >= 0, "HUD visual resource is empty: " + resource);
            } catch (java.io.IOException exception) {
                throw new AssertionError("HUD visual resource cannot be read: " + resource, exception);
            }
        }
        try (var stream = AudioPlaybackSyncRegression.class.getResourceAsStream("/assets/rhythmc_maker/textures/gui/hud_card.png")) {
            var card = javax.imageio.ImageIO.read(stream);
            require(card.getWidth() >= 768 && card.getHeight() >= 320,
                    "HUD card must use a high-resolution antialiased source");
            require(card.getRGB(0, 0) >>> 24 == 0, "HUD card corners must remain smoothly transparent");
            require(((card.getRGB(card.getWidth() / 2, card.getHeight() / 2) >>> 24) & 0xFF) < 220,
                    "HUD card center must remain translucent instead of becoming a solid panel");
        } catch (java.io.IOException exception) {
            throw new AssertionError("HUD card texture cannot be decoded", exception);
        }
        try (var stream = AudioPlaybackSyncRegression.class.getResourceAsStream(
                "/assets/rhythmc_maker/textures/gui/hud_card.png.mcmeta")) {
            require(stream != null, "HUD card must enable linear filtering for smooth minification");
            String metadata = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            require(metadata.contains("\"blur\":true"), "HUD card texture must use linear filtering");
        } catch (java.io.IOException exception) {
            throw new AssertionError("HUD card filtering metadata cannot be read", exception);
        }
    }

    private static void verifyHudScaleLeavesEnoughRoomForText() {
        float scale = RhythmcMakerClient.hudVisualScale(4.0, 480);
        require(Math.abs(scale - 0.625f) < 0.001f,
                "HUD must remain legible at GUI scale 4 instead of shrinking below its readable size");
        int contentWidth = Math.round((240 - 10 - 24 - 10 - 12) * scale);
        require(contentWidth >= 110,
                "HUD text column must fit the current/total song time without clipping");
        require(Math.round(240 * scale) <= 152,
                "HUD must stay compact on a 480-unit GUI viewport");
        int cardHeight = RhythmcMakerClient.hudPlaybackCardHeight(scale, 2);
        require(Math.round(cardHeight * scale) >= Math.round(52 * scale) + 2 * 10 + 6,
                "HUD card height must contain all wrapped chart detail lines without overflow");
    }

    private static void verifyAudioAuthoritativePlaybackTime() {
        ChartManifest chart = new ChartManifest();
        chart.bpm = 120.0;
        chart.offsetMillis = 375L;
        chart.bpms.add(new ChartManifest.BpmEvent(0.0, 120.0));
        ChartTiming.Prepared timing = ChartTiming.prepare(chart);
        double target = PlaybackCoordinates.songTimeAtBeat(chart, timing, 8.0);
        require(Math.abs(target - 4.375) < 1e-9, "seek target must include chart offset");

        long now = 2_000_000_000L;
        var runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.running(
                1.0, now - 1_000_000_000L, 1.0, java.util.List.of(), java.util.List.of(), 0);
        runtime.rebase(target, now);
        require(Math.abs(runtime.currentSeconds(now) - target) < 1e-9,
                "audio-authoritative seek must immediately rebase the chart clock");
        runtime.pause(now);
        runtime.rebase(2.375, now + 1_000_000L);
        require(Math.abs(runtime.currentSeconds(now + 1_000_000L) - 2.375) < 1e-9,
                "audio-authoritative pause correction must remain frozen at the audio time");
    }

    private static void verifyWsolaPreservesPitch() {
        float sampleRate = 44_100.0f;
        byte[] pcm = stereoSine(440.0, 1.5, 12_000.0, sampleRate);
        short[] slow = stretchAll(pcm, 0.5, sampleRate);
        short[] fast = stretchAll(pcm, 2.0, sampleRate);
        require(Math.abs(slow.length - 3.0 * sampleRate) < 0.1 * sampleRate,
                "WSOLA half-speed output length is incorrect: " + slow.length);
        require(Math.abs(fast.length - 0.75 * sampleRate) < 0.1 * sampleRate,
                "WSOLA double-speed output length is incorrect: " + fast.length);
        require(Math.abs(crossingFrequency(slow, (int) (0.2 * sampleRate),
                (int) (2.8 * sampleRate), sampleRate) - 440.0) < 5.0,
                "half-speed playback changed pitch");
        require(Math.abs(crossingFrequency(fast, (int) (0.1 * sampleRate),
                (int) (0.7 * sampleRate), sampleRate) - 440.0) < 7.0,
                "double-speed playback changed pitch");
    }

    private static byte[] stereoSine(double hz, double seconds, double amplitude, float sampleRate) {
        int frames = (int) (seconds * sampleRate);
        byte[] pcm = new byte[frames * 4];
        for (int frame = 0; frame < frames; frame++) {
            short value = (short) Math.round(amplitude
                    * Math.sin(2.0 * Math.PI * hz * frame / sampleRate));
            for (int channel = 0; channel < 2; channel++) {
                int index = frame * 4 + channel * 2;
                pcm[index] = (byte) value;
                pcm[index + 1] = (byte) (value >> 8);
            }
        }
        return pcm;
    }

    private static short[] stretchAll(byte[] pcm, double rate, float sampleRate) {
        TimeStretcher stretcher = new TimeStretcher(pcm, 2, sampleRate);
        int chunkFrames = stretcher.hop() * 4;
        byte[] chunk = new byte[chunkFrames * 4];
        java.util.ArrayList<Short> output = new java.util.ArrayList<>();
        while (true) {
            int frames = stretcher.produce(chunk, chunkFrames, rate);
            if (frames == 0) break;
            for (int frame = 0; frame < frames; frame++) {
                output.add((short) ((chunk[frame * 4 + 1] << 8) | (chunk[frame * 4] & 0xFF)));
            }
        }
        short[] samples = new short[output.size()];
        for (int index = 0; index < samples.length; index++) samples[index] = output.get(index);
        return samples;
    }

    private static double crossingFrequency(short[] samples, int from, int to, float sampleRate) {
        int crossings = 0;
        int first = -1;
        int last = -1;
        for (int index = Math.max(1, from); index < Math.min(to, samples.length); index++) {
            if (samples[index - 1] < 0 && samples[index] >= 0) {
                crossings++;
                if (first < 0) first = index;
                last = index;
            }
        }
        return crossings < 2 ? 0.0 : (crossings - 1) * sampleRate / (double) (last - first);
    }

    private static void verifyRealAudioStartup(Path audioPath) {
        double startSeconds = 0.5;
        try (InternalAudioEngine engine = new InternalAudioEngine()) {
            var loading = engine.open(audioPath, 0.0, 1.0, 0.01, false);
            engine.seek(0.75, false, 2.0);
            engine.pause();
            engine.seek(0.5, false, 0.5);
            loading.join();
            require(engine.durationSeconds() > 1.0 && Math.abs(engine.seconds() - 0.5) < 1.0 / 44_100.0 && !engine.isPlaying(),
                    "decode completion must honor the last frozen seek without losing PCM: duration=" + engine.durationSeconds()
                            + ", seconds=" + engine.seconds() + ", playing=" + engine.isPlaying());
            engine.open(audioPath, startSeconds, 1.0, 0.01, true).join();
            awaitPlaying(engine);
            require(engine.durationSeconds() > 1.0,
                    "audio conversion produced an invalid duration: " + engine.durationSeconds());
            AudioPlaybackTiming timing = AudioPlaybackTiming.at(System.nanoTime(), engine.seconds(), 1.0);
            sleepMillis(250L);
            double chartSeconds = timing.songTimeAtNanos(System.nanoTime());
            double audioSeconds = engine.seconds();
            System.out.printf("real audio startup: requested=%.3f chart=%.3f audio=%.3f duration=%.3f output=%s%n",
                    startSeconds, chartSeconds, audioSeconds, engine.durationSeconds(), engine.transportState());
            require(Math.abs(chartSeconds - audioSeconds) < 0.08,
                    "chart clock diverged after audible startup: chart=" + chartSeconds
                            + ", audio=" + audioSeconds);

            double seekSeconds = Math.min(120.0, engine.durationSeconds() * 0.5);
            engine.seek(seekSeconds, true);
            awaitPlaying(engine);
            AudioPlaybackTiming seekTiming = AudioPlaybackTiming.at(
                    System.nanoTime(), engine.seconds(), 1.0);
            sleepMillis(250L);
            double seekChartSeconds = seekTiming.songTimeAtNanos(System.nanoTime());
            double seekAudioSeconds = engine.seconds();
            require(seekAudioSeconds > seekSeconds && seekAudioSeconds < seekSeconds + 2.0,
                    "sample-frame seek did not start near the target: " + engine.transportState());
            require(Math.abs(seekChartSeconds - seekAudioSeconds) < 0.08,
                    "chart clock diverged after sample-frame seek: chart=" + seekChartSeconds
                            + ", audio=" + seekAudioSeconds);

            engine.stop();
            long cacheOpenStarted = System.nanoTime();
            engine.open(audioPath, startSeconds, 1.0, 0.01, true).join();
            long cacheOpenMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cacheOpenStarted);
            require(cacheOpenMillis < 1_000L,
                    "unchanged PCM was decoded again instead of reusing the in-memory cache: "
                            + cacheOpenMillis + "ms");
            awaitPlaying(engine);
            engine.seek(1.0, true, 2.0);
            awaitPlaying(engine);
            double before = engine.seconds();
            sleepMillis(300L);
            require(Math.abs(engine.seconds() - before - 0.6) < 0.12, "seek must apply the new PCM rate");
            if (engine.durationSeconds() > 60.0) {
                verifyTransportRate(engine, audioPath, 0.5, 0.15);
                verifyTransportRate(engine, audioPath, 2.0, 0.60);
            }
            if (engine.durationSeconds() > 2.0) verifyAudibleChartFrame(engine);
            engine.seek(engine.durationSeconds() - 0.3, true, 1.0);
            long tailStart = System.nanoTime();
            while (!engine.isAtEnd() && System.nanoTime() - tailStart < 3_000_000_000L) sleepMillis(2);
            require(engine.isAtEnd() && System.nanoTime() - tailStart >= 250_000_000L,
                    "EOF must follow playback of the last PCM buffers: " + engine.transportState());
        }
    }

    private static void verifyTransportRate(InternalAudioEngine engine, Path audioPath,
                                            double rate, double expectedAdvance) {
        engine.stop();
        engine.open(audioPath, 120.0, rate, 0.01, true).join();
        awaitPlaying(engine);
        double before = engine.seconds();
        sleepMillis(300L);
        double advanced = engine.seconds() - before;
        require(Math.abs(advanced - expectedAdvance) < 0.1,
                "transport rate " + rate + " advanced " + advanced
                        + " seconds in 300ms; expected about " + expectedAdvance);
    }

    private static void verifyAudibleChartFrame(InternalAudioEngine engine) {
        ChartManifest chart = new ChartManifest();
        chart.bpm = 120;
        chart.bpms = java.util.List.of(new ChartManifest.BpmEvent(0, 120), new ChartManifest.BpmEvent(2, 60));
        chart.offsetMillis = 125;
        var track = new ChartManifest.Track(0);
        track.xTransformEvents.add(new ChartManifest.NumEvent(2, 3, 0, 1, 0));
        chart.tracks = java.util.List.of(track);
        var score = new cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore(chart, 1);
        double due = score.secondsAt(2.5);
        engine.seek(score.secondsAt(1.5), true, 2);
        awaitPlaying(engine);
        var runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.running(engine.seconds(), System.nanoTime(), 2,
                java.util.List.of(due), java.util.List.of(due), 1);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            long now = System.nanoTime();
            var step = runtime.advance(now, 8, 8);
            require(step.frame().noteIndexes().equals(step.frame().effectIndexes()), "on-beat note and effect split");
            if (!step.frame().noteIndexes().isEmpty()) {
                double error = engine.seconds() - due;
                require(Math.abs(error) < .12, "audio/chart marker error at 2x: " + error);
                require(score.track(0).poseAt(score.beatAt(step.displaySeconds())).x() > .5, "missing track render lead");
                System.out.printf("2x BPM-crossing note/effect marker: source error=%+.1fms%n", error * 1000);
                return;
            }
            sleepMillis(5);
        }
        throw new AssertionError("missing audible chart marker");
    }

    private static void awaitPlaying(InternalAudioEngine engine) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!engine.isPlaying() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        require(engine.isPlaying(), "real audio engine did not enter the running state: "
                + engine.transportState());
    }

    private static void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("audio probe interrupted", exception);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
