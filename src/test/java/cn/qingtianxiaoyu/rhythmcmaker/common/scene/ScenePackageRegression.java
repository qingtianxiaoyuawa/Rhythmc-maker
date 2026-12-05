package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ScenePackageRegression {
    public static void main(String[] args) throws Exception {
        verifyTypeId();
        verifyMaximumSceneSize();
        verifyDefaultStage();
        verifySceneSettingSelection();
        verifyCapturedFramePalette();
        verifyEditorStageSurvivesStructureCrop();
        verifyOfficialPalette();
        verifyCropAndRoundTrip();
        verifyExactCaptureSize();
        verifyDefaultPlaceholderRoundTrip();
        verifyOpeningSceneContract();
        verifyEmptyStructureRejected();
        verifyCorruptHashRejected();
        verifyDuplicateDisplayNameAmbiguity();
        System.out.println("ScenePackageRegression passed");
    }

    private static void verifyTypeId() {
        String id = SceneManifest.newId();
        require(id.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}"), "generated scene ID is not TypeID");
    }

    private static void verifySceneSettingSelection() {
        SceneManifest.Stage current = SceneStageCoordinates.makerDefaults();
        SceneManifest.Stage spawn = SceneSettingSelection.spawnOnBlock(current, 612, 66, -7, 600, 65, 0);
        require(spawn.spawn().equals(new SceneManifest.Spawn(12, 2, -7, 180)),
                "spawn selection must use block center and top face relative to the scene anchor");
        require(spawn.judgeDistance() == current.judgeDistance(),
                "changing spawn must preserve the existing judge distance");
        SceneManifest.Stage judge = SceneSettingSelection.judgeAtZ(spawn, -9.5, 0);
        require(judge.judge().z() == -10.0 && judge.judgeDistance() == 3.0,
                "judge selection must snap only relative Z to the half-block grid");
        require(SceneSettingSelection.isValidStage(judge), "valid picked stage was rejected");
        require(!SceneSettingSelection.isValidStage(SceneSettingSelection.judgeAtZ(spawn, 5.5, 0)),
                "judge plane behind the spawn must be rejected");
    }

    private static void verifyCapturedFramePalette() {
        SceneManifest.Size size = new SceneManifest.Size(2, 1, 2);
        SceneStructure structure = new SceneStructure(size,
                List.of("minecraft:cyan_concrete", "minecraft:stone[waterlogged=false]", "minecraft:cyan_concrete[waterlogged=false]"),
                new int[]{0, 1, 2, 1});
        SceneManifest.Colors defaults = SceneManifest.Colors.defaults();
        var frames = new java.util.LinkedHashMap<>(defaults.frames());
        frames.put("red", "minecraft:cyan_concrete");
        SceneManifest.Colors selected = new SceneManifest.Colors("minecraft:stone", frames, List.of());
        SceneManifest.Colors captured = structure.captureFrameBlocks(selected);
        require(captured.frameBlocks().equals(List.of(new SceneManifest.FrameBlock(1, 0, 0),
                        new SceneManifest.FrameBlock(1, 0, 1))),
                "captured border positions must match the selected block ID and ignore state properties");
        require(captured.frames().equals(frames), "capturing border positions must preserve the 16-color palette");
    }

    private static void verifyMaximumSceneSize() throws Exception {
        String now = Instant.now().toString();
        SceneManifest maximum = new SceneManifest("rma", 2, SceneManifest.newId(), 1, "Maximum",
                "minecraft:grass_block", false, new SceneManifest.Size(256, 256, 256),
                new SceneManifest.Anchor(128, 128, 128), SceneManifest.Stage.defaults(),
                SceneManifest.Colors.defaults(), "0".repeat(64), now, now);
        maximum.validate();
        boolean rejected = false;
        try {
            new SceneManifest("rma", 2, SceneManifest.newId(), 1, "Too large",
                    "minecraft:grass_block", false, new SceneManifest.Size(257, 256, 256),
                    new SceneManifest.Anchor(0, 0, 0), SceneManifest.Stage.defaults(),
                    SceneManifest.Colors.defaults(), "0".repeat(64), now, now).validate();
        } catch (IOException expected) {
            rejected = true;
        }
        require(rejected, "scene dimensions above 256 were accepted");
    }

    private static void verifyDefaultStage() {
        SceneManifest.Stage officialDefaults = SceneManifest.Stage.defaults();
        require(officialDefaults.spawn().x() == 0 && officialDefaults.spawn().y() == 0
                        && officialDefaults.spawn().z() == 0,
                "official default spawn offset is incorrect");
        require(officialDefaults.judgeDistance() == 1.5,
                "official default judge distance must be 1.5 blocks");
        SceneManifest.Stage stage = SceneStageCoordinates.makerDefaults();
        require(stage.spawn().x() == 0 && stage.spawn().y() == 1 && stage.spawn().z() == 1,
                "Maker compatibility spawn offset is incorrect");
        require(stage.judgeDistance() == 3.0, "Maker compatibility judge distance must be 3 blocks");
        require(SceneStageCoordinates.toOfficial(stage).equals(
                        new SceneManifest.Stage(new SceneManifest.Spawn(0.0, 0.0, 0.0, 180.0),
                                new SceneManifest.Point(0.0, 0.0, -3.0))),
                "Maker default must export with the official anchor-relative spawn");
        SceneEditStorage.Scene scene = new SceneEditStorage.Scene(1);
        SceneEditStorage.Scene second = new SceneEditStorage.Scene(2);
        require(scene.x == 600 && second.x == 1000, "ordinary scene centers must start at 600 and advance by x=400");
        String now = Instant.now().toString();
        scene.manifest = new SceneManifest("rma", 2, scene.sceneId, 1, scene.displayName,
                "minecraft:grass_block", false, new SceneManifest.Size(1, 1, 1),
                new SceneManifest.Anchor(0, 0, 0), stage, SceneManifest.Colors.defaults(),
                "0".repeat(64), now, now);
        double[] anchor = SceneEditStorage.anchorWorld(scene);
        require(anchor[0] == 600 && anchor[1] == 65 && anchor[2] == 0,
                "saved structure anchor must use the Maker scene center block");
        double[] spawn = SceneEditStorage.stageSpawnWorld(scene);
        require(spawn[0] == 600.5 && spawn[1] == 66.0 && spawn[2] == 1.5,
                "default scene spawn world position is incorrect");
        second.manifest = new SceneManifest("rma", 2, second.sceneId, 1, second.displayName,
                "minecraft:grass_block", false, new SceneManifest.Size(1, 1, 1),
                new SceneManifest.Anchor(0, 0, 0), stage, SceneManifest.Colors.defaults(),
                "0".repeat(64), now, now);
        double[] secondSpawn = SceneEditStorage.stageSpawnWorld(second);
        require(secondSpawn[0] == 1000.5 && secondSpawn[1] == 66.0 && secondSpawn[2] == 1.5,
                "later scene spawn positions must advance by 400 on X");
        for (int index = 1; index <= 4; index++) {
            SceneEditStorage.Scene candidate = new SceneEditStorage.Scene(index);
            SceneManifest.Stage exported = SceneStageCoordinates.toOfficial(candidate.stage);
            require(exported.spawn().x() == 0 && exported.spawn().y() == 0 && exported.spawn().z() == 0,
                    "every scene must export the same official default spawn offset");
        }
        require(SceneEditStorage.normalizeMakerStage(SceneStageCoordinates.legacyMakerDefaults())
                        .equals(SceneStageCoordinates.makerDefaults()),
                "legacy Maker default stage must migrate to the new spawn height");
    }

    private static void verifyEditorStageSurvivesStructureCrop() {
        var custom = new SceneManifest.Stage(new SceneManifest.Spawn(0, 2, 2, 180),
                new SceneManifest.Point(0, 2, -1));
        var saved = SceneStageCoordinates.toOfficial(custom);
        require(SceneStageCoordinates.toMaker(saved).equals(custom),
                "a valid custom stage that resembles a legacy default must survive save/reopen");
        for (int index : new int[]{1, 2}) {
            var scene = new SceneEditStorage.Scene(index);
            for (var dimensions : new SceneManifest.Size[]{new SceneManifest.Size(1, 1, 1),
                    new SceneManifest.Size(7, 5, 5), new SceneManifest.Size(8, 6, 8)}) {
                scene.manifest = new SceneManifest("rma", 2, scene.sceneId, 1, scene.displayName,
                        "minecraft:grass_block", false, dimensions, new SceneManifest.Anchor(0, 0, 0), saved,
                        SceneManifest.Colors.defaults(), "0".repeat(64), "", "");
                scene.stage = SceneStageCoordinates.toMaker(scene.manifest.stage());
                double[] spawn = SceneEditStorage.stageSpawnWorld(scene);
                double[] judge = SceneEditStorage.stageJudgeWorld(scene);
                require(spawn[0] == (index == 1 ? 600.5 : 1000.5) && spawn[1] == 67.0 && spawn[2] == 2.5,
                        "crop dimensions must not change a scene's world spawn");
                require(judge[0] == spawn[0] && judge[1] == spawn[1] && spawn[2] - judge[2] == 3.0,
                        "crop dimensions must not move the judgment plane");
            }
        }
    }

    private static void verifyOfficialPalette() {
        require(SceneManifest.COLOR_NAMES.size() == 16, "official frame color count changed");
        require(SceneManifest.Colors.defaults().frames().keySet().containsAll(SceneManifest.COLOR_NAMES), "default palette is incomplete");
    }

    private static void verifyOpeningSceneContract() throws IOException {
        String source = Files.readString(Path.of("src/main/java/cn/qingtianxiaoyu/rhythmcmaker/client/SceneEditScreen.java"));
        require(!source.contains("初始场景设置##scene-initial-settings"), "obsolete initial-scene popup remains");
        require(source.contains("设置为初始场景") && source.contains("取消设置初始场景"), "opening-scene actions are missing");
        require(source.contains("nextDefaultName"), "ordinary scene default naming is missing");
        require(source.contains("编辑场景##scene-build") && source.contains("删除##scene-delete"), "scene action layout is incomplete");
        require(SceneEditStorage.centerX(1) == 600 && SceneEditStorage.centerX(2) == 1000,
                "ordinary scene centers do not start at x=600");
    }

    private static void verifyCropAndRoundTrip() throws Exception {
        SceneStructure source = fixture(false);
        int[] original = source.blocks();
        SceneManifest.Colors colors = SceneManifest.Colors.defaults();
        SceneStructure.Cropped cropped = source.crop(new SceneManifest.Anchor(1, 1, 1), SceneManifest.Stage.defaults(), colors);
        require(cropped.structure().size().equals(new SceneManifest.Size(2, 1, 1)), "crop bounds are incorrect");
        require(java.util.Arrays.equals(original, source.blocks()), "crop mutated source structure");
        require(cropped.anchor().equals(new SceneManifest.Anchor(1, 0, 0)), "crop anchor was not translated");
        require(cropped.stage().spawn().x() == 0 && cropped.stage().spawn().y() == 0
                && cropped.stage().spawn().z() == 0, "stage offset changed although anchor remained at same world location");
        require(cropped.colors().frameBlocks().equals(List.of(new SceneManifest.FrameBlock(1, 0, 0))), "cropped frame coordinates are incorrect");

        byte[] schematic = cropped.structure().write();
        SceneStructure restored = SceneStructure.read(schematic);
        require(restored.size().equals(cropped.structure().size()), "Sponge v2 size round trip failed");
        require(java.util.Arrays.equals(restored.blocks(), cropped.structure().blocks()), "Sponge v2 block data round trip failed");

        Path root = Files.createTempDirectory("rma-regression");
        try {
            String id = SceneManifest.newId();
            String now = Instant.now().toString();
            SceneManifest manifest = new SceneManifest("rma", 2, id, 1, "Regression", "minecraft:grass_block", false,
                    restored.size(), cropped.anchor(), cropped.stage(), cropped.colors(), ScenePackageStorage.sha256(schematic), now, now,
                    "Author", "Description", List.of(new SceneManifest.Contributor("12345", "Snapshot", "build,design")), "Source scene", true);
            Path packagePath = root.resolve(id + ".rma");
            ScenePackageStorage.PackageSnapshot saved = ScenePackageStorage.saveAtomic(packagePath, manifest, schematic, null, null);
            ScenePackageStorage.PackageSnapshot loaded = ScenePackageStorage.read(packagePath);
            require(saved.manifest().revision() == 1 && loaded.manifest().id().equals(id), "RMA package round trip failed");
            require(loaded.manifest().structureHash().equals(ScenePackageStorage.sha256(loaded.structure())), "RMA structure hash mismatch");
            require(loaded.manifest().author().equals("Author") && loaded.manifest().description().equals("Description"), "scene info metadata round trip failed");
            require(loaded.manifest().contributors().equals(manifest.contributors()) && loaded.manifest().playerVisible(), "co-creator or visibility metadata round trip failed");
            require(loaded.manifest().derivedFromName().equals("Source scene"), "derived-from scene name round trip failed");
            java.io.ByteArrayOutputStream previewOutput = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", previewOutput);
            byte[] preview = previewOutput.toByteArray();
            ScenePackageStorage.PackageSnapshot previewSaved = ScenePackageStorage.savePreviewAtomic(packagePath, preview);
            require(java.util.Arrays.equals(previewSaved.preview(), preview), "preview was not stored");
            require(java.util.Arrays.equals(ScenePackageStorage.readPreview(packagePath), preview), "preview entry could not be read independently");
            ScenePackageStorage.savePreviewAtomic(packagePath, new byte[]{1});
            require(java.util.Arrays.equals(ScenePackageStorage.readPreview(packagePath), preview), "existing preview was overwritten");
            java.io.ByteArrayOutputStream replacementOutput = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", replacementOutput);
            byte[] replacement = replacementOutput.toByteArray();
            ScenePackageStorage.replacePreviewAtomic(packagePath, replacement);
            require(java.util.Arrays.equals(ScenePackageStorage.readPreview(packagePath), replacement), "explicit preview replacement failed");
            require(previewSaved.manifest().revision() == 1 && previewSaved.manifest().equals(loaded.manifest()), "preview save changed scene metadata or revision");
            require(java.util.Arrays.equals(previewSaved.structure(), loaded.structure()), "preview save changed scene structure");
            loaded = ScenePackageStorage.read(packagePath);
            ScenePackageStorage.writeDraft(root.resolve("scene-drafts"), loaded, loaded.manifest().structureHash());
            require(!ScenePackageStorage.readDraftState(root.resolve("scene-drafts"), id).requiresRecovery(loaded.manifest().structureHash()), "matching draft incorrectly requests recovery");
            require(ScenePackageStorage.readDraft(root.resolve("scene-drafts"), id).manifest().id().equals(id), "draft RMA validation failed");
            require(ScenePackageStorage.read(packagePath).manifest().revision() == 1, "writing a draft changed the formal package");
            ScenePackageStorage.saveAtomic(packagePath, manifest, schematic, null, null);
            require(ScenePackageStorage.read(packagePath).manifest().revision() == 2, "revision did not increment");

            byte[] corrupted = schematic.clone();
            corrupted[0] ^= 1;
            boolean rejected = false;
            try { ScenePackageStorage.saveAtomic(packagePath, manifest, corrupted, null, null); }
            catch (IOException expected) { rejected = true; }
            require(rejected, "corrupt structure was accepted");
            require(ScenePackageStorage.read(packagePath).manifest().revision() == 2, "failed save changed formal package");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void verifyDefaultPlaceholderRoundTrip() throws Exception {
        SceneStructure.Cropped placeholder = SceneEditStorage.defaultPlaceholder();
        SceneStructure restored = SceneStructure.read(placeholder.structure().write());
        require(restored.hasContent(), "default scene placeholder must contain a non-air block");
        require(restored.size().equals(new SceneManifest.Size(1, 1, 1)), "default scene placeholder size is invalid");
    }

    private static void verifyExactCaptureSize() throws Exception {
        SceneManifest.Size size = new SceneManifest.Size(2, 3, 4);
        byte[] data = new byte[size.width() * size.height() * size.length()];
        data[5] = 1;
        SceneStructure captured = SceneStructure.captured(size,
                Map.of("minecraft:air", 0, "minecraft:stone", 1), data);
        require(captured.size().equals(size), "configured scene capture size was not preserved");
        require(captured.blocks()[5] == 1, "configured scene capture block data is incorrect");
    }

    private static void verifyEmptyStructureRejected() throws Exception {
        boolean rejected = false;
        try { fixture(true).crop(new SceneManifest.Anchor(0, 0, 0), SceneManifest.Stage.defaults(), SceneManifest.Colors.defaults()); }
        catch (IOException expected) { rejected = true; }
        require(rejected, "empty structure was accepted for save");
    }

    private static void verifyCorruptHashRejected() throws Exception {
        Path root = Files.createTempDirectory("rma-legacy-regression");
        try {
            Path oldFormat = root.resolve("metadata.yml");
            Files.writeString(oldFormat, "name: legacy");
            boolean rejected = false;
            try { ScenePackageStorage.read(oldFormat); }
            catch (IOException expected) { rejected = true; }
            require(rejected, "legacy scene metadata was accepted as RMA");
        } finally { Files.deleteIfExists(root.resolve("metadata.yml")); Files.deleteIfExists(root); }
    }

    private static void verifyDuplicateDisplayNameAmbiguity() {
        List<SceneManifest> scenes = List.of(manifest("same"), manifest("same"));
        boolean rejected = false;
        try { SceneManifest.resolveUniqueName(scenes, "same"); }
        catch (IOException expected) { rejected = true; }
        require(rejected, "duplicate display name was not reported as ambiguous");
    }

    private static SceneManifest manifest(String name) {
        String now = Instant.now().toString();
        return new SceneManifest("rma", 2, SceneManifest.newId(), 1, name, null, false, new SceneManifest.Size(1, 1, 1),
                new SceneManifest.Anchor(0, 0, 0), SceneManifest.Stage.defaults(), SceneManifest.Colors.defaults(),
                "0".repeat(64), now, now);
    }

    private static SceneStructure fixture(boolean empty) {
        int[] blocks = {0, 0, 0, 0, 0, 0, empty ? 0 : 1, empty ? 0 : 2};
        return new SceneStructure(new SceneManifest.Size(2, 2, 2), List.of("minecraft:air", "minecraft:stone", "minecraft:cyan_concrete"), blocks);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
