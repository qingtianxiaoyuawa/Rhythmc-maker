package cn.qingtianxiaoyu.rhythmcmaker;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.block.Blocks;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

public final class PersonalizationRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(PersonalizationRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(PersonalizationRegression.class.getName()).getMethod("probe").invoke(null);
    }
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var normal=classic();
        check(KEYS.size()==75 && SIZES.size()==15,"sizes");
        for(var block:List.of(Blocks.AIR,Blocks.HOPPER,Blocks.WATER,Blocks.TNT,Blocks.DIAMOND_BLOCK,
                Blocks.SAND,Blocks.PISTON,Blocks.SLIME_BLOCK,Blocks.REDSTONE_BLOCK,Blocks.OBSERVER))
            check(!allowed(block.getDefaultState()),"unsafe material");
        var style=normal.named(UUID.randomUUID().toString(),"深海蓝");
        var blue=Blocks.BLUE_CONCRETE.getDefaultState();
        for(var k:KEYS) {
            var sample=style.get(k);
            int first=-1;
            for(int i=0;i<sample.blocks().size();i++)if(!sample.blocks().get(i).isAir()) {
                check(allowed(sample.blocks().get(i)),"classic palette "+k);
                if(first<0)first=i;
            }
            check(first>=0,"empty "+k);
            style=style.change(k,first,blue);
        }
        var all=Set.copyOf(SIZES);var parts=EnumSet.allOf(Part.class);
        for(var source:SIZES) {
            var protectedPlan=style.stretch(source,all,parts,true);
            check(protectedPlan.skipped()==70 && protectedPlan.result().equals(style),"manual protection");
            var stretch=style.stretch(source,all,parts,false);
            check(stretch.updated()==70,"stretch all");
            for(var k:KEYS)for(int i=0;i<k.count();i++)
                check(normal.get(k).blocks().get(i).isAir()==stretch.result().get(k).blocks().get(i).isAir(),"geometry "+k);
        }
        var except=new Key(new Size(5,3),Part.START);
        var single=style.restore(Set.of(except));
        var plan=single.stretch(DEFAULT,all,parts,true);
        check(plan.skipped()==69 && plan.updated()==1 && plan.result().get(except).origin()==Origin.STRETCHED,"individual protection");
        byte[] zip=StyleArchive.encode(style);
        check(StyleArchive.decode(zip,style.id()).equals(style),"archive");
        for(byte[] bad:List.of(new byte[0],Arrays.copyOf(zip,zip.length/2),Arrays.copyOf(zip,zip.length-1),new byte[2097153])){
            try{StyleArchive.decode(bad,style.id());throw new AssertionError("invalid import");}
            catch(java.io.IOException expected){}
        }
        for(int i=0;i<5;i++){
            Personalization.audio(i,10+i);
            Personalization.load();
            check(Personalization.sound()==i && Personalization.layers().size()==(i==1?2:1)
                    && Personalization.pitch()==(10+i)/20f,"audio");
        }
        System.out.println("Appearance: 75 structures, 15 source sizes, selective stretch, safety, archive and 5 sound settings passed");
    }
}
