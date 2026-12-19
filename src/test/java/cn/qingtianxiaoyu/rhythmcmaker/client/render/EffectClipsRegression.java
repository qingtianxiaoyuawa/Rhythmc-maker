package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.HiddenNoteFilter;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;

import com.google.gson.*;

import imgui.ImGui;
import imgui.type.ImInt;

import java.nio.file.*;
import java.util.*;

public final class EffectClipsRegression {
    static Number field(EffectEditorImGuiView view, String name) throws Exception {
        var f = EffectEditorImGuiView.class.getDeclaredField(name);
        f.setAccessible(true);
        return (Number) f.get(view);
    }

    static void check(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }

    static JsonObject clip(ChartManifest c, String t, double beat) {
        var d = EffectClips.event(t, beat, EffectParameterCodec.getInstance().createDefaults(t));
        EffectClips.initialize(d, c, List.of());
        return d;
    }

    static JsonObject p(JsonObject e) {
        return e.getAsJsonObject("properties");
    }

    static void key(JsonObject d, String field, double at, String val, String curve) {
        var k = new JsonObject();
        k.addProperty("at", at);
        k.addProperty("channel", field);
        k.add("value", JsonParser.parseString(val));
        k.addProperty("curve", curve);
        d.getAsJsonArray("frames").add(k);
    }

    static ChartManifest chart() {
        var c = new ChartManifest();
        c.bpm = 120;
        c.totalBeats = 20;
        c.bpms.add(new ChartManifest.BpmEvent(0, 120));
        c.bpms.add(new ChartManifest.BpmEvent(3, 60));
        return c;
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(
                Path.of(
                        EffectClipsRegression.class
                                .getProtectionDomain()
                                .getCodeSource()
                                .getLocation()
                                .toURI()));
        loader.loadClass(EffectClipsRegression.class.getName()).getMethod("runProbe").invoke(null);
    }

