package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames;
import java.util.List;
import java.util.Set;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

final class EditorClipboardRegression {
    private static void require(boolean ok) { if (!ok) throw new AssertionError("clipboard invariant"); }
    private static void reject(Runnable action) {
        try { action.run(); throw new AssertionError("invalid paste accepted"); }
        catch (IllegalArgumentException expected) { /* unchanged */ }
    }

    static void run() {
        var chart = chart();
        var studio = new EffectClipboard(true);
        var model = new EffectTrackLayoutModel(null,true);
        var title = clip(chart,"TITLE",1);
        var holo = clip(chart,"HOLOGRAM",2);
        var originals = List.of(title,holo);
        model.restoreEvent("TITLE",1,4,null);
        model.restoreEvent("HOLOGRAM",2,4,null);
        studio.copy(chart,originals,model,Set.of(0,1),List.of());
        reject(() -> studio.plan(chart,originals,model,2,null));
        require(model.tracks().size()==2 && model.snapshot().positions.size()==2);
        p(title).addProperty("title","changed after copying");
        var paste = studio.plan(chart,originals,model,4,model.position(0).trackId);
        require(paste.layout().tracks.size()==2 && paste.layout().positions.size()==4);
        for (var d : paste.events()) {
            if (d.get("eventType").getAsString().equals("TITLE"))
                require(d.get("beat").getAsDouble()==4 && !p(d).equals(p(title)));
            else require(d.get("beat").getAsDouble()==5 && !p(d).get("id").equals(p(holo).get("id")));
        }
        studio.copy(chart,originals,model,Set.of(1),List.of());
        require(studio.plan(chart,originals,model,2,null).layout().tracks.size()==3);
        reject(() -> studio.plan(chart,originals,model,6,model.position(0).trackId));
        require(!EffectClipboard.CLASSIC.available() && !EffectClipboard.STUDIO.available());

        key(title,"title",.5,"\"a\"","step");
        key(title,"subtitle",.5,"\"b\"","step");
        studio.copyFrame(title,.5);
        int[] changes = {0};
        Runnable before = () -> changes[0]++;
        reject(() -> studio.pasteFrame(chart,title,1.5,before));
        reject(() -> studio.pasteFrame(chart,title,3,before));
        reject(() -> studio.pasteFrame(chart,holo,3,before));
        require(studio.prefersFrame(title,2) && changes[0]==0);
        studio.pasteFrame(chart,title,2,before);
        require(changes[0]==1 && title.getAsJsonArray("frames").size()==4);
        var time = clip(chart,"TIME",0);
        p(time).addProperty("time",6000);
        require(EffectClipFrames.sample(time,"time",1,2000).getAsLong()==4000);
        key(time,"time",1,"3000","linear");
        require(EffectClipFrames.sample(time,"time",1.5,2000).getAsLong()==4500);
        var hidden = clip(chart,"HIDE_NOTES",0);
        p(hidden).getAsJsonArray("tracks").add(31);
        var hide = new EffectTrackLayoutModel(null,true);
        hide.restoreEvent("HIDE_NOTES",0,4,null);
        studio.copy(chart,List.of(hidden),hide,Set.of(0),List.of());
        reject(() -> studio.plan(chart,List.of(hidden),hide,2,null));
    }
}
