package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayBootstrap;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectEditorImGuiView;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectPayload;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity.TextDisplayEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class CaptionLifecycleRegression {
    private static final String ROOT = "cn.qingtianxiaoyu.rhythmcmaker.";
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        var test = CaptionLifecycleRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("probe").invoke(null);
    }

    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var fixture = JsonParser.parseString("""
            {"effects":[
              {"effect-type":"TEXT","start-tick":1,"id":"p","content":"","loc":[2,1,0]},
              {"effect-type":"TRANSFORMATIONS","start-tick":2,"id":"p","type":"BACKGROUND_COLOR","color":[0,0,0,0]},
              {"effect-type":"TRANSFORMATIONS","start-tick":3,"id":"p","type":"TEXT","content":"&8X"},
              {"effect-type":"TRANSFORMATIONS","start-tick":4,"id":"p","type":"REMOVE"}
            ]}
            """).getAsJsonObject();
        var chart = replay(fixture);
        var effects = chart.effects;
        var times = List.of(1d,2d,3d,4d);
        var state = TextDisplayBootstrap.foldUntil(effects,times,3).get("p");
        check(state.displayIndex()==0 && state.transformIndexes().equals(List.of(1,2)), "seek");
        check(TextDisplayBootstrap.foldUntil(effects,times,3.5,(event,start)->3.5).isEmpty(),"empty anchor expired");
        check(TextDisplayBootstrap.foldUntil(effects,times,4).isEmpty(),"remove");
        check(EffectPayload.vector(effects.get(0),"position",null)[0]==2,"anchor");
        String local = System.getenv("MAKER_CAPTION_FIXTURE");
        if(local!=null)try(var in=Files.newBufferedReader(Path.of(local))){
            replay(JsonParser.parseReader(in).getAsJsonObject());
        }
        menu();
        classic();
        System.out.println("CaptionLifecycleRegression OK");
    }

    private static ChartManifest replay(JsonObject source) throws Exception {
        var chart = new ChartManifest();
        ChartStorage.importRhythmc3Document(chart, ChartStorage.convertRhythmc2ToRhythmc3(source,"test",1,0,"",4,120));
        var seed = Class.forName(ROOT+"RhythmcMaker$PlaybackSession$CaptionSeed");
        var ctor = seed.getDeclaredConstructor(JsonObject.class);
        var accept = seed.getDeclaredMethod("accept",String.class,JsonObject.class);
        var write = seed.getDeclaredMethod("write",TextDisplayEntity.class,String.class,JsonObject.class);
        ctor.setAccessible(true);accept.setAccessible(true);write.setAccessible(true);
        var pending = new HashMap<String,Object>();
        var active = new HashMap<String,TextDisplayEntity>();
        var display = new TextDisplayEntity(EntityType.TEXT_DISPLAY,null);
        int starts=0,writes=0,peak=0,removed=0;
        for(var e:chart.effects){
            var id = TextDisplayBootstrap.id(e,-1);
            switch(EffectPayload.string(e,"eventType","")){
                case "TEXT_DISPLAY" -> {
                    pending.put(id,ctor.newInstance(e));
                    starts++;
                }
                case "TEXT_DISPLAY_EFFECT" -> {
                    var kind=EffectPayload.string(e,"type","");
                    var style=pending.get(id);
                    check(style!=null,"missing anchor");
                    if(!kind.equals("TEXT")){accept.invoke(style,kind,e);continue;}
                    var text=TextDisplayBootstrap.displayText(e);
                    if(text.isBlank())continue;
                    var entity=active.computeIfAbsent(id,k->new TextDisplayEntity(EntityType.TEXT_DISPLAY,null));
                    entity.setTextOpacity((byte)0);
                    entity.setInvisible(true);
                    write.invoke(style,entity,text,e);
                    check(!entity.isInvisible() && Byte.toUnsignedInt(entity.getTextOpacity())==255
                            && entity.getBackground()==0 && !entity.getText().getString().isBlank(),"glyph hidden");
                    peak=Math.max(peak,active.size());
                    writes++;
                }
                case "TEXT_DISPLAY_REMOVE" -> { pending.remove(id);active.remove(id);removed++; }
            }
        }
        check(starts>0 && removed==starts && writes>=starts && pending.isEmpty() && active.isEmpty(),"lifecycle");
        var blank = new JsonObject();
        var style = ctor.newInstance(blank);
        var alpha = new JsonObject();alpha.addProperty("targetOpacity",0);
        accept.invoke(style,"OPACITY",alpha);
        write.invoke(style,display,"x",blank);
        check(display.isInvisible() && display.getTextOpacity()==0,"explicit opacity");
        write.invoke(ctor.newInstance(blank),display,"y",blank);
        check(!display.isInvisible() && display.getTextOpacity()==-1,"pool reuse");
        System.out.printf("Imported=%d starts=%d writes=%d peak=%d removed=%d remaining=%d%n",
                chart.effects.size(),starts,writes,peak,removed,active.size());
        return chart;
    }

    private static void menu() throws Exception {
        var client = Class.forName(ROOT+"client.PlayTestClient");
        var panel = Class.forName(ROOT+"client.PlayTestPanel");
        var create = Class.forName(client.getName()+"$DetailReturn").getDeclaredConstructor(String.class,panel);
        var open = client.getDeclaredMethod("consumeDetail",String.class);
        var clear = client.getDeclaredMethod("clearLocation");
        var ready = client.getDeclaredField("returnDetail");
        create.setAccessible(true);open.setAccessible(true);clear.setAccessible(true);
        ready.setAccessible(true);
        var screen = create.newInstance("a",null);
        ready.set(null,screen);
        check(open.invoke(null,"a")==screen && open.invoke(null,"a")!=screen,"one-shot return");
        ready.set(null,screen);
        check(open.invoke(null,"b")!=screen && open.invoke(null,"a")!=screen,"chart changed");
        ready.set(null,screen);clear.invoke(null);
        check(open.invoke(null,"a")!=screen,"stale return");
    }

    private static void classic() throws Exception {
        var editor = new EffectEditorImGuiView(new ChartManifest(),()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},false);
        var point = org.joml.Vector3d.class;
        var draw = editor.getClass().getDeclaredMethod("drawSpatialView",
                Class.forName(ROOT+"client.render.SpatialProjection"),point,boolean.class,boolean.class,double.class);
        draw.setAccessible(true);
        // No camera or ImGui context: classic must return before picking or drawing.
        editor.routeSpatialInput();
        draw.invoke(editor,null,null,true,false,0d);
        check(!editor.draggingSpatial(),"classic gizmo");
    }

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
}
