package cn.qingtianxiaoyu.rhythmcmaker;

import java.nio.file.Path;
import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import net.minecraft.block.Blocks;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

public final class StartBeatStyleRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(StartBeatStyleRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(StartBeatStyleRegression.class.getName()).getMethod("probe").invoke(null);
    }
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var key=new Key(DEFAULT,Part.BEAT);
        var base=classic().named(UUID.randomUUID().toString(),"起始框");
        var lime=Blocks.LIME_CONCRETE.getDefaultState();
        var blue=Blocks.BLUE_CONCRETE.getDefaultState();
        var log=Blocks.OAK_LOG.getDefaultState().with(net.minecraft.state.property.Properties.AXIS,net.minecraft.util.math.Direction.Axis.X);
        var previous=StyleArchive.decode(StyleArchive.encode(base),base.id());
        check(previous.get(key).marker(0)==lime,"legacy default");
        var edited=base.changeMarker(key,0,blue).changeMarker(key,key.w()/2,Blocks.AIR.getDefaultState())
                .changeMarker(key,key.count()-1,log);
        check(edited.get(key).blocks().equals(base.get(key).blocks()),"normal beat unchanged");
        var all=edited.stretch(DEFAULT,Set.copyOf(SIZES),Set.of(Part.BEAT),true).result();
        for(var size:SIZES){
            var k=new Key(size,Part.BEAT);
            var sample=all.get(k);
            check(sample.marker(0)==blue && sample.marker(k.w()/2).isAir() && sample.marker(k.count()-1)==log,"stretch "+size);
            check(sample.blocks().equals(classic().get(k).blocks()),"ordinary column "+size);
            check(!k.frameCell(k.w()+1) && k.frameCell(k.w()),"border mask "+size);
        }
        check(StyleArchive.decode(StyleArchive.encode(all),all.id()).equals(all),"frame roundtrip");
        check(edited.restore(Set.of(key)).equals(base),"reset");
        for(var invalid:List.of(Blocks.TNT,Blocks.WATER,Blocks.HOPPER)){
            try{base.changeMarker(key,0,invalid.getDefaultState());throw new AssertionError("invalid material");}
            catch(IllegalArgumentException expected){}
        }
        try{base.changeMarker(key,key.w()+1,blue);throw new AssertionError("note area");}
        catch(IllegalArgumentException expected){}
        var chart=new ChartManifest();
        chart.laneCount=3;chart.trackHeight=3;
        var stamp=RhythmcMaker.class.getDeclaredMethod("styleStamp",ChartManifest.class,TrackStyle.class);
        stamp.setAccessible(true);
        check(!stamp.invoke(null,chart,base).equals(stamp.invoke(null,chart,edited)),"frame invalidates cached track");
        check(stamp.invoke(null,chart,edited).equals(stamp.invoke(null,chart,all)),"other sizes do not invalidate");
        System.out.println("Start beat style regression passed");
    }
}
