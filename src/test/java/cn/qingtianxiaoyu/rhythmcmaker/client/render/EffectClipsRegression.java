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
        var c = chart();
        var legacy = clip(c, "FIREWORK", 2);
        c.effects.add(legacy);
        c.effects.add(legacy.deepCopy());
        var holo = clip(c, "HOLOGRAM", 1);
        var clone = EffectClips.copy(holo, c, List.of(holo));
        check(!p(holo).get("id").equals(p(clone).get("id")), "copy id");
        var title = clip(c, "TITLE", 2);
        var e = EffectClips.compile(c, title).getFirst();
        check(
                p(e).get("stay").getAsInt()
                                + p(e).get("fadeIn").getAsInt()
                                + p(e).get("fadeOut").getAsInt()
                        == 1500,
                "BPM change");
        var potion = clip(c, "EFFECT", 2);
        check(EffectClips.compile(c, potion).size() == 1, "natural end");
        potion.addProperty("clearEnd", true);
        check(
                p(EffectClips.compile(c, potion).getLast()).getAsJsonArray("effects").size() == 1,
                "targeted clear");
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
                var panel = new ClipInspector();
                for (var d : clips) {
                    if (!EffectClips.SPANS.contains(EffectClips.type(d))) continue;
                    ImGui.newFrame();
                    ImGui.begin("clip-inspector");
                    panel.render(c, d, 4, () -> {});
                    ImGui.end();
                    ImGui.render();
                }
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
            } finally {
                ImGui.destroyContext();
            }
        }
        System.out.println(
                "2.0 partitions, compatible stream, malformed sidecar fallback, timed effects,"
                    + " curves, hiding and native ImGui frames passed");
    }
}
