package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class StudioDurationRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(
                Path.of(
                        StudioDurationRegression.class
                                .getProtectionDomain()
                                .getCodeSource()
                                .getLocation()
                                .toURI()));
        loader.loadClass(StudioDurationRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    private static void near(double actual,double expected){
        check(Math.abs(actual-expected)<1e-7,"expected "+expected+", got "+actual);
    }
    public static void runProbe(){
        var c=chart();
        var title=clip(c,"TITLE",1);
        title.addProperty("span",4);
        EffectClips.setFade(c,title,"fadeIn",.5);
        EffectClips.setFade(c,title,"fadeOut",1);
        var half=StudioEdit.resizeEvent(c,title,1,3,true,0);
        near(EffectClips.fadeBeats(c,half,"fadeIn"),.25);
        near(EffectClips.fadeBeats(c,half,"fadeOut"),.5);
        near(half.getAsJsonObject("properties").get("fadeOut").getAsDouble(),250);
        near(EffectClips.fadeBeats(c,StudioEdit.resizeEvent(c,title,1,3,false,0),"fadeOut"),1);
        var text=clip(c,"TEXT_DISPLAY",2);
        text.addProperty("span",4);
        var motions=new JsonArray();
        for(var kind:List.of(Preset.RISE_IN,Preset.PULSE,Preset.SINK_OUT))motions.add(kind.create(4));
        text.add("motions",motions);
        var k=new JsonObject();
        k.addProperty("at",2);k.addProperty("channel","position.X");
        k.addProperty("curve","studio:2");k.addProperty("value",1);
        text.getAsJsonArray("frames").add(k);
        var events=List.of(title,text,clip(c,"FIREWORK",4),clip(c,"TITLE",8));
        var layout=new EffectTrackLayoutModel(null,true);
        for(var d:events)layout.restoreEvent(EffectClips.type(d),StudioEdit.start(d),4,null);
        var before=events.toString();
        var selection=Set.of(0,1,2);
        var plan=StudioEdit.scaleSelection(c,events,layout,selection,2.5);
        near(StudioEdit.start(plan.get(1)),1.5);
        near(StudioEdit.start(plan.get(2)),2.5);
        var m=plan.get(1).getAsJsonArray("motions");
        near(m.get(0).getAsJsonObject().get("end").getAsDouble(),.25);
        near(m.get(1).getAsJsonObject().get("period").getAsDouble(),.5);
        near(m.get(2).getAsJsonObject().get("start").getAsDouble(),1.75);
        near(plan.get(1).getAsJsonArray("frames").get(0).getAsJsonObject().get("at").getAsDouble(),1);
        for(double bad:new double[]{0,Double.NaN,10,21}){
            try{StudioEdit.scaleSelection(c,events,layout,selection,bad);throw new AssertionError("accepted "+bad);}
            catch(IllegalArgumentException expected){}
        }
        check(before.equals(events.toString()),"planning mutates source");
        var names=new HashSet<String>();
        int combos=0, captions=0;
        for(var item:StudioPresets.catalog(c)){
            String name=item.get("name").getAsString();
            check(names.add(name),"duplicate "+name);
            StudioPresets.check(item,c);
            int count=item.getAsJsonArray("strips").size();
            if(count==1){if(StudioPresets.icon(item).equals("TEXT_DISPLAY"))captions++;continue;}
            combos++;
            var chart=chart();
            var board=new EffectTrackLayoutModel(null,true);
            board.addTrack(StudioPresets.icon(item));
            var source=StudioPresets.prepare(item,chart,0,false,Map.of(),Map.of());
            var first=source.plan(chart,List.of(),board,0,null);
            board.restore(first.layout());
            var both=source.plan(chart,first.events(),board,10,null);
            var combined=new ArrayList<>(first.events());
            combined.addAll(both.events());
            var ids=new HashSet<String>();
            for(int i=0;i<2*count;i++){
                var d=combined.get(i);
                var group=StudioEdit.group(d);
                check(!group.isEmpty()&&group.equals(StudioEdit.group(combined.getFirst()))==(i<count),name+" group mapping");
                if(EffectClips.type(d).equals("TEXT_DISPLAY"))
                    check(ids.add(d.getAsJsonObject("properties").get("id").getAsString()),name+" duplicate text id");
            }
            EffectClips.save(chart,true,combined,both.layout());
            check(EffectClips.read(chart,true).size()==2*count,name+" reload");
            for(var d:chart.effects)Rhythmc3EffectCodec.exportEffect(d);
        }
        check(combos>=8&&captions>=20,"catalog coverage");
    }
}
