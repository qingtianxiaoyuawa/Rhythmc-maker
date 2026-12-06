package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.Action;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public final class NoteWorkspacePackets {
    private NoteWorkspacePackets() {}
    public record Request(UUID token,String chart,int track,long revision,Action action,String edit) implements CustomPayload {
        public static final Id<Request> ID=new Id<>(Identifier.of("rhythmc_maker","note_workspace_request"));
        public static final PacketCodec<RegistryByteBuf,Request> CODEC=PacketCodec.of((v,b)->{
            b.writeUuid(v.token);b.writeString(v.chart,128);b.writeVarInt(v.track);b.writeVarLong(v.revision);b.writeEnumConstant(v.action);b.writeString(v.edit,200000);
        },b->new Request(b.readUuid(),b.readString(128),b.readVarInt(),b.readVarLong(),b.readEnumConstant(Action.class),b.readString(200000)));
        @Override public Id<Request> getId(){return ID;}
    }
    /** Capability marker: never send new action ordinals to a 2.4.135 server. */
    public record LiveRequest(Request request) implements CustomPayload {
        public static final Id<LiveRequest> ID=new Id<>(Identifier.of("rhythmc_maker","note_workspace_live_request"));
        public static final PacketCodec<RegistryByteBuf,LiveRequest> CODEC=PacketCodec.of((v,b)->Request.CODEC.encode(b,v.request),b->new LiveRequest(Request.CODEC.decode(b)));
        @Override public Id<LiveRequest> getId(){return ID;}
    }
    /** Feature negotiation prevents new enum values being sent to a pre-2.4.137 server. */
    public record EntranceRequest(Request request) implements CustomPayload {
        public static final Id<EntranceRequest> ID = new Id<>(Identifier.of("rhythmc_maker", "note_workspace_entrance_to"));
        public static final PacketCodec<RegistryByteBuf,EntranceRequest> CODEC = PacketCodec.of((v,b)->Request.CODEC.encode(b,v.request), b->new EntranceRequest(Request.CODEC.decode(b)));
        @Override public Id<EntranceRequest> getId() { return ID; }
    }
    public record Page(UUID token,int track,long revision,double totalBeats,boolean last,String message,String notes) implements CustomPayload {
        public static final Id<Page> ID=new Id<>(Identifier.of("rhythmc_maker","note_workspace_page"));
        public static final PacketCodec<RegistryByteBuf,Page> CODEC=PacketCodec.of((v,b)->{
            b.writeUuid(v.token);b.writeVarInt(v.track);b.writeVarLong(v.revision);b.writeDouble(v.totalBeats);b.writeBoolean(v.last);b.writeString(v.message,256);b.writeString(v.notes,200000);
        },b->new Page(b.readUuid(),b.readVarInt(),b.readVarLong(),b.readDouble(),b.readBoolean(),b.readString(256),b.readString(200000)));
        @Override public Id<Page> getId(){return ID;}
    }
    public record Row(cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note note, cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat fraction) {}
}
