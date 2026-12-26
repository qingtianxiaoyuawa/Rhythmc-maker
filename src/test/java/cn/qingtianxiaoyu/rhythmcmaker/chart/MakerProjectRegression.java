package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.MakerProject;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Exercises production discovery and preparation without creating a world or a library entry. */
public final class MakerProjectRegression {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @FunctionalInterface
    private interface Attempt { void run() throws IOException; }

    private static void reject(Attempt attempt) throws IOException {
        try { attempt.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError("invalid package accepted");
    }

    private static void checkTiming() throws IOException {
        var chart = new ChartManifest();
        chart.bpm = 120;
        chart.bpms.add(new ChartManifest.BpmEvent(0, 120));
        chart.bpms.add(new ChartManifest.BpmEvent(2, 60));
        var timing = ChartTiming.prepare(chart);
        var title = JsonParser.parseString("""
                {"eventType":"TITLE","beat":1,"properties":{"title":"标题","subtitle":"",
                "fadeIn":1000,"stay":1000,"fadeOut":0}}
                """).getAsJsonObject();
        var potion = JsonParser.parseString("""
                {"eventType":"EFFECT","beat":1,"properties":{"effectId":15,"amplifier":0,"duration":1500}}
                """).getAsJsonObject();
        var weather = JsonParser.parseString("""
                {"eventType":"WEATHER","beat":2,"properties":{"weather":"RAIN"}}
                """).getAsJsonObject();
        for (var item : List.of(title, potion, weather)) {
            var disk = Rhythmc3EffectTiming.write(item, timing);
            chart.effects.add(cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec.importEffect(disk));
        }
        var fields = chart.effects.getFirst().getAsJsonObject("properties");
        check(fields.get("fadeInBeats").getAsDouble() == 1.5 && fields.get("stayBeats").getAsDouble() == 1
                && fields.get("fadeOutBeats").getAsDouble() == 0 && !fields.has("fadeIn"), "title across BPM");
        check(chart.effects.get(1).getAsJsonObject("properties").get("durationBeats").getAsDouble() == 2,
                "effect across BPM");
        check(chart.effects.getLast().getAsJsonObject("properties").get("weather").getAsString().equals("DOWNFALL"),
                "official weather");
        Rhythmc3EffectTiming.read(chart);
        check(chart.effects.equals(List.of(title, potion, weather)), "time conversion changed local events");
        reject(() -> Rhythmc3EffectTiming.read(chart));
    }

    private static void checkStudio(Path folder, Path audio) throws IOException {
        var chart = new ChartManifest();
        chart.bpm = 220;
        chart.durationSeconds = 30;
        chart.title = "Studio";
        chart.tracks.add(new ChartManifest.Track(0));
        var props = JsonParser.parseString("""
                {"effectId":15,"amplifier":0}
                """).getAsJsonObject();
        var draft = EffectClips.event("EFFECT", 5, props);
        EffectClips.initialize(draft, chart, List.of());
        draft.addProperty("span", 8);
        draft.addProperty("clearEnd", true);
        EffectClips.save(chart, true, List.of(draft), new EffectEditorLayout());
        Rhythmc3Exporter.writePackage(folder, chart, "", List.of());
        Files.copy(audio, folder.resolve("audio.mp3"));
        var read = ChartStorage.prepareRhythmc3(Rhythmc3Files.discover(folder), 30, 4);
        check(EffectClips.groups(read).size() == 1 && read.effectEditorLayout.second != null,
                "explicit potion clear must preserve the editable studio clip");
    }

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory(Path.of("build").toAbsolutePath(), "maker-project-");
        try {
            var source = new ChartManifest();
            source.title = "曲名 #1: 風";
            source.artist = "作曲";
            source.id = "test";
            source.charter = "A";
            source.difficulty = "NR";
            source.bpm = 130;
            source.durationSeconds = 12;
            source.version = "2.0";
            source.laneCount = 5;
            source.divisionsPerBeat = 8;
            source.preciseStartBeat = 2.375;
            source.initialWeather = "降雨";
            source.initialTime = "午夜";
            source.initialGlowColor = "橙";
            source.comments = List.of("#1", "a: b");
            source.tracks.add(new ChartManifest.Track(0));
            var additional = new ChartManifest.Track(3);
            additional.name = "左侧";
            source.tracks.add(additional);
            source.editorActiveTrack = 3;
            source.editorNextTrackId = 7;
            source.effectEditorLayout = new EffectEditorLayout();
            var time = new EffectEditorLayout.Track("clock", "TIME");
            time.alias = "时间";
            time.locked = true;
            source.effectEditorLayout.tracks.add(time);
            Rhythmc3Exporter.writePackage(root, source, "", List.of());
            Path chart = root.resolve("nether.rmcc");
            Path project = root.resolve(MakerProject.INDEX);
            Path manifest = root.resolve("manifest.yml");
            Path audio = Files.write(root.resolve("audio.mp3"), new byte[] {1});
            checkStudio(Files.createDirectory(root.resolve("studio")), audio);
            var maker = root.resolve("maker/nether");
            var workspace = maker.resolve("workspace.json");
            var official = Files.readString(chart);
            check(official.contains("\"easingType\"") && !official.contains("\"easing\"")
                    && official.contains("\"i18n\""), "official event fields");
            check(!Files.exists(root.resolve("export.json")) && !Files.exists(root.resolve("maker/layout.json")),
                    "legacy layout exported");
            check(Files.readString(maker.resolve("effect-editor.json")).contains("时间")
                    && !Files.readString(maker.resolve("effect-studio.json")).contains("时间"), "classic layout");
            var manual = new Rhythmc3Files(chart, manifest, project, audio, List.of());
            for (Path choice : List.of(root, chart, manifest, project))
                check(Rhythmc3Files.discover(choice).equals(manual), "selection " + choice.getFileName());
            var restored = ChartStorage.prepareRhythmc3(manual, 12, 4);
            check(source.title.equals(restored.title) && source.comments.equals(restored.comments), "YAML");
            check(restored.divisionsPerBeat == 8 && restored.laneCount == 5 && restored.version.equals("2.0")
                    && restored.initialWeather.equals("降雨") && restored.playbackStart(restored.selectedStartBeat) == 2.375
                    && restored.selectedStartBeat == 3, "editor workspace");
            check(restored.editorActiveTrack == 3 && restored.editorNextTrackId == 7
                    && restored.tracks.getLast().name.equals("左侧"), "track editor state");
            check(restored.effectEditorLayout.tracks.getFirst().locked
                    && restored.effectEditorLayout.tracks.getFirst().alias.equals("时间"), "classic only");
            var studio = Files.createDirectory(root.resolve("second"));
            source.effectEditorLayout.second = new EffectEditorLayout();
            source.effectEditorLayout.second.tracks.add(new EffectEditorLayout.Track("light", "GLOW_COLOR"));
            MakerProject.write(studio, "nether.rmcc", "audio.mp3", List.of(), source, 26);
            var detached = new Rhythmc3Files(chart, manifest, studio.resolve(MakerProject.INDEX), audio, List.of());
            check(ChartStorage.prepareRhythmc3(detached, 12, 4).effectEditorLayout.second.tracks.getFirst()
                    .id.equals("light"), "manually selected studio");
            var empty = Files.createDirectory(root.resolve("empty"));
            var blank = new ChartManifest();
            blank.bpm = 120;
            blank.title = "empty";
            blank.durationSeconds = 1;
            Rhythmc3Exporter.writePackage(empty, blank, "", List.of());
            Files.copy(audio, empty.resolve("audio.mp3"));
            check(ChartStorage.prepareRhythmc3(Rhythmc3Files.discover(empty), 1, 4).tracks.size() == 1,
                    "default track for empty chart");
            Path other = Files.copy(chart, root.resolve("end.rmcc"));
            reject(() -> Rhythmc3Files.discover(root));
            reject(() -> Rhythmc3Files.discover(other));
            check(Rhythmc3Files.discover(chart).equals(manual), "explicit difficulty");
            Files.delete(other);
            String original = Files.readString(workspace);
            var bad = JsonParser.parseString(original).getAsJsonObject();
            bad.addProperty("difficulty", "end");
            Files.writeString(workspace, bad.toString());
            reject(() -> ChartStorage.prepareRhythmc3(manual, 12, 4));
            Files.writeString(workspace, original);
            String index = Files.readString(project);
            Files.writeString(project, index.replace("maker/nether/workspace.json", "../workspace.json"));
            reject(() -> Rhythmc3Files.discover(chart));
            var invalid = JsonParser.parseString(index).getAsJsonObject();
            invalid.addProperty("formatVersion", 0);
            Files.writeString(project, invalid.toString());
            reject(() -> Rhythmc3Files.discover(project));
            Files.writeString(project, index);
            Files.delete(workspace);
            reject(() -> ChartStorage.prepareRhythmc3(manual, 12, 4));
            Files.move(root.resolve("maker"), root.resolve("backup"));
            check(Rhythmc3Files.discover(root).project() == null, "recursive settings scan");
            var bare = ChartStorage.prepareRhythmc3(Rhythmc3Files.discover(root), 12, 4);
            check(bare.divisionsPerBeat == 4 && bare.effectEditorLayout == null, "bare official chart");
            check(bare.initialTime.equals("午夜") && bare.initialWeather.equals("降雨")
                    && bare.initialGlowColor.equals("橙"), "official initial state");
            checkTiming();
            Files.createDirectory(root.resolve("maker"));
            reject(() -> Rhythmc3Files.discover(root));
            Files.writeString(root.resolve("maker/layout.json"), "{}");
            reject(() -> Rhythmc3Files.discover(root));
            reject(() -> new Rhythmc3Files(chart, manifest, null, audio, List.of()).validate());
            System.out.println("Maker project, one-click/manual selection and official chart round trips passed");
        } finally {
            try (var walk = Files.walk(root)) {
                for (var path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
