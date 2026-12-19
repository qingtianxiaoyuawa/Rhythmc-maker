package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.StagePreviewDraft;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

final class StudioWorkspaceRegression {
    static void nativeFrame(cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest c){
        var d=clip(c,"TEXT_DISPLAY",0);
        key(d,"position",1,"[0,2,1]","axes:cubic:0.2,0.1,0.8,1;studio:2;step");
        var inspector=new ClipInspector();
        var scalar=clip(c,"TEXT_DISPLAY",0);
        key(scalar,"position.X",.75,"10","studio:0");
        inspector.curves.open(d.getAsJsonArray("frames").get(0).getAsJsonObject());
        for(int i=0;i<2;i++){
            imgui.ImGui.newFrame();
            imgui.ImGui.setNextWindowSize(760,320);
            imgui.ImGui.begin("studio curve regression");
            check(inspector.animatedField(d,"position",.25,()->{},()->{}),"auto key controls");
            check(inspector.curves.render(d,()->{},()->{}),"active plot");
            check(inspector.animatedField(scalar,"position.X",.25,()->{},()->{}),"native per-axis automatic key control");
            imgui.ImGui.end();imgui.ImGui.render();
        }
        check(inspector.curves.cancel()&&!inspector.curves.cancel(),"Esc only cancels tool once");
    }

    static void run(){
        StudioAuditRegression.run();
        var c=chart();
        var curve=new StudioBezier(.2,-.2,.7,1.1);
        check(StudioBezier.parse(curve.encode()).equals(curve),"cubic roundtrip");
        var ticks=curve.samples(2);
        check(ticks.size()>16&&ticks.getLast()==1,"adaptive sampling");
        var text=clip(c,"TEXT_DISPLAY",0);
        key(text,"scale",1,"[2,2,2]","axes:"+curve.encode()+";studio:0;step");
        var mid=EffectClipFrames.sample(text,"scale",.5,0).getAsJsonArray();
        check(!mid.get(1).equals(mid.get(2)),"independent axes");
        var compiled=EffectClips.compile(c,text);
        check(compiled.size()>12&&!compiled.toString().contains("cubic:"),"official expansion");
        var m=new EffectTrackLayoutModel(null,true);
        m.restoreEvent("TEXT_DISPLAY",0,4,null);
        var t=m.tracks().getFirst();t.alias="sample";t.locked=true;t.expanded=true;t.height=60;
        var snapshot=m.snapshot();m.restore(snapshot);
        check(m.locked(t.id)&&m.track(t.id).expanded&&m.track(t.id).height==60&&"sample".equals(m.track(t.id).alias),"track metadata");
        var preset=StudioPresets.capture("speed",c,List.of(text),m,Set.of(0));
        var plan=StudioPresets.prepare(preset,c,4,true,Map.of(),Map.of()).plan(c,List.of(text),m,4,null);
        check(plan.layout().tracks.size()==2&&Math.abs(EffectClips.span(plan.events().getFirst())-1)<1e-6,"locked lanes and seconds mode");
        for(var item:StudioPresets.builtins(c)){
            StudioPresets.check(item,c);
            var target=new EffectTrackLayoutModel(null,true);
            target.addTrack(StudioPresets.icon(item));
            check(StudioPresets.prepare(item,c,0,false,Map.of(),Map.of()).plan(c,List.of(),target,0,null).events().size()==1,"builtin");
        }
        var malformed=preset.deepCopy();
        malformed.getAsJsonArray("strips").get(0).getAsJsonObject().getAsJsonObject("data")
                .getAsJsonArray("frames").get(0).getAsJsonObject().addProperty("value","bad");
        try{StudioPresets.check(malformed,c);throw new AssertionError("malformed value accepted");}
        catch(IllegalArgumentException expected){}
        var saved=chart();
        EffectClips.save(saved,true,List.of(text),m.snapshot());
        var restored=EffectClips.read(saved,true,true);
        check(restored.size()==1&&EffectClips.read(saved,false).isEmpty()&&restored.getFirst().get("frames").equals(text.get("frames")),"custom curve layout");
        var roundtrip=new com.google.gson.Gson();
        var readLayout=roundtrip.fromJson(roundtrip.toJson(saved.effectEditorLayout),EffectEditorLayout.class);
        check(readLayout.second.tracks.getFirst().locked&&readLayout.second.tracks.getFirst().expanded,"persistent controls");
        var cut=StudioEdit.split(c,clip(c,"TITLE",0),1,List.of(),0);
        var source=chart();
        EffectClips.save(source,true,List.of(cut.left(),cut.right()),null);
        var sides=EffectClips.read(source,true,true);
        check(EffectClips.span(StudioEdit.join(sides.getFirst(),sides.getLast()))==2,"rejoin after reload");
        c.effects.add(clip(c,"WEATHER",0));
        var preview=StagePreviewDraft.refresh(c,false,"{\"studioOnly\":[]}");
        check(preview.effects.isEmpty()&&c.effects.size()==1,"preview isolation");
    }
}
