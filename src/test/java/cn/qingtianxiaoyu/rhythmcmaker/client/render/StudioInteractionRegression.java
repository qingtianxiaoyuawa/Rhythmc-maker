package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import com.google.gson.JsonObject;
import imgui.ImGui;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

final class StudioInteractionRegression {
    private static Object read(EffectEditorImGuiView view,String name)throws Exception{
        var field=EffectEditorImGuiView.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(view);
    }

    private static void curveInput() {
        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",2);
        key(d,"position.X",1.5,"2","studio:0");
        var k=ClipInspector.atBeat(d,1.5,"position.X");
        var original=d.deepCopy();
        var panel=new StudioCurvePanel();
        panel.revision(c,1);
        panel.open(k);
        var io=ImGui.getIO();
        int[] calls=new int[2];
        float[] point=new float[2];
        Runnable frame=()->{
            ImGui.newFrame();
            ImGui.setNextWindowPos(20,20);
            ImGui.setNextWindowSize(850,310);
            ImGui.begin("Curve input QA");
            panel.render(d,()->calls[0]++,()->calls[1]++);
            float w=ImGui.getItemRectMaxX()-ImGui.getItemRectMinX()-20;
            float h=ImGui.getItemRectMaxY()-ImGui.getItemRectMinY()-10;
            point[0]=ImGui.getItemRectMinX()+10+w*(float)StudioBezier.DEFAULT.x1();
            point[1]=ImGui.getItemRectMinY()+5+h*(2-(float)StudioBezier.DEFAULT.y1())/3;
            ImGui.end();
            ImGui.render();
        };
        try {
            for(int j=0;j<3;j++)frame.run();
            float x=point[0],y=point[1];
            io.setMousePos(x,y);frame.run();
            io.setMouseDown(0,true);frame.run();io.setMouseDown(0,false);frame.run();
            check(calls[0]==0&&calls[1]==0&&d.equals(original),"handle click rewrote curve without dragging");
            io.setMouseDown(0,true);frame.run();
            io.setMousePos(x+20,y-12);frame.run();
            io.setMousePos(x+40,y-30);frame.run();
            io.setMouseDown(0,false);frame.run();
            var moved=StudioBezier.parse(k.get("curve").getAsString());
            check(calls[0]==1&&calls[1]>=1&&moved.x1()>.28&&moved.y1()>.3,"control drag / single history");
            check(EffectClips.compile(c,d).size()>EffectClips.compile(c,original).size(),"dragged curve lost on compile");
        } finally {
            io.setMouseDown(0,false);
            panel.close();
        }
    }

    static void run() throws Exception {
        for(var preset:StudioPresets.builtins(chart())){
            var c=chart();
            var model=new EffectTrackLayoutModel(null,true);
            model.addTrack(StudioPresets.icon(preset));
            var plan=StudioPresets.prepare(preset,c,0,false,Map.of(),Map.of()).plan(c,List.of(),model,0,null);
            EffectClips.save(c,true,plan.events(),plan.layout());
            var official=c.effects.stream().map(Rhythmc3EffectCodec::exportEffect).toList();
            check(!official.isEmpty()&&EffectClips.read(c,true).size()==1&&EffectClips.read(c,false).isEmpty(),
                    "preset official save/reload: "+preset.get("name"));
        }

        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",2);
        key(d,"position.X",.5,"2","studio:0");
        key(d,"position.Y",1.5,"4","studio:3");
        EffectClips.save(c,true,List.of(d),new EffectEditorLayout());
        var io=ImGui.getIO();
        io.setDisplaySize(1280,720);
        curveInput();
        var view=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
        Runnable frame=()->{ImGui.newFrame();view.render(null);ImGui.render();};
        try{
            for(int j=0;j<4;j++)frame.run();
            float left=field(view,"timelineBoundsLeft").floatValue(),right=field(view,"timelineBoundsRight").floatValue();
            float top=field(view,"timelineBoundsTop").floatValue();
            float axis=left+Math.clamp((right-left)*.26f,96f,240f);
            float x=axis+(right-axis)*2.5f/20f,y=top+34+21+21+6;
            io.setMousePos(x,y);frame.run();
            io.setMouseDown(0,true);frame.run();io.setMouseDown(0,false);frame.run();
            var inspector=(ClipInspector)read(view,"clipInspector");
            var draft=(JsonObject)((List<?>)read(view,"workingEffects")).getFirst();
            check(inspector.focused(draft)&&inspector.at()==.5,"native axis pick");
            inspector.pick(draft,ClipInspector.atBeat(draft,1.5,"position.Y"),true,true);
            check(inspector.selection().size()==2,"create multiple selection");
            io.setMouseDown(1,true);frame.run();io.setMouseDown(1,false);frame.run();
            check(inspector.selection().size()==2,"context menu dropped selected keys");
            var saved=inspector.snapshot(draft);
            var clone=draft.deepCopy();
            inspector.restore(clone,saved);
            check(inspector.selection().size()==2&&inspector.picked(clone,ClipInspector.atBeat(clone,.5,"position.X"))
                    &&inspector.picked(clone,ClipInspector.atBeat(clone,1.5,"position.Y")),"selection across undo copy");
            var clipboard=new EffectClipboard(true);
            clipboard.copyKeys(clone,inspector.selection());
            var placed=clipboard.pasteFrame(c,clone,2.25,()->{});
            inspector.selectPasted(clone,placed);
            check(inspector.selection().size()==2&&inspector.picked(clone,ClipInspector.atBeat(clone,1.25,"position.Y")),"paste retains every copied channel");
            inspector.removeFrame(clone,()->{});
            check(clone.equals(draft),"delete after paste changed original keys");
            var one=ClipInspector.atBeat(clone,.5,"position.X");
            clipboard.copyKeys(clone,Set.of(one));
            inspector.selectPasted(clone,clipboard.pasteFrame(c,clone,3.5,()->{}));
            check(inspector.selection().size()==1,"paste also selected pre-existing sibling");
            inspector.removeFrame(clone,()->{});
            check(clone.equals(draft),"deleting pasted axis removed the sibling");
        }finally{
            io.setMouseDown(1,false);io.setMouseDown(0,false);view.dispose();
        }
        System.out.println("Studio interaction and official preset roundtrip regression passed");
    }
}
