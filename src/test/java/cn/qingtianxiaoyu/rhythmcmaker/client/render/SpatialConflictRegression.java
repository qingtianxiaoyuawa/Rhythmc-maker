package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import com.google.gson.*;
import imgui.ImGui;
import imgui.gl3.ImGuiImplGl3;
import imgui.type.ImInt;
import org.joml.Vector3d;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

import java.nio.file.Path;
import java.util.List;

import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.SpatialTarget.Tool.MOVE;

/** A real ImGui drag and framebuffer readback, without opening a world or altering charts. */
public final class SpatialConflictRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        var test=SpatialConflictRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("runProbe").invoke(null);
    }

    private static void channels() {
        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",0);
        var inspector=new ClipInspector();
        key(d,"position.X",1,"4","studio:1");
        key(d,"position.Y",1,"2","studio:0");
        var prior=d.getAsJsonArray("frames").deepCopy();
        var target=SpatialTarget.read(d,.5,List.of(),inspector);
        var start=target.value(MOVE,0);
        target.write(MOVE,0,new Vector3d(start).add(1,1,0));
        target.write(MOVE,0,new Vector3d(start).add(0,2,0));
        check(ClipInspector.atBeat(d,.5,"position.X")==null,"returned X axis left an extra key");
        var y=ClipInspector.atBeat(d,.5,"position.Y");
        check(y!=null && d.getAsJsonArray("frames").size()==3,"duplicate Y axis");
        target.write(MOVE,0,start);
        check(prior.equals(d.get("frames")),"round trip changed existing curve");
        check(inspector.insert(d,"position.X",.5,()->{}),"inspector key");
        var existing=ClipInspector.atBeat(d,.5,"position.X");
        target=SpatialTarget.read(d,.5,List.of(),inspector);
        target.write(MOVE,0,new Vector3d(start).add(1,0,0));
        check(target.matches(inspector,.5),"mutable key lost focus");
        target.write(MOVE,0,start);
        check(ClipInspector.atBeat(d,.5,"position.X")==existing,"removed pre-existing key");
        inspector.pick(d,ClipInspector.atBeat(d,1,"position.X"),true,true);
        var multi=SpatialTarget.read(d,.5,List.of(),inspector);
        check(multi.multipleTimes && !multi.allows(MOVE),"ambiguous multi-time drag");
        var before=d.deepCopy();
        multi.write(MOVE,0,new Vector3d(5));
        check(before.equals(d),"changed only one of several selected times");
        inspector.blur();
        var trimmed=clip(c,"TEXT_DISPLAY",0);
        key(trimmed,"position.Z",3,"3","studio:0");
        trimmed.add("trimKeys",trimmed.remove("frames"));
        trimmed.add("frames",new JsonArray());
        var cut=SpatialTarget.read(trimmed,.5,List.of(),inspector);
        var value=cut.value(MOVE,0);
        cut.write(MOVE,0,new Vector3d(value).add(0,0,1));
        check(ClipInspector.atBeat(trimmed,.5,"position.Z")!=null,"ignored trimmed curve");
        cut.write(MOVE,0,value);
        check(trimmed.getAsJsonArray("frames").isEmpty() && trimmed.getAsJsonArray("trimKeys").size()==1,"trim key loss");
        var camera=camera();
        var axis=new Vector3d(0,0,1);
        var point=new Vector3d(1.08,2,0);
        var pixels=camera.axisDirection(point,axis).mul(50);
        check(Math.abs(camera.axisDelta(point,axis,pixels)-1)<1e-7,"depth arrow and motion disagree");
    }

    public static void runProbe() throws Exception {
        channels();
        if (System.getProperty("os.name").startsWith("Windows")) {
            net.minecraft.SharedConstants.createGameVersion();
            net.minecraft.Bootstrap.initialize();
            check(GLFW.glfwInit(),"GLFW");
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
            long window=GLFW.glfwCreateWindow(800,600,"spatial interaction",0,0);
            check(window!=0,"offscreen window");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            ImGui.createContext();
            var renderer=new ImGuiImplGl3();
            try {
                var io=ImGui.getIO();
                io.setIniFilename(null);
                io.setDisplaySize(800,600);
                io.setDisplayFramebufferScale(1,1);
                io.setDeltaTime(1f/60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
                renderer.init("#version 150");
                gestures(renderer);
            } finally {
                renderer.dispose();
                ImGui.destroyContext();
                GLFW.glfwDestroyWindow(window);
                GLFW.glfwTerminate();
            }
        }
        System.out.println("SpatialConflictRegression OK");
    }

    private static SpatialProjection camera() {
        return new SpatialProjection(new Vector3d(0,2,8),new Vector3d(1,0,0),new Vector3d(0,1,0),
                new Vector3d(0,0,-1),400,300,400,400);
    }
    private static void frame(EffectEditorImGuiView v,int x,int y,boolean down,int width) throws Exception {
        var io=ImGui.getIO();
        io.setMousePos(x,y);
        io.setMouseDown(0,down);
        v.routeSpatialInput();
        ImGui.newFrame();
        v.viewport().setBounds(100,100,width,400);
        var draw=v.getClass().getDeclaredMethod("drawSpatialView",SpatialProjection.class,Vector3d.class,
                boolean.class,boolean.class,double.class);
        draw.setAccessible(true);
        draw.invoke(v,camera(),new Vector3d(),true,false,0d);
        ImGui.render();
    }

    private static void centerPixel(ImGuiImplGl3 renderer,int x) {
        GL11.glViewport(0,0,800,600);
        GL11.glClearColor(0,0,0,1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        renderer.renderDrawData(ImGui.getDrawData());
        var pixel=org.lwjgl.BufferUtils.createByteBuffer(4);
        GL11.glReadPixels(x,299,1,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixel);
        check((pixel.get(0)&255)>200 && (pixel.get(1)&255)>180,"missing handle at x="+x);
    }

    private static void gestures(ImGuiImplGl3 renderer) throws Exception {
        var c=chart();
        var fire=clip(c,"FIREWORK",0);
        p(fire).add("locations",JsonParser.parseString("[[0,2,0],[0,2,0]]"));
        var rows=new EffectTrackLayoutModel(null,true);
        rows.addEvent("FIREWORK",0,4,rows.addTrack("FIREWORK").id);
        EffectClips.save(c,true,List.of(fire),rows.snapshot());
        var v=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
        var select=v.getClass().getDeclaredMethod("select",int.class);
        select.setAccessible(true);
        select.invoke(v,0);
        var selected=v.getClass().getDeclaredMethod("selectedEvent");
        selected.setAccessible(true);
        var io=ImGui.getIO();
        frame(v,217,120,false,600);
        frame(v,217,120,true,600);
        frame(v,217,120,false,600);
        frame(v,400,300,true,600);
        check(v.draggingSpatial(),"overlapping emitter took center click");
        frame(v,450,300,true,600);
        centerPixel(renderer,450);
        io.setKeyShift(true);
        io.setMouseWheel(2);
        frame(v,450,300,true,600);
        check(io.getMouseWheel()==0,"wheel leaked");
        centerPixel(renderer,450);
        frame(v,500,300,true,600);
        io.setKeyShift(false);
        frame(v,500,300,false,600);
        centerPixel(renderer,455);
        var event=(JsonObject)selected.invoke(v);
        var points=SpatialTarget.read(event,0,List.of(),new ClipInspector()).points;
        check(points.get(0).x==0 && Math.abs(points.get(1).x-1.1)<1e-6,"fine adjustment jumped or wrong point moved");
        var saved=event.deepCopy();
        frame(v,455,300,true,600);
        frame(v,490,300,true,600);
        io.setMouseDown(1,true);
        frame(v,490,540,true,600);
        check(v.viewport().pointerClaimed() && !v.draggingSpatial(),"cancel reached timeline");
        check(saved.equals(selected.invoke(v)),"right click failed to restore");
        check(!io.getMouseDown(1),"cancel reached an ImGui popup");
        io.setMouseDown(1,true);
        frame(v,30,220,true,600);
        check(!io.getMouseDown(1),"held cancel opened a preset popup");
        io.setMouseDown(1,false);
        frame(v,455,300,false,600);
        frame(v,455,300,true,600);
        check(v.draggingSpatial(),"cancel reset emitter");
        frame(v,505,300,true,600);
        frame(v,505,300,true,580);
        check(!v.draggingSpatial() && saved.equals(selected.invoke(v)),"resize committed stale mouse delta");
        frame(v,505,300,false,600);
        frame(v,600,385,true,600);
        check(!v.viewport().pointerClaimed(),"empty stage blocked flight");
    }
}
