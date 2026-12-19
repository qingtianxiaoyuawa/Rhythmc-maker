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

    private static void click(Runnable frame,float x,float y) {
        var io=ImGui.getIO();
        io.setMousePos(x,y);frame.run();
        io.setMouseDown(0,true);frame.run();
        io.setMouseDown(0,false);frame.run();
    }

    private static void searchResults() throws Exception {
        var library=new StudioLibrary();
        var c=chart();
        // Do not access the user's preset files or the scene server in the native test.
        var fixture=Map.of("loaded",true,"presets",true,"factory",StudioPresets.builtins(c));
        for(var entry:fixture.entrySet()){
            var f=StudioLibrary.class.getDeclaredField(entry.getKey());
            f.setAccessible(true);
            f.set(library,entry.getValue());
        }
        var filter=StudioLibrary.class.getDeclaredField("filter");
        filter.setAccessible(true);
        var input=(imgui.type.ImString)filter.get(library);
        float[] heights=new float[3];
        String[] queries={"nothingMatchesThis","title","标题"};
        for(int i=0;i<queries.length;i++){
            input.set(queries[i]);
            ImGui.newFrame();
            ImGui.setNextWindowSize(320,420);
            ImGui.begin("Preset search QA");
            library.render(c,List.of(),new EffectTrackLayoutModel(null,true),Set.of(),0,x->{},x->{});
            heights[i]=ImGui.getCursorPosY();
            ImGui.end();
            ImGui.render();
        }
        check(heights[1]>heights[0]+60&&heights[2]>=heights[1],"preset search by type and category");
    }

    static void compactDock() throws Exception {
        var io=ImGui.getIO();
        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",2);
        key(d,"position.Y",1.5,"4","studio:3");
        EffectClips.save(c,true,List.of(d),new EffectEditorLayout());
        var view=new EffectEditorImGuiView(c,()->{},()->{},()->{},()->{},x->{},x->{},x->{},x->{},true);
        Runnable frame=()->{ImGui.newFrame();view.render(null);ImGui.render();};
        try {
            io.setDisplaySize(854,480);
            for(int j=0;j<5;j++)frame.run();
            float top=field(view,"timelineBoundsTop").floatValue();
            float bottom=field(view,"timelineBoundsBottom").floatValue();
            check(bottom-top>=34+21+42+20,"854x480 has no usable event row: "+(bottom-top));
            float left=field(view,"timelineBoundsLeft").floatValue();
            float right=field(view,"timelineBoundsRight").floatValue();
            float buttons=left+Math.clamp((right-left)*.26f,96f,240f)-TimelineDot.HIT;
            float row=top+34+21+21;
            click(frame,buttons-28,row);
            check(view.stageDraft().equals("[]"),"hidden track contributed to stage draft");
            click(frame,buttons-10,row);
            check(!((Set<?>)read(view,"solo")).isEmpty()&&view.stageDraft().contains("TEXT_DISPLAY"),"solo failed to unmute");
            click(frame,buttons-46,row);
            var layout=(EffectTrackLayoutModel)read(view,"layoutModel");
            check(layout.locked(layout.position(0).trackId),"lock hit area");
            check(EffectClips.read(c,true).size()==1,"preview modified saved chart");
            int dockId=field(view,"timelineDockNodeId").intValue();
            var dock=imgui.internal.ImGui.dockBuilderGetNode(dockId);
            dock.setSizeRef(dock.getSizeRefX(),130);
            for(int j=0;j<4;j++)frame.run();
            check(field(view,"timelineAvailableRowsHeight").floatValue()>=63,"small saved timeline not repaired");
        } finally {
            io.setDisplaySize(1280,720);
            io.setMousePos(-1,-1);
            view.dispose();
        }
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
        searchResults();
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
            click(frame,x+30,top+12);
            check(view.playheadBeat()>2&&inspector.selection().size()==2&&inspector.focused(draft),
                    "ruler seek cleared paste destination");
            io.setMousePos(x,y);frame.run();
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
