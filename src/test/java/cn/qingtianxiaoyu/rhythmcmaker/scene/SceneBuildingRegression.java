package cn.qingtianxiaoyu.rhythmcmaker.scene;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import java.util.List;

public final class SceneBuildingRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(java.nio.file.Path.of(SceneBuildingRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(SceneBuildingRegression.class.getName()).getMethod("probe").invoke(null);
    }
    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var bounds=new Bounds(new Point(-117,-64,-128),new Point(138,191,127),0,0,-1,"test");
        var volume=new SceneGrid(bounds);
        var state=Blocks.STONE.getDefaultState();
        for(int x=-117;x<=138;x++)for(int z=-128;z<=127;z++)for(int y:new int[]{-64,191}){
            var p=new BlockPos(x,y,z);
            int k=volume.index(p);
            check(!volume.keys.get(k) && p.equals(volume.position(k)));
            volume.set(k,state);
        }
        check(volume.size()==131072);
        int count=0;
        for(int k=volume.keys.nextSetBit(0);k>=0;k=volume.keys.nextSetBit(k+1)){
            check(volume.get(k)==state);count++;
        }
        check(count==131072);
        var image=new BuildingThumbnail(64,32,64);
        image.add(32,16,32,state);
        var card=image.image("test","test");
        var proxy=BuildingThumbnail.decode(card);
        check(proxy.positions().length==1 && proxy.positions()[0]==(32*32+16)*64+32);
        check(proxy.palette().get(proxy.materials()[0]).equals("minecraft:stone"));
        var large=new RegionBlocks.Structure(card,List.of("minecraft:stone"),new int[count]);
        var blocks=new RegionBlocks();
        blocks.restore("test",JSON.fromJson(JSON.toJson(large),RegionBlocks.Structure.class));
        check(blocks.snapshot("test").cells().length==count);
        var legacy=new RegionBlocks.Structure(null,List.of("minecraft:stone"),new int[]{0,0,0,0});
        blocks.restore("legacy",legacy);
        check(BuildingThumbnail.decode(BuildingThumbnail.legacy("旧建筑 01234567-89ab-cdef-0123-456789abcdef",legacy)).positions()[0]==0);
        var s=new Settings();s.op=Op.FILL;s.a=bounds.min();s.b=bounds.max();
        blocks.start(null,bounds,s,false,new Feedback(),f->{});
        check(blocks.busy());blocks.cancel();
        s.a=new Point(-118,0,0);
        try{
            blocks.start(null,bounds,s,false,new Feedback(),f->{});
            throw new AssertionError("out of bounds selection");
        }catch(IllegalArgumentException expected){check(!blocks.busy());}
    }
    private static void check(boolean value){if(!value)throw new AssertionError();}
}
