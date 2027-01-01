package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.StagePreviewDraft;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import imgui.ImGui;
import imgui.type.ImInt;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound.*;

public final class CompoundRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(Path.of(CompoundRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(CompoundRegression.class.getName()).getMethod("runProbe").invoke(null);
    }
    private static void reject(Runnable task){
        try{task.run();throw new AssertionError("illegal compound accepted");}
        catch(IllegalArgumentException expected){}
    }
    private static void near(double a,double b){check(Math.abs(a-b)<1e-6,a+" != "+b);}
    private static EffectTrackLayoutModel rows(List<JsonObject> data){
        var rows=new EffectTrackLayoutModel(null,true);
        for(var d:data){
            var type=EffectClips.type(d);
            rows.addEvent(type,StudioEdit.start(d),4,rows.addTrack(type).id);
        }
        return rows;
    }
    private static JsonObject wrap(ChartManifest c,List<JsonObject> data){
        var all=new LinkedHashSet<Integer>();
        for(int i=0;i<data.size();i++)all.add(i);
        return CompoundTimeline.wrap(c,data,rows(data),all,0).data().getFirst();
    }
    private static void call(Object view,String name) throws Exception{
        var method=view.getClass().getDeclaredMethod(name);method.setAccessible(true);method.invoke(view);
    }
    private static void selectFirst(EffectEditorImGuiView view)throws Exception{
        var method=view.getClass().getDeclaredMethod("select",int.class);method.setAccessible(true);method.invoke(view,0);
    }
    public static void runProbe() throws Exception{
        var c=chart();
        var a=clip(c,TEXT,2);var b=clip(c,TEXT,3);
        p(a).add("position",JsonParser.parseString("[-1,0,0]"));p(b).add("position",JsonParser.parseString("[1,0,0]"));
        p(a).add("color",JsonParser.parseString("[10,20,30,128]"));
        var mixed=List.of(a,clip(c,"TITLE",3));
        reject(()->wrap(c,mixed));
        var locked=rows(List.of(a));locked.tracks().getFirst().locked=true;
        reject(()->CompoundTimeline.wrap(c,List.of(a),locked,Set.of(0),0));
        a.addProperty("editGroup","G");b.addProperty("editGroup","G");
        check(!CompoundTimeline.reason(List.of(a,b),Set.of(0),0).isEmpty(),"partial group");
        var d=wrap(c,List.of(a,b));
        near(StudioEdit.start(d),2);near(EffectClips.span(d),3);
        near(StudioEdit.start(children(d).get(1)),1);
        check(layout(d).tracks.size()==2,"tracks");
        var malformed=d.deepCopy();
        children(malformed).getFirst().addProperty("eventType","TITLE");
        reject(()->EffectClips.compile(c,malformed));
        var deep=d;
        for(int i=1;i<8;i++)deep=wrap(c,List.of(deep));
        var limit=deep;
        reject(()->wrap(c,List.of(limit)));
        var independent=EffectClips.copy(d,c,List.of(d));
        check(!p(children(independent).getFirst()).get("id").equals(p(children(d).getFirst()).get("id")),"copy IDs");
        check(!StudioEdit.group(children(independent).getFirst()).equals(StudioEdit.group(children(d).getFirst())),"independent groups");
        var original=d.deepCopy();
        var nested=wrap(c,List.of(d));
        var partial=CompoundTimeline.unwrap(c,List.of(nested),rows(List.of(nested)),0,true);
        check(is(partial.data().getFirst()),"unmodified unwrap preserves inner compound");
        var animated=d.deepCopy();
        var blocks=new JsonArray();animated.add("motions",blocks);
        blocks.add(TextMotion.Preset.FADE_IN.create(3));
        near(p(flatten(animated).getFirst()).get("targetOpacity").getAsInt(),0);
        blocks.add(TextMotion.Preset.TYPEWRITER.create(3));
        reject(()->flatten(animated));
        var linked=d.deepCopy();
        info(linked).addProperty("follow",7);
        info(linked).addProperty("in",1);
        var sample=StudioPresets.capture("nested",c,List.of(linked),rows(List.of(linked)),Set.of(0));
        var dest=rows(List.of());dest.addTrack(TEXT);
        var mapped=StudioPresets.prepare(sample,c,0,false,Map.of(7,-1),Map.of()).plan(c,List.of(),dest,0,null);
        near(info(mapped.events().getFirst()).get("follow").getAsInt(),-1);
        p(d).add("rotation",JsonParser.parseString("[0,0,90]"));
        p(d).add("scale",JsonParser.parseString("[2,2,2]"));p(d).addProperty("targetOpacity",128);
        info(d).addProperty("follow",0);
        var flat=flatten(d);
        near(p(flat.getFirst()).getAsJsonArray("position").get(1).getAsDouble(),-2);
        near(p(flat.getFirst()).get("targetOpacity").getAsInt(),128);
        near(p(flat.getFirst()).getAsJsonArray("color").get(3).getAsInt(),64);
        pivot(d,center(d,1));
        near(p(flatten(d).getFirst()).getAsJsonArray("position").get(1).getAsDouble(),-2);
        check(!ClipInspector.accepts(d,"text",3,null),"forbidden channel");
        key(d,"position.X",1,"3","linear");
        var runtime=EffectClips.compile(c,d);
        check(runtime.stream().allMatch(x->EffectClips.type(x).startsWith(TEXT)&&!Rhythmc3EffectCodec.exportEffect(x).has("compound")),"official only");
        check(runtime.stream().filter(x->EffectClips.type(x).equals("TEXT_DISPLAY_DESYNC_TRACK")).count()==2,"follow cleanup");
        var trimmed=StudioEdit.resize(c,d,3,4,false,0);
        near(origin(trimmed),2);near(StudioEdit.start(flatten(trimmed).getFirst()),3);
        var restored=StudioEdit.resize(c,trimmed,2,5,false,0);
        check(flatten(restored).size()==2,"restore trimmed");
        var scaled=StudioEdit.resize(c,d,2,8,true,0);
        near(StudioEdit.start(children(scaled).getLast()),2);near(EffectClips.span(children(scaled).getFirst()),4);
        var pair=StudioEdit.split(c,d,3.5,List.of(d),0);
        near(origin(pair.right()),2);check(StudioEdit.join(pair.left(),pair.right()).equals(d),"split join");
        for(boolean preserve:List.of(true,false)){
            var result=CompoundTimeline.unwrap(c,List.of(d),rows(List.of(d)),0,preserve);
            check(result.data().size()==2&&!is(result.data().getFirst()),"unwrap");
        }
        var saved=chart();
        EffectClips.save(saved,true,List.of(d),rows(List.of(d)).snapshot());
        check(EffectClips.read(saved,true).equals(List.of(d)),"layout validation");
        var document=MakerRmcd.encode(saved,true);
        var file=Path.of("compound.rmcd");Files.writeString(file,document);
        var read=MakerRmcd.class.getDeclaredMethod("read",Path.class,String.class);read.setAccessible(true);
        var reopened=(ChartManifest)read.invoke(null,file,MakerRmcd.hash(document));
        check(EffectClips.read(reopened,true).equals(List.of(d)),"RMCD");
        var owner=reopened.effectEditorLayout.groups.getFirst().draft();
        children(owner).getFirst().addProperty("eventType","TITLE");
        try{MakerRmcd.encode(reopened,false);throw new AssertionError("invalid RMCD accepted");}
        catch(java.io.IOException expected){}
        var presets=StudioPresets.catalog(c).stream().filter(z->StudioPresets.category(z).equals("文本复合片段")).toList();
        check(presets.size()==10,"catalog");
        for(var item:presets){
            StudioPresets.check(item,c);
            var target=rows(List.of());target.addTrack(TEXT);
            var copy=StudioPresets.prepare(item,c,0,false,Map.of(),Map.of()).plan(c,List.of(),target,0,null);
            check(copy.events().size()==1&&is(copy.events().getFirst()),"preset insert");
            var motion=copy.events().getFirst();
            p(motion).addProperty("targetOpacity",200);
            check(!EffectClips.compile(c,motion).isEmpty(),"animation");
        }
        if(System.getProperty("os.name").startsWith("Windows"))nativeUi(original);
        System.out.println("CompoundRegression OK");
    }
    private static void nativeUi(JsonObject original)throws Exception{
        net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();
        ImGui.createContext();
        try{
            var io=ImGui.getIO();io.addConfigFlags(imgui.flag.ImGuiConfigFlags.DockingEnable);
            io.setIniFilename(null);io.setDisplaySize(1280,720);io.setDeltaTime(1f/60f);
            io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
            var c=chart();var nested=wrap(c,List.of(original));var outer=List.of(nested,clip(c,"TITLE",6));
            EffectClips.save(c,true,outer,rows(outer).snapshot());
            var view=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
            Runnable render=()->{ImGui.newFrame();view.render(null);ImGui.render();};
            selectFirst(view);render.run();render.run();
            call(view,"enterCompound");render.run();call(view,"enterCompound");render.run();
            near(view.playheadBeat(),2);
            var field=view.getClass().getDeclaredField("workingEffects");field.setAccessible(true);
            var layer=(JsonObject)((List<?>)field.get(view)).getFirst();
            p(layer).addProperty("text","modified");
            var stage=StagePreviewDraft.refresh(c,false,view.stageDraft());
            check(EffectClips.read(stage,true).size()==2,"stage siblings");
            var external=view.getClass().getDeclaredField("external");external.setAccessible(true);external.setBoolean(view,false);
            var isolated=StagePreviewDraft.refresh(c,false,view.stageDraft());
            check(EffectClips.read(isolated,true).size()==1,"isolated stage");
            view.saveToChart();
            var main=EffectClips.read(c,true);
            check(main.size()==2&&p(children(children(main.getFirst()).getFirst()).getFirst()).get("text").getAsString().equals("modified"),"nested save");
            check(view.cancelStudioTool()&&view.cancelStudioTool(),"back");
            render.run();call(view,"undo");view.saveToChart();
            check(!EffectClips.read(c,true).toString().contains("modified"),"undo inner edits");
            call(view,"redo");view.saveToChart();
            check(EffectClips.read(c,true).toString().contains("modified"),"redo inner edits");
        }finally{ImGui.destroyContext();}
    }
}
