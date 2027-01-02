package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ChartCompiler;
import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ExportOptions;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackPoints;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.CaptionFrames;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.GlowColors;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import net.minecraft.text.Text;

public final class FirstPlaybackRegression {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static void near(double value, double expected) {
        check(Math.abs(value - expected) < 1e-7, value + " != " + expected);
    }

    public static void main(String[] args) throws Exception {
        speed();
        colors();
        captions();
        System.out.println("FirstPlaybackRegression passed");
    }

    private static ChartManifest.NumEvent point(double start, double end, double a, double b) {
        var e = new ChartManifest.NumEvent(start, end, a, b, 0);
        e.pointDivision = 4;
        return e;
    }

    private static void speed() {
        var gson = new Gson();
        for (String flag : List.of("", ",\"unitSpeedInGaps\":false", ",\"unitSpeedInGaps\":true")) {
            for (double v : new double[]{0, 1, .75, -1.25}) {
                var t = gson.fromJson("{\"id\":3" + flag + "}", ChartManifest.Track.class);
                var c = new ChartManifest();
                c.bpm = 100;
                c.tracks = List.of(t);
                t.speedEvents.add(point(0, 0, v, v));
                String before = gson.toJson(t);
                var score = new PlaybackScore(c, 1);
                for (double b : new double[]{1, 64, 94, 1}) near(score.travel(3, b, b + 1), 12 * v);
                near(TrackPoints.sample(new TrackPoints(t, 4).row(TrackEventChannel.SPEED), 64), v);
                check(before.equals(gson.toJson(t)), "opening a point lane mutated the source");
                t.speedEvents = List.of(point(0, 2, 1, 2), point(2, 2, v, v));
                t.speedEvents.getLast().pointJump = true;
                c.bpms.add(new ChartManifest.BpmEvent(0, 100));
                c.bpms.add(new ChartManifest.BpmEvent(3, 200));
                var changed = new PlaybackScore(c, 1);
                near(changed.travel(3, 0, 2), 36);
                near(changed.travel(3, 2, 5), 24 * v);
                near(changed.travel(3, 5, 2), -24 * v);
            }
        }
        var raw = new ChartManifest.Track(2);
        raw.speedEvents.add(new ChartManifest.NumEvent(0, 2, 1, 1, 0));
        raw.speedEvents.add(new ChartManifest.NumEvent(1, 3, 2, 2, 0));
        raw.speedEvents.add(new ChartManifest.NumEvent(5, 5, 1, 1, 0));
        var legacy = TrackPlayback.prepare(raw, null);
        near(legacy.distanceAt(1.5), 2.5);
        near(legacy.distanceAt(4), 6);
        near(legacy.distanceAt(10), 6);
        raw.speedEvents = List.of(point(0, 2, 1, 1), point(4, 4, 1, 1));
        near(TrackPlayback.prepare(raw, null).distanceAt(6), 2);
        raw.speedEvents = List.of(point(0, 0, 1, 2));
        near(TrackPlayback.prepare(raw, null).distanceAt(6), 0);
    }

    private static void colors() throws Exception {
        var c = new ChartManifest();
        String[] labels = "黑 蓝 绿 青 红 紫 橙 浅灰 灰 亮蓝 亮绿 粉 黄 白".split(" ");
        String[] codes = ("BLACK DARK_BLUE DARK_GREEN DARK_AQUA DARK_RED DARK_PURPLE GOLD GRAY "
                + "DARK_GRAY BLUE GREEN LIGHT_PURPLE YELLOW WHITE").split(" ");
        for (int i = 0; i < codes.length; i++) {
            c.initialGlowColor = labels[i];
            var meta = new JsonObject();
            Rhythmc3InitialState.write(meta, c);
            check(meta.getAsJsonObject("initialState").get("glowColor").getAsString().equals(codes[i]), labels[i]);
            check(codes[i].equals(GlowColors.code(codes[i].toLowerCase(java.util.Locale.ROOT))), codes[i]);
            var copy = new ChartManifest();
            Rhythmc3InitialState.read(meta, copy);
            check(labels[i].equals(copy.initialGlowColor), labels[i]);
        }
        check("DARK_GRAY".equals(GlowColors.code(" 深灰 ")), "alias");
        var runtime = JsonParser.parseString("""
                {"meta":{"charters":["test"],"level":1,"offset":740,"uid":0,"initialArena":"",
                 "bpms":[{"beat":0,"bpm":100}],"initialState":{"glowColor":"DARK_AQUA"}},
                 "tracks":[],"i18n":{},"effects":[
                 {"effectType":"GLOW_COLOR","beat":0,"properties":{"color":"DARK_AQUA"}},
                 {"effectType":"GLOW_COLOR","beat":2,"properties":{"color":"WHITE"}},
                 {"effectType":"GLOW_COLOR","beat":2,"properties":{"color":"GOLD"}},
                 {"effectType":"GLOW_COLOR","beat":2,"properties":{"color":"WHITE"}}]}
                """).getAsJsonObject();
        c.tracks.add(new ChartManifest.Track(0));
        runtime.getAsJsonArray("tracks").add(Rhythmc3Exporter.trackJson(c, c.tracks.getFirst(), 12));
        for (var tier : ExportOptions.Tier.values()) {
            var result = ChartCompiler.compile(runtime, 12, 10, ExportOptions.of(tier));
            var effects = JsonParser.parseString(result.json()).getAsJsonObject().getAsJsonArray("effects");
            check(effects.size() == 3 && effects.get(0).getAsJsonObject().get("beat").getAsDouble() == 2,
                    "opening color or first reset lost: " + effects);
            for (int i = 0; i < 3; i++)
                check(effects.get(i).getAsJsonObject().getAsJsonObject("properties").get("color").getAsString()
                        .equals(i == 1 ? "GOLD" : "WHITE"), "same-beat order");
        }
        runtime.getAsJsonArray("effects").remove(0);
        var reset = ChartCompiler.compile(runtime, 12, 10, ExportOptions.defaults());
        check(JsonParser.parseString(reset.json()).getAsJsonObject().getAsJsonArray("effects").size() == 3,
                "first WHITE after a non-white opening");
    }

    private static void captions() {
        Text vanilla = Text.literal("plain");
        Text previous = null;
        for (int i = 0; i < 4096; i++) {
            String id = "sample" + i;
            Text current = CaptionFrames.stamp(vanilla, CaptionFrames.begin(17, id));
            check(CaptionFrames.current(17, current) && id.equals(CaptionFrames.stageId(17)), "new caption blocked");
            check(CaptionFrames.current(current) && CaptionFrames.current(vanilla), "live snapshot blocked");
            check(previous == null || !CaptionFrames.current(previous), "old snapshot submitted after reuse");
            check(previous == null || !CaptionFrames.current(17, previous), "cached glyph reused");
            check(CaptionFrames.current(17, vanilla) && current.getString().equals(vanilla.getString()), "unrelated text");
            if (i % 2 == 0) {
                CaptionFrames.end(17);
                check(!CaptionFrames.current(17, current) && CaptionFrames.stageId(17) == null, "idle caption");
                check(!CaptionFrames.current(current), "release between extraction and submission");
            }
            previous = current;
        }
        CaptionFrames.clear();
        check(!CaptionFrames.current(17, previous), "session cleanup");
        check(!CaptionFrames.current(previous), "pending snapshot after stop");
        check(!CaptionFrames.current(CaptionFrames.stamp(vanilla, "rhythmc:caption/invalid/1")), "invalid snapshot");
    }
}
