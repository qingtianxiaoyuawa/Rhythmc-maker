package cn.qingtianxiaoyu.rhythmcmaker.scene;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.Building;
import net.minecraft.block.BlockState;
import net.minecraft.command.argument.BlockArgumentParser;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Only a rendering proxy crosses the gallery channel. Placement always reads the full source.
 * Project along SceneThumbView's camera, retaining the front layer and solids under cutouts. */
public final class BuildingThumbnail {
    private final int w,h,d,stride;
    private final int[] surface,solid;
    private final Map<BlockState,Integer> palette=new LinkedHashMap<>();
    private final int[] surfaceState,solidState;
    private final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap small=new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
    BuildingThumbnail(int w,int h,int d){
        this.w=w;this.h=h;this.d=d;
        stride=w+d+2;
        surface=new int[stride*(h+d+2)];solid=new int[surface.length];surfaceState=new int[surface.length];solidState=new int[surface.length];
    }
    void add(int x,int y,int z,BlockState state){
        if(state.isAir() || state.getRenderType()!=net.minecraft.block.BlockRenderType.MODEL)return;
        int ray=(y+d-(17*z+10)/20)*stride+x+d-(3*z+2)/4;
        int pos=1+(z*h+y)*w+x;
        if(pos>surface[ray])surface[ray]=pos;
        if(state.isOpaqueFullCube() && pos>solid[ray])solid[ray]=pos;
        if(w*(long)h*d<=131072)small.put(pos,palette.computeIfAbsent(state,k->palette.size()).intValue());
        if(pos==surface[ray] || pos==solid[ray]){
            int index=palette.computeIfAbsent(state,k->palette.size());
            if(pos==surface[ray])surfaceState[ray]=index;
            if(pos==solid[ray])solidState[ray]=index;
        }
    }
    Building image(String id,String name){
        return image(id,name,palette.keySet().stream().map(BlockArgumentParser::stringifyBlockState).toList());
    }
    /** Old files contain quadruples and no name. Construct the card without loading any world or registry. */
    public static Building legacy(String id,RegionBlocks.Structure data){
        int[] cells=data.cells();
        if(cells.length==0 || cells.length%4!=0)throw new IllegalArgumentException("旧预设无效");
        int w=1,h=1,d=1;
        for(int i=0;i<cells.length;i+=4){
            for(int k=0;k<3;k++)if(cells[i+k]<0 || cells[i+k]>=256)throw new IllegalArgumentException("旧预设坐标无效");
            w=Math.max(w,cells[i]+1);h=Math.max(h,cells[i+1]+1);d=Math.max(d,cells[i+2]+1);
        }
        var thumbnail=new BuildingThumbnail(w,h,d);
        for(int i=0;i<cells.length;i+=4){
            String block=data.palette().get(cells[i+3]);
            if(!block.equals("minecraft:air") && !block.equals("minecraft:cave_air") && !block.equals("minecraft:void_air"))
                thumbnail.small.put(1+(cells[i+2]*h+cells[i+1])*w+cells[i],cells[i+3]);
        }
        return thumbnail.image(id,cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.buildingLabel(id),data.palette());
    }
    private Building image(String id,String name,List<String> materials){
        var entries=small;
        for(int i=0;i<surface.length;i++){
            if(surface[i]!=0)entries.put(surface[i],surfaceState[i]);
            if(solid[i]!=0)entries.put(solid[i],solidState[i]);
        }
        int[] keys=entries.keySet().toIntArray();Arrays.sort(keys);
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(new DeflaterOutputStream(bytes))){
                out.writeInt(materials.size());
                for(var state:materials)out.writeUTF(state);
                out.writeInt(keys.length);
                int prev=0;
                for(int k:keys){
                    writeVar(out,k-prev);writeVar(out,entries.get(k));prev=k;
                }
            }
            return new Building(id,name,w,h,d,Base64.getEncoder().encodeToString(bytes.toByteArray()));
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static void writeVar(DataOutputStream out,int value)throws IOException{
        while(value>=128){out.writeByte(128|(value&127));value>>>=7;}
        out.writeByte(value);
    }
    private static int readVar(DataInputStream in)throws IOException{
        int value=0;
        for(int offset=0;offset<32;offset+=7){
            int b=in.readUnsignedByte();value|=(b&127)<<offset;
            if(b<128)return value;
        }
        throw new IOException("无效缩略图索引");
    }
    public record Geometry(List<String> palette,int[] positions,int[] materials){}
    public static Geometry decode(Building card)throws IOException{
        try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(card.mesh()))))){
            int size=in.readInt();
            if(size<0 || size>262144)throw new IOException("无效调色板");
            List<String> palette=new ArrayList<>();
            for(int i=0;i<size;i++)palette.add(in.readUTF());
            int n=in.readInt();
            if(n<0 || n>1048576)throw new IOException("无效缩略图");
            int[] positions=new int[n],materials=new int[n];int k=0;
            for(int i=0;i<n;i++){
                int diff=readVar(in);
                k=Math.addExact(k,diff);
                positions[i]=k-1;materials[i]=readVar(in);
                if(diff<=0 || k>(long)card.width()*card.height()*card.depth() || materials[i]<0 || materials[i]>=size)
                    throw new IOException("无效缩略图方块");
            }
            return new Geometry(palette,positions,materials);
        }
    }
}
