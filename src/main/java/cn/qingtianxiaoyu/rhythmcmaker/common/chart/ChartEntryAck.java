package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.UUID;

public record ChartEntryAck(UUID token, ChartEntryPayload.Stage stage, boolean ready) implements CustomPayload {
    public static final Id<ChartEntryAck> ID = new Id<>(Identifier.of("rhythmc_maker", "chart_entry_ack_v1"));
    public static final PacketCodec<RegistryByteBuf, ChartEntryAck> CODEC = PacketCodec.of(
            (packet, buf) -> {
                buf.writeUuid(packet.token);
                buf.writeEnumConstant(packet.stage);
                buf.writeBoolean(packet.ready);
            }, buf -> new ChartEntryAck(buf.readUuid(), buf.readEnumConstant(ChartEntryPayload.Stage.class), buf.readBoolean()));

    @Override public Id<ChartEntryAck> getId() { return ID; }
}
