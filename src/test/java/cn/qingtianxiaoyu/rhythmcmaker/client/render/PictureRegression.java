package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.StagePreviewDraft;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayBootstrap;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.*;

public final class PictureRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(Path.of(PictureRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(PictureRegression.class.getName()).getMethod("runProbe").invoke(null);
    }
    private static void reject(Runnable action) {
        try { action.run(); throw new AssertionError("invalid drawing accepted"); }
        catch (IllegalArgumentException expected) { /* invalid drafts stay detached */ }
    }
    private static void near(double a, double b) { check(Math.abs(a-b) < 1e-6, a+" != "+b); }
    static Item sample(Kind kind, boolean fill) {
        return new Item(kind, List.of(new Point(-2, -.5), new Point(2, .5)), 0x96ccffce, .072, fill, 0, null);
    }
    public static void runProbe() throws Exception {
        var c = chart();
        var source = new ArrayList<Item>();
        for (var type : Kind.values()) if (type != Kind.TEXT) {
            var graphic = sample(type, true);
            var plan = plan(List.of(graphic));
            check(!plan.quads().isEmpty() && plan.quads().size() <= 64, "bounded " + type);
            if (type == Kind.LINE || type == Kind.RECT) check(plan.quads().size() == 1, "single primitive " + type);
            if (type.geometric()) check(plan(List.of(sample(type, false))).quads().size() >= 3, "outline " + type);
            source.add(graphic);
        }
        for (int i = 0; i < PictureFonts.LABELS.length; i++) {
            var glyphs = PictureFonts.make("MC", i);
            check(glyphs.nativeText() == (i == 0), "glyph mode");
            var item = new Item(Kind.TEXT, List.of(new Point(-1, .8)), 0xffaa00ee, .45, false, 15, glyphs);
            if (i == 0 || i == 2) source.add(item);
            check(plan(List.of(item)).quads().size() <= 160, "font primitive count");
        }
        var cloud = new ArrayList<Point>();
        for (int i = 0; i < 10000; i++) cloud.add(new Point(i*.001, .002*Math.sin(i)));
        check(simplify(cloud, .01).size() == 2, "long near-collinear brush");
        var d = create(NAME, 1, 2, 3, source);
        check(items(d).equals(source) && bounds(d).left() <= -2, "source and unbounded geometry");
        var list = TextCompound.flatten(d);
        check(list.size() == count(d), "leaf count");
        for (var leaf : list) check(!TextDisplayBootstrap.displayText(leaf).isBlank(), "quad survives bootstrap");
        var rect = create(NAME, 1, 2, 3, List.of(sample(Kind.RECT, true)));
        var props = p(TextCompound.flatten(rect).getFirst());
        var pos = props.getAsJsonArray("position"); var size = props.getAsJsonArray("scale");
        check(CanvasPicture.part(props.get("id").getAsString()) && !CanvasPicture.part("T123")
                && !CanvasPicture.part("RMCP_Tbad"), "exclusive picture origin");
        check(props.get("text").getAsString().equals("&r\n&r"), "one pixel by two empty text lines");
        near(size.get(0).getAsDouble()*.025, 4);
        near(size.get(1).getAsDouble()*.50, 1);
        near(pos.get(0).getAsDouble()+size.get(0).getAsDouble()*.0125, 0);
        near(pos.get(1).getAsDouble()+size.get(1).getAsDouble()*.25, 1.5);
        check(props.getAsJsonArray("color").toString().equals("[150,204,255,206]"), "RGBA");
        var runtime = EffectClips.compile(c, d);
        check(runtime.equals(EffectClips.compile(c,d)), "repeatable compilation");
        check(runtime.stream().allMatch(x -> EffectClips.type(x).startsWith("TEXT_DISPLAY")
                && !Rhythmc3EffectCodec.exportEffect(x).toString().contains("\"canvas\"")), "official parts only");
        check(runtime.stream().filter(x -> "TEXT_DISPLAY_REMOVE".equals(EffectClips.type(x))).count() == count(d), "one removal per plane");
        var clone = EffectClips.copy(d, c, List.of(d));
        check(!p(TextCompound.flatten(clone).getFirst()).get("id").equals(p(list.getFirst()).get("id")), "unique copy ids");
        check(!CompoundTimeline.reason(List.of(d), Set.of(0), 0).isEmpty(), "no nested pictures");
        check(!CompoundTimeline.unwrapReason(d,true).isEmpty() && !CompoundTimeline.unwrapReason(d,false).isEmpty(), "sealed");
        reject(() -> TextCompound.validate(d,1));
        var bad = d.deepCopy();
        TextCompound.info(bad).getAsJsonObject("canvas").addProperty("count", 0);
        reject(() -> EffectClips.compile(c, bad));
        reject(() -> replace(d, List.of()));
        reject(() -> plan(Collections.nCopies(65, sample(Kind.OVAL, true))));
        check(items(d).equals(source), "rejected edits leave original intact");
        var edited = replace(d, List.of(sample(Kind.LINE, false)));
        key(edited, "position", 1, "[1,2,0]", "linear");
        key(edited, "scale", 1, "[2,1,1]", "linear");
        key(edited, "rotation", 1, "[0,0,1.57]", "linear");
        var motions = new JsonArray(); motions.add(TextMotion.Preset.FADE_IN.create(2)); edited.add("motions", motions);
        TextCompound.info(edited).addProperty("follow", 0);
        var animated = EffectClips.compile(c, edited);
        check(animated.stream().anyMatch(x -> "TEXT_DISPLAY_DESYNC_TRACK".equals(EffectClips.type(x))), "track release");
        check(animated.stream().anyMatch(x -> x.toString().contains("LINEAR_TRANSFORMATION")), "animated rotation");
        check(animated.stream().anyMatch(x -> x.toString().contains("[150,204,255,0]")), "fade background");
        var trimmed = StudioEdit.resizeEvent(c, edited, 1.25, 2.75, false, 0);
        check(EffectClips.compile(c, trimmed).stream().allMatch(x -> StudioEdit.start(x) <= 2.75 && StudioEdit.start(x) >= 1.25), "trim");
        var scaled = StudioEdit.resizeEvent(c, edited, 1, 5, true, 0);
        check(items(scaled).equals(items(edited)) && !EffectClips.compile(c, scaled).isEmpty(), "retime");
        var bound=chart();
        var track=new ChartManifest.Track(7);
        track.xTransformEvents.add(new ChartManifest.NumEvent(1,3,2,4,0));
        bound.tracks.add(track);
        var follow=rect.deepCopy();
        TextCompound.info(follow).addProperty("follow",7);
        EffectClips.save(bound,true,List.of(follow),new EffectEditorLayout());
        var unlocked=PictureTrack.runtime(bound);
        check(unlocked.stream().noneMatch(x->EffectClips.type(x).contains("SYNC_TRACK")), "preserve geometry on Reborn");
        near(p(unlocked.getFirst()).getAsJsonArray("position").get(0).getAsDouble(),2+pos.get(0).getAsDouble());
        check(unlocked.size()>25,"track animation");
        track.xTransformEvents.getFirst().startValue=3;
        near(p(PictureTrack.runtime(bound).getFirst()).getAsJsonArray("position").get(0).getAsDouble(),3+pos.get(0).getAsDouble());
        check(EffectClips.read(bound,true).size()==1 && EffectClips.read(bound,false).isEmpty(),"track edits preserve authoring");
        var model = new EffectTrackLayoutModel(null, true);
        model.addEvent("TEXT_DISPLAY", 1, 4, model.addTrack("TEXT_DISPLAY").id);
        EffectClips.save(c, true, List.of(d), model.snapshot());
        check(EffectClips.read(c,false).isEmpty(), "no classic leakage");
        var doc = MakerRmcd.encode(c,true);
        var file = Files.createTempFile(Path.of("."),"picture-", ".rmcd");
        try {
            Files.writeString(file,doc);
            var read = MakerRmcd.class.getDeclaredMethod("read",Path.class,String.class);
            read.setAccessible(true);
            var reopened = (ChartManifest)read.invoke(null,file,MakerRmcd.hash(doc));
            var clips = EffectClips.read(reopened,true);
            check(clips.size()==1 && CanvasPicture.is(clips.getFirst()) && items(clips.getFirst()).equals(source), "RMCD round trip");
            var preview = StagePreviewDraft.refresh(reopened,false,clips.toString());
            check(preview.effects.size() == runtime.size(), "stage preview");
        } finally { Files.delete(file); }
        var export = create("导出画面",1,2,3,List.of(sample(Kind.RECT,true),
                sample(Kind.LINE,false), new Item(Kind.TEXT, List.of(new Point(1,.8)),
                0x77ffffff, .3, false, 0, PictureFonts.make("MC",0))));
        PictureExportChecks.verify(chart(), export);
        restoreRows();
        historyAndPresets();
        capacity();
        detachedOrder();
        System.out.println("PictureRegression OK: " + source.size()+" items, "+list.size()+" displays, "+runtime.size()+" official events");
    }
    private static void restoreRows() {
        var rows = new EffectTrackLayoutModel(null,true);
        rows.restoreEvent("TEXT_DISPLAY", 0, 4, null, true);
        String picture = rows.position(0).trackId;
        rows.restoreEvent("TEXT_DISPLAY", 0.5, 4, picture, false);
        String text = rows.position(1).trackId;
        rows.restoreEvent("TEXT_DISPLAY", 0, 4, text, true);
        rows.restoreEvent("TEXT_DISPLAY", 4, 4, "removed", false);
        check(rows.track(picture).drawing() && !rows.track(text).drawing(), "wrong saved lane");
        check(!picture.equals(rows.position(2).trackId) && rows.track(rows.position(2).trackId).drawing(), "overlap escaped picture");
        check(text.equals(rows.position(3).trackId), "ordinary text escaped to picture");
        rows.move(1, "TEXT_DISPLAY", 4);
        check(!rows.track(rows.position(1).trackId).drawing(), "colliding ordinary move");
        try {
            rows.previewMove(1, "TEXT_DISPLAY", 7, picture, 4);
            throw new AssertionError("cross-type move accepted");
        } catch (IllegalArgumentException expected) {
            check(!rows.track(rows.position(1).trackId).drawing(), "move mutated before validation");
        }
    }

    private static void historyAndPresets() {
        var a = sample(Kind.RECT, true);
        var b = sample(Kind.DIAMOND, true).move(5, 3);
        var doc = new PictureDocument(List.of(a,b));
        doc.select(0);
        var initial = doc.selectedBounds();
        doc.begin();
        for (int i = 1; i <= 500; i++) doc.update(a.move(i * .001, 0));
        doc.finish();
        near(doc.selectedBounds().left(), initial.left()+.5);
        doc.undo();
        check(!doc.dirty() && !doc.canUndo() && doc.selectedBounds().equals(initial), "one undo per drag");
        doc.redo(); doc.select(1);
        check(!initial.equals(doc.selectedBounds()), "selection bounds stale after change");
        doc.begin(); doc.update(b.scale(1.5)); doc.cancel();
        check(doc.selected().equals(b), "cancel drag restored wrong item");
        doc.order(-1); doc.duplicate(); doc.delete(); doc.undo();
        check(doc.items().size()==3 && doc.index()==2 && doc.items().getFirst().equals(b), "layer editing");
        for(int i=0;i<150;i++) doc.update(doc.selected().move(.02,0));
        int n=0;
        while(doc.canUndo()){doc.undo();n++;}
        check(n==80, "bounded undo");
        while(doc.canRedo())doc.redo();
        var c = chart(); c.durationSeconds=90; c.divisionsPerBeat=8;
        var drawing = create("测试画面",1,2,3,List.of(a,b));
        var divided = StudioEdit.split(c,drawing,2,List.of(drawing),0);
        check(items(divided.left()).equals(items(drawing)) && items(divided.right()).equals(items(drawing)), "split lost canvas");
        check(!p(divided.left()).get("id").equals(p(divided.right()).get("id")), "split duplicate IDs");
        check(StudioEdit.join(divided.left(),divided.right()).equals(drawing), "rejoin lost source");
        var model = new EffectTrackLayoutModel(null,true);
        var text = clip(c,"TEXT_DISPLAY",1);
        model.addEvent("TEXT_DISPLAY",1,8,model.addPictureTrack().id);
        model.addEvent("TEXT_DISPLAY",1,8,model.addTrack("TEXT_DISPLAY").id);
        var content = List.of(drawing,text);
        var single = StudioPresets.capture("画面",c,content,model,Set.of(0));
        var pair = StudioPresets.capture("画面与文字",c,content,model,new LinkedHashSet<>(List.of(0,1)));
        for (var preset : List.of(single,pair)) {
            check(!StudioPresets.textOnly(preset), "drawing offered inside a text compound");
            check("MAKER_PICTURE".equals(StudioPresets.icon(preset)), "picture preset icon");
            StudioPresets.check(preset,c);
            var copied = StudioPresets.prepare(preset,c,4,false,Map.of(),Map.of());
            var placed = copied.plan(c,List.of(),new EffectTrackLayoutModel(null,true),4,null);
            check(placed.layout().tracks.size()==placed.events().size(), "preset left empty rows");
            check(placed.layout().tracks.stream().filter(EffectEditorLayout.Track::drawing).count()==1, "invalid drawing track");
            check(items(placed.events().getFirst()).equals(items(drawing)), "paste changed shape");
            check(!p(placed.events().getFirst()).get("id").equals(p(drawing).get("id")), "preset reused object ID");
            near(StudioEdit.start(placed.events().getFirst()),4);
            check(!ClipInspector.accepts(placed.events().getFirst(),"text",5,null), "picture accepted a text key");
        }
        check(StudioPresets.textOnly(StudioPresets.capture("普通文字",c,content,model,Set.of(1))), "text filter regression");
        System.out.println("Drawing history, nested filter, split, mixed preset and track ownership OK");
    }

    private static void capacity() {
        var stroke = new ArrayList<Point>();
        for (int i=0; i<MAX_POINTS; i++) stroke.add(new Point(.0001*i,0));
        check(simplify(stroke,.001).size()==2, "maximum brush points");
        stroke.add(new Point(2,0));
        reject(() -> simplify(stroke,.001));
        var one = sample(Kind.TRIANGLE,false);
        var many = Collections.nCopies(MAX_ITEMS,one);
        var doc = new PictureDocument(many);
        doc.select(0);
        check(doc.quads().size()==LIMIT,"exactly 768 leaves");
        reject(doc::duplicate);
        check(!doc.dirty() && doc.items().size()==MAX_ITEMS,"failed duplicate modified state");
        reject(() -> doc.update(sample(Kind.RECT,false)));
        check(!doc.dirty() && doc.quads().size()==LIMIT,"769th leaf overwrote original");
        var largest = create(NAME,0,16,3,many);
        check(TextCompound.flatten(largest).size()==LIMIT,"capacity compilation");
        var overflow = largest.deepCopy();
        key(overflow,"position",15,"[1,1,0]","linear");
        reject(() -> TextCompound.flatten(overflow));
        var c = chart();
        var t = new ChartManifest.Track(0);c.tracks.add(t);
        for(int i=0; i<10000; i++) t.xTransformEvents.add(
                new ChartManifest.NumEvent(i*.001,(i+1)*.001,i*.0001,(i+1)*.0001,0));
        var single=create(NAME,0,16,3,List.of(sample(Kind.LINE,false)));
        TextCompound.info(single).addProperty("follow",0);
        EffectClips.save(c,true,List.of(single),new EffectEditorLayout());
        var runtime=PictureTrack.runtime(c);
        check(runtime.size()>1000 && runtime.size()<8000, "adaptive track sampling "+runtime.size());
        check(EffectClips.read(c,true).size()==1 && CanvasPicture.count(single)==1, "track detail changed drawing");
        System.out.println("Drawing limits OK: 768 leaves, 16384 points, 10000 track keys -> "+runtime.size()+" events");
    }
    private static void detachedOrder(){
        var c=chart();
        for(int i=0;i<5000;i++){
            var x=new JsonObject();x.addProperty("eventType","TIME");x.addProperty("beat",i%750);
            c.effects.add(x);
        }
        var before = c.effects.stream().map(JsonObject::deepCopy).toList();
        var edits = EffectClips.read(c,false);
        Collections.reverse(edits);
        EffectClips.save(c,false,edits,new EffectEditorLayout());
        check(c.effects.equals(before),"detached order with repeated slots");
        var mixed = EffectClips.read(c,false,true);
        // Explicit slot 0 is consumed first, so the following duplicate must take slot 750.
        mixed.get(750).remove("_effectEditorSlot");
        EffectClips.detachCopy(mixed.get(1500));
        EffectClips.save(c,false,mixed,new EffectEditorLayout());
        check(c.effects.getFirst().get("beat").getAsInt()==0 && mixed.get(1500).get("_effectEditorSlot").getAsInt()==4999
                && c.effects.size()==5000, "claimed/explicit-new slots");
    }
}
