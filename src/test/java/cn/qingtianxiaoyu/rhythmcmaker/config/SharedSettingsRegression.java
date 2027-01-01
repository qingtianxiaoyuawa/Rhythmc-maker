package cn.qingtianxiaoyu.rhythmcmaker.config;

import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.UUID;

public final class SharedSettingsRegression {
    private static void check(boolean yes, String detail) {
        if (!yes) throw new AssertionError(detail);
    }
    private static Path file(Path base, String name, String data) throws Exception {
        Path path = base.resolve(name);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, data);
    }
    public static void main(String[] args) throws Exception {
        Path game = Files.createTempDirectory(Path.of(".").toAbsolutePath(), "instance-");
        try {
            Path legacy = game.resolve("config"), dir = game.resolve("rhythmc maker");
            Path a = game.resolve("saves/旧世界"), b = game.resolve("saves/新世界");
            String key = "rhythmc maker/settings.json";
            var older = file(a, key, "{\"playerSpeed\":1.5}");
            var newest = file(b, key, "{\"playerSpeed\":2,\"defaultDivisionsPerChunk\":24,\"playbackSpeed\":0.75,\"noteAppearDistance\":12.3,\"musicVolumeMultiplier\":0.25}");
            var broken = file(game.resolve("saves/坏世界"), key, "{");
            var empty = file(game.resolve("saves/空世界"), key, "{}");
            int time = 0;
            for (var path : new Path[]{older, newest, broken, empty}) Files.setLastModifiedTime(path, FileTime.fromMillis(++time * 10000L));
            var chartA = file(a, "rhythmc maker/charts/first/song.rmcd", "A");
            var chartB = file(b, "rhythmc maker/charts/first/song.rmcd", "B");
            String player = UUID.randomUUID().toString(), id = UUID.randomUUID().toString();
            var style = file(legacy, "rhythmc_maker/styles/" + id + ".rmstyle", "style");
            file(legacy, "rhythmc_maker/personalization.json", "{\"sound\":1}");
            file(legacy, "rhythmc_maker/playtest/" + player + "/options.json", "options");
            file(legacy, "rhythmc_maker/playtest/" + player + "/private/score.json", "score");
            file(legacy, "rhythmc-maker-regions/" + player + "/blocks-" + id + ".json", "region");
            file(legacy, "rhythmc-maker-regions/" + player + "/other.json", "other");
            file(legacy, "rhythmc-maker-note-configs.json", "notes");
            file(legacy, "rhythmc-maker-studio.json", "old");
            file(dir, "presets/studio.json", "new");
            file(legacy, "rhythmc-maker/export-directory.txt", "exports");
            file(legacy, "rhythmc-maker-effect-camera.json", "camera");
            file(legacy, "rhythmc-maker-imgui.ini", "ui");
            MakerPaths.migrate(legacy, dir);
            var config = RhythmcMakerConfig.loadShared(dir, a);
            check(config.playerSpeed == 2 && config.defaultDivisionsPerBeat == 24 && config.noteAppearDistance == 25
                    && config.playbackPitchPercent == 75 && config.musicVolumeMultiplier == .25, "newest usable settings");
            var copy=config.copy();
            var gson=new com.google.gson.Gson();
            check(gson.toJson(copy).equals(gson.toJson(config)), "shared preference copy lost fields");
            copy.noteAppearDistance=50;
            check(config.noteAppearDistance==25,"mutable preference alias");
            check(RhythmcMakerConfig.limitSidebar("啊".repeat(119)+"🎵").length()==119 &&
                    RhythmcMakerConfig.limitSidebar("啊".repeat(118)+"🎵").endsWith("🎵"),"partial Unicode character");
            var preset=dir.resolve("presets/studio.json");
            try{
                MakerPaths.writePrepared(preset,tmp->{ Files.writeString(tmp,"half"); throw new java.io.IOException("failed"); });
                throw new AssertionError("failed preset accepted");
            }catch(java.io.IOException expected){check(Files.readString(preset).equals("new"),"failed save damaged preset");}
            try{
                MakerPaths.writePrepared(preset,tmp->{});
                throw new AssertionError("empty preset accepted");
            }catch(java.io.IOException expected){check(Files.readString(preset).equals("new"),"zero length replaced library");}
            config.noteJudgementVolumeMultiplier = 3;
            config.playerSpeed = 3.5;
            config.autosaveIntervalSeconds = Double.NaN;
            config.saveShared(dir);
            check(Files.readString(dir.resolve("presets/studio.json")).equals("new"), "no overwrite");
            check(Files.readString(dir.resolve("presets/notes.json")).equals("notes"), "notes");
            check(Files.readString(dir.resolve("playtest/" + player + ".json")).equals("options"), "play options");
            check(Files.readString(dir.resolve("presets/regions/" + player + "/blocks-" + id + ".json")).equals("region"), "blocks");
            check(Files.readString(dir.resolve("imgui.ini")).equals("ui") && Files.readString(dir.resolve("editor-camera.json")).equals("camera")
                    && Files.readString(dir.resolve("export-directory.txt")).equals("exports"), "ui settings");
            try (var items = Files.walk(dir)) {
                check(items.noneMatch(p -> p.toString().endsWith("score.json") || p.endsWith("other.json")
                        || p.toString().endsWith(".rmcd") || p.toString().endsWith(".tmp")), "only recognized files");
            }
            Path newStyle = dir.resolve("styles").resolve(style.getFileName());
            check(Files.mismatch(style, newStyle) < 0, "style bytes");
            Files.delete(newStyle);
            MakerPaths.migrate(legacy, dir);
            check(!Files.exists(newStyle) && Files.exists(style), "deletion survives restart");
            Files.setLastModifiedTime(older, FileTime.fromMillis(System.currentTimeMillis()));
            for (int i = 0; i < 100; i++) {
                var loaded = RhythmcMakerConfig.loadShared(dir, i % 2 == 0 ? b : a);
                check(loaded.playerSpeed == 3.5 && loaded.noteJudgementVolumeMultiplier == 3
                        && loaded.autosaveIntervalSeconds == 300, "world switch");
            }
            check(Files.readString(older).equals("{\"playerSpeed\":1.5}") && Files.readString(broken).equals("{")
                    && Files.readString(newest).contains("defaultDivisionsPerChunk"), "sources retained");
            check(Files.readString(chartA).equals("A") && Files.readString(chartB).equals("B"), "chart isolation");
            Path settings = file(dir, "settings.json", "truncated");
            RhythmcMakerConfig.loadShared(dir, a);
            check(Files.readString(settings).equals("truncated"), "no automatic overwrite");
            config.saveShared(dir);
            try (var files = Files.newDirectoryStream(dir, "settings-unreadable-*.json")) {
                check(Files.readString(files.iterator().next()).equals("truncated"), "recovery on user save");
            }
            Path rapid=dir.resolve("presets/rapid.json");
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(3)){
                var jobs=new java.util.ArrayList<java.util.concurrent.Future<?>>();
                for(int k=0;k<60;k++){
                    var payload="测试"+k+"🎵".repeat(2000);
                    jobs.add(pool.submit(()->{MakerPaths.write(rapid,payload);return null;}));
                }
                for(var job:jobs)job.get();
            }
            check(Files.readString(rapid).matches("测试[0-9]{1,2}🎵{2000}"), "torn preset");
            try(var files=Files.walk(dir)){check(files.noneMatch(f->f.toString().endsWith(".tmp")),"temporary file left");}
            System.out.println("SharedSettingsRegression OK: 100 world switches, 60 concurrent writes, retained originals, settings recovery");
        } finally {
            try (var files = Files.walk(game)) {
                for (var f : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
    }
}
