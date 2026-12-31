package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.UUID;

public record ChartEntryPayload(UUID token, Stage stage, int percent, String detail, byte[] data, boolean last)
        implements CustomPayload {
    public static final int BLOCK_BYTES = 128 * 1024;
    public static final int MAX_TRANSFER_BYTES = 64 * 1024 * 1024;
    public static final Id<ChartEntryPayload> ID = new Id<>(Identifier.of("rhythmc_maker", "chart_entry_v1"));
    public static final PacketCodec<RegistryByteBuf, ChartEntryPayload> CODEC = PacketCodec.of(
            (packet, buf) -> {
                buf.writeUuid(packet.token);
                buf.writeEnumConstant(packet.stage);
                buf.writeVarInt(packet.percent);
                buf.writeString(packet.detail, 256);
                buf.writeByteArray(packet.data);
                buf.writeBoolean(packet.last);
            }, buf -> new ChartEntryPayload(buf.readUuid(), buf.readEnumConstant(Stage.class), buf.readVarInt(),
                    buf.readString(256), buf.readByteArray(BLOCK_BYTES), buf.readBoolean()));

    @Override public Id<ChartEntryPayload> getId() { return ID; }

    public enum Stage {
        CHART("1/4 · 谱面"), TRACK("2/4 · 制谱器轨道"), SONG("3/4 · 歌曲"),
        CHUNKS("4/4 · 轨道、区块与音符实体"), COMPLETE("已进入谱面"), FAILED("加载失败");

        private final String label;

        Stage(String label) { this.label = label; }

        public String label() { return label; }

        public int progress(int stepPercent) {
            return this == COMPLETE ? 100 : Math.min(99, ordinal() * 25 + Math.clamp(stepPercent, 0, 100) / 4);
        }
    }
}
