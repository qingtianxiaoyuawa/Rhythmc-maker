package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.*;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class TextMotionRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(
                Path.of(
                        TextMotionRegression.class
                                .getProtectionDomain()
                                .getCodeSource()
                                .getLocation()
                                .toURI()));
        loader.loadClass(TextMotionRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        var c=chart();
        var stops=List.of(new EffectGradient.Stop(0,0xff0000),new EffectGradient.Stop(.5,0x00ff00),new EffectGradient.Stop(1,0x0000ff));
        String raw="红橙绿青蓝\n音🎶符";
        String text=EffectGradient.markup(raw,stops);
        var fmt=EffectTextFormatter.getInstance();
        check(fmt.text(text,0xffffff).getString().equals(raw),"displayed markup");
        check(EffectGradient.markup(text,stops).equals(text),"gradient replaces prior stops");
        var preview=fmt.preview(text,0xffffff);
        check(preview.get(0).color()==0xff0000&&preview.get(2).color()==0x00ff00&&preview.get(4).color()==255,"gradient samples");
        check(EffectGradient.prefix(text,0).isBlank()==false,"seek-safe first character");
        check(EffectGradient.strip(EffectGradient.prefix(text,.5)).equals("红橙绿青"),"typewriter with gradients");
        check(fmt.text("&a绿§l粗",0).getString().equals("绿粗"),"legacy format");
        var d=clip(c,"TEXT_DISPLAY",1);
        d.addProperty("span",4);
        p(d).addProperty("text",text);
        p(d).add("color",JsonParser.parseString("[10,40,95,140]"));
        p(d).addProperty("targetOpacity",200);
        key(d,"position.Y",1,"3.5","linear");
        key(d,"targetOpacity",1,"100","linear");
        key(d,"color",2,"[255,95,110,178]","step");
        key(d,"rotation.Z",1,"1.0","step");
        var base=EffectClips.compile(c,d);
        var motions=new JsonArray();d.add("motions",motions);
        for(var kind:Preset.values()){
            var f=kind.create(4);
            motions.add(f);
            var original=d.deepCopy();
            var events=EffectClips.compile(c,d);
            check(events.getLast().get("beat").getAsDouble()==5,"object end "+kind);
            check(events.stream().noneMatch(e->e.has("motions")||e.has("frames")||p(e).has("motions")),"bake "+kind);
            check(events.stream().allMatch(e->!p(e).has("targetOpacity")||p(e).get("targetOpacity").getAsInt()>=0
                    &&p(e).get("targetOpacity").getAsInt()<=255),"opacity range "+kind);
            check(d.equals(original),"mutated keys "+kind);
            f.addProperty("enabled",false);
            check(EffectClips.compile(c,d).equals(base),"bypass "+kind);
            motions.remove(0);
        }
        var enter=Preset.RISE_IN.create(4);enter.addProperty("ease",0);
        motions.add(enter);motions.add(Preset.BREATHE.create(4));motions.add(Preset.SPIN.create(4));motions.add(Preset.FADE_OUT.create(4));
        var events=EffectClips.compile(c,d);
        check(p(events.getFirst()).getAsJsonArray("position").get(1).getAsDouble()==.5,"spawn offset");
        check(events.stream().anyMatch(e->at(e,1.25)&&p(e).has("position")&&near(p(e).getAsJsonArray("position").get(1).getAsDouble(),1.5)),"position after key");
        check(events.stream().anyMatch(e->at(e,1.25)&&p(e).has("targetOpacity")&&p(e).get("targetOpacity").getAsInt()==88),"opacity after key");
        check(events.stream().anyMatch(e->at(e,2)&&p(e).has("rotation")&&near(p(e).getAsJsonArray("rotation").get(2).getAsDouble(),Math.toDegrees(1)+90)),"degree/radian mix");
        check(events.stream().anyMatch(e->at(e,3)&&p(e).has("color")&&p(e).getAsJsonArray("color").get(3).getAsInt()==178),"RGBA");
        var scaled=StudioEdit.resize(c,d,1,9,true,0);
        check(scaled.getAsJsonArray("motions").get(0).getAsJsonObject().get("end").getAsDouble()==1,"resize motion");
        var trimmed=StudioEdit.resize(c,d,1.25,4,false,0);
        check(near(p(EffectClips.compile(c,trimmed).getFirst()).getAsJsonArray("position").get(1).getAsDouble(),1.5),"trimmed motion");
        var tracks=new EffectTrackLayoutModel(null,true);
        tracks.addEvent("TEXT_DISPLAY",1,4,null);
        var preset=StudioPresets.capture("动画",c,List.of(d),tracks,Set.of(0));
        StudioPresets.check(preset,c);
        check(StudioPresets.prepare(preset,c,4,true,Map.of(),Map.of())!=null,"seconds across BPM");
        EffectClips.save(c,true,List.of(d),new EffectEditorLayout());
        Path file=Files.createTempFile("motion-layout-",".json");
        try{
            EditorTrackLayoutFile.write(file,EditorTrackLayout.of(c),c.effectEditorLayout);
            var imported=chart();
            for(var event:c.effects){
                var out=Rhythmc3EffectCodec.exportEffect(event);
                check(!out.has("motions")&&!p(out).has("motions"),"editor metadata leaked");
                imported.effects.add(Rhythmc3EffectCodec.importEffect(out));
            }
            EditorTrackLayoutFile.restoreEffects(file,imported);
            var read=EffectClips.read(imported,true).getFirst();
            check(read.get("motions").equals(motions)&&read.get("frames").equals(d.get("frames")),"animation round trip");
            check(p(read).get("text").getAsString().equals(text),"gradient round trip");
        }finally{Files.deleteIfExists(file);}
        System.out.println("PASS 30 motions, gradients, keys, retiming, RGBAs, editor export");
    }
    static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
    static boolean at(JsonObject e,double t){return near(e.get("beat").getAsDouble(),t);}
}
