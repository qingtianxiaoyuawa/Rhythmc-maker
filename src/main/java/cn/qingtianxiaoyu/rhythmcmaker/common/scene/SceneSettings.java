package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.List;

public record SceneSettings(SceneManifest.Stage stage, SceneManifest.Colors colors) {
    public SceneSettings {
        stage = stage == null ? SceneStageCoordinates.makerDefaults() : stage;
        colors = colors == null ? SceneManifest.Colors.defaults()
                : new SceneManifest.Colors(colors.border(), colors.frames(), List.of());
    }

    public SceneSettings withStage(SceneManifest.Stage value) { return new SceneSettings(value, colors); }

    public SceneSettings withColors(SceneManifest.Colors value) { return new SceneSettings(stage, value); }

    private void write(RegistryByteBuf buf) {
        buf.writeDouble(stage.spawn().x());
        buf.writeDouble(stage.spawn().y());
        buf.writeDouble(stage.spawn().z());
        buf.writeDouble(stage.judge().z());
        buf.writeString(colors.border(), 256);
        for (String name : SceneManifest.COLOR_NAMES) buf.writeString(colors.frames().get(name), 256);
    }

    private static SceneSettings read(RegistryByteBuf buf) {
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble(), judgeZ = buf.readDouble();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(judgeZ)) {
            throw new IllegalArgumentException("场景设置坐标必须为有限值");
        }
        var stage = new SceneManifest.Stage(new SceneManifest.Spawn(x, y, z, 180), new SceneManifest.Point(x, y, judgeZ));
        String border = buf.readString(256);
        var frames = new LinkedHashMap<String, String>();
        for (String name : SceneManifest.COLOR_NAMES) frames.put(name, buf.readString(256));
        return new SceneSettings(stage, new SceneManifest.Colors(border, frames, List.of()));
    }

    public record Fetch() implements CustomPayload {
        public static final Id<Fetch> ID = new Id<>(Identifier.of("rhythmc_maker", "scene_settings_fetch_v1"));
        public static final PacketCodec<RegistryByteBuf, Fetch> CODEC = PacketCodec.unit(new Fetch());
        @Override public Id<Fetch> getId() { return ID; }
    }

    public record Open(String sceneId, int centerX, SceneSettings settings) implements CustomPayload {
        public static final Id<Open> ID = new Id<>(Identifier.of("rhythmc_maker", "scene_settings_open_v1"));
        public static final PacketCodec<RegistryByteBuf, Open> CODEC = PacketCodec.of((packet, buf) -> {
            buf.writeString(packet.sceneId, 32);
            buf.writeInt(packet.centerX);
            packet.settings.write(buf);
        }, buf -> new Open(buf.readString(32), buf.readInt(), SceneSettings.read(buf)));

        @Override public Id<Open> getId() { return ID; }
    }

    public record Update(String sceneId, SceneSettings settings) implements CustomPayload {
        public static final Id<Update> ID = new Id<>(Identifier.of("rhythmc_maker", "scene_settings_update_v1"));
        public static final PacketCodec<RegistryByteBuf, Update> CODEC = PacketCodec.of((packet, buf) -> {
            buf.writeString(packet.sceneId, 32);
            packet.settings.write(buf);
        }, buf -> new Update(buf.readString(32), SceneSettings.read(buf)));

        @Override public Id<Update> getId() { return ID; }
    }

    public record Result(String sceneId, boolean accepted, String message,
                         SceneSettings settings) implements CustomPayload {
        public static final Id<Result> ID = new Id<>(Identifier.of("rhythmc_maker", "scene_settings_result_v1"));
        public static final PacketCodec<RegistryByteBuf, Result> CODEC = PacketCodec.of((packet, buf) -> {
            buf.writeString(packet.sceneId, 32);
            buf.writeBoolean(packet.accepted);
            buf.writeString(packet.message, 256);
            packet.settings.write(buf);
        }, buf -> new Result(buf.readString(32), buf.readBoolean(), buf.readString(256), SceneSettings.read(buf)));

        @Override public Id<Result> getId() { return ID; }
    }
}
