package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTDirectChannels;
import org.lwjgl.openal.SOFTSourceLatency;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;

import static org.lwjgl.openal.AL10.AL_BUFFERS_PROCESSED;
import static org.lwjgl.openal.AL10.AL_BUFFER;
import static org.lwjgl.openal.AL10.AL_FORMAT_MONO16;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;
import static org.lwjgl.openal.AL10.AL_NO_ERROR;
import static org.lwjgl.openal.AL10.AL_PLAYING;
import static org.lwjgl.openal.AL10.AL_POSITION;
import static org.lwjgl.openal.AL10.AL_ROLLOFF_FACTOR;
import static org.lwjgl.openal.AL10.AL_SOURCE_RELATIVE;
import static org.lwjgl.openal.AL10.AL_SOURCE_STATE;
import static org.lwjgl.openal.AL10.alBufferData;
import static org.lwjgl.openal.AL10.alDeleteBuffers;
import static org.lwjgl.openal.AL10.alDeleteSources;
import static org.lwjgl.openal.AL10.alGenBuffers;
import static org.lwjgl.openal.AL10.alGenSources;
import static org.lwjgl.openal.AL10.alGetError;
import static org.lwjgl.openal.AL10.alGetSourcei;
import static org.lwjgl.openal.AL10.alSource3f;
import static org.lwjgl.openal.AL10.alSourcePlay;
import static org.lwjgl.openal.AL10.alSourceQueueBuffers;
import static org.lwjgl.openal.AL10.alSourceStop;
import static org.lwjgl.openal.AL10.alSourceUnqueueBuffers;
import static org.lwjgl.openal.AL10.alSourcef;
import static org.lwjgl.openal.AL10.alSourcei;
import static org.lwjgl.openal.AL11.AL_SAMPLE_OFFSET;
import static org.lwjgl.openal.ALC10.alcCloseDevice;
import static org.lwjgl.openal.ALC10.alcCreateContext;
import static org.lwjgl.openal.ALC10.alcDestroyContext;
import static org.lwjgl.openal.ALC10.alcOpenDevice;

/**
 * Low-latency OpenAL output using Minecraft's bundled OpenAL Soft backend.
 * The audible source position includes both queued buffers and the device
 * latency reported by AL_SOFT_source_latency.
 */
final class OpenAlAudioOutput implements AudioPcmOutput {
    private static final int BLOCK_FRAMES = 1_024;
    private static final int BUFFER_COUNT = 8;
    private static final int TARGET_BLOCKS = 3;

    private final long device;
    private final long context;
    private final ALCapabilities capabilities;
    private final int source;
    private final int[] buffers;
    private final ArrayDeque<Integer> freeBuffers = new ArrayDeque<>();
    private final int format;
    private final float sampleRate;
    private final int frameBytes;
    private final byte[] staging;
    private final ByteBuffer upload;
    private final long[] latency = new long[2];
    private int stagingFrames;
    private int queuedBlocks;
    private long writtenFrames;
    private long dequeuedFrames;

    private OpenAlAudioOutput(long device, long context, ALCapabilities capabilities,
                              int channels, float sampleRate) {
        this.device = device;
        this.context = context;
        this.capabilities = capabilities;
        this.sampleRate = sampleRate;
        this.format = channels == 1 ? AL_FORMAT_MONO16 : AL_FORMAT_STEREO16;
        this.frameBytes = channels * 2;
        this.staging = new byte[BLOCK_FRAMES * frameBytes];
        this.upload = MemoryUtil.memAlloc(staging.length);
        this.source = alGenSources();
        this.buffers = new int[BUFFER_COUNT];
        alGenBuffers(buffers);
        for (int buffer : buffers) freeBuffers.add(buffer);
        alSourcei(source, AL_SOURCE_RELATIVE, 1);
        alSource3f(source, AL_POSITION, 0.0f, 0.0f, 0.0f);
        alSourcef(source, AL_ROLLOFF_FACTOR, 0.0f);
        if (capabilities.AL_SOFT_direct_channels) {
            alSourcei(source, SOFTDirectChannels.AL_DIRECT_CHANNELS_SOFT, 1);
        }
    }

    static AudioPcmOutput open(float sampleRate, int channels) {
        if (channels != 1 && channels != 2) return null;
        long device = 0L;
        long context = 0L;
        try {
            device = alcOpenDevice((ByteBuffer) null);
            if (device == 0L) return null;
            ALCCapabilities capabilities = ALC.createCapabilities(device);
            if (!capabilities.ALC_EXT_thread_local_context) {
                alcCloseDevice(device);
                return null;
            }
            context = alcCreateContext(device, (IntBuffer) null);
            if (context == 0L || !EXTThreadLocalContext.alcSetThreadContext(context)) {
                closeDevice(device, context);
                return null;
            }
            ALCapabilities al = AL.createCapabilities(capabilities);
            OpenAlAudioOutput output = new OpenAlAudioOutput(device, context, al, channels, sampleRate);
            if (alGetError() != AL_NO_ERROR) {
                output.close();
                return null;
            }
            return output;
        } catch (RuntimeException exception) {
            closeDevice(device, context);
            return null;
        }
    }

