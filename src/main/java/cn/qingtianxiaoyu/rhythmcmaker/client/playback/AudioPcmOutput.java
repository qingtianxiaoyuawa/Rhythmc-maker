package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

interface AudioPcmOutput extends AutoCloseable {
    static AudioPcmOutput open(float sampleRate, int channels) {
        AudioPcmOutput openAl = OpenAlAudioOutput.open(sampleRate, channels);
        return openAl != null ? openAl : JavaSoundAudioOutput.open(sampleRate, channels);
    }

    float sampleRate();

    int writableFrames();

    int capacityFrames();

    int write(byte[] buffer, int offset, int frames);

    long pendingFrames();

    /** Streaming sinks write immediately; block-based sinks must also submit a short final block. */
    default void submitTail() {}

    void discard();

    @Override
    void close();

    String describe();
}
