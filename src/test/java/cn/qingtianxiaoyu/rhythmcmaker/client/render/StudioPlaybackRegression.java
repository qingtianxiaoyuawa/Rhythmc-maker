package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class StudioPlaybackRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(
                Path.of(
                        StudioPlaybackRegression.class
                                .getProtectionDomain()
                                .getCodeSource()
                                .getLocation()
                                .toURI()));
        loader.loadClass(StudioPlaybackRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        var c=chart();
        c.divisionsPerBeat=8;
        c.offsetMillis=-120;
        var title=clip(c,"TITLE",2);
        title.addProperty("span",3);
        var start=p(EffectClips.compile(c,title).getFirst());
        check(start.get("fadeIn").getAsInt()==63&&start.get("fadeOut").getAsInt()==125,"1/8 across tempo change");
        EffectClips.setFade(c,title,"fadeIn",1.5);
        check(p(EffectClips.compile(c,title).getFirst()).get("fadeIn").getAsInt()==1000,"integrate fade across BPM");
        EffectClips.setFade(c,title,"fadeOut",11.25);
        check(EffectClips.span(title)==12.75,"manual duration beyond slider extends strip");
        var compiled=p(EffectClips.compile(c,title).getFirst());
        check(compiled.get("stay").getAsLong()==0&&compiled.get("fadeOut").getAsLong()==11250,"long fade");
        EffectClips.save(c,true,List.of(title),new EffectEditorLayout());
        var loaded=EffectClips.read(c,true).getFirst();
        check(EffectClips.fadeBeats(c,loaded,"fadeOut")==11.25,"authored units preserved");

        var text=clip(c,"TEXT_DISPLAY",0);
        var enter=Preset.RISE_IN.create(2);var exit=Preset.SINK_OUT.create(2);
        var blocks=new JsonArray();blocks.add(enter);blocks.add(exit);
        text.addProperty("span",2);text.add("motions",blocks);
        InspectorPanel.setDuration(text,exit,.125);
        InspectorPanel.setDuration(text,enter,12);
        check(exit.get("start").getAsDouble()==11.875&&exit.get("end").getAsDouble()==12,"exit sticks to end");
        check(enter.get("start").getAsDouble()==0&&enter.get("end").getAsDouble()==12,"enter sticks to start");
        check(EffectClips.compile(c,text).stream().anyMatch(e->p(e).has("color")
                &&p(e).getAsJsonArray("color").get(3).getAsInt()==0),"transparent on first frame");
        var hide=clip(c,"HIDE_NOTES",0);
        p(hide).add("noteTypes",JsonParser.parseString("[\"TAP\"]"));
        EffectClips.save(c,true,List.of(hide),new EffectEditorLayout());
        check(StagePreviewDraft.refresh(c,false,"[]").effects.isEmpty(),"delete last hide in preview");
        p(hide).add("noteTypes",JsonParser.parseString("[\"LOOK\"]"));
        for(ChartManifest stage:List.of(StagePreviewDraft.prepare(c,false,"["+hide+"]"),
                StagePreviewDraft.refresh(c,false,"["+hide+"]"))){
            check(stage.effects.size()==1&&p(stage.effects.getFirst()).getAsJsonArray("noteTypes").get(0).getAsString().equals("LOOK"),
                    "replaced hide is authoritative");
        }
        check(p(c.effects.getFirst()).getAsJsonArray("noteTypes").get(0).getAsString().equals("TAP"),"draft isolation");
        var order=EffectParameterEditor.class.getDeclaredField("POTION_ORDER");
        order.setAccessible(true);var ids=(int[])order.get(null);
        check(Arrays.equals(Arrays.copyOf(ids,7),new int[]{1,2,8,15,33,25,28})
                &&Arrays.stream(ids).distinct().count()==33,"complete priority picker");
        check(StudioPresets.builtins(c).stream().filter(item->item.getAsJsonArray("strips").get(0).getAsJsonObject()
                .getAsJsonObject("data").has("motions")).count()>=10,"compound animations");
    }
}
