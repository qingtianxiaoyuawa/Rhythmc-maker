package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

final class StudioEditingRegression {
    static void run(){
        var c=chart();
        StudioWorkspaceRegression.run();
        var d=clip(c,"TITLE",2);
        key(d,"title",.5,"\"a\"","step");
        key(d,"subtitle",.5,"\"b\"","step");
        key(d,"title",1.5,"\"c\"","step");
        var clipped=StudioEdit.resize(c,d,2,3,false,0);
        check(clipped.getAsJsonArray("frames").size()==2&&clipped.has("trimKeys"),"trim");
        var grown=StudioEdit.resize(c,clipped,2,4,false,0);
        check(d.get("frames").equals(grown.get("frames")),"untrim");
        var scaled=StudioEdit.resize(c,d,2,6,true,0);
        check(ClipInspector.atBeat(scaled,3,"title")!=null,"stretch");
        var pair=StudioEdit.split(c,d,3,List.of(d),0);
        check(StudioEdit.join(pair.left(),pair.right()).equals(d),"cut roundtrip");
        check(p(pair.right()).get("title").getAsString().equals("a"),"cut sampling");
        check(!EffectClips.compile(c,pair.left()).toString().contains("cutSource"),"editor metadata leak");
        var ins=new ClipInspector();
        var k=ClipInspector.atBeat(d,.5,"title");
        ins.pick(d,k,true,false);
        check(ins.shift(d,k,3,()->{})&&ClipInspector.atBeat(d,.5,"subtitle")!=null,"isolated channel");
        check(!ins.shift(d,k,3.5,()->{}),"collision");
        var rows=new EffectTrackLayoutModel(null,true);
        rows.restoreEvent("TITLE",2,4,null);
        check(StudioEdit.snap(2.01,.05,2.03,4,List.of(d),rows,0,Set.of(),false).beat()==2.03,"snap priority");
    }
}
