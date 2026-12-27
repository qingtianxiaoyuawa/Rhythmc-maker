package cn.qingtianxiaoyu.rhythmcmaker;

import java.nio.file.Path;
import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.PotionIds;
import net.minecraft.block.Blocks;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

public final class WorkshopHelpRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(WorkshopHelpRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(WorkshopHelpRegression.class.getName()).getMethod("probe").invoke(null);
    }
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var base=classic();
        var draft=base.named(UUID.randomUUID().toString(),"留空");
        var air=Blocks.AIR.getDefaultState();
        for(var key:KEYS){
            var cells=base.get(key).blocks();
            int at=0;
            while(cells.get(at).isAir())at++;
            var hole=draft.change(key,at,air);
            check(hole.get(key).blocks().get(at).isAir(),"empty "+key);
            check(hole.change(key,at,cells.get(at)).equals(draft),"refill "+key);
            check(hole.restore(Set.of(key)).equals(draft),"restore "+key);
            draft=hole;
        }
        check(StyleArchive.decode(StyleArchive.encode(draft),draft.id()).equals(draft),"75 holes round trip");
        var beat=new Key(DEFAULT,Part.BEAT);
        var model=base.get(beat).blocks();
        var blank=base.named(UUID.randomUUID().toString(),"全空拍线");
        for(int i=0;i<model.size();i++){
            if(!model.get(i).isAir())blank=blank.change(beat,i,air);
            else try{
                blank.change(beat,i,Blocks.GLASS.getDefaultState());
                throw new AssertionError("outside mask");
            }catch(IllegalArgumentException expected){}
        }
        var result=blank.stretch(DEFAULT,Set.copyOf(SIZES),Set.of(Part.BEAT),false).result();
        for(var size:SIZES)check(result.get(new Key(size,Part.BEAT)).blocks().stream().allMatch(b->b.isAir()),"empty stretch "+size);
        check(StyleArchive.decode(StyleArchive.encode(result),blank.id()).equals(result),"empty stretch round trip");
        var ids=new HashSet<String>();
        for(int i=1;i<=33;i++){
            var path=PotionIds.path(String.valueOf(i));
            check(ids.add(path)&&net.minecraft.registry.Registries.STATUS_EFFECT.containsId(net.minecraft.util.Identifier.ofVanilla(path)),"status "+i);
        }
        for(var kind:TextMotion.Preset.values()){
            var b=kind.create(4);
            var original=b.deepCopy();
            var samples=new HashSet<TextMotion.Preview>();
            for(int i=0;i<32;i++){
                var pose=TextMotion.preview(b,i/32d,"RhythMC");
                check(Double.isFinite(pose.x()+pose.y()+pose.sx()+pose.sy()+pose.yaw()+pose.roll())
                        &&pose.alpha()>=0&&pose.alpha()<=1,"invalid hover "+kind);
                samples.add(pose);
            }
            check(samples.size()>1&&b.equals(original),"static or destructive preview "+kind);
        }
        System.out.println("PASS workshop erasure, mask, stretch, 33 potion IDs and 30 read-only motion previews");
    }
}
