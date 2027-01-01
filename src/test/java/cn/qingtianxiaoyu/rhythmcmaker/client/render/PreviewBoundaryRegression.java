package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import imgui.ImGui;
import imgui.type.ImInt;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class PreviewBoundaryRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        var test=PreviewBoundaryRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        for(boolean split : new boolean[]{true,false}) pivotAfterTrim(split);
        var holo=clip(chart(),"HOLOGRAM",0);
        key(holo,"location",1,"[1,2,3]","step");
        holo.add("trimKeys",holo.remove("frames"));
        holo.add("frames",new com.google.gson.JsonArray());
        var target=SpatialTarget.read(holo,.5,List.of(),new ClipInspector());
        target.write(SpatialTarget.Tool.MOVE,0,new Vector3d(4,5,6));
        check(holo.getAsJsonArray("frames").isEmpty(),"hidden step created an unintended animation");
        check(p(holo).getAsJsonArray("location").get(0).getAsDouble()==4,"static position lost");
        if(System.getProperty("os.name").startsWith("Windows")) {
            net.minecraft.SharedConstants.createGameVersion();
            net.minecraft.Bootstrap.initialize();
            ImGui.createContext();
            try {
                var io=ImGui.getIO();
                io.setIniFilename(null);
                io.setDisplaySize(800,600);
                io.setDeltaTime(1f/60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
                timelineRelease();
            } finally { ImGui.destroyContext(); }
        }
        System.out.println("PreviewBoundaryRegression OK");
    }

    private static void pivotAfterTrim(boolean split) {
        var c=chart();
        var rows=new EffectTrackLayoutModel(null,true);
        rows.addEvent("TEXT_DISPLAY",0,4,rows.addTrack("TEXT_DISPLAY").id);
        var d=CompoundTimeline.wrap(c,List.of(clip(c,"TEXT_DISPLAY",0)),rows,Set.of(0),0).data().getFirst();
        p(d).add("scale",JsonParser.parseString("[2,2,2]"));
        if(split) key(d,"position.X",1,"4","studio:0");
        else key(d,"position",1,"[4,0,0]","studio:0");
        var cut=StudioEdit.resize(c,d,.25,EffectClips.span(d),false,0);
        var before=cut.deepCopy();
        var center=TextCompound.info(cut).getAsJsonArray("pivot").deepCopy();
        center.set(0,new com.google.gson.JsonPrimitive(center.get(0).getAsDouble()+3));
        TextCompound.pivot(cut,center);
        for(double t:new double[]{0,.125,.5,.75}) {
            double a=TextMotion.pose(before,"position",t).get(0).getAsDouble();
            double b=TextMotion.pose(cut,"position",t).get(0).getAsDouble();
            check(Math.abs(b-a-3)<1e-7,"changed world position after moving pivot at "+t);
        }
        var a=p(EffectClips.compile(c,before).getFirst()).getAsJsonArray("position");
        var b=p(EffectClips.compile(c,cut).getFirst()).getAsJsonArray("position");
        check(Math.abs(a.get(0).getAsDouble()-b.get(0).getAsDouble())<1e-6,"compiled pose shifted");
    }

    private static void timelineRelease() throws Exception {
        var c=chart();
        var d=clip(c,"FIREWORK",0);
        p(d).add("locations",JsonParser.parseString("[[0,2,0],[1,2,0]]"));
        var rows=new EffectTrackLayoutModel(null,true);
        rows.addEvent("FIREWORK",0,4,rows.addTrack("FIREWORK").id);
        EffectClips.save(c,true,List.of(d),rows.snapshot());
        var v=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
        var select=v.getClass().getDeclaredMethod("select",int.class);
        select.setAccessible(true);
        select.invoke(v,0);
        var spatial=v.getClass().getDeclaredMethod("drawSpatialView",SpatialProjection.class,Vector3d.class,
                boolean.class,boolean.class,double.class);
        spatial.setAccessible(true);
        var timeline=v.getClass().getDeclaredMethod("handleTimelineInteraction",float.class,float.class,
                float.class,float.class,float.class,float.class,float.class,double.class,double.class,double.class,List.class);
        timeline.setAccessible(true);
        var camera=new SpatialProjection(new Vector3d(0,2,8),new Vector3d(1,0,0),new Vector3d(0,1,0),
                new Vector3d(0,0,-1),400,300,400,400);
        int[][] buttons={{128,476},{178,476},{218,119}};
        int i=0;
        for(String flag:List.of("timelineDraggingPlayhead","timelineDraggingRange","timelineDraggingScrollBar")){
            var field=v.getClass().getDeclaredField(flag);
            field.setAccessible(true);
            var io=ImGui.getIO();
            io.setMousePos(315,533);
            io.setMouseDown(0,true);
            ImGui.newFrame();
            field.setBoolean(v,true);
            ImGui.render();
            io.setMousePos(buttons[i][0],buttons[i][1]);
            i++;
            io.setMouseDown(0,false);
            ImGui.newFrame();
            v.viewport().setBounds(100,100,600,400);
            spatial.invoke(v,camera,new Vector3d(),true,false,0d);
            check(!v.viewport().pointerClaimed(),"hover stole "+flag);
            ImGui.begin("timeline probe");
            try {
                timeline.invoke(v,0f,510f,800f,90f,150f,640f,580f,20d,0d,20d,List.of());
            } finally { ImGui.end(); }
            ImGui.render();
            check(!field.getBoolean(v),"stuck timeline gesture "+flag);
        }
    }
}
