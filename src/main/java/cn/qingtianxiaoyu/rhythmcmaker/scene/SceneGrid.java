package cn.qingtianxiaoyu.rhythmcmaker.scene;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.Bounds;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import java.util.BitSet;

/** Sparse 16³ sections, consecutive sections of a column share a chunk. */
final class SceneGrid {
    private final int x,y,z,ny,nz;
    private final BlockState[][] pages;
    private int allocated;
    final BitSet keys=new BitSet();
    SceneGrid(Bounds bounds){
        x=bounds.min().x()>>4;y=bounds.min().y()>>4;z=bounds.min().z()>>4;
        int nx=(bounds.max().x()>>4)-x+1;
        ny=(bounds.max().y()>>4)-y+1;nz=(bounds.max().z()>>4)-z+1;
        pages=new BlockState[Math.multiplyExact(nx,Math.multiplyExact(ny,nz))][];
    }
    int index(BlockPos p){
        int page=(((p.getX()>>4)-x)*nz+(p.getZ()>>4)-z)*ny+(p.getY()>>4)-y;
        return page<<12 | (p.getY()&15)<<8 | (p.getZ()&15)<<4 | p.getX()&15;
    }
    BlockPos position(int k){
        int page=k>>>12;
        return new BlockPos((x+page/ny/nz)*16+(k&15),(y+page%ny)*16+(k>>8&15),(z+page/ny%nz)*16+(k>>4&15));
    }
    BlockState get(int k){return pages[k>>>12][k&4095];}
    void set(int k,BlockState value){
        int page=k>>>12;
        if(pages[page]==null){pages[page]=new BlockState[4096];allocated+=4096;}
        pages[page][k&4095]=value;
        keys.set(k);
    }
    void remove(int k){keys.clear(k);}
    int size(){return keys.cardinality();}
    int allocated(){return allocated;}
}
