package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.JsonObject;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

final class StudioAuditRegression {
    private static double x(JsonObject d,double beat){
        return EffectClipFrames.sample(d,"position",beat-StudioEdit.start(d),0).getAsJsonArray().get(0).getAsDouble();
    }
    static void run(){
        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",0);
        var curve="cubic:0.25,0.1,0.65,1";
        key(d,"position",1.5,"[8,2,1]","axes:"+curve+";studio:2;step");
        var vector=d.deepCopy();
        EffectClipFrames.separate(d,"position");
        check(d.getAsJsonArray("frames").size()==3&&Math.abs(x(d,.7)-x(vector,.7))<1e-7,"XYZ conversion");
        var inspector=new ClipInspector();
        var kx=ClipInspector.atBeat(d,1.5,"position.X");
        var ky=ClipInspector.atBeat(d,1.5,"position.Y");
        inspector.pick(d,ky,true,false);
        check(inspector.shift(d,ky,1,()->{})&&kx.get("at").getAsDouble()==1.5,"single axis drag");
        inspector.pick(d,kx,true,true);
        int[] count={0};
        check(!inspector.applyBatch(d,.6,true,1,true,3,()->count[0]++),"invalid batch");
        check(!inspector.applyBatch(d,0,true,1,false,3,()->count[0]++),"unrelated absolute values");
        check(inspector.applyBatch(d,.1,true,1,true,3,()->count[0]++)&&count[0]==1
                &&kx.get("value").getAsDouble()==9&&ky.get("value").getAsDouble()==3
                &&"studio:3".equals(ky.get("curve").getAsString()),"one transaction");
        var cb=new EffectClipboard(true);
        cb.copyKeys(d,Set.of(kx));
        check(cb.matchesProperty("position.X")&&!cb.matchesProperty("position.Y"),"no property reassignment");
        var out=EffectClips.compile(c,d);
        check(!out.toString().contains("position.X")&&out.stream().anyMatch(e->p(e).has("position")&&p(e).getAsJsonArray("position").size()==3),"official vector");

        var cut=StudioEdit.split(c,vector,.75,List.of(vector),0);
        check(Math.abs(x(cut.left(),.55)-x(vector,.55))<1e-7&&Math.abs(x(cut.right(),1.2)-x(vector,1.2))<1e-7,"retain both interpolations");
        check(StudioEdit.join(cut.left(),cut.right()).equals(vector),"lossless join");
        var window=StudioEdit.resize(c,vector,.4,1.1,false,0);
        check(Math.abs(x(window,.8)-x(vector,.8))<1e-7,"both handles outside");
        var visible=EffectClips.compile(c,window);
        check(visible.size()>3&&visible.stream().allMatch(e->StudioEdit.start(e)>=.4&&StudioEdit.start(e)<=1.100001),"no leaked handles");
        var layout=new EffectTrackLayoutModel(null,true);
        layout.restoreEvent("TEXT_DISPLAY",.4,4,null);
        var preset=StudioPresets.capture("裁剪",c,List.of(window),layout,Set.of(0));
        StudioPresets.check(preset,c);
        for(boolean seconds:List.of(false,true)){
            var pasted=StudioPresets.prepare(preset,c,4,seconds,Map.of(),Map.of()).plan(c,List.of(window),layout,4,null).events().getFirst();
            check(Math.abs(x(pasted,seconds?4.2:4.4)-x(vector,.8))<1e-7,"preset preserves visible curve");
        }
        var clock=clip(c,"TIME",0);
        key(clock,"time",.75,"1000","step");
        var jump=StudioEdit.split(c,clock,.75,List.of(clock),6000);
        check(p(jump.left()).get("time").getAsInt()==6000&&jump.right().get("startTime").getAsInt()==1000,"step belongs to right cut");
        var bound=clip(c,"TEXT_DISPLAY",0);
        key(bound,"track",.3,"2","step");
        key(bound,"track",1.4,"-1","step");
        var right=StudioEdit.split(c,bound,.7,List.of(bound),0).right();
        var pieces=EffectClips.compile(c,right);
        check(pieces.stream().anyMatch(e->EffectClips.type(e).equals("TEXT_DISPLAY_SYNC_TRACK")
                &&StudioEdit.start(e)==.7&&p(e).get("track").getAsInt()==2),"cut keeps binding");
        check(pieces.stream().anyMatch(e->EffectClips.type(e).equals("TEXT_DISPLAY_DESYNC_TRACK")
                &&Math.abs(StudioEdit.start(e)-1.4)<1e-7),"cut restores desync");
        var items=StudioPresets.builtins(c);
        check(items.size()>=16&&items.stream().map(StudioPresets::category).distinct().count()>=5,"preset categories");
        var fade=items.getFirst().getAsJsonArray("strips").get(0).getAsJsonObject().getAsJsonObject("data");
        check(EffectClips.compile(c,fade).stream().anyMatch(e->StudioEdit.start(e)==0&&p(e).has("targetOpacity")
                &&p(e).get("targetOpacity").getAsInt()==0&&EffectClips.type(e).equals("TEXT_DISPLAY_EFFECT")),"initial opacity operation");
        var data=List.of(d);
        check(StudioEdit.snap(1.11,.04,1.12,4,data,layout,0,Set.of(0),Set.of(),false,true).beat()==1,"grid independent");
        check(StudioEdit.snap(1.11,.04,1.12,4,data,layout,0,Set.of(0),Set.of(),false,false).beat()==1.11,"free drag");
        check(StudioEdit.snap(1.11,.04,1.12,4,data,layout,0,Set.of(0),Set.of(),true,true,true).beat()==1.12,"head priority");
        check(StudioEdit.snap(1.11,.04,0,4,data,layout,0,Set.of(0),Set.of(),true,true,true).beat()==1.1,"resize to own key");
    }
}
