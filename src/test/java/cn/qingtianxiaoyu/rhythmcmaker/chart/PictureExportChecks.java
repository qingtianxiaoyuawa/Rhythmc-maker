package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ExportOptions;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;

/** Exercise real RMCC and authoring sidecars together in the existing client test JVM. */
public final class PictureExportChecks {
    private PictureExportChecks() {}
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    public static void verify(ChartManifest source, JsonObject picture) throws Exception {
        var chart = ChartStorage.copy(source);
        chart.id = "picture"; chart.title = "自定义画面"; chart.difficulty = "ED";
        chart.audioFile = "audio.wav"; chart.durationSeconds = 16;
        var n = new ChartManifest.Note(); n.beat = 1; n.id = "sample"; n.y = 66; chart.notes.add(n);
        if (chart.tracks.isEmpty()) chart.tracks.add(new ChartManifest.Track(0));
        var track = chart.tracks.getFirst();
        track.xTransformEvents.add(new ChartManifest.NumEvent(1,3,-.25,.25,0));
        var edited = picture.deepCopy();
        TextCompound.info(edited).addProperty("follow",track.id);
        var layout = new EffectEditorLayout();
        var row = new EffectEditorLayout.Track("art","TEXT_DISPLAY");
        row.picture = true; layout.tracks.add(row);
        layout.positions.add(new EffectEditorLayout.Position(row.id, 1, 4));
        EffectClips.save(chart,true,List.of(edited),layout);
        String unchanged = MakerRmcd.encode(chart,false);
        Path root = Files.createTempDirectory(Path.of("."),"drawing-");
        try {
            for (var tier : ExportOptions.Tier.values()) {
                Path song = Files.createDirectory(root.resolve(tier.name()));
                var result = Rhythmc3Exporter.writePackage(song,chart,"",List.of(),ExportOptions.of(tier));
                check(result.tier()==tier,"chart compiler fallback " + tier);
                var json = JsonParser.parseString(result.json()).getAsJsonObject();
                var events = json.getAsJsonArray("effects");
                var create = new HashSet<String>();
                var remove = new HashSet<String>();
                var planes = new HashSet<String>();
                var backgrounds = new HashSet<String>();
                int motions=0;
                for (var item : events) {
                    JsonObject effect = item.getAsJsonObject();
                    String type = effect.get("effectType").getAsString();
                    check(type.startsWith("TEXT_DISPLAY") && !type.contains("SYNC_TRACK"),"nonportable event "+effect);
                    var p = effect.getAsJsonObject("properties");
                    String id = p.get("id").getAsString();
                    check(CanvasPicture.part(id),"invalid exported identifier "+id);
                    if ("TEXT_DISPLAY_REMOVE".equals(type)) remove.add(id);
                    else if ("TEXT_DISPLAY".equals(type)) {
                        create.add(id);
                        if ("&r\n&r".equals(p.get("text").getAsString())) {
                            planes.add(id);
                        }
                    } else {
                        String subtype = p.get("type").getAsString();
                        check(create.contains(id), "style before creation");
                        if ("LINEAR_TRANSFORMATION".equals(subtype)) motions++;
                        if ("BACKGROUND_COLOR".equals(subtype)) {
                            check((p.getAsJsonArray("color").get(3).getAsInt()>0)==planes.contains(id),
                                    "wrong initial background");
                            backgrounds.add(id);
                        }
                        check(Set.of("TEXT","SHADOW","BACKGROUND_COLOR","OPACITY","LINEAR_TRANSFORMATION","GLOWING")
                                .contains(subtype),"unsupported Reborn subtype "+subtype);
                    }
                }
                check(!planes.isEmpty() && motions>0 && create.equals(remove) && create.equals(backgrounds)
                                && create.size()==CanvasPicture.count(picture),
                        "visual primitives or removal missing "+tier+" "+create.size()+" / "+remove.size()+" / "+planes);
                check(!result.json().contains("\"canvas\"") && !result.json().contains("\"compound\""), "editor data in RMCC");
                Files.write(song.resolve(chart.audioFile),new byte[]{0});
                var files = Rhythmc3Files.discover(song);
                var back = ChartStorage.prepareRhythmc3(files,16,4);
                var clips = EffectClips.read(back,true);
                check(clips.size()==1 && CanvasPicture.items(clips.getFirst()).equals(CanvasPicture.items(edited))
                        && EffectClips.read(back,false).isEmpty(),"lost authoring "+tier);
                check(back.effectEditorLayout.second.tracks.getFirst().drawing(),"lost sealed track "+tier);
                check(PictureTrack.binding(clips.getFirst())==track.id,"lost follow "+tier);
                check(MakerRmcd.encode(chart,false).equals(unchanged),"export changed source");
                // Load the same runtime stream without Maker's project. Also
                // verify Zstandard recognition and truncated-frame refusal.
                var bare = new Rhythmc3Files(files.difficulty(), files.manifest(), null, files.audio(), files.scenes());
                byte[] raw = Files.readAllBytes(files.difficulty());
                byte[] compressed = com.github.luben.zstd.Zstd.compress(raw);
                Files.write(files.difficulty(),compressed);
                var packed = ChartStorage.prepareRhythmc3(bare,16,4);
                check(packed.effects.size()==events.size(),"Zstandard event count");
                Files.write(files.difficulty(),Arrays.copyOf(compressed,compressed.length/2));
                try {
                    ChartStorage.prepareRhythmc3(bare,16,4);
                    throw new AssertionError("truncated Zstandard accepted");
                } catch (java.io.IOException expected) { /* reject before creating a local project */ }
                System.out.println("Picture export "+tier+" OK: "+create.size()+" displays, "+events.size()+" events");
            }
        } finally { ChartStorage.deleteTree(root); }
    }
}
