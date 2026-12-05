package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.MinecraftClient;
import java.nio.file.Path;
import java.util.function.Consumer;

final class AudioFileChooser {
    private AudioFileChooser() {
    }

    static void choose(Consumer<Path> onSelected) {
        GenericFileChooser.choose("音频文件|*.mp3;*.flac;*.wav;*.ogg;*.m4a;*.aac", onSelected);
    }
}