    @Override
    public float sampleRate() {
        return sampleRate;
    }

    @Override
    public int writableFrames() {
        reclaimBuffers();
        queueFullStaging();
        return Math.max(0, (TARGET_BLOCKS - queuedBlocks) * BLOCK_FRAMES - stagingFrames);
    }

    @Override
    public int capacityFrames() {
        return TARGET_BLOCKS * BLOCK_FRAMES;
    }

    @Override
    public int write(byte[] buffer, int offset, int frames) {
        int written = 0;
        while (written < frames) {
            if (stagingFrames == BLOCK_FRAMES) {
                if (!queueFullStaging()) break;
                continue;
            }
            if (stagingFrames > 0 && queuedBlocks >= TARGET_BLOCKS) break;
            int take = Math.min(frames - written, BLOCK_FRAMES - stagingFrames);
            System.arraycopy(buffer, offset + written * frameBytes, staging, stagingFrames * frameBytes,
                    take * frameBytes);
            stagingFrames += take;
            written += take;
            if (stagingFrames == BLOCK_FRAMES && !queueFullStaging()) break;
        }
        writtenFrames += written;
        return written;
    }

    @Override
    public long pendingFrames() {
        reclaimBuffers();
        long playedInQueue = 0L;
        long deviceLatencyFrames = 0L;
        if (capabilities.AL_SOFT_source_latency) {
            SOFTSourceLatency.alGetSourcei64vSOFT(
                    source, SOFTSourceLatency.AL_SAMPLE_OFFSET_LATENCY_SOFT, latency);
            playedInQueue = latency[0] >> 32;
            if (alGetSourcei(source, AL_SOURCE_STATE) == AL_PLAYING) {
                deviceLatencyFrames = Math.max(0L, Math.round(latency[1] / 1.0e9 * sampleRate));
            }
        } else {
            playedInQueue = Math.max(0, alGetSourcei(source, AL_SAMPLE_OFFSET));
        }
        long audible = Math.max(0L, dequeuedFrames + playedInQueue - deviceLatencyFrames);
        return Math.max(0L, writtenFrames - audible);
    }

    @Override
    public void discard() {
        alSourceStop(source);
        alSourcei(source, AL_BUFFER, 0);
        freeBuffers.clear();
        for (int buffer : buffers) freeBuffers.add(buffer);
        stagingFrames = 0;
        queuedBlocks = 0;
        writtenFrames = 0L;
        dequeuedFrames = 0L;
    }

    @Override
    public void close() {
        try {
            alSourceStop(source);
            alSourcei(source, AL_BUFFER, 0);
            alDeleteSources(source);
            alDeleteBuffers(buffers);
        } catch (RuntimeException ignored) {
            // The OpenAL context may already be unavailable during shutdown.
        }
        MemoryUtil.memFree(upload);
        closeDevice(device, context);
    }

    @Override
    public String describe() {
        return "OpenAL(" + Math.round(sampleRate) + "Hz, " + TARGET_BLOCKS
                + "x" + BLOCK_FRAMES + " frames, latencyExt=" + capabilities.AL_SOFT_source_latency + ")";
    }

    private void reclaimBuffers() {
        int processed = alGetSourcei(source, AL_BUFFERS_PROCESSED);
        for (int index = 0; index < processed; index++) {
            freeBuffers.add(alSourceUnqueueBuffers(source));
            dequeuedFrames = Math.min(writtenFrames, dequeuedFrames + BLOCK_FRAMES);
            queuedBlocks = Math.max(0, queuedBlocks - 1);
        }
    }

    private boolean queueFullStaging() {
        if (stagingFrames < BLOCK_FRAMES) return true;
        return queueStaging();
    }

    @Override
    public void submitTail() {
        if (stagingFrames > 0) queueStaging();
    }

    private boolean queueStaging() {
        if (queuedBlocks >= TARGET_BLOCKS || freeBuffers.isEmpty()) return false;
        int buffer = freeBuffers.remove();
        upload.clear();
        upload.put(staging, 0, stagingFrames * frameBytes).flip();
        alBufferData(buffer, format, upload, Math.round(sampleRate));
        alSourceQueueBuffers(source, buffer);
        queuedBlocks++;
        stagingFrames = 0;
        if (alGetSourcei(source, AL_SOURCE_STATE) != AL_PLAYING) alSourcePlay(source);
        return true;
    }

    private static void closeDevice(long device, long context) {
        try {
            if (context != 0L) {
                EXTThreadLocalContext.alcSetThreadContext(0L);
                AL.setCurrentThread(null);
                alcDestroyContext(context);
            }
            if (device != 0L) alcCloseDevice(device);
        } catch (RuntimeException ignored) {
            // Failed startup cleanup.
        }
    }
}
