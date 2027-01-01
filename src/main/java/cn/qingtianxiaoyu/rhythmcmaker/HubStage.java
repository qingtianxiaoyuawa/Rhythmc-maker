package cn.qingtianxiaoyu.rhythmcmaker;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.state.property.Properties;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import static net.minecraft.block.Blocks.*;

/** The garden and workshop share a datum at y=64. The view from spawn is south (+Z). */
final class HubStage {
    private HubStage() {}
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

    private void put(int x, int y, int z, Block material) {
        blocks.put(new BlockPos(x,y,z), material.getDefaultState());
    }

    // The original platform template is also the ownership mask for existing worlds.
    static Map<BlockPos, BlockState> original() {
        var old = new HubStage();
        for (int radius : new int[]{6,3}) {
            boolean main = radius == 6;
            int center = main ? 0 : -10;
            Block light = main ? OCHRE_FROGLIGHT : VERDANT_FROGLIGHT;
            for (int x=-radius; x<=radius; x++) for (int z=-radius; z<=radius; z++) {
                int r = Math.max(Math.abs(x),Math.abs(z));
                Block b = WHITE_CONCRETE;
                if (main && r == 6) b = BARRIER;
                else if (r == (main ? 5 : 3)) b = main ? ORANGE_CONCRETE : LIME_CONCRETE;
                else if (r == 0) b = light;
                else if (Math.abs(x)==Math.abs(z)) {
                    b = main ? YELLOW_STAINED_GLASS : LIME_STAINED_GLASS;
                    old.put(x,63,center+z,light);
                }
                old.put(x,64,center+z,b);
            }
        }
        // The diagonal lamps in the shipped MCA were placed from different faces.
        for (int i=-4;i<=4;i++) {
            var axis = i==-2 || i==-1 || i==1 ? Direction.Axis.X : Direction.Axis.Z;
            old.blocks.put(new BlockPos(i,i==0 ? 64 : 63,i), OCHRE_FROGLIGHT.getDefaultState().with(Properties.AXIS,axis));
        }
        return old.blocks;
    }

    static Map<BlockPos, BlockState> design() {
        var stage = new HubStage();
        stage.terrace();
        for (int side : new int[]{-1,1}) stage.garden(side);
        return stage.blocks;
    }

    private void slab(int x,int y,int z) {
        put(x,y,z,SMOOTH_QUARTZ_SLAB);
    }

    private void leaf(int x,int y,int z,Block type) {
        blocks.put(new BlockPos(x,y,z), type.getDefaultState().with(Properties.PERSISTENT,true));
    }

    // The two offset centres form a single continuous curved promenade.
    private void terrace() {
        for (int x=-16;x<=16;x++) for (int z=-15;z<=18;z++) {
            double radius=Math.hypot(x,(z-1)*.96);
            double edge=Math.min(radius-13,Math.hypot(x,(z+8)*1.18)-8);
            if (edge>0) continue;
            int bottom=62+(int)Math.max(-5,Math.floor(edge*.46));
            put(x,bottom,z,edge>-2 ? SMOOTH_QUARTZ : GRAY_CONCRETE);
            put(x,63,z,edge>-1 ? WHITE_CONCRETE : edge>-2 ? HONEYCOMB_BLOCK : SMOOTH_QUARTZ);
            Block top=SMOOTH_QUARTZ;
            if (radius<5.5 || z< -4) top=STRIPPED_BIRCH_WOOD;
            if (Math.abs(x)==2 && z>=-3 && z<=3) top=z==0 ? OCHRE_FROGLIGHT : SMOOTH_QUARTZ;
            if (Math.abs(x)==1 && Math.abs(z)==3) top=SMOOTH_QUARTZ;
            if (radius>=5.5 && radius<6.45) top=WHITE_CONCRETE;
            if (radius>=6.45 && radius<7.25) top=ORANGE_TERRACOTTA;
            if (edge>-1.5) top=WHITE_CONCRETE;
            if (edge>-1.0 && z<6) slab(x,65,z);
            put(x,64,z,top);
            if (x==0 && z==0) put(x,64,z,VERDANT_FROGLIGHT);
            if (Math.abs(x)==3 && z==4) {
                put(x,64,z,OCHRE_FROGLIGHT);
                put(x,63,z,SMOOTH_QUARTZ);
            }
            if (z>=-13 && z<=-4 && Math.abs(x)==3) {
                put(x,64,z,z%3==0 ? OCHRE_FROGLIGHT : STRIPPED_SPRUCE_WOOD);
            }
        }
        // A shallow reflecting pool with a curved lip. Fill after the continuous basin is built.
        for (int z=7;z<=17;z++) for (int x=-9;x<=9;x++) {
            double d=Math.hypot(x,(z-12)*1.92);
            if (d>9.8) continue;
            put(x,62,z,WHITE_CONCRETE);
            put(x,63,z,(x+2*z)%7==0 ? SEA_LANTERN : PRISMARINE_BRICKS);
            put(x,64,z,d>7.75 ? SMOOTH_QUARTZ : WATER);
            if (d>7.75 && z>=12) slab(x,65,z);
        }
        for (int x : new int[]{-5,-4,3,5}) put(x,65,x%2==0 ? 12 : 11,LILY_PAD);
        // Seven inset keys, with gaps at E/F and B/C.
        for(int x=-6;x<=6;x++) {
            if (Math.abs(x)%2==0) {
                for (int z=-12;z<=-10;z++) put(x,64,z,QUARTZ_BLOCK);
            } else if (x!=-1) {
                put(x,64,-12,BLACK_CONCRETE);
                put(x,64,-11,BLACK_CONCRETE);
            }
        }
    }

