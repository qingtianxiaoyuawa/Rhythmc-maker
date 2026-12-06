package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public final class TrackEditorPackets {
    private TrackEditorPackets() {}
    public static final int MAX_DOCUMENT = 240_000;
    public enum Action {
        FETCH,
        SELECT,
        CREATE,
        COPY,
        COPY_NOTES,
        DELETE,
        UPDATE,
        DIVISIONS,
        TEMPO
    }

    public record Request(Action action, String chart, int revision, int track, String document) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("rhythmc_maker", "track_editor_request"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.of((value, buf) -> {
            buf.writeEnumConstant(value.action); buf.writeString(value.chart, 128); buf.writeVarInt(value.revision);
            buf.writeVarInt(value.track); buf.writeString(value.document, MAX_DOCUMENT);
        }, buf -> new Request(buf.readEnumConstant(Action.class), buf.readString(128), buf.readVarInt(), buf.readVarInt(), buf.readString(MAX_DOCUMENT)));
        @Override public Id<Request> getId() { return ID; }
    }

    /** Separate opt-in state so the existing track-state document stays a track array. */
    public record Tempo(
            String chart,
            int revision,
            String points,
            double baseBpm,
            boolean startOverride,
            double end,
            int count,
            int length,
            int start)
            implements CustomPayload {
        public static final Id<Tempo> ID =
                new Id<>(Identifier.of("rhythmc_maker", "track_tempo_state"));
        public static final PacketCodec<RegistryByteBuf, Tempo> CODEC =
                PacketCodec.of(
                        (v, b) -> {
                            b.writeString(v.chart, 128);
                            b.writeVarInt(v.revision);
                            b.writeString(v.points, MAX_DOCUMENT);
                            b.writeDouble(v.baseBpm);
                            b.writeBoolean(v.startOverride);
                            b.writeDouble(v.end);
                            b.writeVarInt(v.count);
                            b.writeVarInt(v.length);
                            b.writeVarInt(v.start);
                        },
                        b ->
                                new Tempo(
                                        b.readString(128),
                                        b.readVarInt(),
                                        b.readString(MAX_DOCUMENT),
                                        b.readDouble(),
                                        b.readBoolean(),
                                        b.readDouble(),
                                        b.readVarInt(),
                                        b.readVarInt(),
                                        b.readVarInt()));

        @Override
        public Id<Tempo> getId() { return ID; }
    }

    public record State(String chart, int revision, int active, int progress, boolean busy, String message, String document, int divisions, boolean rebuilding) implements CustomPayload {
        public static final Id<State> ID = new Id<>(Identifier.of("rhythmc_maker", "track_editor_state"));
        public static final PacketCodec<RegistryByteBuf, State> CODEC = PacketCodec.of((value, buf) -> {
            buf.writeString(value.chart, 128); buf.writeVarInt(value.revision); buf.writeVarInt(value.active);
            buf.writeVarInt(value.progress); buf.writeBoolean(value.busy); buf.writeString(value.message, 256); buf.writeString(value.document, MAX_DOCUMENT);
            buf.writeVarInt(value.divisions); buf.writeBoolean(value.rebuilding);
        }, buf -> new State(buf.readString(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readString(256), buf.readString(MAX_DOCUMENT), buf.readVarInt(), buf.readBoolean()));
        @Override public Id<State> getId() { return ID; }
    }
}
