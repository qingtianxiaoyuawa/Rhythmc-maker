package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.JsonObject;
import imgui.ImGui;
import imgui.type.ImInt;
import net.minecraft.client.input.KeyInput;
import java.nio.file.Path;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound.*;

public final class CompoundOperationsRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        var test=CompoundOperationsRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("runProbe").invoke(null);
    }
    private static EffectTrackLayoutModel rows(List<JsonObject> data){
        var model=new EffectTrackLayoutModel(null,true);
        int n=3;
        for(var d:data){
            var row=model.addTrack(EffectClips.type(d));
            row.height=42;
            model.addEvent(row.type,StudioEdit.start(d),n++,row.id);
        }
        return model;
    }
    private static JsonObject wrap(ChartManifest c,JsonObject d){
        return CompoundTimeline.wrap(c,List.of(d),rows(List.of(d)),Set.of(0),0).data().getFirst();
    }
    public static void runProbe() throws Exception {
        var c=chart();
        var data=List.of(clip(c,TEXT,2),clip(c,TEXT,6));
        var source=rows(data);
        var wrapped=CompoundTimeline.wrap(c,data,source,Set.of(0,1),0);
        var outer=new EffectTrackLayoutModel(null,true);
        outer.restore(wrapped.layout());
        var d=wrapped.data().getFirst();
        for(boolean preserve:List.of(false,true)){
            var result=CompoundTimeline.unwrap(c,List.of(d),outer,0,preserve);
            check(result.layout().tracks.size()==2,"spaced layers must stay separate");
            for(int i=0;i<2;i++){
                var pos=result.layout().positions.get(i);
                check(pos.trackId.equals(source.position(i).trackId)&&pos.denominator==3+i,"lane or grid lost");
            }
        }
        var trim=StudioEdit.resize(c,d,6,8,false,0);
        var result=CompoundTimeline.unwrap(c,List.of(trim),outer,0,true);
        check(result.data().size()==1&&result.layout().positions.getFirst().trackId.equals(source.position(1).trackId),"trimmed lane");
        var locked=d.deepCopy();
        var layout=layout(locked);layout.tracks.getLast().locked=true;
        contents(locked,children(locked),layout);
        check(!CompoundTimeline.unwrapReason(locked,false).isEmpty(),"locked lane");
        var grouped=d.deepCopy();grouped.addProperty("editGroup","g");
        check(!CompoundTimeline.unwrapReason(grouped,true).isEmpty(),"partial ungroup");
        var deep=d;
        for(int i=1;i<LIMIT;i++)deep=wrap(c,deep);
        check(!CompoundTimeline.reason(List.of(deep),Set.of(0),0).isEmpty(),"menu depth");
        check(!CompoundTimeline.reason(List.of(d,clip(c,"TITLE",10)),Set.of(0,1),0).isEmpty(),"mixed selection");
        if(System.getProperty("os.name").startsWith("Windows"))nativeUi(c,d);
        System.out.println("CompoundOperationsRegression OK");
    }
    private static Object field(Object v,String name)throws Exception{
        var f=v.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(v);
    }
    private static Object call(Object v,String name,Object... args)throws Exception{
        Class<?>[] types=Arrays.stream(args).map(a->a instanceof Integer?int.class:
                a instanceof Boolean?boolean.class:a.getClass()).toArray(Class<?>[]::new);
        var m=v.getClass().getDeclaredMethod(name,types);
        m.setAccessible(true);return m.invoke(v,args);
    }
    private static JsonObject first(Object view)throws Exception{
        return (JsonObject)((List<?>)field(view,"workingEffects")).getFirst();
    }
    private static int depth(Object view)throws Exception{return ((Deque<?>)field(view,"parents")).size();}
    private static void nativeUi(ChartManifest c,JsonObject d)throws Exception{
        net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();
        ImGui.createContext();
        try{
            var io=ImGui.getIO();io.addConfigFlags(imgui.flag.ImGuiConfigFlags.DockingEnable);
            io.setIniFilename(null);io.setDisplaySize(1280,720);io.setDeltaTime(1f/60f);
            io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
            var nested=StudioEdit.resize(c,wrap(c,d),3,7,false,0);
            var root=List.of(nested,clip(c,"TITLE",11));
            EffectClips.save(c,true,root,rows(root).snapshot());
            var v=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
            Runnable render=()->{ImGui.newFrame();v.render(null);ImGui.render();};
            call(v,"select",0);render.run();render.run();
            check(ImGui.getDrawData().getTotalVtxCount()>0,"no native draw data");
            var library=(StudioLibrary)field(v,"studioLibrary");
            var browser=new StudioLibrary.Browser(false,"TITLE");library.restoreBrowser(browser);
            call(v,"enterCompound");render.run();call(v,"enterCompound");render.run();
            check(depth(v)==2&&library.browser().filter().isEmpty(),"enter with stale filter");
            var range=(StudioEdit.Range)call(v,"visibleWindow");
            check(range.start()==1&&range.length()==4&&v.playheadBeat()==3,"ancestor intersection");
            var escape=new KeyInput(GLFW_KEY_ESCAPE,0,0);
            check(v.escapePressed(true)&&v.escapePressed(false)&&depth(v)==2,"help or camera escaped twice");
            v.handlePlaybackKeyRelease(escape);
            var pending=v.getClass().getDeclaredField("pendingDeleteTrack");
            pending.setAccessible(true);
            pending.set(v,((EffectTrackLayoutModel)field(v,"layoutModel")).position(0).trackId);
            render.run();render.run();
            check(v.blocksStageShortcut()&&v.escapePressed(false),"delete modal did not capture shortcut");
            render.run();render.run();
            check(depth(v)==2&&pending.get(v)==null&&!v.blocksStageShortcut(),"escape left layer or reopened modal");
            v.handlePlaybackKeyRelease(escape);
            v.setInputLocked(true,"saving");
            check(v.cancelStudioTool()&&depth(v)==2,"escape during save");
            v.setInputLocked(false,"");
            call(v,"beginTimelineDrag");
            p(first(v)).addProperty("text","cancelled");
            check(v.cancelStudioTool()&&depth(v)==2&&!first(v).toString().contains("cancelled"),"drag cancel");
            p(first(v)).addProperty("text","accepted");call(v,"modified");
            v.saveToChart();v.markSaved("ok");
            p(first(v)).addProperty("text","discarded");call(v,"modified");
            v.markSaveFailed("rejected");
            check(v.hasUnsavedChanges(),"failed save discarded edits");
            call(v,"leaveCompound",1,true);
            check(!v.hasUnsavedChanges()&&first(v).toString().contains("accepted"),"discard checkpoint");
            check(v.escapePressed(false)&&depth(v)==0&&!v.hasUnsavedChanges(),"saved return became dirty");
            check(v.escapePressed(false)&&library.browser().equals(browser),"held escape or library restore");
            v.handlePlaybackKeyRelease(escape);
            call(v,"undo");check(!first(v).toString().contains("accepted"),"saved change undo");
            call(v,"redo");check(first(v).toString().contains("accepted"),"saved change redo");
            call(v,"enterCompound");call(v,"leaveCompound",0,true);
            check(v.hasUnsavedChanges(),"discard lost previous dirty flag");
            var wrong=new KeyInput(GLFW_KEY_G,0,GLFW_MOD_ALT|GLFW_MOD_CONTROL);
            call(v,"compoundShortcut",wrong);v.handlePlaybackKeyRelease(wrong);
            check(!is(children(children(first(v)).getFirst()).getFirst()),"wrong modifiers");
            var key=new KeyInput(GLFW_KEY_G,0,GLFW_MOD_ALT);
            call(v,"compoundShortcut",key);call(v,"compoundShortcut",key);v.handlePlaybackKeyRelease(key);
            check(is(children(children((JsonObject)call(v,"selectedEvent")).getFirst()).getFirst()),"create");
            call(v,"enterCompound");call(v,"enterCompound");
            var back=new KeyInput(GLFW_KEY_LEFT,0,GLFW_MOD_ALT);
            call(v,"compoundShortcut",back);call(v,"compoundShortcut",back);v.handlePlaybackKeyRelease(back);
            check(depth(v)==1,"held back skipped level");
            call(v,"leaveCompound",0,false);call(v,"undo");
            check(is(first(v))&&!is(children(children(first(v)).getFirst()).getFirst()),"held Alt+G wrapped twice");
            call(v,"compoundShortcut",new KeyInput(GLFW_KEY_F2,0,0));
            var inspector=(CompoundInspector)field(v,"compoundPanel");
            check(inspector.renaming(first(v)),"rename lost target");
            render.run();render.run();
            check(!inspector.renaming(first(v))&&ImGui.isAnyItemActive(),"F2 did not focus input");
        }finally{ImGui.destroyContext();}
    }
}
