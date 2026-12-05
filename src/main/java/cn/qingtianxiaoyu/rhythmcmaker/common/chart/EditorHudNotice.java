package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Server-confirmed operations for the editor HUD. A negative percent denotes failure. */
public record EditorHudNotice(Kind kind, int percent, String detail, boolean undoAvailable) implements CustomPayload {
    public static final Id<EditorHudNotice> ID = new Id<>(Identifier.of("rhythmc_maker", "editor_hud_notice"));
    public static final PacketCodec<RegistryByteBuf, EditorHudNotice> CODEC = PacketCodec.of(
            (packet, buf) -> {
                buf.writeEnumConstant(packet.kind);
                buf.writeVarInt(packet.percent);
                buf.writeString(packet.detail, 256);
                buf.writeBoolean(packet.undoAvailable);
            }, buf -> new EditorHudNotice(buf.readEnumConstant(Kind.class), buf.readVarInt(), buf.readString(256), buf.readBoolean()));

    public enum Kind { SNAP, UNDO, UNDO_STATE, SCROLL_PLAYBACK, FORMAL_PLAYBACK, START_BEAT, TRACK_PLAYBACK }

    @Override public Id<EditorHudNotice> getId() { return ID; }
}
