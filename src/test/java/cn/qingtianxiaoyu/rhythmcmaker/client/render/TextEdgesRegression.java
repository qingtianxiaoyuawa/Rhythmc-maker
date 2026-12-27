package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class TextEdgesRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(
                Path.of(
                        TextEdgesRegression.class
                                .getProtectionDomain()
                                .getCodeSource()
                                .getLocation()
                                .toURI()));
        loader.loadClass(TextEdgesRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    private static JsonObject motion(JsonObject d,int index){
        return d.getAsJsonArray("motions").get(index).getAsJsonObject();
    }
    private static void interval(JsonObject d,int i,double a,double b){
        var m=motion(d,i);
        check(Math.abs(m.get("start").getAsDouble()-a)<1e-8
                &&Math.abs(m.get("end").getAsDouble()-b)<1e-8,"motion "+i+" expected "+a+" to "+b+" got "+m);
    }
    public static void runProbe(){
        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",2);
        d.addProperty("span",4);
        var motions=new JsonArray();
        for(var kind:List.of(Preset.RISE_IN,Preset.SWAY,Preset.SPIN_OUT,Preset.FADE_OUT))motions.add(kind.create(4));
        d.add("motions",motions);
        motion(d,3).addProperty("enabled",false);
        InspectorPanel.setDuration(d,motion(d,2),.75);
        var longer=StudioEdit.resizeEvent(c,d,1,8,false,0);
        interval(longer,0,0,.5);
        interval(longer,1,1,5);
        interval(longer,2,6.25,7);
        interval(longer,3,6.5,7);
        interval(d,2,3.25,4);
        var shorter=StudioEdit.resizeEvent(c,d,2.25,3.5,false,0);
        interval(shorter,0,0,.5);
        interval(shorter,2,.5,1.25);
        var tiny=StudioEdit.resizeEvent(c,d,2,2.125,false,0);
        interval(tiny,0,0,.125);
        interval(tiny,2,0,.125);
        var scaled=StudioEdit.resizeEvent(c,d,2,10,true,0);
        interval(scaled,0,0,1);
        interval(scaled,2,6.5,8);
        for(var clip:List.of(shorter,tiny,longer,scaled))check(!EffectClips.compile(c,clip).isEmpty(),"playback");
        check(InspectorPanel.snap(2.8800001,false)==2.9&&InspectorPanel.snap(-2.88,false)==-2.9,"tenths");
        check(InspectorPanel.snap(2.7,true)==3&&InspectorPanel.snap(.1,true)==0,"integer");
        check(InspectorPanel.precision(2.9000001,false).equals("%.1f"),"float noise");
        check(InspectorPanel.precision(2.8800001,false).equals("%.2f"),"legacy float noise");
        check(InspectorPanel.precision(.125,true).equals("%.8g"),"manual beat fraction");
        System.out.println("PASS text edge handles, playback, slider precision");
    }
}
