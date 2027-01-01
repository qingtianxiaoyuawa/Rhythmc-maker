package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** A view change is acknowledged separately from the editor's existing audio transport. */
public final class EditorStageView {
    private EditorStageView() {}
    public record Request(String chart, int serial, boolean stage, boolean track, int revision,
                          double beat, boolean running, double rate, String draft) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("rhythmc_maker", "editor_stage_view"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.of((v, b) -> {
            b.writeString(v.chart, 128); b.writeVarInt(v.serial); b.writeBoolean(v.stage); b.writeBoolean(v.track);
            b.writeVarInt(v.revision); b.writeDouble(v.beat); b.writeBoolean(v.running); b.writeDouble(v.rate);
            b.writeString(v.draft, TrackEditorPackets.MAX_DOCUMENT);
        }, b -> new Request(b.readString(128), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readVarInt(),
                b.readDouble(), b.readBoolean(), b.readDouble(), b.readString(TrackEditorPackets.MAX_DOCUMENT)));
        @Override public Id<Request> getId() { return ID; }
    }
    /** Separate, optional payload so existing stage requests and acknowledgements keep their wire format. */
    public record Origin(int serial, double x, double y, double z) implements CustomPayload {
        public static final Id<Origin> ID = new Id<>(Identifier.of("rhythmc_maker", "editor_stage_origin"));
        public static final PacketCodec<RegistryByteBuf, Origin> CODEC = PacketCodec.of((v,b) -> {
            b.writeVarInt(v.serial); b.writeDouble(v.x); b.writeDouble(v.y); b.writeDouble(v.z);
        }, b -> new Origin(b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble()));
        @Override public Id<Origin> getId() { return ID; }
    }
    public record State(String chart, int serial, boolean stage, String error) implements CustomPayload {
        public static final Id<State> ID = new Id<>(Identifier.of("rhythmc_maker", "editor_stage_view_result"));
        public static final PacketCodec<RegistryByteBuf, State> CODEC = PacketCodec.of((v, b) -> {
            b.writeString(v.chart, 128); b.writeVarInt(v.serial); b.writeBoolean(v.stage); b.writeString(v.error, 256);
        }, b -> new State(b.readString(128), b.readVarInt(), b.readBoolean(), b.readString(256)));
        @Override public Id<State> getId() { return ID; }
    }
}
