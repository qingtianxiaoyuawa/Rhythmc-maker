package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;

import com.google.gson.*;

import java.util.*;

final class ClipCapabilitiesRegression {
    static void probe() {
        var c = chart();
        var potion = clip(c, "EFFECT", 2);
        var panel = new ClipInspector();
        Runnable noChange =
                () -> {
                    throw new AssertionError("unexpected undo");
                };
        check(
                !panel.create(potion, 3, noChange)
                        && !panel.insert(potion, "amplifier", 3, noChange),
                "potion authoring exposed a key");
        key(potion, "amplifier", 1, "3", "step");
        check(
                !ClipInspector.move(
                                potion,
                                potion.getAsJsonArray("frames").get(0).getAsJsonObject(),
                                3.25)
                        && p(EffectClips.compile(c, potion).getLast()).get("amplifier").getAsInt()
                                == 3,
                "old potion key lost or remains editable");
        var layout = new EffectTrackLayoutModel(null, true);
        layout.addTrack("HIDE_NOTES");
        check(
                !layout.canAddTrack("HIDE_NOTES")
                        && !layout.canCopyTrack(layout.tracks().getFirst().id),
                "hide row not unique");
        var h1 = SharedTargetRegression.hide(c, "a", 1, "[\"TAP\"]", "[2]");
        var h2 = SharedTargetRegression.hide(c, "b", 2, "[\"TAP\"]", "[3]");
        var reset = SharedTargetRegression.hide(c, "a", 3, "[]", "[]");
        SharedTargetRegression.save(c, h1, h2, reset);
        var before = c.effects.stream().map(JsonObject::deepCopy).toList();
        var editable = EffectClips.read(c, true, true);
        check(
                p(editable.getLast()).get("tracks").toString().equals("[3]"),
                "merged hide lane reset surviving track");
        for (var e : editable)
            layout.restoreEvent("HIDE_NOTES", e.get("beat").getAsDouble(), 4, null);
        EffectClips.save(c, true, editable, layout.snapshot());
        check(before.equals(c.effects), "unchanged save changed official hide stream");
        for (var name : List.of("position", "rotation", "scale", "targetOpacity"))
            check(EffectClipFrames.studioCurve("TEXT_DISPLAY", name), "missing studio channel");
        for (var name : List.of("color", "shadowed", "glowing", "track", "text"))
            check(!EffectClipFrames.studioCurve("TEXT_DISPLAY", name), "unsupported curve offered");
        check(
                !EffectClipFrames.studioCurve("TIME", "time")
                        && !EffectClipFrames.studioCurve("HOLOGRAM", "location"),
                "unsupported curve offered on world/hologram");
        var d = clip(c, "TEXT_DISPLAY", 0);
        d.addProperty("span", 5);
        key(d, "targetOpacity", 1, "0", "step");
        key(d, "text", 2, "\"歌词\"", "step");
        key(d, "targetOpacity", 3, "100", "step");
        var frames = d.getAsJsonArray("frames");
        var source = frames.get(0).getAsJsonObject();
        var next = ClipInspector.nextKey(d, source);
        check(
                next == frames.get(2).getAsJsonObject() && ClipInspector.nextKey(d, next) == null,
                "outgoing segment crossed channels");
        next.addProperty("curve", "studio:4");
        var parts = EffectClips.compile(c, d);
        check(
                parts.stream()
                        .anyMatch(
                                part ->
                                        part.get("beat").getAsDouble() == 2
                                                && p(part).has("targetOpacity")
                                                && p(part).get("targetOpacity").getAsInt() == 25),
                "quadratic outgoing curve evaluation");
        for (int id = 0; id < 34; id++) {
            next.addProperty("curve", "studio:" + id);
            EffectClips.compile(c, d);
            check(EffectClipFrames.officialEase(id, 1) == 1, "easing endpoint");
        }
    }
}
