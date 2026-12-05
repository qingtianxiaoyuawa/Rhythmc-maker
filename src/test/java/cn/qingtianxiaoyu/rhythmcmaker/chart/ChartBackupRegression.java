package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class ChartBackupRegression {
    public static void main(String[] args) throws Exception {
        Path instance = Files.createTempDirectory("rhythmc-backup-regression-");
        try {
            Path bak = instance.resolve("rhythmc maker/bak");
            Path source = Files.createDirectories(instance.resolve("source-world/source-chart"));
            Path target = Files.createDirectories(instance.resolve("target-world"));
            Path existing = Files.createDirectories(target.resolve("source-chart"));
            Files.writeString(existing.resolve("keep.txt"), "original");
            byte[] audio = new byte[750_000];
            new java.util.Random(42).nextBytes(audio);
            Files.write(source.resolve("audio.wav"), audio);
            ChartManifest chart = new ChartManifest();
            chart.id = "source-chart";
            chart.title = "谱面:回归";
            chart.difficulty = "WD";
            chart.version = "3.1";
            chart.coverItemId = "minecraft:music_disc_13";
            chart.bpm = 120.0;
            chart.audioFile = "audio.wav";
            chart.dimensionId = "old_dimension";
            chart.playbackStageInitialized = true;
            chart.editorTrackBuiltLength = 20;
            chart.selectedStartBeat = 2;
            var note = new ChartManifest.Note();
            note.id = "note-1";
            note.beat = 2.25;
            note.editorBeat = EditorBeat.fromValue(2.25, 4);
            chart.notes.add(note);
            String sceneId = makeScene(source);
            chart.initialArena = "测试场景";

            ChartBackupStorage.Entry backup = ChartBackupStorage.create(bak, source, "我的世界", chart);
            require(backup.archive().getFileName().toString().matches("我的世界_谱面_回归_[0-9_-]+\\.zip"), "unsafe or incorrect file name");
            require(ChartBackupStorage.list(bak).entries().equals(List.of(backup)), "backup not recognized");
            require(backup.version().equals("3.1") && backup.worldName().equals("我的世界"), "metadata mismatch");
            require(!Files.exists(source.resolve("chart.rmcc")), "backup edited the source chart");

            List<Integer> updates = new ArrayList<>();
            ChartManifest restored = ChartBackupStorage.restore(bak, backup, target, updates::add);
            Path restoredPath = target.resolve(restored.id);
            ChartManifest reread = ChartStorage.readChartDirectory(restoredPath);
            require(!restored.id.equals(chart.id) && reread.id.equals(restored.id), "restored chart ID was not isolated or persisted");
            require(!reread.playbackStageInitialized && reread.editorTrackBuiltLength == 0 && reread.dimensionId == null, "source world cache metadata leaked");
            require(reread.initialArena.equals(chart.initialArena) && reread.selectedStartBeat == 2, "chart metadata lost");
            require(reread.notes.size() == 1 && note.editorBeat.equals(reread.notes.getFirst().editorBeat), "note or draft fraction lost");
            require(Arrays.equals(audio, Files.readAllBytes(restoredPath.resolve("audio.wav"))), "audio corrupted");
            require(ScenePackageStorage.read(restoredPath.resolve("scene/" + sceneId + ".rma")).manifest().id().equals(sceneId), "scene missing");
            require(ScenePackageStorage.readDraft(restoredPath.resolve("scene/scene-drafts"), sceneId).manifest().id().equals(sceneId), "scene draft missing");
            require(Files.readString(existing.resolve("keep.txt")).equals("original"), "restore overwrote a previous chart");
            require(updates.size() > 4 && updates.getFirst() == 12 && updates.getLast() == 97
                    && updates.equals(updates.stream().distinct().sorted().toList()), "progress is not monotonic or granular");

            Path outside = instance.resolve("outside.txt");
            rewriteZip(backup.archive(), true);
            expectInvalid(() -> ChartBackupStorage.restore(bak, backup, target, ignored -> { }));
            require(!Files.exists(outside), "archive traversal was not rejected");
            rewriteZip(backup.archive(), false);
            expectInvalid(() -> ChartBackupStorage.restore(bak, backup, target, ignored -> { }));
            try (var files = Files.list(target.resolve(ChartStorage.TEMP_FOLDER))) {
                require(files.findAny().isEmpty(), "failed restore left staged files");
            }
            try (var files = Files.list(target)) {
                require(files.count() == 3, "failed restore published a partial chart");
            }
            ChartBackupStorage.delete(bak, backup);
            require(!Files.exists(backup.archive()) && Files.isRegularFile(restoredPath.resolve("chart.rmcc")), "delete backup touched the restored chart");
            System.out.println("ChartBackupRegression passed");
        } finally { ChartStorage.deleteTree(instance); }
    }

    private static String makeScene(Path source) throws IOException {
        Path scenes = Files.createDirectories(source.resolve("scene"));
        SceneManifest.Size size = new SceneManifest.Size(1, 1, 1);
        byte[] structure = new SceneStructure(size, List.of("minecraft:stone"), new int[]{0}).write();
        String id = SceneManifest.newId(), now = Instant.now().toString();
        SceneManifest manifest = new SceneManifest("rma", 2, id, 1, "测试场景", "minecraft:stone", true, size,
                new SceneManifest.Anchor(0, 0, 0), SceneManifest.Stage.defaults(), SceneManifest.Colors.defaults(),
                ScenePackageStorage.sha256(structure), now, now);
        var saved = ScenePackageStorage.saveAtomic(scenes.resolve(id + ".rma"), manifest, structure, null, null);
        ScenePackageStorage.writeDraft(scenes.resolve("scene-drafts"), saved, manifest.structureHash());
        Files.createDirectories(scenes.resolve(".scene-runtime-cache"));
        Files.writeString(scenes.resolve(".scene-runtime-cache/not-for-backup.schem"), "runtime-only");
        return id;
    }

    private static void rewriteZip(Path archive, boolean addTraversal) throws IOException {
        Path temp = Files.createTempFile(archive.getParent(), "test-zip-", ".tmp");
        try (ZipFile in = new ZipFile(archive.toFile()); var out = new ZipOutputStream(Files.newOutputStream(temp))) {
            for (var item : in.stream().toList()) {
                if (item.getName().equals("../../outside.txt")) continue;
                out.putNextEntry(new ZipEntry(item.getName()));
                if (!addTraversal && item.getName().equals("chart.rmcc")) out.write("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                else try (var content = in.getInputStream(item)) { content.transferTo(out); }
                out.closeEntry();
            }
            if (addTraversal) {
                out.putNextEntry(new ZipEntry("../../outside.txt"));
                out.write(1);
                out.closeEntry();
            }
        }
        Files.move(temp, archive, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static void expectInvalid(UnsafeRestore restore) throws Exception {
        try { restore.run(); } catch (IOException expected) { return; }
        throw new AssertionError("invalid backup was accepted");
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    @FunctionalInterface private interface UnsafeRestore { void run() throws Exception; }
}
