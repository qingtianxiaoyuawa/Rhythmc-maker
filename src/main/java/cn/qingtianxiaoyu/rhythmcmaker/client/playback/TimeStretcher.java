package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

/**
 * Streaming WSOLA time stretching over resident 16-bit little-endian PCM.
 * It changes duration while preserving pitch and is intentionally confined to
 * the audio output worker.
 */
public final class TimeStretcher {
    private static final double HOP_SECONDS = 0.020;
    private static final double TOLERANCE_SECONDS = 0.010;
    private static final int CORRELATION_STRIDE = 2;

    private final byte[] pcm;
    private final int channels;
    private final int frameBytes;
    private final long frameCount;
    private final int hop;
    private final int tolerance;
    private final float[] window;
    private final float[] tail;
    private final float[] template;
    private final float[] region;

    private double nominal;
    private long previousStart;
    private boolean first = true;

    public TimeStretcher(byte[] pcm, int channels, float sampleRate) {
        this.pcm = pcm;
        this.channels = Math.max(1, channels);
        this.frameBytes = 2 * this.channels;
        this.frameCount = pcm.length / (long) frameBytes;
        this.hop = Math.max(64, (int) Math.round(sampleRate * HOP_SECONDS));
        this.tolerance = Math.max(16, (int) Math.round(sampleRate * TOLERANCE_SECONDS));
        this.window = new float[2 * hop];
        for (int index = 0; index < window.length; index++) {
            window[index] = (float) (0.5 * (1.0 - Math.cos(2.0 * Math.PI * index / window.length)));
        }
        this.tail = new float[hop * this.channels];
        this.template = new float[hop];
        this.region = new float[hop + 2 * tolerance];
        reset(0L);
    }

    public int hop() {
        return hop;
    }

    public void reset(long frame) {
        nominal = Math.max(0L, Math.min(frameCount, frame));
        first = true;
        java.util.Arrays.fill(tail, 0.0f);
    }

    public double sourcePosition() {
        return nominal;
    }

    public int produce(byte[] out, int maxFrames, double rate) {
        double clampedRate = Math.max(0.1, Math.min(4.0, rate));
        int grains = maxFrames / hop;
        int produced = 0;
        for (int grain = 0; grain < grains; grain++) {
            if (nominal >= frameCount) break;
            emitGrain(out, produced, clampedRate);
            produced += hop;
        }
        return produced;
    }

    private void emitGrain(byte[] out, int outputFrame, double rate) {
        long start;
        if (first) {
            start = Math.round(nominal);
        } else {
            start = bestStart(Math.round(nominal));
        }
        for (int index = 0; index < hop; index++) {
            long frame = start + index;
            long tailFrame = start + hop + index;
            for (int channel = 0; channel < channels; channel++) {
                float head = sample(frame, channel);
                float next = sample(tailFrame, channel);
                float mixed = first ? head : tail[index * channels + channel] + head * window[index];
                tail[index * channels + channel] = next * window[hop + index];
                writeSample(out, (outputFrame + index) * frameBytes + channel * 2, mixed);
            }
        }
        previousStart = start;
        first = false;
        nominal += hop * rate;
    }

    private long bestStart(long center) {
        long previousSecondHalf = previousStart + hop;
        for (int index = 0; index < hop; index++) {
            template[index] = mono(previousSecondHalf + index);
        }
        long regionStart = center - tolerance;
        for (int index = 0; index < region.length; index++) {
            region[index] = mono(regionStart + index);
        }
        double bestScore = Double.NEGATIVE_INFINITY;
        int bestOffset = tolerance;
        for (int offset = 0; offset <= 2 * tolerance; offset++) {
            long candidate = regionStart + offset;
            if (candidate < 0L) continue;
            double dot = 0.0;
            double energy = 0.0;
            for (int index = 0; index < hop; index += CORRELATION_STRIDE) {
                float value = region[offset + index];
                dot += template[index] * value;
                energy += value * value;
            }
            double score = dot / Math.sqrt(energy + 1e-3);
            score -= Math.abs(offset - tolerance) * 1e-9;
            if (score > bestScore) {
                bestScore = score;
                bestOffset = offset;
            }
        }
        return Math.max(0L, regionStart + bestOffset);
    }

    private float mono(long frame) {
        if (frame < 0L || frame >= frameCount) return 0.0f;
        if (channels == 1) return sample(frame, 0);
        float sum = 0.0f;
        for (int channel = 0; channel < channels; channel++) {
            sum += sample(frame, channel);
        }
        return sum / channels;
    }

    private float sample(long frame, int channel) {
        if (frame < 0L || frame >= frameCount) return 0.0f;
        int index = Math.toIntExact(frame * frameBytes) + channel * 2;
        return (short) ((pcm[index + 1] << 8) | (pcm[index] & 0xFF));
    }

    private static void writeSample(byte[] out, int index, float value) {
        int sample = Math.round(value);
        if (sample > Short.MAX_VALUE) sample = Short.MAX_VALUE;
        else if (sample < Short.MIN_VALUE) sample = Short.MIN_VALUE;
        out[index] = (byte) sample;
        out[index + 1] = (byte) (sample >> 8);
    }
}
