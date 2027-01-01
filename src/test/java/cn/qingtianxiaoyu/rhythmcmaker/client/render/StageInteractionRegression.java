package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest;
import cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import com.google.gson.JsonParser;
import imgui.ImGui;
import imgui.type.ImInt;
import org.joml.Matrix4d;
import org.joml.Vector2d;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.List;

import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class StageInteractionRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        var test=StageInteractionRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("probe").invoke(null);
    }

    private static final SpatialProjection CAMERA=new SpatialProjection(new Vector3d(0,2,8),
            new Vector3d(1,0,0),new Vector3d(0,1,0),new Vector3d(0,0,-1),400,300,400,400);

    public static void probe() throws Exception {
        var axis=new Vector3d(0,0,1);
        Vector2d last=null;
        for(int i=-400;i<=400;i++){
            var p=new Vector3d(i*.008,2,0);
            var arrow=CAMERA.arrow(p,axis);
            check(last==null || last.distance(arrow)<.02,"axis discontinuity");
            last=arrow;
            var m=new Matrix4d().perspective(1.1,1.6,.05,512).translate(.04,-.02,.02).rotateY(i*.001);
            var projected=StageFrame.projection(m,CAMERA.eye(),400,300,535,442).project(p);
            var q=m.transformProject(new Vector3d(p).sub(CAMERA.eye()));
            check(projected.distance(new Vector2d(400+535*q.x,300-442*q.y))<1e-6,"projection drift");
        }
        var c=chart();
        var text=clip(c,"TEXT_DISPLAY",1);
        p(text).add("position",JsonParser.parseString("[0,2,0]"));
        p(text).addProperty("text","hello world");
        key(text,"text",1,"\"second\"","step");
        check(!StageSelection.active(text,.999)&&StageSelection.active(text,1)&&!StageSelection.active(text,3),"interval");
        var fire=clip(c,"FIREWORK",1);
        check(StageSelection.active(fire,1)&&!StageSelection.active(fire,1.01),"instant");
        var pick=new StageSelection.Pick(0,text,1.5,-1,1,false);
        check(pick.value().equals("second"),"current text");
        pick.write("updated");
        check(pick.value().equals("updated") && p(text).get("text").getAsString().equals("hello world"),"key isolation");
        var trimmed=StudioEdit.resize(c,text,2.25,3,false,0);
        var hidden=trimmed.get("trimKeys").deepCopy();
        var trimmedPick=new StageSelection.Pick(0,trimmed,.1,-1,1,false);
        trimmedPick.write("cropped");
        check(p(trimmed).get("text").getAsString().equals("cropped") && hidden.equals(trimmed.get("trimKeys")),
                "editing a trimmed caption changed hidden keys");
        var holo=clip(c,"HOLOGRAM",1);
        var lines=new StageSelection.Pick(0,holo,0,-1,1,false);
        lines.write("one\ntwo");
        check(p(holo).getAsJsonArray("contents").size()==2&&lines.value().equals("one\ntwo"),"hologram lines");
        feedback();
        if(System.getProperty("os.name").startsWith("Windows")){
            net.minecraft.SharedConstants.createGameVersion();
            net.minecraft.Bootstrap.initialize();
            Class.forName("net.minecraft.client.render.GameRenderer",false,StageInteractionRegression.class.getClassLoader());
            Class.forName("net.minecraft.client.render.entity.DisplayEntityRenderer",false,StageInteractionRegression.class.getClassLoader());
            ImGui.createContext();
            try {
                var io=ImGui.getIO();
                io.setIniFilename(null);io.setDisplaySize(800,600);io.setDeltaTime(1f/60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
                var rows=new EffectTrackLayoutModel(null,true);
                rows.addEvent("TEXT_DISPLAY",1,4,rows.addTrack("TEXT_DISPLAY").id);
                EffectClips.save(c,true,List.of(text),rows.snapshot());
                var v=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
                var selected=v.getClass().getDeclaredField("selectedIndex");
                selected.setAccessible(true);
                frame(v,382,294,false,.5);
                frame(v,382,294,true,.5);
                frame(v,382,294,false,.5);
                check(selected.getInt(v)==-1,"early pick");
                frame(v,404,294,true,1);
                check(selected.getInt(v)==0,"click to select");
                frame(v,404,294,false,1);
                frame(v,610,420,true,1);
                frame(v,610,420,false,1);
                check(selected.getInt(v)==-1,"empty click");
                frame(v,404,294,true,1);
                frame(v,404,294,false,1);
                frame(v,404,294,true,1);
                var editing=v.getClass().getDeclaredField("captionEdit");
                editing.setAccessible(true);
                check(editing.get(v)!=null && !v.draggingSpatial(),"double click text");
                check(v.escapePressed(false),"dialog Esc");
                frame(v,404,294,false,1);
                check(editing.get(v)==null,"modal not dismissed");
                cameraPopup(v);
                exportLayout(c);
            }finally{ImGui.destroyContext();}
        }
        System.out.println("StageInteractionRegression OK");
    }

    private static void frame(EffectEditorImGuiView v,int x,int y,boolean down,double beat)throws Exception{
        var io=ImGui.getIO();
        io.setMousePos(x,y);io.setMouseDown(0,down);
        ImGui.newFrame();
        v.viewport().setBounds(100,100,600,400);
        var draw=v.getClass().getDeclaredMethod("drawSpatialView",SpatialProjection.class,Vector3d.class,
                boolean.class,boolean.class,double.class);
        draw.setAccessible(true);
        draw.invoke(v,CAMERA,new Vector3d(),true,false,beat);
        var modal=v.getClass().getDeclaredMethod("captionDialog");
        modal.setAccessible(true);
        modal.invoke(v);
        ImGui.render();
    }
    private static void cameraPopup(EffectEditorImGuiView v)throws Exception{
        var toolbar=StageFlight.class.getDeclaredMethod("toolbar",EffectPreviewViewport.class);
        toolbar.setAccessible(true);
        var open=StageFlight.class.getDeclaredField("optionsOpen");
        open.setAccessible(true);
        for(int f=0;f<7;f++){
            ImGui.getIO().setMousePos(676,126);
            ImGui.getIO().setMouseDown(0,f==3);
            ImGui.newFrame();
            toolbar.invoke(null,v.viewport());
            ImGui.render();
            if(f>=4)check(open.getBoolean(null),"camera popup at frame "+f);
        }
    }

    private static void exportLayout(ChartManifest chart)throws Exception{
        var page=Class.forName("cn.qingtianxiaoyu.rhythmcmaker.client.ChartExportPage");
        var render=page.getDeclaredMethod("render",ChartManifest.class,boolean.class);
        render.setAccessible(true);
        for(int width:new int[]{340,760}){
            for(int i=0;i<2;i++){
                ImGui.getIO().setMousePos(5,5);
                ImGui.newFrame();
                ImGui.setNextWindowPos(10,10);
                ImGui.setNextWindowSize(width,560);
                ImGui.begin("export layout");
                try{render.invoke(null,chart,false);}finally{ImGui.end();}
                ImGui.render();
                check(ImGui.getDrawData().getTotalVtxCount()>0,"export geometry "+width);
            }
        }
    }
    private static void feedback(){
        var c=new ChartManifest();c.bpm=60;
        for(int i=0;i<10;i++){
            var n=new ChartManifest.Note();
            n.id="n"+i;n.beat=i+1;n.type=i==6?3:i>6?0:2;n.x=i==6?3:0;n.y=n.type==2?65:66;
            n.holdGroup=i<3?0:i<5?1:0;n.trackId=i==5?1:0;
            if(i==8)n.beat=8;
            c.notes.add(n);
        }
        var link=new PlayTest.Link(new PlayTest.Setup(true,0,1,1,false,1,false),c.id,0);
        link.center=new Point(0,1,-5);
        var game=new PlayTest(c,link);
        var v=new PlayTest.View(new Vector3d(0,1.5,0),new Vector3d(),new Vector3d(0,0,-1));
        for(int i=1;i<=7;i++)game.update(v,i);
        var cues=game.hits.stream().map(game::cue).toList();
        check(cues.equals(List.of(PlayTest.Cue.PRESS,PlayTest.Cue.NONE,PlayTest.Cue.RELEASE,
                PlayTest.Cue.PRESS,PlayTest.Cue.NONE,PlayTest.Cue.PRESS,PlayTest.Cue.NONE)),"hold and dodge "+cues);
        check(game.autoClicks(v,7.95)==0 && game.autoClicks(v,8)==2 && game.autoClicks(v,8)==0,"due taps only");
        check(game.cue(game.hits.getLast())==PlayTest.Cue.NOTE,"TAP feedback");
    }
}
