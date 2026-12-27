package cn.qingtianxiaoyu.rhythmcmaker;

import java.nio.file.Path;
import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;
import net.minecraft.block.Blocks;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

public final class WorkshopPlatformRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(WorkshopPlatformRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(WorkshopPlatformRegression.class.getName()).getMethod("probe").invoke(null);
    }
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var platform=RhythmcMaker.class.getDeclaredMethod("playbackPlatform",ChartManifest.class);
        platform.setAccessible(true);
        var source=classic().named(UUID.randomUUID().toString(),"同步测试");
        var axis=Blocks.OAK_LOG.getDefaultState().with(net.minecraft.state.property.Properties.AXIS,net.minecraft.util.math.Direction.Axis.X);
        var start=new Key(DEFAULT,Part.START);
        source=source.change(start,start.index(2,0,2),axis).synchronizedPlatforms();
        var all=source.stretch(DEFAULT,Set.copyOf(SIZES),EDITABLE,true).result().synchronizedPlatforms();
        check(!EDITABLE.contains(Part.PLAY) && EDITABLE.size()==4,"editable");
        check(Workshop.ENTRANCE.x==.5,"hub center");
        check(StyleArchive.decode(StyleArchive.encode(all),source.id()).equals(all),"axis persisted");
        for(var size:SIZES){
            var key=new Key(size,Part.START);
            var play=new Key(size,Part.PLAY);
            check(all.get(key).equals(all.get(play)),"mirror "+size);
            check(all.get(play).blocks().get(key.index(key.w()/2,0,2))==axis,"axis "+size);
            var chart=new ChartManifest();
            chart.laneCount=size.width();chart.trackHeight=size.height();
            var stage=(SceneStructure.Cropped)platform.invoke(null,chart);
            var dim=stage.structure().size();
            check(dim.width()==key.w() && dim.height()==size.height()+2 && dim.length()==5,"playback "+size);
            check(stage.anchor().x()==key.w()/2 && stage.anchor().z()==2,"anchor "+size);
            var blocks=stage.structure().blocks();
            for(int i=0;i<key.count();i++)
                check(material(stage.structure().palette().get(blocks[i]))==classic().get(key).blocks().get(i),"geometry "+size);
        }
        System.out.println("PASS 15 platform sizes, full playback, directional material and mirror");
    }
}
