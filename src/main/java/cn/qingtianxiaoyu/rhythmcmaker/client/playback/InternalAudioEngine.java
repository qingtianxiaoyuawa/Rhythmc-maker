package cn.qingtianxiaoyu.rhythmcmaker.client.playback;


import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Decodes the song once into PCM and feeds a dedicated Java Sound worker.
 *
 * <p>The transport position is measured in source sample frames, so a seek
 * never needs to reopen or decode the file. Every transport change increments
 * {@code generation}; the worker discards any queued audio from an older
 * generation before writing new samples.</p>
 */
public final class InternalAudioEngine implements AutoCloseable {
    private static final int BLOCK_FRAMES = 1024;
    private static final long COMMAND_SETTLE_NANOS = 25_000_000L;
    private static final byte[] EMPTY_PCM = new byte[0];

    private final Object lock = new Object();
    private final ExecutorService decodeWorker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "rhythmc-maker-audio-decode");
        thread.setDaemon(true);
        return thread;
    });
    private final Thread outputWorker;

    private volatile byte[] pcm = EMPTY_PCM;
    private volatile cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion region;
    private final java.util.ArrayDeque<Boundary> boundaries = new java.util.ArrayDeque<>();
    private record Boundary(long tail,long restart,long last){}
    private long loopSerial;
    private boolean inGap,rangeEnded;
    public void region(cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion next){
        synchronized(lock){
            if(java.util.Objects.equals(region,next))return;
            boolean live=requestedPlaying&&loaded;
            double at=live?currentSecondsLocked():0;
            region=next;rangeEnded=false;inGap=false;
            loopSerial=0;
            if(next==null)cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion.clear();
            else next.publish(loopSerial,at);
            if(live)seek(next!=null&&at>=next.until()?next.from():at,true,playbackRate);
        }
    }
    private void stopRange(){
        rangeEnded=false;inGap=false;
        if(region!=null){region=null;cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion.clear();}
    }
    private volatile boolean loaded;
    private volatile float sampleRate = 44_100.0f;
    private volatile int channels = 2;
    private volatile int frameBytes = 4;
    private volatile long frameCount;
    private Path cachedPath;
    private long cachedFileSize = -1L;
    private long cachedModifiedMillis = -1L;
    private DecodedPcm cachedDecodedPcm;
    private Path decodingPath;
    private long decodingFileSize = -1L;
    private long decodingModifiedMillis = -1L;
    private CompletableFuture<DecodedPcm> decodingFuture;

    private volatile long generation;
    private long decodeGeneration;
    private volatile long seekFrame;
    private volatile long seekCommandNanos;
    private volatile double playbackRate = 1.0;
    private volatile double volumeMultiplier = 1.0;
    private volatile boolean requestedPlaying;
    private volatile boolean settled;
    private volatile boolean audibleStarted;
    private volatile double frozenSeconds;
    private volatile Throwable outputFailure;
    private TimeStretcher timeStretcher;
    private byte[] timeStretcherPcm;

    private volatile AudioPcmOutput output;
    private volatile long audibleFrame;
    private volatile long audibleSnapshotNanos;
    private volatile boolean outputActive;
    private volatile boolean running = true;

    private final boolean analyzeWaveform;
    public InternalAudioEngine(){this(false);}
    public InternalAudioEngine(boolean analyzeWaveform) {
        this.analyzeWaveform=analyzeWaveform;
        outputWorker = new Thread(this::runOutputLoop, "rhythmc-maker-audio-output");
        outputWorker.setDaemon(true);
        outputWorker.start();
    }

    public CompletableFuture<Void> open(Path path, double startSeconds, double rate, double volume, boolean play) {
        Path normalizedPath = path.toAbsolutePath().normalize();
        long fileSize = fileSize(normalizedPath);
        long modifiedMillis = modifiedMillis(normalizedPath);
        long requestGeneration;
        CompletableFuture<DecodedPcm> decodeFuture;
        synchronized (lock) {
            playbackRate = normalizedRate(rate);
            volumeMultiplier = Math.max(0.01, Math.min(4.0, volume));
            rangeEnded=false;inGap=false;
            requestedPlaying = play;
            frozenSeconds = Math.max(0.0, startSeconds);
            seekFrame = 0L;
            seekCommandNanos = System.nanoTime();
            requestGeneration = ++decodeGeneration;
            ++generation;
            settled = false;
            audibleStarted = false;
            outputActive = false;
            audibleSnapshotNanos = 0L;
            outputFailure = null;
            if (cachedDecodedPcm != null
                    && normalizedPath.equals(cachedPath)
                    && cachedFileSize == fileSize
                    && cachedModifiedMillis == modifiedMillis) {
                applyDecodedPcmLocked(cachedDecodedPcm);
                return CompletableFuture.completedFuture(null);
            }
            pcm = EMPTY_PCM;
            frameCount = 0L;
            loaded = false;
            if (decodingFuture == null || decodingFuture.isCompletedExceptionally()
                    || !normalizedPath.equals(decodingPath)
                    || decodingFileSize != fileSize || decodingModifiedMillis != modifiedMillis) {
                if(analyzeWaveform)AudioWave.reset();
                decodingPath = normalizedPath;
                decodingFileSize = fileSize;
                decodingModifiedMillis = modifiedMillis;
                decodingFuture = CompletableFuture.supplyAsync(() -> {
                    try {
                        return decode(normalizedPath);
                    } catch (Exception exception) {
                        throw new CompletionException(new IOException("内部音频引擎无法解码音频：" + path, exception));
                    }
                }, decodeWorker);
                CompletableFuture<DecodedPcm> submitted = decodingFuture;
                submitted.whenComplete((decoded, failure) -> {
                    if (failure != null) return;
                    synchronized (lock) {
                        if (!running || submitted != decodingFuture) return;
                        if(analyzeWaveform)AudioWave.request(decoded);
                        cachedPath = normalizedPath;
                        cachedFileSize = fileSize;
                        cachedModifiedMillis = modifiedMillis;
                        cachedDecodedPcm = decoded;
                    }
                });
            }
            decodeFuture = decodingFuture;
        }
        return decodeFuture.thenAccept(decoded -> {
            synchronized (lock) {
                if (requestGeneration == decodeGeneration) applyDecodedPcmLocked(decoded);
            }
        }).whenComplete((ignored, failure) -> {
            if (failure == null) return;
            synchronized (lock) {
                if (requestGeneration == decodeGeneration) requestedPlaying = false;
            }
        });
    }
    public void seek(double seconds, boolean play) {
        synchronized (lock) {
            seek(seconds, play, playbackRate);
        }
    }

    public void seek(double seconds, boolean play, double rate) {
        synchronized (lock) {
            playbackRate = normalizedRate(rate);
            rangeEnded=false;inGap=false;
            requestedPlaying = play;
            frozenSeconds = Double.isFinite(seconds) ? Math.max(0.0, seconds) : 0.0;
            if (loaded) frozenSeconds = clampSeconds(frozenSeconds);
            seekFrame = frameAtSeconds(frozenSeconds, sampleRate);
            seekCommandNanos = System.nanoTime();
            ++generation;
            settled = false;
            audibleStarted = false;
            outputActive = false;
            audibleSnapshotNanos = 0L;
        }
    }

    public void stop() {
        synchronized (lock) {
            ++decodeGeneration;
            stopRange();
            requestedPlaying = false;
            frozenSeconds = 0.0;
            seekFrame = 0L;
            seekCommandNanos = System.nanoTime();
            ++generation;
            settled = false;
            audibleStarted = false;
            outputActive = false;
            audibleSnapshotNanos = 0L;
        }
    }

    public void pause() {
        synchronized (lock) {
            frozenSeconds = audibleSecondsLocked();
            requestedPlaying = false;
            seekFrame = frameAtSeconds(frozenSeconds, sampleRate);
            seekCommandNanos = System.nanoTime();
            ++generation;
            settled = false;
            audibleStarted = false;
            outputActive = false;
            audibleSnapshotNanos = 0L;
        }
    }

    public void resume() {
        synchronized (lock) {
            requestedPlaying = true;
            seekFrame = frameAtSeconds(frozenSeconds, sampleRate);
            seekCommandNanos = System.nanoTime();
            ++generation;
            settled = false;
            audibleStarted = false;
            outputActive = false;
            audibleSnapshotNanos = 0L;
        }
    }

    /**
     * Audible source position. Frames still buffered by the output device are
     * excluded, so callers compare chart time against what the player hears.
     */
    public double seconds() {
        synchronized (lock) {
            return currentSecondsLocked();
        }
    }

    public double durationSeconds() {
        float rate = sampleRate;
        return rate <= 0.0f ? 0.0 : frameCount / (double) rate;
    }

    public boolean isPlaying() {
        return requestedPlaying && audibleStarted && outputActive;
    }

    public boolean isAtEnd() {
        synchronized (lock) {
            return loaded && !requestedPlaying && (rangeEnded||frozenSeconds >= durationSeconds());
        }
    }

    public boolean isSettled() {
        return requestedPlaying && settled && audibleStarted
                && System.nanoTime() - seekCommandNanos >= COMMAND_SETTLE_NANOS;
    }

    public Throwable outputFailure() {
        return outputFailure;
    }

    public String transportState() {
        synchronized (lock) {
            return "requested=" + requestedPlaying
                    + ", audibleStarted=" + audibleStarted
                    + ", settled=" + settled
                    + ", outputActive=" + outputActive
                    + ", audibleFrame=" + audibleFrame
                    + ", output=" + (output == null ? "none" : output.describe())
                    + ", frameCount=" + frameCount
                    + ", failure=" + outputFailure;
        }
    }

    public static long frameAtSeconds(double seconds, float sampleRate) {
        if (!Double.isFinite(seconds) || !Float.isFinite(sampleRate) || sampleRate <= 0.0f) return 0L;
        return Math.max(0L, Math.round(Math.max(0.0, seconds) * sampleRate));
    }

    public static double secondsAtFrame(long frame, float sampleRate) {
        if (frame <= 0L || !Float.isFinite(sampleRate) || sampleRate <= 0.0f) return 0.0;
        return frame / (double) sampleRate;
    }

    public static double sourceFramesAtOutputFrames(long outputFrames, double rate) {
        if (outputFrames <= 0L) return 0.0;
        return outputFrames * normalizedRate(rate);
    }

    public static long audibleSourceFrame(long nextSourceFrame, long pendingOutputFrames, double rate) {
        if (nextSourceFrame <= 0L || pendingOutputFrames <= 0L) return Math.max(0L, nextSourceFrame);
        return Math.max(0L, nextSourceFrame - Math.round(pendingOutputFrames * normalizedRate(rate)));
    }

    public static double gainDecibels(double volumeMultiplier) {
        double normalized = Math.max(0.01, Math.min(4.0, volumeMultiplier));
        return 20.0 * Math.log10(normalized);
    }

    private double currentSecondsLocked() {
        if (!requestedPlaying || audibleSnapshotNanos <= 0L) return frozenSeconds;
        if(inGap&&region!=null)return region.until();
        long elapsed = Math.max(0L, Math.min(100_000_000L, System.nanoTime() - audibleSnapshotNanos));
        long extrapolatedFrame = audibleFrame
                + Math.round(elapsed / 1.0e9 * sampleRate * playbackRate);
        return Math.min(region==null?durationSeconds():Math.min(region.until(),durationSeconds()), secondsAtFrame(extrapolatedFrame, sampleRate));
    }

    private double audibleSecondsLocked() {
        return sampleRate <= 0.0f || audibleSnapshotNanos <= 0L ? frozenSeconds
                : Math.min(durationSeconds(), secondsAtFrame(audibleFrame, sampleRate));
    }

    private void runOutputLoop() {
        AudioPcmOutput currentOutput = null;
        int openChannels = -1;
        float openRate = -1.0f;
        long activeGeneration = Long.MIN_VALUE;
        long generationOutputFrames = 0L;
        long silenceLeft=0;
        byte[] buffer = new byte[BLOCK_FRAMES * 4 * 2];

        while (running) {
            boolean play;
            long requestedGeneration;
            long requestedFrame;
            double rate;
            float rateHz;
            int channelCount;
            synchronized (lock) {
                play = requestedPlaying;
                requestedGeneration = generation;
                requestedFrame = seekFrame;
                rate = playbackRate;
                rateHz = sampleRate;
                channelCount = channels;
            }

            if (!play) {
                if (currentOutput != null && activeGeneration != Long.MIN_VALUE) {
                    stopAndFlush(currentOutput);
                }
                activeGeneration = Long.MIN_VALUE;
                generationOutputFrames = 0L;
                audibleStarted = false;
                outputActive = false;
                settled = false;
                audibleSnapshotNanos = 0L;
                sleep(5L);
                continue;
            }
            if (!loaded) {
                if (currentOutput != null && activeGeneration != Long.MIN_VALUE) stopAndFlush(currentOutput);
                activeGeneration = Long.MIN_VALUE;
                generationOutputFrames = 0L;
                audibleStarted = false;
                outputActive = false;
                settled = false;
                audibleSnapshotNanos = 0L;
                sleep(2L);
                continue;
            }

            try {
                if (currentOutput == null || Float.compare(openRate, rateHz) != 0 || openChannels != channelCount) {
                    if (currentOutput != null) closeLine(currentOutput);
                    currentOutput = AudioPcmOutput.open(rateHz, channelCount);
                    output = currentOutput;
                    openRate = rateHz;
                    openChannels = channelCount;
                    activeGeneration = Long.MIN_VALUE;
                }

                if (activeGeneration != requestedGeneration) {
                    stopAndFlush(currentOutput);
                    activeGeneration = requestedGeneration;
                    boundaries.clear();silenceLeft=0;
                    generationOutputFrames = 0L;
                    audibleStarted = false;
                    outputActive = false;
                    settled = false;
                    audibleSnapshotNanos = 0L;
                    if (timeStretcher != null) timeStretcher.reset(requestedFrame);
                }

                int writableFrames = currentOutput.writableFrames();
                if (writableFrames <= 0) {
                    publishTransportState(currentOutput, activeGeneration, requestedGeneration,
                            generationOutputFrames);
                    sleep(2L);
                    continue;
                }

                boolean stretched = Math.abs(rate - 1.0) > 1.0e-3;
                int framesToWrite = Math.min(BLOCK_FRAMES, writableFrames);
                if (stretched) {
                    if (timeStretcher == null || timeStretcherPcm != pcm) {
                        timeStretcher = new TimeStretcher(pcm, channels, sampleRate);
                        timeStretcherPcm = pcm;
                        timeStretcher.reset(requestedFrame);
                    }
                    if (framesToWrite < timeStretcher.hop()) {
                        publishTransportState(currentOutput, activeGeneration, requestedGeneration,
                                generationOutputFrames);
                        sleep(2L);
                        continue;
                    }
                }
                var window=region;
                long limit=window==null?frameCount:Math.min(frameCount,frameAtSeconds(window.until(),rateHz));
                if(silenceLeft>0){
                    int n=(int)Math.min(framesToWrite,silenceLeft);
                    java.util.Arrays.fill(buffer,0,n*frameBytes,(byte)0);
                    int wrote=currentOutput.write(buffer,0,n);
                    if(wrote<=0){sleep(2L);continue;}
                    silenceLeft-=wrote;generationOutputFrames+=wrote;
                    publishTransportState(currentOutput,activeGeneration,requestedGeneration,generationOutputFrames);
                    continue;
                }
                int availableSourceFrames = (int) Math.max(0L, limit - requestedFrame);
                if(availableSourceFrames==0&&window!=null&&window.loop()&&frameAtSeconds(window.from(),rateHz)<limit){
                    long start=frameAtSeconds(window.from(),rateHz);
                    silenceLeft=Math.round(window.gap()*rateHz);
                    boundaries.addLast(new Boundary(generationOutputFrames,generationOutputFrames+silenceLeft,limit));
                    synchronized(lock){if(activeGeneration==generation)seekFrame=start;}
                    if(stretched)timeStretcher.reset(start);
                    continue;
                }
                if (availableSourceFrames <= 0) {
                    finishAfterDrain(currentOutput, activeGeneration, generationOutputFrames);
                    sleep(5L);
                    continue;
                }

                int framesPrepared;
                double nextSourceFrame;
                if (stretched) {
                    framesPrepared = timeStretcher.produce(buffer, framesToWrite, rate);
                    nextSourceFrame = timeStretcher.sourcePosition();
                    if(window!=null&&nextSourceFrame>=limit){
                        framesPrepared=Math.min(framesPrepared,Math.max(1,(int)Math.round(availableSourceFrames/rate)));
                        nextSourceFrame=limit;
                    }
                } else {
                    framesPrepared = copyPcmBlock(buffer, requestedFrame, framesToWrite,
                            Math.min(framesToWrite, availableSourceFrames));
                    nextSourceFrame = requestedFrame + framesPrepared;
                }
                if (framesPrepared <= 0) {
                    if(window!=null&&window.loop()&&requestedFrame<limit){
                        synchronized(lock){if(activeGeneration==generation)seekFrame=limit;}
                        continue;
                    }
                    finishAfterDrain(currentOutput, activeGeneration, generationOutputFrames);
                    sleep(5L);
                    continue;
                }
                applyVolume(buffer, framesPrepared * frameBytes, volumeMultiplier);
                int wroteFrames = currentOutput.write(buffer, 0, framesPrepared);
                if (wroteFrames <= 0) {
                    sleep(2L);
                    continue;
                }
                generationOutputFrames += wroteFrames;
                synchronized (lock) {
                    if (activeGeneration == generation) {
                        seekFrame = Math.min(frameCount, Math.round(nextSourceFrame));
                    }
                }
                publishTransportState(currentOutput, activeGeneration, requestedGeneration,
                        generationOutputFrames);
            } catch (RuntimeException exception) {
                if (currentOutput != null) closeLine(currentOutput);
                currentOutput = null;
                output = null;
                activeGeneration = Long.MIN_VALUE;
                generationOutputFrames = 0L;
                synchronized (lock) {
                    if (generation == requestedGeneration) {
                        outputFailure = exception;
                        requestedPlaying = settled = audibleStarted = outputActive = false;
                        audibleSnapshotNanos = 0L;
                    }
                }
                sleep(20L);
            }
        }
        if (currentOutput != null) closeLine(currentOutput);
    }

    private int copyPcmBlock(byte[] target, long sourceFrame, int requestedFrames, int maximumFrames) {
        int frames = Math.max(0, Math.min(requestedFrames, maximumFrames));
        if (frames <= 0) return 0;
        int byteCount = frames * frameBytes;
        int sourceOffset = Math.toIntExact(sourceFrame * frameBytes);
        System.arraycopy(pcm, sourceOffset, target, 0, byteCount);
        return frames;
    }

    private void publishTransportState(AudioPcmOutput currentOutput, long activeGeneration,
                                       long requestedGeneration, long generationOutputFrames) {
        if (activeGeneration != requestedGeneration) return;
        long pendingFrames = currentOutput.pendingFrames();
        synchronized (lock) {
            if (activeGeneration != generation || !requestedPlaying || generationOutputFrames <= pendingFrames) return;
            audibleStarted = settled = outputActive = true;
            long played=generationOutputFrames-pendingFrames;
            while(!boundaries.isEmpty()&&played>=boundaries.peekFirst().restart()){
                boundaries.removeFirst();++loopSerial;
            }
            var next=boundaries.peekFirst();
            inGap=next!=null&&played>=next.tail();
            audibleFrame=next==null?audibleSourceFrame(seekFrame,pendingFrames,playbackRate)
                    :audibleSourceFrame(next.last(),Math.max(0,next.tail()-played),playbackRate);
            if(region!=null)region.publish(loopSerial,secondsAtFrame(audibleFrame,sampleRate));
            audibleSnapshotNanos = System.nanoTime();
        }
    }

    private void finishAfterDrain(AudioPcmOutput currentOutput, long activeGeneration, long generationOutputFrames) {
        currentOutput.submitTail();
        if (currentOutput.pendingFrames() > 0) {
            publishTransportState(currentOutput, activeGeneration, activeGeneration, generationOutputFrames);
            return;
        }
        synchronized (lock) {
            if (activeGeneration == generation) {
                requestedPlaying = false;
                rangeEnded=region!=null;
                frozenSeconds=region==null?durationSeconds():Math.min(region.until(),durationSeconds());
                seekFrame=frameAtSeconds(frozenSeconds,sampleRate);
            }
        }
    }

    private static void stopAndFlush(AudioPcmOutput currentOutput) {
        currentOutput.discard();
    }

    private static void closeLine(AudioPcmOutput currentOutput) {
        try {
            currentOutput.close();
        } catch (RuntimeException ignored) {
        }
    }

    static DecodedPcm decode(Path path) throws IOException, javax.sound.sampled.UnsupportedAudioFileException {
        if (isMpegAudio(path)) return decodeMp3(path);
       try (AudioInputStream source = openSource(path)) {
            AudioFormat sourceFormat = source.getFormat();
            AudioFormat pcm16 = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                    sourceFormat.getSampleRate(), 16, sourceFormat.getChannels(), sourceFormat.getChannels() * 2,
                    sourceFormat.getSampleRate(), false);
            AudioFormat targetFormat = AudioSystem.isConversionSupported(pcm16, sourceFormat) ? pcm16
                    : java.util.Arrays.stream(AudioSystem.getTargetFormats(AudioFormat.Encoding.PCM_SIGNED, sourceFormat))
                            .filter(format -> format.getChannels() == sourceFormat.getChannels()
                                    && format.getSampleRate() > 0.0f && format.getFrameSize() > 0
                                    && (format.getSampleSizeInBits() == 8 || format.getSampleSizeInBits() == 16
                                        || format.getSampleSizeInBits() == 24 || format.getSampleSizeInBits() == 32))
                            .findFirst().orElseThrow(() -> new javax.sound.sampled.UnsupportedAudioFileException(
                                    "No PCM decoder for " + sourceFormat.getEncoding()));
            try (AudioInputStream converted = AudioSystem.getAudioInputStream(targetFormat, source);
                 AudioInputStream decoded = new AudioInputStream(converted, targetFormat, AudioSystem.NOT_SPECIFIED)) {
                byte[] bytes = toPcm16(decoded.readAllBytes(), targetFormat);
                int channels = targetFormat.getChannels();
                if (channels > 2) {
                    bytes = downmixPcm16ToStereo(bytes, channels);
                    channels = 2;
                }
                int frameSize = channels * 2;
                int completeLength = bytes.length - Math.floorMod(bytes.length, frameSize);
                if (completeLength <= 0) throw new IOException("音频解码结果为空");
                if (completeLength != bytes.length) bytes = java.util.Arrays.copyOf(bytes, completeLength);
                return new DecodedPcm(bytes, targetFormat.getSampleRate(), channels);
            }
        }
    }

    static byte[] toPcm16(byte[] source, AudioFormat format) throws IOException {
        int bits = format.getSampleSizeInBits();
        if (bits == 16) return source;
        int sourceBytes = (bits + 7) / 8;
        int frameBytes = format.getFrameSize();
        int channels = format.getChannels();
        if (sourceBytes < 1 || sourceBytes > 4 || format.getEncoding() != AudioFormat.Encoding.PCM_SIGNED
                || frameBytes <= 0 || channels <= 0 || sourceBytes * channels > frameBytes) {
            throw new IOException("Unsupported PCM sample format: " + format);
        }
        int frames = source.length / frameBytes;
        byte[] result = new byte[frames * channels * 2];
        for (int frame = 0; frame < frames; frame++) for (int channel = 0; channel < channels; channel++) {
            int offset = frame * frameBytes + channel * sourceBytes;
            long sample = 0L;
            for (int byteIndex = 0; byteIndex < sourceBytes; byteIndex++) {
                int shift = format.isBigEndian() ? (sourceBytes - 1 - byteIndex) * 8 : byteIndex * 8;
                sample |= (long) (source[offset + byteIndex] & 0xFF) << shift;
            }
            int significantBits = Math.min(bits, sourceBytes * 8);
            sample >>= sourceBytes * 8 - significantBits;
            if ((sample & (1L << (significantBits - 1))) != 0) sample |= (-1L << significantBits);
            short pcm = (short) (sample >> Math.max(0, significantBits - 16));
            int targetOffset = (frame * channels + channel) * 2;
            result[targetOffset] = (byte) pcm;
            result[targetOffset + 1] = (byte) (pcm >> 8);
        }
        return result;
    }

    static byte[] downmixPcm16ToStereo(byte[] source, int channels) {
        if (channels <= 2) return source;
        int frames = source.length / (channels * 2);
        byte[] result = new byte[frames * 4];
        for (int frame = 0; frame < frames; frame++) {
            long left = 0L, right = 0L;
            int leftCount = 0, rightCount = 0;
            for (int channel = 0; channel < channels; channel++) {
                if (channel == 3) continue;
                int offset = (frame * channels + channel) * 2;
                short sample = (short) ((source[offset] & 0xFF) | (source[offset + 1] << 8));
                if (channel == 2) { left += sample; right += sample; leftCount++; rightCount++; }
                else if ((channel & 1) == 0) { left += sample; leftCount++; }
                else { right += sample; rightCount++; }
            }
            short leftSample = (short) Math.clamp(left / Math.max(1, leftCount), Short.MIN_VALUE, Short.MAX_VALUE);
            short rightSample = (short) Math.clamp(right / Math.max(1, rightCount), Short.MIN_VALUE, Short.MAX_VALUE);
            int offset = frame * 4;
            result[offset] = (byte) leftSample;
            result[offset + 1] = (byte) (leftSample >> 8);
            result[offset + 2] = (byte) rightSample;
            result[offset + 3] = (byte) (rightSample >> 8);
        }
        return result;
    }
    private static boolean isMpegAudio(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            byte[] header = input.readNBytes(4);
            if (header.length >= 4 && header[0] == 'f' && header[1] == 'L' && header[2] == 'a' && header[3] == 'C') return false;
            return header.length >= 3 && header[0] == 'I' && header[1] == 'D' && header[2] == '3'
                    || header.length >= 2 && (header[0] & 0xFF) == 0xFF && (header[1] & 0xE0) == 0xE0;
        }
    }

    private static DecodedPcm decodeMp3(Path path) throws IOException {
        Decoder decoder = new Decoder();
        ByteArrayOutputStream pcm = new ByteArrayOutputStream(1 << 20);
        int sampleRate = 0;
        int channels = 0;
        try (InputStream input = new BufferedInputStream(Files.newInputStream(path), 64 * 1024)) {
            Bitstream bitstream = new Bitstream(input);
            while (true) {
                Header header = bitstream.readFrame();
                if (header == null) break;
                SampleBuffer samples = (SampleBuffer) decoder.decodeFrame(header, bitstream);
                if (sampleRate == 0) {
                    sampleRate = samples.getSampleFrequency();
                    channels = samples.getChannelCount();
                }
                short[] values = samples.getBuffer();
                for (int index = 0; index < samples.getBufferLength(); index++) {
                    int sample = values[index];
                    pcm.write(sample & 0xFF);
                    pcm.write((sample >> 8) & 0xFF);
                }
                bitstream.closeFrame();
            }
        } catch (javazoom.jl.decoder.JavaLayerException exception) {
            throw new IOException("MP3 解码失败：" + path, exception);
        }
        byte[] bytes = pcm.toByteArray();
        if (bytes.length == 0 || sampleRate <= 0 || channels <= 0) throw new IOException("MP3 解码结果为空：" + path);
        return new DecodedPcm(bytes, sampleRate, channels);
    }
    private static AudioInputStream openSource(Path path)
            throws IOException, javax.sound.sampled.UnsupportedAudioFileException {
        return AudioSystem.getAudioInputStream(path.toFile());
    }

    private static void applyVolume(byte[] samples, int byteCount, double multiplier) {
        if (Math.abs(multiplier - 1.0) < 0.0001) return;
        double gain = Math.max(0.01, Math.min(4.0, multiplier));
        for (int index = 0; index + 1 < byteCount; index += 2) {
            int sample = (short) ((samples[index] & 0xFF) | (samples[index + 1] << 8));
            int scaled = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, (int) Math.round(sample * gain)));
            samples[index] = (byte) scaled;
            samples[index + 1] = (byte) (scaled >> 8);
        }
    }

    private static double normalizedRate(double rate) {
        return Double.isFinite(rate) ? Math.max(0.01, rate) : 1.0;
    }

    private double clampSeconds(double seconds) {
        return Math.max(0.0, Math.min(durationSeconds(), Double.isFinite(seconds) ? seconds : 0.0));
    }

    private void applyDecodedPcmLocked(DecodedPcm decoded) {
        pcm = decoded.bytes();
        sampleRate = decoded.sampleRate();
        channels = decoded.channels();
        frameBytes = channels * 2;
        frameCount = pcm.length / frameBytes;
        frozenSeconds = clampSeconds(frozenSeconds);
        seekFrame = frameAtSeconds(frozenSeconds, sampleRate);
        seekCommandNanos = System.nanoTime();
        loaded = true;
    }

    private static long fileSize(Path path) {
        try {
            return Files.size(path);
        } catch (IOException ignored) {
            return -1L;
        }
    }

    private static long modifiedMillis(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException ignored) {
            return -1L;
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            if(!running)return;
            running = false;
            stop();
            if(analyzeWaveform)AudioWave.reset();
        }
        outputWorker.interrupt();
        decodeWorker.shutdownNow();
        try {
            outputWorker.join(1_000L);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    record DecodedPcm(byte[] bytes, float sampleRate, int channels) {
    }
}
