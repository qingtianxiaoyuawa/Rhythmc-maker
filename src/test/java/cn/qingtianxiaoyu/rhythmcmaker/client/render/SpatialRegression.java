package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorStageView;
import com.google.gson.*;
import imgui.ImGui;
import imgui.type.ImInt;
import org.joml.Vector2d;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.SpatialTarget.Tool.*;

public final class SpatialRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        var test=SpatialRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("runProbe").invoke(null);
    }
    private static void close(double actual,double expected) {
        check(Math.abs(actual-expected)<1e-6,actual+" != "+expected);
    }
    private static SpatialProjection camera() {
        return new SpatialProjection(new Vector3d(0,2,8),new Vector3d(1,0,0),new Vector3d(0,1,0),
                new Vector3d(0,0,-1),400,300,400,400);
    }
    private static SpatialTarget target(JsonObject d) { return SpatialTarget.read(d,0,List.of(),new ClipInspector()); }
    public static void runProbe() throws Exception {
        var c=chart();
        var camera=camera();
        var point=new Vector3d(2,1,0);
        check(camera.project(new Vector3d(0,0,9))==null,"behind eye");
        var axis=new Vector3d(2,1,1);
        var pixels=camera.project(new Vector3d(point).fma(1.25,axis)).sub(camera.project(point));
        close(camera.axisDelta(point,axis,pixels),1.25);
        check(camera.plane(50,-25,8).equals(new Vector3d(1,.5,0),1e-8),"plane");
        var bytes=new net.minecraft.network.RegistryByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.registry.DynamicRegistryManager.EMPTY);
        try {
            var pos=new EditorStageView.Origin(81,205.25,68.25,-4.5);
            EditorStageView.Origin.CODEC.encode(bytes,pos);
            check(pos.equals(EditorStageView.Origin.CODEC.decode(bytes)),"scene origin");
        } finally { bytes.release(); }
        var d=clip(c,"TEXT_DISPLAY",0);
        check(target(clip(c,"TITLE",1))==null,"title got handles");
        var raw=clip(c,"TEXT_DISPLAY_EFFECT",1);
        check(target(raw)==null,"non-transform branch");
        p(raw).addProperty("type","LINEAR_TRANSFORMATION");
        for(var ch:List.of("position","rotation","scale")) p(raw).add(ch,p(d).get(ch).deepCopy());
        target(raw).write(ROTATE,0,new Vector3d(90,0,0));
        close(target(raw).angles.x,Math.PI/2);
        var holo=clip(c,"HOLOGRAM",0);
        check(!target(holo).allows(ROTATE)&&!target(holo).allows(SCALE),"hologram rotation");
        target(holo).write(MOVE,0,new Vector3d(1,2,3));
        close(p(holo).getAsJsonArray("location").get(2).getAsDouble(),3);
        var fire=clip(c,"FIREWORK",0);
        p(fire).add("locations",JsonParser.parseString("[[0,2,0],[2,2,0]]"));
        check(target(fire).points.size()==2 && !target(fire).allows(SCALE),"firework points");
        key(d,"rotation.X",1,"0.5","studio:0");
        key(d,"position",1,"[1,2,3]","studio:0");
        var inspector=new ClipInspector();
        var handle=SpatialTarget.read(d,.5,List.of(),inspector);
        handle.write(MOVE,0,new Vector3d(2,3,4));
        check(d.getAsJsonArray("frames").size()==3,"duplicate vector frame");
        close(ClipInspector.atBeat(d,.5,"position").getAsJsonArray("value").get(2).getAsDouble(),4);
        close(p(d).getAsJsonArray("position").get(0).getAsDouble(),0);
        var k=ClipInspector.atBeat(d,1,"rotation.X");
        inspector.pick(d,k,true,false);
        var focused=SpatialTarget.read(d,0,List.of(),inspector);
        check(!focused.allows(MOVE) && !focused.allows(ROTATE,1) && focused.allows(ROTATE,0),"axis focus");
        focused.write(ROTATE,0,new Vector3d(90,30,0));
        close(k.get("value").getAsDouble(),Math.PI/2);
        close(p(d).getAsJsonArray("rotation").get(1).getAsDouble(),0);
        EffectClips.compile(c,d);
        var text=clip(c,"TEXT_DISPLAY",0);
        var rows=new EffectTrackLayoutModel(null,true);
        rows.addEvent("TEXT_DISPLAY",0,4,rows.addTrack("TEXT_DISPLAY").id);
        var parent=CompoundTimeline.wrap(c,List.of(text),rows,Set.of(0),0).data().getFirst();
        target(parent).write(MOVE,0,new Vector3d(2,0,1));
        target(parent).write(ROTATE,0,new Vector3d(0,0,90));
        target(parent).write(SCALE,0,new Vector3d(2));
        var child=TextCompound.children(parent).getFirst();
        target(child).write(MOVE,0,new Vector3d(1,1.5,0));
        var inner=SpatialTarget.read(child,0,List.of(parent),new ClipInspector());
        var result=inner.world(new Vector3d(),0);
        close(result.x,2);close(result.y,3.5);close(result.z,1);
        close(target(parent).world(new Vector3d(),0).y,1.5);
        var compiled=EffectClips.compile(c,parent).getFirst();
        close(p(compiled).getAsJsonArray("position").get(1).getAsDouble(),result.y);
        if(System.getProperty("os.name").startsWith("Windows")) nativeUi(fire);
        System.out.println("SpatialRegression OK");
    }
    private static Object invoke(Object v,String name,Class<?>[] types,Object... args)throws Exception {
        var method=v.getClass().getDeclaredMethod(name,types);method.setAccessible(true);
        return method.invoke(v,args);
    }
    private static Object read(Object v,String name)throws Exception {
        var field=v.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(v);
    }
    private static JsonObject first(Object v)throws Exception {
        return (JsonObject)((List<?>)read(v,"workingEffects")).getFirst();
    }
    private static void frame(EffectEditorImGuiView v,int x,int y,boolean down,boolean playing)throws Exception {
        var io=ImGui.getIO();
        io.setMousePos(x,y);io.setMouseDown(0,down);
        ImGui.newFrame();
        v.viewport().setBounds(100,100,600,400);
        invoke(v,"drawSpatialView",new Class[]{SpatialProjection.class,Vector3d.class,boolean.class,boolean.class,double.class},
                camera(),new Vector3d(),true,playing,0d);
        ImGui.render();
    }
    private static void compoundGestures() throws Exception {
        var c=chart();
        var rows=new EffectTrackLayoutModel(null,true);
        rows.addEvent("TEXT_DISPLAY",0,4,rows.addTrack("TEXT_DISPLAY").id);
        var wrap=CompoundTimeline.wrap(c,List.of(clip(c,"TEXT_DISPLAY",0)),rows,Set.of(0),0);
        EffectClips.save(c,true,wrap.data(),wrap.layout());
        var v=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
        invoke(v,"select",new Class[]{int.class},0);
        frame(v,175,475,false,false);
        frame(v,175,475,true,false);
        frame(v,175,475,false,false);
        frame(v,446,279,true,false);
        frame(v,400,260,true,false);
        frame(v,354,279,false,false);
        close(target(first(v)).angles.z,Math.PI/2);
        frame(v,230,475,true,false);
        frame(v,230,475,false,false);
        frame(v,400,325,true,false);
        frame(v,464,261,true,false);
        frame(v,464,261,false,false);
        double factor=target(first(v)).size.x;
        check(factor>1.99 && factor<2.01,"uniform scale");
        close(target(first(v)).size.y,factor);
        close(target(first(v)).size.z,factor);
        invoke(v,"enterCompound",new Class[]{});
        frame(v,400,325,false,false);
        frame(v,400,325,true,false);
        frame(v,500,325,true,false);
        frame(v,500,325,false,false);
        close(target(first(v)).points.getFirst().x,0);
        check(Math.abs(target(first(v)).points.getFirst().y-.5)<.01,"inverse parent transform");
        check(!v.stageDraft().isBlank(),"missing nested preview");
        frame(v,500,325,true,false);
        frame(v,450,325,true,false);
        var io=ImGui.getIO(); io.setMouseDown(0,false);
        ImGui.newFrame();
        invoke(v,"drawSpatialView",new Class[]{SpatialProjection.class,Vector3d.class,boolean.class,boolean.class,double.class},
                camera(),new Vector3d(),false,false,0d);
        ImGui.render();
        check(Math.abs(target(first(v)).points.getFirst().y-.5)<.01,"lost focus rollback");
    }
    private static void nativeUi(JsonObject fire)throws Exception {
        net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();
        ImGui.createContext();
        try {
            var io=ImGui.getIO();io.addConfigFlags(imgui.flag.ImGuiConfigFlags.DockingEnable);
            io.setIniFilename(null);io.setDisplaySize(800,600);io.setDeltaTime(1f/60f);
            io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
            var c=chart();
            var rows=new EffectTrackLayoutModel(null,true);
            rows.addEvent("FIREWORK",0,4,rows.addTrack("FIREWORK").id);
            EffectClips.save(c,true,List.of(fire),rows.snapshot());
            var v=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
            invoke(v,"select",new Class[]{int.class},0);
            var gizmo=(SpatialGizmo)read(v,"spatial");
            frame(v,400,300,false,false);
            check(ImGui.getDrawData().getTotalVtxCount()>150,"missing wireframes");
            frame(v,400,300,true,true);
            check(!gizmo.active(),"edited during transport");
            frame(v,500,300,false,false);
            frame(v,500,300,true,false);
            check(v.viewport().pointerClaimed(),"camera stole point selection");
            frame(v,500,300,false,false);
            frame(v,500,300,true,false);
            check(gizmo.active()&&v.viewport().pointerClaimed(),"missed center");
            frame(v,525,300,true,false);
            frame(v,500,275,true,false);
            close(target(first(v)).points.get(1).x,2);
            frame(v,550,275,true,false);
            frame(v,550,275,false,false);
            check(!gizmo.active(),"stuck gesture");
            close(target(first(v)).points.get(0).x,0);
            close(target(first(v)).points.get(1).x,3);
            close(target(first(v)).points.get(1).y,2.5);
            check(((Deque<?>)read(v,"undoHistory")).size()==1,"undo spam");
            invoke(v,"undo",new Class[]{});
            close(target(first(v)).points.get(1).x,2);
            frame(v,430,300,false,false);
            frame(v,430,300,true,false);
            frame(v,480,300,true,false);
            close(target(first(v)).points.get(0).x,1);
            check(v.escapePressed(false),"escape");
            close(target(first(v)).points.get(0).x,0);
            invoke(v,"redo",new Class[]{});
            close(target(first(v)).points.get(1).x,3);
            frame(v,100,100,false,false);
            compoundGestures();
        } finally { ImGui.destroyContext(); }
    }
}
