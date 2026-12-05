package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record EditorDeletionNotice(Target target, int count) implements CustomPayload {
    public static final Id<EditorDeletionNotice> ID = new Id<>(Identifier.of("rhythmc_maker", "editor_deletion_notice"));
    public static final PacketCodec<RegistryByteBuf, EditorDeletionNotice> CODEC = PacketCodec.of(
            (packet, buf) -> {
                buf.writeEnumConstant(packet.target);
                buf.writeVarInt(packet.count);
            }, buf -> new EditorDeletionNotice(buf.readEnumConstant(Target.class), buf.readVarInt()));

    public enum Target { NOTE, HOLD, SCENE }

    @Override public Id<EditorDeletionNotice> getId() { return ID; }
}