    public static void runProbe() throws Exception {
        EditorClipboardRegression.run();
        StudioEditingRegression.run();
        var c = chart();
        var legacy = clip(c, "FIREWORK", 2);
        c.effects.add(legacy);
        c.effects.add(legacy.deepCopy());
        var holo = clip(c, "HOLOGRAM", 1);
        var clone = EffectClips.copy(holo, c, List.of(holo));
        check(!p(holo).get("id").equals(p(clone).get("id")), "copy id");
        // User input must never snap an outside click onto either boundary or another channel key.
        var author = new ClipInspector();
        var probe = clip(c, "TITLE", 2);
        var mutations = new int[1];
        Runnable change = () -> mutations[0]++;
        for (double at : new double[] {1.9, 2, 4, 4.1, Double.NaN})
            check(!author.insert(probe, "title", at, change), "invalid key at " + at);
        check(
                author.insert(probe, "title", 2.375, change)
                        && author.insert(probe, "subtitle", 2.375, change),
                "exact per-channel position");
        check(
                !author.insert(probe, "title", 2.375, change) && mutations[0] == 2,
                "duplicate created undo");
        var firstKey = probe.getAsJsonArray("frames").get(0).getAsJsonObject();
        check(firstKey.get("at").getAsDouble() == .375, "playhead was rounded");
        check(
                author.insert(probe, "title", 3, change)
                        && !ClipInspector.move(probe, firstKey, 3)
                        && !ClipInspector.move(probe, firstKey, 4)
                        && !ClipInspector.move(probe, firstKey, 2),
                "drag crossed edge or duplicate");
        check(
                ClipInspector.move(probe, firstKey, 3.625)
                        && ClipInspector.minLength(c, probe) > 1.625,
                "resizing swallowed a key");
        var newTime = clip(c, "TIME", 4);
        newTime.addProperty("startTime", 23000);
        key(newTime, "time", 1, "1000", "smooth");
        check(
                p(EffectClips.compile(c, newTime).getFirst()).get("time").getAsLong() == 23000,
                "start setting lost");
        var title = clip(c, "TITLE", 2);
        var e = EffectClips.compile(c, title).getFirst();
        check(
                p(e).get("stay").getAsInt()
                                + p(e).get("fadeIn").getAsInt()
                                + p(e).get("fadeOut").getAsInt()
                        == 1500,
                "BPM change");
        SharedTargetRegression.probe();
        ClipCapabilitiesRegression.probe();
        var overlap = chart();
        var early = clip(overlap, "EFFECT", 2);
        early.addProperty("span", 4);
        early.addProperty("clearEnd", true);
        var late = clip(overlap, "EFFECT", 4);
        late.addProperty("span", 5);
        late.addProperty("clearEnd", true);
        EffectClips.save(overlap, true, List.of(early, late), new EffectEditorLayout());
        check(
                overlap.effects.stream()
                        .filter(x -> EffectClips.type(x).equals("CLEAR_EFFECT"))
                        .map(x -> x.get("beat").getAsDouble())
                        .toList()
                        .equals(List.of(9d)),
                "same potion was cleared before the last clip ended");
        var potion = clip(c, "EFFECT", 2);
        check(EffectClips.compile(c, potion).size() == 1, "natural end");
        potion.addProperty("clearEnd", true);
        check(
                p(EffectClips.compile(c, potion).getLast()).getAsJsonArray("effects").size() == 1,
                "targeted clear");
        check(
                EffectClips.libraryEntry("EFFECT") && !EffectClips.libraryEntry("CLEAR_EFFECT"),
                "clear must not be a 2.0 library entry");
        var potionChart = chart();
        var legacyClear = clip(potionChart, "CLEAR_EFFECT", 12);
        potionChart.effects.add(legacyClear);
        EffectClips.save(potionChart, true, List.of(potion.deepCopy()), new EffectEditorLayout());
        var tail = potionChart.effects.getLast();
        check(
                EffectClips.type(tail).equals("CLEAR_EFFECT")
                        && tail.get("beat").getAsDouble() == 4
                        && p(tail).getAsJsonArray("effects")
                                .get(0)
                                .equals(p(potion).get("effectId")),
                "wrong clear time or target");
        var editable = EffectClips.read(potionChart, true, true);
        editable.getFirst().addProperty("clearEnd", false);
        EffectClips.save(potionChart, true, editable, new EffectEditorLayout());
        check(
                potionChart.effects.size() == 2
                        && potionChart.effects.getFirst().equals(legacyClear)
                        && EffectClips.type(potionChart.effects.getLast()).equals("EFFECT"),
                "stale generated clear or lost imported clear");
        check(
                EffectClips.compile(potionChart, legacyClear).size() == 1,
                "old standalone clear should still round-trip");
        var keyedPotion = potion.deepCopy();
        key(keyedPotion, "amplifier", 1, "2", "step");
        var longParts = EffectClips.compile(c, keyedPotion);
        check(
                longParts.size() == 3
                        && longParts.subList(0, 2).stream()
                                .allMatch(
                                        part ->
                                                p(part).get("duration").getAsLong()
                                                        == 31_536_000_000L),
                "clear mode keys must not shorten potion lifetime");
        var oldChart = chart();
        EffectClips.save(oldChart, true, List.of(keyedPotion), new EffectEditorLayout());
        var oldGroup = oldChart.effectEditorLayout.groups.getFirst();
        for (int i = 0; i < 2; i++) {
            long oldMs = i == 0 ? 1500 : 1000;
            p(oldChart.effects.get(i)).addProperty("duration", oldMs);
            p(oldGroup.events().get(i)).addProperty("duration", oldMs);
        }
        check(
                EffectClips.read(oldChart, true).size() == 1,
                "2.4.138 explicit-clear clip lost its ownership");
        p(oldChart.effects.get(1)).addProperty("duration", 333);
        check(EffectClips.read(oldChart, true).isEmpty(), "sidecar overwrote a real external edit");
        keyedPotion.addProperty("clearEnd", false);
        var naturalKeys = EffectClips.compile(c, keyedPotion);
        check(
                naturalKeys.size() == 2
                        && p(naturalKeys.getFirst()).get("duration").getAsLong() == 1500
                        && p(naturalKeys.getLast()).get("duration").getAsLong() == 1000,
                "natural durations should follow remaining beats across BPM");
        var time = clip(c, "TIME", 4);
        key(time, "time", 0, "23000", "step");
        key(time, "time", 2, "1000", "smooth");
        var times = EffectClips.compile(c, time);
        check(
                p(times.get(16)).get("time").getAsLong() == 0
                        && p(times.getLast()).get("time").getAsLong() == 1000,
                "smooth fade across midnight");
        var text = clip(c, "TEXT_DISPLAY", 4);
        key(text, "text", 1, "\"歌词\"", "step");
        key(text, "position", 1, "[2,1.5,0]", "linear");
        key(text, "scale", 1, "[2,2,2]", "step");
        key(text, "targetOpacity", 1.5, "0", "out");
        key(text, "track", 1, "2", "step");
        key(text, "track", 1.5, "-1", "step");
        var expanded = EffectClips.compile(c, text);
        check(
                expanded.stream()
                        .anyMatch(
                                x ->
                                        p(x).has("position")
                                                && p(x).getAsJsonArray("position").get(0).getAsInt()
                                                        == 2
                                                && p(x).getAsJsonArray("scale").get(0).getAsInt()
                                                        == 2),
                "simultaneous transform channels");
        check(EffectClips.type(expanded.getLast()).equals("TEXT_DISPLAY_REMOVE"), "text tail");
        var clips = List.of(holo, clone, title, potion, time, text, clip(c, "WEATHER", 2));
        EffectClips.save(c, true, clips, new EffectEditorLayout());
        var original = c.effects.stream().map(Rhythmc3EffectCodec::exportEffect).toList();
        check(
                original.stream()
                        .noneMatch(
                                x ->
                                        p(x).has("span")
                                                || p(x).has("frames")
                                                || p(x).has("clearEnd")),
                "editor data leaked");
        Path file = Files.createTempFile("maker-effect-layout-", ".json");
        try {
            EditorTrackLayoutFile.write(file, EditorTrackLayout.of(c), c.effectEditorLayout);
            var imported = chart();
            for (var item : original) imported.effects.add(Rhythmc3EffectCodec.importEffect(item));
            check(
                    EffectClips.read(imported, true).isEmpty()
                            && EffectClips.read(imported, false).size() == original.size(),
                    "no layout");
            EditorTrackLayoutFile.restoreEffects(file, imported);
            check(
                    EffectClips.read(imported, true).equals(clips)
                            && EffectClips.read(imported, false).size() == 2,
                    "layout partition");
            EffectClips.save(
                    imported, false, EffectClips.read(imported, false), new EffectEditorLayout());
            check(
                    original.equals(
                            imported.effects.stream()
                                    .map(Rhythmc3EffectCodec::exportEffect)
                                    .toList()),
                    "unchanged official stream");
            p(imported.effects.get(2)).addProperty("id", "external");
            EditorTrackLayoutFile.restoreEffects(file, imported);
            check(
                    EffectClips.read(imported, true).size() == clips.size() - 1
                            && EffectClips.read(imported, false).size() == 4,
                    "externally modified group must fall back as a whole");
        } finally {
            Files.deleteIfExists(file);
        }
        check(
                HiddenNoteFilter.matches(Set.of(0), Set.of(2), 0, 2)
                        && !HiddenNoteFilter.matches(Set.of(0), Set.of(2), 0, 1)
                        && !HiddenNoteFilter.matches(Set.of(0), Set.of(2), 1, 2),
                "intersection");
        check(
                !HiddenNoteFilter.matches(Set.of(), Set.of(), 0, 1)
                        && HiddenNoteFilter.matches(Set.of(), Set.of(2), 1, 2)
                        && HiddenNoteFilter.matches(Set.of(0), Set.of(), 0, 1),
                "empty filters");
        if (System.getProperty("os.name").startsWith("Windows")) {
            net.minecraft.SharedConstants.createGameVersion();
            net.minecraft.Bootstrap.initialize();
            ImGui.createContext();
            try {
                var io = ImGui.getIO();
                io.addConfigFlags(imgui.flag.ImGuiConfigFlags.DockingEnable);
                io.setIniFilename(null);
                io.setDisplaySize(1280, 720);
                io.setDeltaTime(1f / 60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
                StudioInteractionRegression.compactDock();
                StudioWorkspaceRegression.nativeFrame(c);
                var panel = new ClipInspector();
                for (var d : clips) {
                    if (!EffectClips.SPANS.contains(EffectClips.type(d))) continue;
                    ImGui.newFrame();
                    ImGui.begin("clip-inspector");
                    panel.render(c, d, 4, () -> {});
                    ImGui.end();
                    ImGui.render();
                }
                // Exercise the real right-click hit test: the stored insertion beat must be the
                // mouse position, not the transport position.
                var target = chart();
                var bundled = clip(target, "TITLE", 2);
                p(bundled).addProperty("fadeOut", 100);
                key(bundled, "title", 1.75, "\"changed\"", "step");
                key(bundled, "subtitle", 1.75, "\"merged\"", "step");
                EffectClips.save(target, true, List.of(bundled), new EffectEditorLayout());
                var hitView =
                        new EffectEditorImGuiView(
                                target, () -> {}, () -> {}, () -> {}, () -> {}, x -> {}, x -> {},
                                x -> {}, x -> {}, true);
                Runnable frame =
                        () -> {
                            ImGui.newFrame();
                            hitView.render(null);
                            ImGui.render();
                        };
                frame.run();
                frame.run();
                frame.run();
                float left = field(hitView, "timelineBoundsLeft").floatValue(),
                        top = field(hitView, "timelineBoundsTop").floatValue(),
                        right = field(hitView, "timelineBoundsRight").floatValue();
                float axis = left + Math.min(240f, Math.max(96f, (right - left) * .26f));
                float clickX = axis + (right - axis) * 3.25f / 20f;
                io.setMousePos(clickX, top + 34 + 21 + 17);
                frame.run();
                io.setMouseDown(1, true);
                frame.run();
                io.setMouseDown(1, false);
                frame.run();
                check(
                        field(hitView, "contextKeyEvent").intValue() == 0
                                && Math.abs(field(hitView, "contextKeyBeat").doubleValue() - 3.25)
                                        < .03,
                        "right-click didn't use the hit clip and mouse beat");
                check(hitView.playheadBeat() == 0, "right click moved the playhead");
                io.setMousePos(5, 5);
                io.setMouseDown(0, true);
                frame.run();
                io.setMouseDown(0, false);
                frame.run();
                float keyX = axis + (right - axis) * 3.75f / 20f;
                io.setMousePos(keyX, top + 34 + 21 + 17 + 6);
                frame.run();
                io.setMouseDown(0, true);
                frame.run();
                io.setMouseDown(0, false);
                frame.run();
                var sf = EffectEditorImGuiView.class.getDeclaredField("selectedIndices");
                sf.setAccessible(true);
                check(
                        ((Set<?>) sf.get(hitView)).isEmpty(),
                        "clicking a diamond also selected its parent");
                var inspectorField = EffectEditorImGuiView.class.getDeclaredField("clipInspector");
                inspectorField.setAccessible(true);
                var ins = (ClipInspector) inspectorField.get(hitView);
                check(ins.at() == 1.75, "wrong diamond got focus");
                io.setMouseDown(0, true);
                frame.run();
                io.setMousePos(axis + (right - axis) * 3.25f / 20, top + 34 + 21 + 17 + 6);
                frame.run();
                io.setMouseDown(0, false);
                frame.run();
                check(ins.at() == 1.25, "dragged frame not snapped to target");
                hitView.saveToChart();
                var saved = EffectClips.read(target, true).getFirst().getAsJsonArray("frames");
                check(
                        saved.size() == 2
                                && saved.asList().stream()
                                        .allMatch(
                                                v ->
                                                        v.getAsJsonObject().get("at").getAsDouble()
                                                                == 1.25),
                        "drag separated channels of one keyframe");
                hitView.dispose();
                for (int width : new int[] {1280, 920}) {
                    io.setDisplaySize(width, width * 9 / 16);
                    List<float[]> first = null;
                    for (boolean second : List.of(false, true)) {
                        var view =
                                new EffectEditorImGuiView(
                                        c, () -> {}, () -> {}, () -> {}, () -> {}, x -> {}, x -> {},
                                        x -> {}, x -> {}, second);
                        for (int i = 0; i < 3; i++) {
                            ImGui.newFrame();
                            view.render(null);
                            ImGui.render();
                        }
                        List<float[]> geometry = new ArrayList<>();
                        ImGui.newFrame();
                        view.render(null);
                        for (String name :
                                List.of(
                                        "特效库##effect-library",
                                        "特效参数设置##effect-inspector",
                                        "特效时间轴##effect-timeline")) {
                            ImGui.begin(name);
                            geometry.add(
                                    new float[] {
                                        ImGui.getWindowPosX(),
                                        ImGui.getWindowPosY(),
                                        ImGui.getWindowSizeX(),
                                        ImGui.getWindowSizeY()
                                    });
                            ImGui.end();
                        }
                        ImGui.render();
                        view.dispose();
                        if (!second) first = geometry;
                        else {
                            for (int j = 0; j < 3; j++)
                                check(
                                        Arrays.equals(first.get(j), geometry.get(j)),
                                        "1.0/2.0 dock mismatch at " + width);
                            check(
                                    geometry.get(1)[0] > geometry.get(0)[0] + geometry.get(0)[2]
                                            && geometry.get(2)[1] > geometry.get(1)[1],
                                    "missing central viewport or lower timeline");
                        }
                    }
                }
                StudioInteractionRegression.run();
            } finally {
                ImGui.destroyContext();
            }
        }
        ClipStyleCapture.ifRequested();
        MakerHotPathRegression.run();
        System.out.println(
                "2.0 partitions, compatible stream, malformed sidecar fallback, timed effects,"
                        + " curves, hiding and native ImGui frames passed");
    }
}