    private void garden(int side) {
        for (int i=5;i<=17;i++) for (int z=-7;z<=17;z++) {
            int x=side*i;
            double d=Math.min(Math.hypot(i-11,(z-10)*.89)-5.6,Math.hypot(i-11,(z-1)*.74)-3.85);
            if (d>0) continue;
            int top=d< -2.0 ? 66 : 65;
            for (int y=61;y<top;y++)
                put(x,y,z,y==63 ? STRIPPED_OAK_WOOD : y==62 ? OCHRE_FROGLIGHT : SMOOTH_QUARTZ);
            put(x,top,z,d>-.95 ? SMOOTH_QUARTZ : MOSS_BLOCK);
            int noise=Math.floorMod(x*41+z*17+x*z*5+x*x*11+z*z*7,19);
            if (d<-.95) {
                if (noise<4) leaf(x,top+1,z,noise<2 ? FLOWERING_AZALEA_LEAVES : AZALEA_LEAVES);
                else if (noise<10) put(x,top+1,z,noise<6 ? OXEYE_DAISY : noise<8 ? PINK_TULIP : FERN);
            }
        }
        // Low seats and warm light wells on the inside of the garden wall.
        for (int z=-2;z<=3;z++) {
            put(side*7,65,z,SPRUCE_SLAB);
            put(side*8,65,z,STRIPPED_SPRUCE_WOOD);
            put(side*8,66,z,SPRUCE_SLAB);
        }
        for (int z : new int[]{-3,4}) {
            put(side*7,65,z,SMOOTH_QUARTZ);
            put(side*7,66,z,LANTERN);
        }
        tree(side,11,10,8);
        tree(side,9,-5,5);
    }

    private void tree(int side,int x,int z,int height) {
        // Branches spread outwards so neither crown crosses the record or the nameplates.
        for(int dy=0;dy<height;dy++) {
            int i=x+(dy>=3 ? 1 : 0);
            put(side*i,65+dy,z,CHERRY_LOG);
            if (dy==3) put(side*x,68,z,CHERRY_LOG);
        }
        int top=65+height;
        for (int k : new int[]{-1,1}) {
            for (int j=1;j<=3;j++) {
                put(side*(x+1+k*j),top-3+j/2,z+k,CHERRY_LOG);
                put(side*(x+1+k*j),top-3+j/2,z,CHERRY_LOG);
            }
            crown(side*(x+1+k*3),top-1+(k==side ? 0 : 1),z+k,3);
            put(side*(x+1+k*2),top-3,z-1,OCHRE_FROGLIGHT);
        }
        crown(side*(x+1),top+1,z,4);
        crown(side*(x+2),top,z-3,3);
    }

    private void crown(int cx,int cy,int cz,int size) {
        for (int x=-size;x<=size;x++) for (int z=-size;z<=size;z++) for(int y=-2;y<=2;y++) {
            int noise=Math.floorMod((cx+x)*31+(z+cz)*17+y*11,7);
            if (x*x+z*z+3*y*y+noise>size*size+2) continue;
            var pos=new BlockPos(cx+x,cy+y,cz+z);
            if(!blocks.containsKey(pos)) leaf(pos.getX(),pos.getY(),pos.getZ(),CHERRY_LEAVES);
        }
    }

    // Validate the whole footprint before the first write. Existing non-template blocks
    // (including a removed original tile) must never be replaced by a partial upgrade.
    static boolean compatible(Map<BlockPos,BlockState> before, Map<BlockPos,BlockState> after,
                              Function<BlockPos,BlockState> read) {
        for (var entry : after.entrySet()) {
            var pos=entry.getKey();
            var state=read.apply(pos);
            if (state!=entry.getValue() && state!=before.getOrDefault(pos,AIR.getDefaultState())) return false;
        }
        return true;
    }

    static boolean install(ServerWorld world) {
        var storage=world.getPersistentStateManager();
        if (storage.get(INSTALLED)!=null) return true;
        var plan=design();
        if (!compatible(original(),plan,world::getBlockState)) return false;
        for (var entry:plan.entrySet()) {
            if (world.getBlockState(entry.getKey())!=entry.getValue()
                    && !world.setBlockState(entry.getKey(),entry.getValue(),Block.NOTIFY_LISTENERS | Block.FORCE_STATE))
                throw new IllegalStateException("Cannot install Maker garden at "+entry.getKey());
        }
        storage.set(INSTALLED,new Installed());
        return true;
    }

    // Persist with the world so a later session never rebuilds a garden the user has edited.
    private static final class Installed extends net.minecraft.world.PersistentState {}
    private static final net.minecraft.world.PersistentStateType<Installed> INSTALLED =
            new net.minecraft.world.PersistentStateType<>("rhythmc_maker_record_garden_v1",Installed::new,
                    com.mojang.serialization.Codec.INT.fieldOf("layout").codec().xmap(version->new Installed(),state->1),
                    net.minecraft.datafixer.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
}
