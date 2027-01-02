package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayBootstrap;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class PictureToolsRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(PictureToolsRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(PictureToolsRegression.class.getName()).getMethod("probe").invoke(null);
    }

    public static void probe() throws Exception {
        var item=new Item(Kind.RECT,List.of(new Point(-2,-1),new Point(2,1)),0xff0000ff,.1,true,30,null,
                new Gradient(0x0000ff80,45),null);
        var frame=PictureDocument.Frame.of(item);
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)if(x!=0 || y!=0){
            var delta=frame.world(x,y);
            var scaled=frame.resize(item,x,y,delta.x(),delta.y(),false,false);
            var next=PictureDocument.Frame.of(scaled);
            check(frame.handle(-x,-y,0).distance(next.handle(-x,-y,0))<1e-6,"opposite handle");
            check(Math.abs(next.box().right()-next.box().left()-4-Math.abs(x))<1e-6,"horizontal resize");
            check(Math.abs(next.box().top()-next.box().bottom()-2-Math.abs(y))<1e-6,"vertical resize");
            var centre=frame.resize(item,x,y,delta.x(),delta.y(),true,true);
            check(centre.centre().distance(item.centre())<1e-6 && centre.stretch()==1,"centre lock");
        }
        var doc=new PictureDocument(List.of(item));
        doc.select(0);doc.begin();doc.update(item.resize(2,1));doc.update(item.resize(2,3));doc.finish();
        doc.undo();check(!doc.dirty(),"one gesture");doc.redo();doc.duplicate();
        check(doc.selected().gradient().equals(item.gradient()),"gradient copy");
        var data=create(NAME,1,4,3,doc.items());
        check(items(data).equals(doc.items()),"gradient and aspect round trip");
        check(plan(doc.items()).quads().stream().map(Quad::rgba).distinct().count()>12,"diagonal ramp");
        check(TextCompound.flatten(data).size()==count(data),"gradient export");
        var nativeItem=new Item(Kind.TEXT,List.of(new Point(0,0)),0xff0000ff,.4,false,0,
                PictureFonts.make("ABC",0),new Gradient(0x00ff00ff,0),null).resize(2,1);
        var text=create(NAME,0,4,3,List.of(nativeItem));
        var props=p(TextCompound.flatten(text).getFirst());
        check(props.get("text").getAsString().contains("</#00FF00>"),"native gradient");
        check(Math.abs(props.getAsJsonArray("scale").get(0).getAsDouble()-3.2)<1e-6,"native width");
        InspectorPanel.chooseMotion(text,RISE_IN,-1,8);
        InspectorPanel.chooseMotion(text,BOB,-1,8);
        InspectorPanel.chooseMotion(text,FADE_OUT,-1,8);
        var list=text.getAsJsonArray("motions");
        list.add(POP_IN.create(4));
        var old=text.deepCopy();
        InspectorPanel.chooseMotion(text,SLIDE_IN,0,8);
        InspectorPanel.chooseMotion(text,SWAY,1,8);
        InspectorPanel.chooseMotion(text,RISE_OUT,2,8);
        check(list.size()==3 && old.getAsJsonArray("motions").size()==4,"replace phase only");
        check(list.get(0).getAsJsonObject().get("end").getAsDouble()==.125,"timing kept");
        check(!EffectClips.compile(chart(),text).isEmpty(),"animation compile");
        fonts();
        scrub();
    }

    private static void fonts() throws Exception {
        PictureFonts.prepare().join();
        for(String name:List.of("zcoolkuaile","mashanzheng","rajdhani")){
            int index=PictureFonts.index("preset:"+name);
            check(index>=6,"preset "+name);
            var g=PictureFonts.make(index==8?"BPM 120":"节奏",index);
            check(!g.runs().isEmpty(),"rasterize "+name);
            var item=new Item(Kind.TEXT,List.of(new Point(0,0)),0x4444ffff,.7,false,13,g,
                    new Gradient(0x77ffccee,-90),null);
            var data=create(NAME,1,2,3,List.of(item.resize(.7,1.25)));
            check(count(data)>1 && items(data).getFirst().glyphs().equals(g),"frozen glyphs");
        }
        var dir=Files.createTempDirectory(Path.of("."),"fonts-");
        var file=dir.resolve("sample.ttf");
        try(var stream=PictureFonts.class.getResourceAsStream("/assets/rhythmc_maker/font/rajdhani.ttf")){
            Files.copy(Objects.requireNonNull(stream),file);
        }
        var store=dir.resolve("shared");
        var first=PictureFonts.install(file,store);
        check(first.id().equals(PictureFonts.install(file,store).id()),"font reuse");
        Files.writeString(file,"broken");
        try{PictureFonts.install(file,store);throw new AssertionError("invalid font installed");}
        catch(java.io.IOException expected){ /* rejected */ }
        check(PictureFonts.scan(store).size()==1 && PictureFonts.scan(store).getFirst().id().equals(first.id()),"reload");
    }

    private static void scrub(){
        var events=new ArrayList<JsonObject>();
        var times=new ArrayList<Double>();
        for(int i=0;i<5000;i++){
            JsonObject e=new JsonObject();
            e.addProperty("id","sample");
            e.addProperty("effectType",i==0?"TEXT_DISPLAY":i==4999?"TEXT_DISPLAY_REMOVE":"TEXT_DISPLAY_EFFECT");
            e.addProperty("type",i%2==0?"OPACITY":"TEXT");
            e.addProperty("text","v"+i);
            events.add(e);times.add((double)i);
        }
        var index=new TextDisplayBootstrap.ScrubIndex(events,times,(e,t)->Double.POSITIVE_INFINITY);
        check(index.at(4999).isEmpty() && index.at(-1).isEmpty(),"remove and rewind");
        for(int i=0;i<10000;i++){
            int beat=2+(i*223)%4997;
            var state=index.at(beat).get("sample");
            check(state.transformIndexes().equals(List.of(beat-1,beat)) && state==index.at(beat+.1).get("sample"),"sample latest channels");
        }
        var expiring=new TextDisplayBootstrap.ScrubIndex(events,times,(e,t)->.5);
        check(expiring.at(.49).size()==1 && expiring.at(.5).isEmpty() && expiring.at(1).get("sample").displayIndex()==-1,"expiry boundary");
    }
}
