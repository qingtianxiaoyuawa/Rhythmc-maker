package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;

import com.google.gson.*;

import java.nio.file.*;
import java.util.*;

final class SharedTargetRegression {
    static List<JsonObject> at(ChartManifest c, double beat) {
        return c.effects.stream().filter(e -> e.get("beat").getAsDouble() == beat).toList();
    }

    static JsonObject span(ChartManifest c, String type, double a, double b) {
        var d = clip(c, type, a);
        d.addProperty("span", b - a);
        return d;
    }

    static void save(ChartManifest c, JsonObject... ds) {
        EffectClips.save(c, true, List.of(ds), new EffectEditorLayout());
    }

    static void fails(Runnable fn, String clue) {
        try {
            fn.run();
            throw new AssertionError("missing warning: " + clue);
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage().contains(clue), ex.getMessage());
        }
    }

    static JsonObject hide(ChartManifest c, String row, double at, String types, String tracks) {
        var d = clip(c, "HIDE_NOTES", at);
        d.addProperty("hideLane", row);
        p(d).add("noteTypes", JsonParser.parseString(types));
        p(d).add("tracks", JsonParser.parseString(tracks));
        return d;
    }

    static void probe() throws Exception {
        for (String t :
                List.of("WEATHER", "TIME", "GLOW_COLOR", "JUDGE_FRAME_COLOR", "ARENA", "TITLE")) {
            var model = new EffectTrackLayoutModel(null, true);
            try {
                model.addEvent(t, 1, 4, null);
                throw new AssertionError("unexpected automatic unique track");
            } catch (IllegalStateException expected) {
            }
            var row = model.addTrack(t);
            check(
                    model.addTrack(t) == row
                            && !model.canCopyTrack(row.id)
                            && !model.canAddTrack(t),
                    "duplicate singleton " + t);
            model.addEvent(t, 1, 4, row.id);
            model.restoreEvent(t, 1, 4, "retired");
            check(
                    model.tracks().size() == 1
                            && !model.canPlaceNew(t, 1)
                            && model.position(1).trackId.equals(row.id),
                    "implicit split " + t);
            var one = new EffectTrackLayoutModel(null);
            one.addEvent(t, 1, 4, null);
            one.addEvent(t, 1, 4, null);
            check(
                    one.tracks().size() == 2 && one.canCopyTrack(one.position(0).trackId),
                    "1.0 singleton restriction leaked");
            var recovered = new EffectTrackLayoutModel(null, true);
            recovered.restore(one.snapshot());
            check(
                    recovered.tracks().size() == 1 && recovered.snapshot().positions.size() == 2,
                    "legacy rows lost");
        }
        var c = chart();
        var a = span(c, "EFFECT", 1, 9);
        var b = span(c, "EFFECT", 2, 5);
        a.addProperty("clearEnd", true);
        p(b).addProperty("amplifier", 3);
        key(a, "amplifier", 2, "1", "step");
        save(c, b, a);
        var restore = at(c, 5);
        check(
                restore.size() == 2
                        && EffectClips.type(restore.getFirst()).equals("CLEAR_EFFECT")
                        && p(restore.getLast()).get("amplifier").getAsInt() == 1,
                "weaker surviving level not reapplied");
        check(at(c, 9).size() == 1, "potion final release");
        var touching = b.deepCopy();
        touching.addProperty("beat", 9);
        p(touching).addProperty("amplifier", 1);
        save(c, touching, a);
        check(
                at(c, 9).stream().noneMatch(e -> EffectClips.type(e).equals("CLEAR_EFFECT")),
                "touching head was cleared");
        var other = a.deepCopy();
        p(other).addProperty("effectId", 2);
        save(c, b, a, other);
        check(at(c, 9).size() == 2, "distinct potions were fused");
        var title = span(c, "TITLE", 1, 8);
        p(title).addProperty("title", "A");
        key(title, "title", 3, "\"A2\"", "step");
        var title2 = span(c, "TITLE", 3, 6);
        p(title2).addProperty("title", "B");
        save(c, title2, title);
        check(at(c, 4).isEmpty(), "covered title key stole the display");
        check(
                p(at(c, 6).getFirst()).get("title").getAsString().equals("A2"),
                "older title failed to resume its latest text");
        check(
                p(at(c, 6).getFirst()).get("fadeIn").getAsInt() == 0,
                "resumed title restarted fade-in");
        var time = span(c, "TIME", 1, 9);
        key(time, "time", 5, "2000", "linear");
        var clock = span(c, "TIME", 3, 4);
        p(clock).addProperty("time", 12000);
        save(c, time, clock);
        check(
                c.effects.stream().noneMatch(e -> e.get("beat").getAsDouble() > 3),
                "old clock retook the time after hand-over");
        var text = span(c, "TEXT_DISPLAY", 1, 9);
        key(text, "track", 1, "2", "step");
        key(text, "track", 3, "4", "step");
        save(c, text);
        check(
                at(c, 4).stream()
                        .map(EffectClips::type)
                        .toList()
                        .equals(List.of("TEXT_DISPLAY_DESYNC_TRACK", "TEXT_DISPLAY_SYNC_TRACK")),
                "old follow binding still active");
        check(
                at(c, 9).stream()
                        .map(EffectClips::type)
                        .toList()
                        .equals(List.of("TEXT_DISPLAY_DESYNC_TRACK", "TEXT_DISPLAY_REMOVE")),
                "follow outlived display");
        var copy = EffectClips.copy(text, c, List.of(text));
        save(c, text, copy);
        check(
                c.effects.stream()
                                .filter(e -> EffectClips.type(e).equals("TEXT_DISPLAY_REMOVE"))
                                .map(e -> p(e).get("id").getAsString())
                                .distinct()
                                .count()
                        == 2,
                "text object isolation");
        var holo = span(c, "HOLOGRAM", 1, 9);
        var holo2 = EffectClips.copy(holo, c, List.of(holo));
        holo2.addProperty("span", 3);
        save(c, holo, holo2);
        check(
                !p(at(c, 4).getFirst()).get("id").equals(p(at(c, 9).getFirst()).get("id")),
                "holograms share a deletion ID");
        var h1 = hide(c, "one", 1, "[\"TAP\"]", "[2]");
        var h2 = hide(c, "two", 2, "[\"TAP\"]", "[3]");
        var r1 = hide(c, "one", 4, "[]", "[]");
        var r2 = hide(c, "two", 7, "[]", "[]");
        save(c, h1, h2, r1, r2);
        check(
                p(at(c, 2).getFirst()).get("tracks").toString().equals("[2,3]"),
                "union of hide rows");
        check(
                p(at(c, 4).getFirst()).get("tracks").toString().equals("[3]"),
                "one reset cleared another row");
        check(
                p(at(c, 7).getFirst()).getAsJsonArray("noteTypes").isEmpty(),
                "last reset didn't show all");
        var bad = hide(c, "two", 2, "[\"HOLD\"]", "[3]");
        var old = c.effects;
        fails(() -> save(c, h1, bad), "并集");
        check(old == c.effects, "failed save mutated official events");
        var wild = hide(c, "two", 2, "[\"TAP\"]", "[]");
        save(c, h1, wild);
        check(p(at(c, 2).getFirst()).getAsJsonArray("tracks").isEmpty(), "wildcard union");
        var multi = chart();
        save(multi, a, b, title, title2, time, clock, text, holo, h1, h2, r1, r2);
        Path file = Files.createTempFile("maker-shared-", ".json");
        try {
            EditorTrackLayoutFile.write(
                    file, EditorTrackLayout.of(multi), multi.effectEditorLayout);
            var imported = chart();
            for (var e : multi.effects)
                imported.effects.add(
                        Rhythmc3EffectCodec.importEffect(Rhythmc3EffectCodec.exportEffect(e)));
            EditorTrackLayoutFile.restoreEffects(file, imported);
            check(
                    EffectClips.read(imported, true).size() == 12
                            && EffectClips.read(imported, false).isEmpty(),
                    "joint sidecar failed round-trip");
            p(imported.effects.getFirst()).addProperty("amplifier", 99);
            EditorTrackLayoutFile.restoreEffects(file, imported);
            check(
                    EffectClips.read(imported, true).size() == 10
                            && !EffectClips.read(imported, false).isEmpty(),
                    "modified potion damaged other independent bundles");
        } finally {
            Files.deleteIfExists(file);
        }
        var legacy = chart();
        legacy.effects.add(EffectClips.compile(legacy, b).getFirst());
        fails(() -> save(legacy, a), "1.0");
        var hideLegacy = chart();
        hideLegacy.effects.add(EffectClips.compile(hideLegacy, r1).getFirst());
        fails(() -> save(hideLegacy, h2), "1.0");
        for (String t : List.of("WEATHER", "ARENA", "GLOW_COLOR", "JUDGE_FRAME_COLOR")) {
            var state = chart();
            var x = clip(state, t, 2);
            var y = x.deepCopy();
            String prop = p(y).keySet().iterator().next();
            p(y).addProperty(prop, "changed");
            fails(() -> save(state, x, y), "同一拍");
        }
        var upgraded = chart();
        upgraded.effectEditorLayout = new EffectEditorLayout();
        upgraded.effectEditorLayout.groups = new ArrayList<>();
        upgraded.effectEditorLayout.second = new EffectEditorLayout();
        for (var d : List.of(a, b)) {
            var parts = EffectClips.compile(upgraded, d);
            upgraded.effectEditorLayout.groups.add(
                    new EffectClips.Group(
                            upgraded.effects.size(),
                            d,
                            parts.stream().map(Rhythmc3EffectCodec::exportEffect).toList()));
            upgraded.effects.addAll(parts);
        }
        EffectClips.upgradeSharedTargets(upgraded);
        check(
                upgraded.effectEditorLayout.groups.stream().allMatch(g -> g.bundle() != null)
                        && EffectClips.read(upgraded, true).size() == 2,
                "existing 2.0 overlap not upgraded");
        var oldHide = chart();
        oldHide.effectEditorLayout = new EffectEditorLayout();
        oldHide.effectEditorLayout.groups = new ArrayList<>();
        var savedRows = new EffectEditorLayout();
        oldHide.effectEditorLayout.second = savedRows;
        for (var source : List.of(h1, h2, r1, r2)) {
            var d = source.deepCopy();
            String row = d.remove("hideLane").getAsString();
            savedRows.positions.add(
                    new EffectEditorLayout.Position(row, d.get("beat").getAsDouble(), 4));
            var parts = EffectClips.compile(oldHide, d);
            oldHide.effectEditorLayout.groups.add(
                    new EffectClips.Group(
                            oldHide.effects.size(),
                            d,
                            parts.stream().map(Rhythmc3EffectCodec::exportEffect).toList()));
            oldHide.effects.addAll(parts);
        }
        EffectClips.upgradeSharedTargets(oldHide);
        check(
                p(at(oldHide, 4).getFirst()).get("tracks").toString().equals("[3]"),
                "existing hide rows failed to upgrade");
        var pulses = chart();
        save(
                pulses,
                clip(pulses, "MESSAGE", 1),
                clip(pulses, "MESSAGE", 1),
                clip(pulses, "FIREWORK", 1),
                clip(pulses, "FIREWORK", 1));
        check(pulses.effects.size() == 4, "intentional pulses deduplicated");
    }
}
