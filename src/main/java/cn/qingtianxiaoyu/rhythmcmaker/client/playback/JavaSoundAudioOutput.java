package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/**
 * Java Sound fallback. DirectSound does not report device output latency, so
 * only frames still retained by the line are excluded from the audible position.
 */
final class JavaSoundAudioOutput implements AudioPcmOutput {
    private static final int BUFFER_FRAMES = 4_096;

    private final SourceDataLine line;
    private final float sampleRate;
    private final int frameBytes;
    private final String deviceName;
    private long writtenFrames;

    private JavaSoundAudioOutput(SourceDataLine line, float sampleRate, int frameBytes, String deviceName) {
        this.line = line;
        this.sampleRate = sampleRate;
        this.frameBytes = frameBytes;
        this.deviceName = deviceName;
    }

    static AudioPcmOutput open(float sampleRate, int channels) {
        try {
            AudioFormat format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                    sampleRate, 16, channels, channels * 2, sampleRate, false);
            SourceDataLine line = AudioSystem.getSourceDataLine(format);
            line.open(format, format.getFrameSize() * BUFFER_FRAMES);
            line.start();
            return new JavaSoundAudioOutput(line, sampleRate, format.getFrameSize(), "");
        } catch (Exception exception) {
            throw new IllegalStateException("无法打开 Java Sound 音频输出设备", exception);
        }
    }

    @Override
    public float sampleRate() {
        return sampleRate;
    }

    @Override
    public int writableFrames() {
        return line.available() / frameBytes;
    }

    @Override
    public int capacityFrames() {
        return line.getBufferSize() / frameBytes;
    }

    @Override
    public int write(byte[] buffer, int offset, int frames) {
        if (!line.isRunning()) line.start();
        int written = line.write(buffer, offset, frames * frameBytes) / frameBytes;
        writtenFrames += written;
        return written;
    }

    @Override
    public long pendingFrames() {
        return Math.max(0L, writtenFrames - line.getLongFramePosition());
    }

    @Override
    public void discard() {
        line.stop();
        line.flush();
        writtenFrames = line.getLongFramePosition();
    }

    @Override
    public void close() {
        try {
            line.stop();
            line.flush();
            line.close();
        } catch (RuntimeException ignored) {
            // The output device may already be closed during client shutdown.
        }
    }

    @Override
    public String describe() {
        String device = deviceName.isBlank() ? "" : ", " + deviceName;
        return "JavaSound(" + line.getClass().getSimpleName() + ", "
                + Math.round(sampleRate) + "Hz, buffer " + capacityFrames() + " frames" + device + ")";
    }
}
