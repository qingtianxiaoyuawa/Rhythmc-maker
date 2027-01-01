package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ExportOptions;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipFile;

public final class RmcdRegression {
    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("maker-rmcd-");
        try {
            var chart = sample();
            for (var tier : ExportOptions.Tier.values()) {
                verifyExport(root, chart, tier, false);
                verifyExport(root, chart, tier, true);
            }
            verifyLocal(root, chart);
            verifyFolder(root, chart);
            System.out.println("RMCD local generation recovery, backups, three compiler tiers, exact duplicates, v1/v2 passed");
        } finally { ChartStorage.deleteTree(root); }
    }

    private static ChartManifest sample() {
        var chart = new ChartManifest();
        chart.id = UUID.randomUUID().toString();
        chart.title = "曲名";
        chart.audioFile = "audio.wav";
        chart.difficulty = "ED";
        chart.bpm = 120;
        chart.durationSeconds = 12;
        chart.dimensionId = "test:local-only";
        chart.tracks.add(new ChartManifest.Track(0));
        chart.tracks.add(new ChartManifest.Track(4));
        chart.editorNextTrackId = 5;
        for (int i = 0; i < 4; i++) {
            var note = new ChartManifest.Note();
            note.id = "n" + i;
            note.editorBeat = new EditorBeat(1, 2, 6);
            note.beat = note.editorBeat.value();
            note.y = 66;
            if (i == 2) note.rotationZ = 10;
            if (i == 3) note.visualOnly = true;
            chart.notes.add(note);
        }
        return chart;
    }

    private static void verifyExport(Path root, ChartManifest chart, ExportOptions.Tier tier, boolean remove) throws Exception {
        Path song = Files.createDirectory(root.resolve(tier.name() + remove));
        var result = Rhythmc3Exporter.writePackage(song, chart, "", List.of(),
                ExportOptions.of(tier).withRemoveDuplicateNotes(remove));
        check(result.tier() == tier, "unexpected fallback");
        Files.write(song.resolve(chart.audioFile), new byte[]{1});
        var files = Rhythmc3Files.discover(song);
        var tracks = JsonParser.parseString(result.json()).getAsJsonObject().getAsJsonArray("tracks");
        check(tracks.size() == 1 && tracks.get(0).getAsJsonObject().getAsJsonArray("notes").size() == (remove ? 2 : 3),
                "runtime only deduplication");
        var back = ChartStorage.prepareRhythmc3(files, 12, 4);
        check(chart.notes.size() == 4 && chart.tracks.size() == 2 && back.tracks.size() == 2 && back.notes.size() == 3
                && !chart.id.equals(back.id) && back.dimensionId == null && back.notes.get(0).id.equals("n0")
                && back.notes.get(0).editorBeat.equals(new EditorBeat(1, 2, 6)), "lossless authoring");
        Path source = song.resolve("maker/end/chart.rmcd");
        Files.writeString(source, "{}");
        try {
            ChartStorage.prepareRhythmc3(files, 12, 4);
            throw new AssertionError("corrupt v2 silently fell back");
        } catch (IOException expected) { check(expected.getMessage().contains("RMCD"), "wrong failure"); }
        Files.delete(source);
        var index = JsonParser.parseString(Files.readString(files.project())).getAsJsonObject();
        index.addProperty("formatVersion", 1);
        var entry = index.getAsJsonObject("difficulties").getAsJsonObject("end");
        for (var key : List.of("sections","sha256","source")) entry.remove(key);
        Files.writeString(files.project(), index.toString());
        for (String name : List.of("workspace","track-editor","effect-editor","effect-studio")) {
            Path path = source.resolveSibling(name + ".json");
            var section = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            section.addProperty("formatVersion", 1);
            Files.writeString(path, section.toString());
        }
        check(ChartStorage.prepareRhythmc3(files, 12, 4).notes.size() == (remove ? 2 : 3), "v1 import");
    }

    private static void verifyFolder(Path root, ChartManifest chart) throws Exception {
        Path project = root.resolve("projects").resolve(chart.id);
        var input = new Rhythmc3Exporter.Source(project, project.resolve("audio").resolve(chart.audioFile), chart);
        chart.offsetMillis = -1000;
        chart.effects.add(JsonParser.parseString("""
                {"eventType":"WEATHER","beat":25,"properties":{"weather":"CLEAR"}}
                """).getAsJsonObject());
        var custom = Files.createDirectory(root.resolve("custom"));
        for (var dest : new Path[]{custom, custom, null}) {
            Path folder = Rhythmc3Exporter.export(input, (p, v) -> {}, ExportOptions.defaults(), dest, ignored -> {});
            check(folder.getParent().equals(dest == null ? project.resolve("exports") : custom), "export directory");
            var files = Rhythmc3Files.discover(folder);
            var data = JsonParser.parseString(Files.readString(files.difficulty())).getAsJsonObject();
            check(data.getAsJsonArray("effects").size() == 1, "negative offset song tail");
        }
        try (var folders = Files.list(custom)) { check(folders.count() == 2, "export collision"); }
    }

    private static void verifyLocal(Path root, ChartManifest chart) throws Exception {
        Path dir = root.resolve("projects").resolve(chart.id);
        Files.write(Files.createDirectories(dir.resolve("audio")).resolve(chart.audioFile), new byte[]{1});
        LocalProject.save(dir, chart);
        String previous = chart.title;
        chart.title = "修改";
        LocalProject.save(dir, chart);
        check(LocalProject.checked(dir).title.equals(chart.title), "revision");
        Files.writeString(dir.resolve("editor/workspace.json"), "{}");
        check(LocalProject.read(dir).title.equals(previous), "whole-generation recovery");
        LocalProject.save(dir, chart);
        check(LocalProject.checked(dir).notes.getFirst().editorBeat.equals(new EditorBeat(1,2,6)), "local fraction");
        try {
            LocalProject.save(dir, LocalProject.summary(dir));
            throw new AssertionError("summary overwrite");
        } catch (IOException expected) { check(LocalProject.checked(dir).notes.size() == 3, "unchanged"); }
        var metadata = LocalProject.summary(dir);
        metadata.artist = "artist";
        LocalProject.updateMetadata(dir, metadata);
        check(LocalProject.checked(dir).artist.equals("artist") && LocalProject.checked(dir).tracks.size() == 2, "metadata merge");
        Path bak = root.resolve("bak");
        var entry = ChartBackupStorage.create(bak,dir,"world",chart);
        try (var zip = new ZipFile(entry.archive().toFile())) {
            check(zip.getEntry("chart.rmcd") != null && zip.getEntry("audio/audio.wav") != null
                    && zip.stream().noneMatch(e -> e.getName().startsWith("recovery/")), "backup file set");
        }
        var restored = ChartBackupStorage.restoreProject(bak, entry, root, ignored -> {});
        check(!restored.id.equals(chart.id) && restored.dimensionId == null
                && LocalProject.checked(dir.resolveSibling(restored.id)).notes.size() == 3, "new archive");
        Path legacy = Files.createDirectory(root.resolve("old"));
        Files.write(legacy.resolve(chart.audioFile), new byte[]{1});
        var old = ChartBackupStorage.create(bak, legacy, "old", chart);
        var converted = ChartBackupStorage.restoreProject(bak, old, root, ignored -> {});
        check(LocalProject.checked(dir.resolveSibling(converted.id)).tracks.size() == 2, "old archive");
    }
}
