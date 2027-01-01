package cn.qingtianxiaoyu.rhythmcmaker;

import net.minecraft.block.Blocks;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;

public final class HubGardenRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(HubGardenRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(HubGardenRegression.class.getName()).getMethod("probe").invoke(null);
    }

    private static void check(boolean ok,String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void probe() {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var old=HubStage.original();
        var garden=HubStage.design();
        var air=Blocks.AIR.getDefaultState();
        check(old.size()==242 && garden.keySet().containsAll(old.keySet()),"entire template");
        check(HubStage.compatible(old,garden,p->old.getOrDefault(p,air)),"template migration");
        check(HubStage.compatible(old,garden,garden::get),"idempotent");
        var center=new BlockPos(0,64,0);
        check(!HubStage.compatible(old,garden,p->p.equals(center)?air:old.getOrDefault(p,air)),"removed tile");
        check(!HubStage.compatible(old,garden,p->p.equals(center.east(10))?
                Blocks.CHEST.getDefaultState():old.getOrDefault(p,air)),"custom building");
        for (var p : new BlockPos[]{center.up(),HubGuide.STAND,BlockPos.ofFloored(Workshop.PORTAL).down()}) {
            check(!garden.containsKey(p) && !garden.containsKey(p.up()) && garden.containsKey(p.down()),"clearance "+p);
        }
        int water=0;
        for (var entry:garden.entrySet()) {
            var pos=entry.getKey();
            check(pos.getX()<22 || pos.getX()>50 || Math.abs(pos.getZ())>8,"workshop overlap");
            if (!entry.getValue().isOf(Blocks.WATER)) continue;
            water++;
            for (var face:Direction.values()) if (face!=Direction.UP) {
                var neighbour=garden.get(pos.offset(face));
                check(neighbour!=null && (neighbour.isOf(Blocks.WATER) || neighbour.isOpaque()),"leak "+pos+face);
            }
        }
        check(water>0,"reflecting pool");
        var profile=ProfileComponent.CODEC.parse(NbtOps.INSTANCE,HubGuide.profile()).getOrThrow();
        check(profile.getName().orElseThrow().equals("qingtianxiaoyu_1"),"identity");
        check(profile.getOverride().body().isPresent() && profile.getOverride().model().isPresent(),"offline skin");
        var tips=HubGuide.TIPS;
        check(tips.size()>=45 && new HashSet<>(tips).size()==tips.size(),"tip variety");
        var seen=new HashSet<Integer>();
        var random=new Random(403);
        int last=-1;
        for (int i=0;i<4096;i++) {
            int pick=HubGuide.nextTip(last,random);
            check(pick!=last && !tips.get(pick).isBlank(),"repeated or blank tip");
            seen.add(pick);
            last=pick;
        }
        check(seen.size()==tips.size(),"unreachable tip");
        System.out.println("Checked "+garden.size()+" blocks and "+tips.size()+" tips");
    }
}
