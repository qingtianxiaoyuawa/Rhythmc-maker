package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager;
import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.StagePreviewDraft;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorStageView;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.network.RegistryByteBuf;

public final class EditorStageViewRegression {
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(Path.of(EditorStageViewRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(EditorStageViewRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion(); net.minecraft.Bootstrap.initialize();
        var spoofed = RhythmcMaker.CHARTER_DIMENSION;
        check(ChartDimensionManager.matchesEditorView(spoofed, "A", "A") && ChartDimensionManager.matchesEditorView(spoofed, null, "A"), "confirmed spoofed chart was rejected");
        check(!ChartDimensionManager.matchesEditorView(spoofed, "A", "B") && !ChartDimensionManager.matchesEditorView(spoofed, null, null)
                && !ChartDimensionManager.matchesEditorView(net.minecraft.world.World.OVERWORLD, "A", "A"), "stale or foreign chart was accepted");
        check(ChartDimensionManager.matchesEditorView(ChartDimensionManager.key("A"), "A", null)
                && !ChartDimensionManager.matchesEditorView(ChartDimensionManager.key("B"), "A", "A"), "dynamic chart identity mismatch");
        var chart = new ChartManifest(); chart.id = "preview"; chart.bpm = 120; chart.durationSeconds = 12;
        chart.bpms.add(new ChartManifest.BpmEvent(6, 90));
        chart.tracks.add(new ChartManifest.Track(0)); chart.tracks.add(new ChartManifest.Track(3));
        for (var t : chart.tracks) { var n = new ChartManifest.Note(); n.id="n"+t.id; n.trackId=t.id; n.beat=6; chart.notes.add(n); }
        var manual = EffectClips.event("WEATHER", 2, EffectParameterCodec.getInstance().createDefaults("WEATHER"));
        chart.effects.add(manual);
        var title = EffectClips.event("TITLE", 2, EffectParameterCodec.getInstance().createDefaults("TITLE"));
        EffectClips.initialize(title, chart, List.of()); title.addProperty("span", 4);
        title.getAsJsonObject("properties").addProperty("title", "saved");
        EffectClips.save(chart, true, List.of(title), new EffectEditorLayout());
        var json = new Gson(); String original = json.toJson(chart);
        var d = EffectClips.read(chart, true, true).getFirst(); d.getAsJsonObject("properties").addProperty("title", "draft");
        var fx = StagePreviewDraft.prepare(chart, false, json.toJson(List.of(d)));
        check(fx.effects.size()==2 && fx.effects.getFirst().equals(manual) && fx.effects.getLast().getAsJsonObject("properties").get("title").getAsString().equals("draft"), "1.0 and draft 2.0 must both play");
        var noClips = StagePreviewDraft.prepare(chart,false,"[]");
        check(noClips.effects.equals(List.of(manual)), "empty 2.0 draft removed 1.0 effects");
        var t = new ChartManifest.Track(0); t.speedEvents.add(new ChartManifest.NumEvent(2, 4, 0, 0, 0));
        t.xTransformEvents.add(new ChartManifest.NumEvent(1, 4, 0, 5, 0));
        var tracks = StagePreviewDraft.prepare(chart, true, json.toJson(List.of(t)));
        var score = new PlaybackScore(tracks, 1);
        check(score.travel(0,2,4)==0 && score.travel(0,4,5)>0 && tracks.tracks.get(1).id==3 && tracks.notes.size()==2 && tracks.effects.equals(chart.effects), "stage omitted other tracks, FX or speed gaps");
        var classic = StagePreviewDraft.refresh(chart,false,"{\"classic\":[]}");
        check(classic.effects.size()==1 && EffectClips.type(classic.effects.getFirst()).equals("TITLE"),"classic refresh erased 2.0");
        var update = StagePreviewDraft.refresh(chart,false,json.toJson(List.of(d)));
        check(update.effects.equals(fx.effects) && update.notes.isEmpty(),"live refresh must not rebuild notes");
        var light = StagePreviewDraft.refresh(chart,true,json.toJson(List.of(t)));
        check(light.notes.isEmpty() && new PlaybackScore(light,1).travel(0,2,4)==0,"live speed overlay");
        var runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.running(0,1_000_000_000L,1,
                List.of(.25),List.of(.25,.75),0);
        check(runtime.advance(1_500_000_000L,10,10).frame().noteIndexes().equals(List.of(0)),"first note");
        runtime.replaceEffects(List.of(.1,.5,.75),.5);
        var step = runtime.advance(1_900_000_000L,10,10);
        check(Math.abs(step.sourceSeconds()-.9)<1e-6 && step.frame().noteIndexes().equals(List.of(1))
                && step.frame().effectIndexes().equals(List.of(2)),"refresh reset clock or replayed history");
        tracks.notes.get(0).z = -400; fx.effects.clear();
        try { StagePreviewDraft.prepare(chart,true,json.toJson(List.of(t,t))); throw new AssertionError("duplicate track accepted"); } catch (IllegalArgumentException expected) { }
        check(json.toJson(chart).equals(original), "preview mutated authoritative chart");
        var bytes = new RegistryByteBuf(io.netty.buffer.Unpooled.buffer(), net.minecraft.registry.DynamicRegistryManager.EMPTY);
        try {
            var req = new EditorStageView.Request("preview",7,true,false,1,6.125,true,.75,"[]");
            EditorStageView.Request.CODEC.encode(bytes,req);
            check(req.equals(EditorStageView.Request.CODEC.decode(bytes)), "request lost fractional beat, mode or transport state");
            var reply = new EditorStageView.State("preview",7,false,"场地正忙");
            EditorStageView.State.CODEC.encode(bytes,reply);
            check(reply.equals(EditorStageView.State.CODEC.decode(bytes)), "reply lost chart identity or error");
        } finally { bytes.release(); }
        System.out.println("Stage view: complete chart, isolated 1.0/2.0 and track drafts, rejected edit and transport codecs passed");
    }
}
