package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import javax.sound.sampled.AudioFileFormat.Type;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class AudioFormatSupportRegression {
    public static void main(String[] args) throws Exception {
        Set<String> writable = Arrays.stream(AudioSystem.getAudioFileTypes())
                .map(Type::getExtension).map(value -> value.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        require(writable.contains("flac") && writable.contains("ogg"), "FLAC/Vorbis Java Sound providers are missing: " + writable);
        verifyRoundTrip("flac");
        verifyRoundTrip("ogg");
        if (args.length > 0) verifyMp3Decode(Path.of(args[0]));
        System.out.println("AudioFormatSupportRegression passed: " + writable);
    }

    private static void verifyRoundTrip(String extension) throws Exception {
        Path file = Files.createTempFile("rhythmc-audio-format-", "." + extension);
        try {
            float sampleRate = 44_100.0f;
            int frames = 4_410;
            byte[] pcm = new byte[frames * 6];
            for (int frame = 0; frame < frames; frame++) {
                short sample = (short) (Math.sin(frame * 2.0 * Math.PI * 440.0 / sampleRate) * 12_000.0);
                for (int channel = 0; channel < 2; channel++) {
                    int offset = (frame * 2 + channel) * 2;
                    pcm[offset] = (byte) sample;
                    pcm[offset + 1] = (byte) (sample >>> 8);
                }
            }
            AudioFormat format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 24, 2, 6, sampleRate, false);
            try (AudioInputStream input = new AudioInputStream(new ByteArrayInputStream(pcm), format, frames)) {
                Type type = Arrays.stream(AudioSystem.getAudioFileTypes())
                        .filter(candidate -> candidate.getExtension().equalsIgnoreCase(extension)).findFirst()
                        .orElseThrow(() -> new AssertionError(extension + " writer type is not registered"));
                require(AudioSystem.write(input, type, file.toFile()) > 0, extension + " fixture could not be encoded");
            }
            var decoded = InternalAudioEngine.decode(file);
            require(decoded.bytes().length > 0 && decoded.channels() > 0 && decoded.sampleRate() > 0,
                    extension + " fixture did not decode to PCM");
        } finally {
            try { Files.deleteIfExists(file); } catch (java.io.IOException ignored) { file.toFile().deleteOnExit(); }
        }
    }

    private static void verifyMp3Decode(Path file) throws Exception {
        var decoded = InternalAudioEngine.decode(file);
        require(decoded.bytes().length > 1_000_000 && decoded.channels() > 0 && decoded.sampleRate() > 0,
                "provided audio did not fully decode to PCM");
        System.out.println("Provided audio decoded: " + file.getFileName() + ", " + decoded.sampleRate()
                + " Hz, " + decoded.channels() + " channel(s), " + decoded.bytes().length + " bytes");
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}