package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PersistentEffectStateFold;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterSchema;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class JudgeFrameColorRegression {
    public static void main(String[] args) throws Exception {
        verifyEventFormat();
        verifySceneFormat();
        verifyTimeline();
        System.out.println("JudgeFrameColorRegression passed");
    }

    private static void verifyEventFormat() {
        require(EffectParameterSchema.getInstance().find("JUDGE_FRAME_COLOR").fields().getFirst().defaultJson().equals("\"border\""), "new event must use the default frame");
        JsonObject event = JsonParser.parseString("""
                {"effectType":"JUDGE_FRAME_COLOR","beat":8,"properties":{"color":"Night_Gold"}}
                """).getAsJsonObject();
        var exported = Rhythmc3EffectCodec.exportEffect(Rhythmc3EffectCodec.importEffect(event));
        require(exported.get("effectType").getAsString().equals("JUDGE_FRAME_COLOR") && exported.get("beat").getAsInt() == 8,
                "official event type and beat must round-trip");
        require(exported.getAsJsonObject("properties").get("color").getAsString().equals("night_gold"), "named color was lost during conversion");
        event.getAsJsonObject("properties").addProperty("color", "RED");
        require(Rhythmc3EffectCodec.exportEffect(event).getAsJsonObject("properties").get("color").getAsString().equals("red"), "legacy case not migrated");
        event.getAsJsonObject("properties").remove("color");
        require(Rhythmc3EffectCodec.exportEffect(event).getAsJsonObject("properties").get("color").getAsString().equals("border"), "missing color did not default to border");
        event.getAsJsonObject("properties").addProperty("color", "minecraft:red_concrete");
        try {
            Rhythmc3EffectCodec.exportEffect(event);
            throw new AssertionError("color names must not accept block IDs");
        } catch (IllegalArgumentException expected) {
            // The block ID belongs to the RMA palette, never to the event.
        }
    }

    private static void verifySceneFormat() throws IOException {
        Path directory = Files.createTempDirectory("judge-frame");
        Path source = directory.resolve("scene.rma");
        Path alternate = directory.resolve("compat.rma");
        try {
            var size = new SceneManifest.Size(2, 1, 1);
            var structure = new SceneStructure(size, List.of("minecraft:stone", "minecraft:cyan_concrete"), new int[]{0, 1});
            var colors = new SceneManifest.Colors("minecraft:cyan_concrete", Map.of("night_gold", "minecraft:gold_block"),
                    List.of(new SceneManifest.FrameBlock(1, 0, 0)));
            String now = Instant.now().toString();
            var manifest = new SceneManifest("rma", 2, SceneManifest.newId(), 1, "Frame Test", "minecraft:map", false,
                    size, new SceneManifest.Anchor(0, 0, 0), SceneManifest.Stage.defaults(), colors, "", now, now);
            ScenePackageStorage.saveAtomic(source, manifest, structure.write(), null, null);
            require(ScenePackageStorage.read(source).manifest().colors().equals(colors), "partial palette and array positions did not round-trip");
            rewriteColors(source, alternate, json -> json.add("frameBlocks", JsonParser.parseString("[{\"x\":1,\"y\":0,\"z\":0}]")));
            require(ScenePackageStorage.read(alternate).manifest().colors().equals(colors), "object coordinates were not accepted");
            rewriteColors(source, alternate, json -> json.remove("frameBlocks"));
            var oldColors = ScenePackageStorage.read(alternate).manifest().colors();
            require(oldColors.frameBlocks().isEmpty() && structure.captureFrameBlocks(oldColors).equals(colors), "legacy coordinates must be recovered from source border blocks only");
            rewriteColors(source, alternate, json -> json.add("frameBlocks", JsonParser.parseString("[[4294967297,0,0]]")));
            try {
                ScenePackageStorage.read(alternate);
                throw new AssertionError("out-of-range coordinates must not wrap to valid positions");
            } catch (IOException expected) {
                // Invalid RMA.
            }
            require(colors.resolve("red").equals("minecraft:red_concrete"), "unspecified dye did not fall back to concrete");
            require(colors.resolve("missing").equals(colors.border()), "unknown name did not restore the scene border");
            var second = new SceneManifest.Colors("minecraft:stone", Map.of("night_gold", "minecraft:glowstone"), List.of());
            require(!colors.resolve("night_gold").equals(second.resolve("night_gold")), "same color name must be resolved against the new scene");
            require(second.resolve("border").equals("minecraft:stone"), "border must follow the new scene");
        } finally {
            Files.deleteIfExists(source);
            Files.deleteIfExists(alternate);
            Files.deleteIfExists(directory);
        }
    }

    private static void rewriteColors(Path source, Path target, java.util.function.Consumer<JsonObject> edit) throws IOException {
        try (var in = new ZipInputStream(Files.newInputStream(source)); var out = new ZipOutputStream(Files.newOutputStream(target))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                byte[] data = in.readAllBytes();
                if (entry.getName().equals("arena.json")) {
                    var json = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
                    edit.accept(json.getAsJsonObject("colors"));
                    data = json.toString().getBytes(StandardCharsets.UTF_8);
                }
                out.write(data);
                out.closeEntry();
            }
        }
    }

    private static void verifyTimeline() {
        var kinds = List.of("JUDGE_FRAME_COLOR", "ARENA", "JUDGE_FRAME_COLOR");
        var times = List.of(4.0, 4.0, 4.0);
        require(PersistentEffectStateFold.latestEventIndexes(kinds, times, 4.0).equals(List.of(1, 2)), "last stored color must win at the same beat");
        require(PersistentEffectStateFold.latestEventIndexes(kinds, times, Math.nextDown(4.0)).isEmpty(), "rewind before the first event must restore the default");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
