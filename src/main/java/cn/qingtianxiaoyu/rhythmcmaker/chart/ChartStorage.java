package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.MakerProject;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldGroupRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterMigration;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;

import com.github.luben.zstd.ZstdInputStream;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public final class ChartStorage {
    public static final String ROOT_FOLDER = "rhythmc maker";
    public static final String TEMP_FOLDER = "temp";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type CHART_TYPE = new TypeToken<ChartManifest>() {}.getType();

    private ChartStorage() {
    }

    public static ChartManifest copy(ChartManifest chart) {
        if (chart == null) throw new IllegalArgumentException("谱面不能为空");
        return cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft.snapshot(chart);
    }

    public static List<ChartManifest> list(MinecraftServer server) throws IOException {
        List<ChartManifest> charts = new ArrayList<>();
        Path root = root(server);
        Path projects = root.resolve("projects");
        if (Files.isDirectory(projects)) try (var entries = Files.list(projects)) {
            for (Path dir : entries.filter(Files::isDirectory).toList()) {
                String id = dir.getFileName().toString();
                if (!id.matches("[a-zA-Z0-9_-]+")) continue;
                try {
                    var summary = LocalProject.summary(dir);
                    if (id.equals(summary.id)) charts.add(summary);
                } catch (IOException failed) {
                    org.slf4j.LoggerFactory.getLogger(ChartStorage.class).warn("Unreadable Maker project {}", id, failed);
                }
            }
        }
        try (var entries = Files.list(root)) {
            entries.filter(Files::isDirectory)
                    .filter(path -> !Files.exists(projects.resolve(path.getFileName())))
                    .filter(
                            path ->
                                    !java.util.Set.of(
                                                    "setting",
                                                    "charts",
                                                    "manifests",
                                                    "audio",
                                                    "imports",
                                                    "exports",
                                                    "scene-editors",
                                                    "scenes")
                                            .contains(
                                                    path.getFileName()
                                                            .toString()
                                                            .toLowerCase(java.util.Locale.ROOT)))
                    .filter(
                            path ->
                                    Files.isRegularFile(path.resolve("chart.rmcc"))
                                            || Files.isRegularFile(path.resolve("manifests.json")))
                    .forEach(
                            path -> {
                                try {
                                    Path localManifest = path.resolve("manifests.json");
                                    ChartManifest chart =
                                            Files.isRegularFile(localManifest)
                                                    ? parseManifest(localManifest)
                                                    : find(server, path.getFileName().toString());
                                    if (chart != null) charts.add(chart);
                                } catch (IOException ignored) {
                                }
                            });
        }
        Path manifests = root.resolve("manifests");
        if (Files.exists(manifests)) try (var files = Files.list(manifests)) {
            files.filter(path -> path.getFileName().toString().endsWith(".json")).forEach(path -> {
                String id = stripExtension(path.getFileName().toString());
                if (charts.stream().noneMatch(chart -> id.equals(chart.id))) readManifest(path, charts);
            });
        }
        deleteDirectoryIfEmpty(root.resolve("manifests"));
        deleteDirectoryIfEmpty(root.resolve("charts"));
        deleteDirectoryIfEmpty(root.resolve("imports"));
        charts.sort(
                Comparator.comparing(
                        chart -> chart.title == null ? "" : chart.title,
                        String.CASE_INSENSITIVE_ORDER));
        return charts;
    }

    public static Path stageAudio(MinecraftServer server, Path source) throws IOException {
        return stageAudioIn(importsDirectory(server), source);
    }

    public static Path stageAudioIn(Path directory, Path source) throws IOException {
        String extension = extensionOf(source.getFileName().toString());
        if (!isSupportedAudioExtension(extension)) {
            throw new IOException("不支持的音频格式：" + extension);
        }
        Files.createDirectories(directory);
        Path destination = Files.createTempFile(directory, "song-", "." + extension);
        try {
            Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
            return destination;
        } catch (IOException failure) {
            Files.deleteIfExists(destination);
            throw failure;
        }
    }

    public record ImportedScene(Path rma) {
        public boolean isAvailable() {
            return rma != null
                    && rma.getFileName() != null
                    && Files.isRegularFile(rma)
                    && rma.getFileName()
                            .toString()
                            .toLowerCase(java.util.Locale.ROOT)
                            .endsWith(".rma");
        }
    }

    public static ChartManifest importRhythmc2(MinecraftServer server, Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level) throws IOException {
        return importRhythmc2(server, difficultyFile, stagedAudio, bpm, difficulty, level, readAudioDuration(stagedAudio));
    }

    public static ChartManifest importRhythmc2(MinecraftServer server, Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level, double audioDuration) throws IOException {
        ChartManifest chart = importRhythmc2Core(server, difficultyFile, stagedAudio, bpm, difficulty, level, audioDuration);
        RhythmcMaker.ensureReferencedScenes(server, chart, referencedSceneNames(chart));
        return chart;
    }

    public static ChartManifest importRhythmc2Core(MinecraftServer server, Path difficultyFile, Path stagedAudio, double bpm, String difficulty, double level, double audioDuration) throws IOException {
        JsonObject legacyRoot = readChartDocument(difficultyFile);
        JsonObject meta =
                legacyRoot.has("meta") && legacyRoot.get("meta").isJsonObject()
                        ? legacyRoot.getAsJsonObject("meta")
                        : new JsonObject();
        ChartManifest chart = new ChartManifest();
        chart.id = UUID.randomUUID().toString();
        chart.title = stripExtension(difficultyFile.getFileName().toString());
        chart.artist = "Unknown";
        chart.charter = firstJsonString(meta, "charter", "charter-alias", "Unknown");
        chart.coverItemId = coverItemId("minecraft:note_block");
        chart.difficulty = difficulty;
        chart.bpm = bpm;
        chart.divisionsPerBeat = RhythmcMaker.defaultDivisionsPerBeat();
        chart.bpms.add(new ChartManifest.BpmEvent(0, bpm));
        chart.offsetMillis = Math.round(jsonNumber(meta, "offset", 0).doubleValue() * 50.0);
        chart.level = level;
        if (meta.has("initial-arena")) {
            if (!meta.get("initial-arena").isJsonPrimitive()
                    || !meta.getAsJsonPrimitive("initial-arena").isString())
                throw new IOException("场景引用无效：initial-arena 必须是字符串");
            chart.initialArena = meta.get("initial-arena").getAsString().trim();
        }
        JsonObject root = convertRhythmc2ToRhythmc3(legacyRoot, chart.charter, chart.level, chart.offsetMillis, chart.initialArena, chart.divisionsPerBeat, bpm);
        importRhythmc3Document(chart, root);
        chart.trackLength = calculateImportedTrackLength(chart);
        create(server, chart, stagedAudio, audioDuration, null, false);
        return chart;
    }

    public static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path stagedAudio, List<ImportedScene> scenes) throws IOException {
        return importRhythmc3(server, difficultyFile, manifestFile, null, stagedAudio, scenes);
    }

    public static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio, List<ImportedScene> scenes) throws IOException {
        return importRhythmc3(server, difficultyFile, manifestFile, projectFile, stagedAudio, scenes, readAudioDuration(stagedAudio));
    }

    public static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio, List<ImportedScene> scenes, double audioDuration) throws IOException {
        List<ImportedScene> completeScenes = scenes == null ? List.of() : scenes.stream()
                .filter(ChartStorage::isCompleteImportedScene)
                .toList();
        var files = new Rhythmc3Files(difficultyFile, manifestFile, projectFile, stagedAudio,
                completeScenes.stream().map(ImportedScene::rma).toList());
        var chart = prepareRhythmc3(files, audioDuration, RhythmcMaker.defaultDivisionsPerBeat());
        return installRhythmc3(server, chart, stagedAudio, completeScenes);
    }

    public static ChartManifest installRhythmc3(MinecraftServer server, ChartManifest chart, Path stagedAudio,
                                                 List<ImportedScene> completeScenes) throws IOException {
        create(server, chart, stagedAudio, chart.durationSeconds, null, false);
        try {
            installImportedScenes(server, chart, completeScenes);
        } catch (IOException | RuntimeException exception) {
            rollbackImportedChart(server, chart, exception);
            throw exception;
        }
        return chart;
    }

    private static void rollbackImportedChart(MinecraftServer server, ChartManifest chart, Throwable failure) {
        try { delete(server, chart); }
        catch (IOException cleanupFailure) { failure.addSuppressed(cleanupFailure); }
    }

    public static String installImportedScenes(MinecraftServer server, ChartManifest chart, List<ImportedScene> scenes) throws IOException {
        List<ImportedScene> importedScenes = scenes == null ? List.of() : scenes.stream()
                .filter(ChartStorage::isCompleteImportedScene)
                .toList();
        return RhythmcMaker.installImportedScenes(server, chart, importedScenes);
    }

    private static boolean isCompleteImportedScene(ImportedScene scene) {
        return scene != null && scene.isAvailable();
    }

    public static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path stagedAudio) throws IOException {
        return importRhythmc3(server, difficultyFile, manifestFile, null, stagedAudio);
    }

    public static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio) throws IOException {
        return importRhythmc3(server, difficultyFile, manifestFile, projectFile, stagedAudio, readAudioDuration(stagedAudio));
    }

    public static ChartManifest importRhythmc3(MinecraftServer server, Path difficultyFile, Path manifestFile, Path projectFile, Path stagedAudio, double audioDuration) throws IOException {
        var files = new Rhythmc3Files(difficultyFile, manifestFile, projectFile, stagedAudio, List.of());
        var chart = prepareRhythmc3(files, audioDuration, RhythmcMaker.defaultDivisionsPerBeat());
        create(server, chart, stagedAudio, audioDuration, null, true);
        return chart;
    }

    /** Parse the complete selection on the import executor before publishing anything to the world. */
    public static ChartManifest prepareRhythmc3(Rhythmc3Files files, double duration, int defaultDivisions)
            throws IOException {
        files.validate();
        if (!Double.isFinite(duration) || duration <= 0) throw new IOException("歌曲时长无效");
        try {
            return parseRhythmc3(files, duration, defaultDivisions);
        } catch (RuntimeException malformed) {
            throw new IOException("3.0 谱面或编辑器数据无效：" + files.difficulty().getFileName(), malformed);
        }
    }

    private static ChartManifest parseRhythmc3(Rhythmc3Files files, double duration, int defaultDivisions)
            throws IOException {
        Path difficultyFile = files.difficulty();
        JsonObject root = readChartDocument(difficultyFile);
        JsonObject meta = root.getAsJsonObject("meta");
        if (meta == null || !meta.has("bpms") || meta.getAsJsonArray("bpms").isEmpty()
                || !root.has("tracks") || !root.get("tracks").isJsonArray())
            throw new IOException("3.0 难度文件缺少 meta.bpms 或 tracks");
        var settings = files.project() == null ? null : MakerProject.read(files.project(), difficultyFile);
        Rhythmc3Files.validateScenes(meta, files.scenes());
        ChartManifest chart = new ChartManifest();
        Map<String, Object> manifest = readYaml(files.manifest());
        if (yamlString(manifest, "name", "").isBlank()) throw new IOException("manifest.yml 缺少歌曲名称");
        if (settings != null && settings.sourceHash() != null) {
            String key = stripExtension(difficultyFile.getFileName().toString()).toLowerCase(java.util.Locale.ROOT);
            Path source = files.project().toAbsolutePath().getParent().resolve(key).resolve(LocalProject.SOURCE);
            chart = MakerRmcd.read(source, settings.sourceHash());
            if (!settings.grid().equals(EditorTrackLayout.of(chart)) || chart.title == null || chart.title.isBlank()
                    || chart.difficulty != null && !chart.difficulty.equals(difficultyFromFile(difficultyFile)))
                throw new IOException("Maker 工程与所选难度或工作区不符");
            MakerRmcd.clearWorldState(chart);
            chart.id = UUID.randomUUID().toString();
            chart.difficulty = difficultyFromFile(difficultyFile);
            chart.durationSeconds = duration;
            chart.trackLength = calculateImportedTrackLength(chart);
            if (chart.tracks.isEmpty()) chart.tracks.add(new ChartManifest.Track(0));
            if (chart.preciseStartBeat != null)
                chart.selectedStartBeat = Math.clamp(Math.round(chart.preciseStartBeat) + 1, 1, chart.beatCount);
            for (String id : referencedSceneNames(chart))
                if (id.startsWith("arena_") && files.scenes().stream().noneMatch(path -> {
                    try { return id.equals(cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage.read(path).manifest().id()); }
                    catch (IOException bad) { return false; }
                })) throw new IOException("Maker 工程缺少引用的场景 " + id);
            return chart;
        }
        chart.id = UUID.randomUUID().toString();
        chart.title = yamlString(manifest, "name", "未命名谱面");
        chart.artist = yamlString(manifest, "composer", "Unknown");
        chart.charter = yamlString(manifest, "charter", yamlString(manifest, "author", "Unknown"));
        chart.alias = yamlString(manifest, "alias", "");
        chart.description = yamlString(manifest, "description", "");
        chart.comments = yamlStringList(manifest, "comments");
        chart.coverItemId =
                coverItemId(
                        yamlString(
                                manifest,
                                "icon",
                                yamlString(manifest, "cover", "minecraft:note_block")));
        chart.version = yamlString(manifest, "version", "1.0");
        chart.difficulty = difficultyFromFile(difficultyFile);
        var grid = settings == null ? EditorTrackLayout.of(EditorTrackLayout.DEFAULT_LANE_COUNT, defaultDivisions)
                : settings.grid();
        grid.applyTo(chart);
        if (meta.has("charters") && !meta.getAsJsonArray("charters").isEmpty())
            chart.charter = meta.getAsJsonArray("charters").get(0).getAsString();
        chart.bpm = 120;
        chart.durationSeconds = duration;
        importRhythmc3Document(chart, root);
        Rhythmc3InitialState.read(meta, chart);
        Rhythmc3EffectTiming.read(chart);
        chart.trackLength = calculateImportedTrackLength(chart);
        if (settings != null) settings.restore(chart);
        return chart;
    }

    static void importRhythmc3Document(ChartManifest chart, JsonObject root) throws IOException {
        JsonObject meta = root.getAsJsonObject("meta");
        if (meta == null) throw new IOException("3.0 难度文件缺少 meta");
        if (meta.has("offset") || meta.has("offsetMillis"))
            chart.offsetMillis =
                    jsonNumber(meta, "offset", jsonNumber(meta, "offsetMillis", chart.offsetMillis))
                            .longValue();
        if (meta.has("level")) chart.level = jsonNumber(meta, "level", chart.level).doubleValue();
        if (meta.has("initial-arena") && meta.get("initial-arena").isJsonPrimitive())
            chart.initialArena = meta.get("initial-arena").getAsString();
        else if (meta.has("initialArena") && meta.get("initialArena").isJsonPrimitive())
            chart.initialArena = meta.get("initialArena").getAsString();
        if (meta.has("bpms") && meta.get("bpms").isJsonArray())
            for (JsonElement valueElement : meta.getAsJsonArray("bpms")) {
            if (!valueElement.isJsonObject()) continue;
            JsonObject value = valueElement.getAsJsonObject();
            double beat = jsonNumber(value, "beat", 0).doubleValue();
            double bpm = jsonNumber(value, "bpm", 120).doubleValue();
            if (bpm > 0) chart.bpms.add(new ChartManifest.BpmEvent(beat, bpm));
        }
        chart.bpms = ChartTiming.sorted(chart.bpms, chart.bpm);
        chart.bpm = chart.bpms.get(0).bpm;
        ChartTiming.Prepared timing = ChartTiming.prepare(chart);
        NoteEntranceAnimation.readDefinitions(chart, root);
        if (root.has("tracks") && root.get("tracks").isJsonArray())
            for (JsonElement trackElement : root.getAsJsonArray("tracks")) {
            if (trackElement.isJsonObject()) importRhythmc3Track(chart, timing, trackElement.getAsJsonObject());
        }
        if (chart.tracks.isEmpty()) chart.tracks.add(new ChartManifest.Track(0));
        ChartManifest.Track primary = chart.tracks.stream().filter(track -> track.id == 0).findFirst().orElse(chart.tracks.get(0));
        chart.speedEvents = primary.speedEvents.stream().map(event -> new ChartManifest.SpeedEvent(event.startBeat, event.endBeat, event.startValue, event.endValue, event.easingType)).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        if (root.has("effects") && root.get("effects").isJsonArray())
            for (JsonElement effect : root.getAsJsonArray("effects"))
                if (effect.isJsonObject())
                    chart.effects.add(Rhythmc3EffectCodec.importEffect(effect.getAsJsonObject()));
        // Each occurrence is an event, including identical effects at the same beat.

    }
    static void importRhythmc3Track(ChartManifest chart, ChartTiming.Prepared timing, JsonObject source) {
        ChartManifest.Track track = new ChartManifest.Track(jsonNumber(source, "id", 0).intValue());
        for (TrackEventChannel channel : TrackEventChannel.values()) {
            channel.setEvents(track, readNumEvents(source, channel.jsonKey()));
        }
        NoteEntranceAnimation.readBinding(chart, track, source);
        chart.tracks.add(track);
        if (!source.has("notes") || !source.get("notes").isJsonArray()) return;
        for (JsonElement sourceElement : source.getAsJsonArray("notes")) {
            if (!sourceElement.isJsonObject()) continue;
            JsonObject noteSource = sourceElement.getAsJsonObject();
            double beat = jsonNumber(noteSource, "beat", 0).doubleValue();
            if (!Double.isFinite(beat)) continue;
            beat = Math.max(0.0, beat);
            ChartManifest.Note note = new ChartManifest.Note();
            note.id = UUID.randomUUID().toString(); note.trackId = track.id;
            note.type = jsonNumber(noteSource, "noteType", 0).intValue();
            note.beat = beat; note.time = timing.beatToSeconds(beat);
            note.holdGroup = jsonNumber(noteSource, "holdGroup", -1).intValue();
            NoteEntranceAnimation.readOverride(note, noteSource);
            readVector(noteSource, "pos", values -> {
                note.sourceX = values[0];
                note.sourceY = values[1];
                note.sourceZ = values[2];
                note.x = values[0];
                note.y = values[1] + noteHeightBase(note.type);
            });
            readVector(
                    noteSource,
                    "scale",
                    values -> {
                        note.scaleX = values[0];
                        note.scaleY = values[1];
                        note.scaleZ = values[2];
                    });
            readVector(
                    noteSource,
                    "rotation",
                    values -> {
                        note.rotationX = values[0];
                        note.rotationY = values[1];
                        note.rotationZ = values[2];
                    });
            note.z = PlaybackCoordinates.editorWorldZAtBeat(chart, note.beat) - 0.5; chart.notes.add(note); chart.totalBeats = Math.max(chart.totalBeats, note.beat);
        }
        cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel.getInstance().initializeRoles(chart);
    }
    private static double noteHeightBase(int type) { return type == 2 ? 65.0 : 66.0; }

    private interface VectorConsumer { void accept(double[] values); }
    private static void readVector(JsonObject object, String name, VectorConsumer consumer) {
        double[] values = {0, 0, 0}; if ("scale".equals(name)) java.util.Arrays.fill(values, 1.0);
        if (object.has(name) && object.get(name).isJsonArray()) { JsonArray array = object.getAsJsonArray(name); for (int index = 0; index < Math.min(3, array.size()); index++) try { values[index] = array.get(index).getAsDouble(); } catch (RuntimeException ignored) {} }
        consumer.accept(values);
    }
    private static List<ChartManifest.NumEvent> readNumEvents(JsonObject source, String key) {
        List<ChartManifest.NumEvent> result = new ArrayList<>(); if (!source.has(key) || !source.get(key).isJsonArray()) return result;
        for (JsonElement element : source.getAsJsonArray(key)) if (element.isJsonObject()) { JsonObject event = element.getAsJsonObject();
                double start = jsonNumber(event, "startBeat", 0).doubleValue(),
                        end = jsonNumber(event, "endBeat", start).doubleValue(),
                        startValue = jsonNumber(event, "startValue", 0).doubleValue(),
                        endValue = jsonNumber(event, "endValue", startValue).doubleValue();
                if (Double.isFinite(start)
                        && Double.isFinite(end)
                        && Double.isFinite(startValue)
                        && Double.isFinite(endValue))
                    result.add(
                            new ChartManifest.NumEvent(
                                    start,
                                    end,
                                    startValue,
                                    endValue,
                                    jsonNumber(event, "easingType", jsonNumber(event, "easing", 0))
                                            .intValue()));
            }
        return result;
    }
    static JsonObject convertRhythmc2ToRhythmc3(JsonObject legacyRoot, String charter, double level, long offsetMillis, String initialArena, int divisionsPerBeat, double bpm) {
        JsonObject root = new JsonObject();
        JsonObject meta = new JsonObject();
        JsonArray charters = new JsonArray();
        charters.add(charter == null || charter.isBlank() ? "Unknown" : charter);
        meta.add("charters", charters);
        meta.addProperty("level", level);
        meta.addProperty("offset", offsetMillis);
        meta.addProperty("flow-speed", 1.0);
        meta.addProperty("bpm", bpm);
        meta.addProperty("initialArena", initialArena == null ? "" : initialArena);
        meta.addProperty("divisionsPerBeat", divisionsPerBeat);
        JsonArray bpms = new JsonArray(); JsonObject bpmEvent = new JsonObject();
        bpmEvent.addProperty("beat", 0.0);
        bpmEvent.addProperty("bpm", bpm);
        bpms.add(bpmEvent);
        meta.add("bpms", bpms);
        root.add("meta", meta);
        JsonObject track = new JsonObject(); track.addProperty("id", 0);
        for (TrackEventChannel channel : TrackEventChannel.values()) track.add(channel.jsonKey(), new JsonArray());
        JsonArray notes = new JsonArray(); int holdGroup = 0;
        if (legacyRoot.has("frames") && legacyRoot.get("frames").isJsonArray())
            for (JsonElement frameElement : legacyRoot.getAsJsonArray("frames")) {
            if (!frameElement.isJsonObject()) continue;
            JsonObject frame = frameElement.getAsJsonObject();
                double judgeTick = jsonNumber(frame, "judge-tick", 0).doubleValue();
                if (!Double.isFinite(judgeTick)
                        || !frame.has("notes")
                        || !frame.get("notes").isJsonArray()) continue;
            for (JsonElement noteElement : frame.getAsJsonArray("notes")) {
                if (!noteElement.isJsonObject()) continue;
                JsonObject source = noteElement.getAsJsonObject();
                    int type =
                            oldNoteType(
                                    source.has("type")
                                            ? source.get("type").getAsString()
                                            : "NOTE_CLICK");
                    int length = Math.max(1, jsonNumber(source, "length", 1).intValue());
                    int group = type == 2 && length > 1 ? holdGroup++ : -1;
                for (int index = 0; index < (type == 2 ? length : 1); index++) {
                    JsonObject note = new JsonObject();
                        note.addProperty("noteType", type);
                        note.addProperty(
                                "beat",
                                snapImportedBeat(
                                        Math.max(0.0, (judgeTick + index) * bpm / 1200.0)));
                    JsonArray position = new JsonArray();
                    if (source.has("pos") && source.get("pos").isJsonArray()) {
                        JsonArray pos = source.getAsJsonArray("pos");
                        position.add(pos.size() > 0 ? pos.get(0).deepCopy() : new com.google.gson.JsonPrimitive(0.0));
                        position.add(pos.size() > 1 ? pos.get(1).deepCopy() : new com.google.gson.JsonPrimitive(0.0));
                        } else if (source.has("pos") && source.get("pos").isJsonPrimitive()) {
                            position.add(source.get("pos"));
                            position.add(0.0); }
                    else { position.add(0.0); position.add(0.0); }
                    position.add(0.0);
                        note.add("pos", position);
                        if (group >= 0) note.addProperty("holdGroup", group);
                        notes.add(note);
                }
            }
        }
        track.add("notes", notes);
        JsonArray tracks = new JsonArray(); tracks.add(track);
        root.add("tracks", tracks);
        JsonArray effects = new JsonArray();
        if (legacyRoot.has("effects") && legacyRoot.get("effects").isJsonArray())
            for (JsonElement effect : legacyRoot.getAsJsonArray("effects"))
                if (effect.isJsonObject()) {
            JsonObject converted = convertRhythmc2Effect(effect.getAsJsonObject(), bpm, divisionsPerBeat); if (converted != null) effects.add(converted);
        }
        root.add("effects", effects); return root;
    }
    private static JsonObject convertRhythmc2Effect(JsonObject old, double bpm, int divisions) {
        String legacy =
                firstJsonString(
                                old,
                                "effect-type",
                                "eventType",
                                firstJsonString(old, "effectType", "type", ""))
                        .toUpperCase(java.util.Locale.ROOT)
                        .replace(" ", "")
                        .replace("_", "")
                        .replace("-", "");
        if (legacy.equals("SPEED") || legacy.equals("JUDGEDOT")) return null;
        String type =
                switch (legacy) {
                    case "REMOVEHOLOGRAM" -> "REMOVE_HOLOGRAM";
                    case "INVERT", "POTION", "POTIONEFFECT", "STATUSEFFECT" -> "EFFECT";
                    case "CLREFFECT" -> "CLEAR_EFFECT";
                    case "COLOR" -> "GLOW_COLOR";
                    case "VISIBLE" -> "HIDE_NOTES";
                    case "TEXT" -> "TEXT_DISPLAY";
                    case "TRANSFORMATIONS" -> "TEXT_DISPLAY_EFFECT";
                    case "CLIENTTIME",
                            "SETCLIENTTIME",
                            "TIMECLIENT",
                            "WORLDTIME",
                            "SETWORLDTIME",
                            "SETTIME" ->
                            "TIME";
                    default -> legacy;
                };
        if (type.isBlank()) return null;
        JsonObject converted = new JsonObject(); converted.addProperty("effectType", type);
        double tick = jsonNumber(old, "start-tick", jsonNumber(old, "beat", 0)).doubleValue();
        converted.addProperty("beat", snapImportedBeat(Math.max(0.0, tick * bpm / 1200.0)));
        JsonObject properties = old.has("properties") && old.get("properties").isJsonObject()
                ? old.getAsJsonObject("properties").deepCopy() : new JsonObject();
        for (var entry : old.entrySet())
            if (!entry.getKey().equals("properties"))
                properties.add(entry.getKey(), entry.getValue().deepCopy());
        properties.remove("effect-type");
        properties.remove("start-tick");
        properties.remove("beat");
        properties.remove("eventType"); properties.remove("effectType");
        if (type.equals("HOLOGRAM")) convertRhythmc2Hologram(properties, old);
        if (type.equals("TEXT_DISPLAY")) convertRhythmc2TextDisplay(properties, old);
        if (type.equals("TEXT_DISPLAY_EFFECT")) {
            String transformation =
                    firstJsonString(
                            old,
                            "type",
                            "transformation",
                            firstJsonString(
                                    properties, "type", "transformation", "LINEAR_TRANSFORMATION"));
            if (transformation.equalsIgnoreCase("REMOVE")) {
                converted.addProperty("effectType", "TEXT_DISPLAY_REMOVE");
            } else {
                convertRhythmc2TextDisplayTransformation(properties, old, transformation);
            }
        }
        if (legacy.equals("INVERT")) {
            properties.addProperty("effectId", 15);
            properties.addProperty("amplifier", 1);
            properties.remove("type");
        }
        if (type.equals("EFFECT") && !properties.has("type") && !properties.has("effectId")) {
            String potion =
                    firstJsonString(
                            old,
                            "effect",
                            "potion",
                            firstJsonString(old, "effect-id", "potion-effect", ""));
            if (potion.isBlank())
                potion =
                        firstJsonString(
                                properties,
                                "effect",
                                "potion",
                                firstJsonString(
                                        properties, "effect-id", "potion-effect", "UNKNOWN"));
            properties.addProperty(
                    "effectId", EffectParameterMigration.getInstance().toEffectId(potion));
        }
        if (type.equals("EFFECT") && properties.has("type")) {
            properties.addProperty(
                    "effectId",
                    EffectParameterMigration.getInstance()
                            .toEffectId(properties.get("type").getAsString()));
            properties.remove("type");
        }
        if (type.equals("EFFECT")
                && properties.has("effectId")
                && properties.get("effectId").isJsonPrimitive()
                && properties.get("effectId").getAsJsonPrimitive().isString()) {
            properties.addProperty(
                    "effectId",
                    EffectParameterMigration.getInstance()
                            .toEffectId(properties.get("effectId").getAsString()));
        }
        if (type.equals("EFFECT")) {
            JsonElement duration =
                    properties.has("durationTicks")
                            ? properties.get("durationTicks")
                            : properties.get("duration");
            if (duration != null && !duration.isJsonNull())
                properties.addProperty(
                        "duration",
                        Math.max(
                                0L,
                                Math.round(
                                        jsonNumber(
                                                                properties,
                                                                properties.has("durationTicks")
                                                                        ? "durationTicks"
                                                                        : "duration",
                                                                0)
                                                        .doubleValue()
                                                * 50.0)));
            properties.remove("durationTicks");
            properties.remove("effect-id");
            properties.remove("potion-effect");
            properties.remove("potion");
            properties.remove("effect");
        }
        if (type.equals("CLEAR_EFFECT")) {
            String effectId =
                    firstJsonString(
                            old,
                            "effect-id",
                            "effect",
                            firstJsonString(properties, "effect-id", "effect", ""));
            properties.remove("effect-id"); properties.remove("effect");
            if (!effectId.isBlank()) { JsonArray effects = new JsonArray(); effects.add(EffectParameterMigration.getInstance().toEffectId(effectId));
                properties.add("effects", effects);
            }
            properties.remove("type");
        }
        if (type.equals("TIME") && (legacy.contains("CLIENTTIME") || legacy.contains("TIMECLIENT")))
            properties.addProperty("client", true);
        if (type.equals("TIME") && (legacy.contains("WORLDTIME") || legacy.equals("SETTIME")))
            properties.addProperty("client", false);
        if (type.equals("TIME")
                && properties.has("duration")
                && !properties.get("duration").isJsonNull())
            properties.addProperty(
                    "duration", jsonNumber(properties, "duration", 0).doubleValue() * 50.0);
        if (type.equals("TIME") && !properties.has("time")) {
            Number time =
                    jsonNumber(
                            properties,
                            "time-of-day",
                            jsonNumber(
                                    properties,
                                    "world-time",
                                    jsonNumber(
                                            properties,
                                            "client-time",
                                            jsonNumber(
                                                    properties,
                                                    "clientTime",
                                                    jsonNumber(properties, "value", 1000)))));
            properties.addProperty("time", time);
        }
        if (legacy.equals("VISIBLE")) {
            JsonElement visible = firstJsonElement(old, properties, "visible");
            properties.addProperty("hidden", visible == null || !visible.getAsBoolean());
            properties.remove("visible");
            JsonElement legacyTypes = firstJsonElement(old, properties, "note-types", "noteTypes");
            JsonArray noteTypes = new JsonArray();
            if (legacyTypes != null) {
                if (legacyTypes.isJsonArray()) for (JsonElement noteType : legacyTypes.getAsJsonArray()) {
                    int value = noteType.isJsonPrimitive() && noteType.getAsJsonPrimitive().isNumber() ? noteType.getAsInt() : oldNoteType(noteType.getAsString());
                        noteTypes.add(
                                switch (value) {
                                    case 1 -> "LOOK";
                                    case 2 -> "HOLD";
                                    case 3 -> "DODGE";
                                    default -> "TAP";
                                });
                } else if (legacyTypes.isJsonPrimitive()) {
                    int value = legacyTypes.getAsJsonPrimitive().isNumber() ? legacyTypes.getAsInt() : oldNoteType(legacyTypes.getAsString());
                    noteTypes.add(
                            switch (value) {
                                case 1 -> "LOOK";
                                case 2 -> "HOLD";
                                case 3 -> "DODGE";
                                default -> "TAP";
                            });
                }
            }
            properties.add("noteTypes", noteTypes);
            JsonElement legacyTracks =
                    firstJsonElement(old, properties, "tracks", "track-ids", "trackIds", "track");
            JsonArray tracks = new JsonArray();
            if (legacyTracks != null) {
                if (legacyTracks.isJsonArray()) for (JsonElement track : legacyTracks.getAsJsonArray()) if (track.isJsonPrimitive()) {
                    try { tracks.add(track.getAsInt()); } catch (RuntimeException ignored) { }
                } else if (legacyTracks.isJsonPrimitive()) {
                    try { tracks.add(legacyTracks.getAsInt()); } catch (RuntimeException ignored) { }
                }
            }
            properties.add("tracks", tracks);
            properties.remove("note-types");
            properties.remove("track-ids");
            properties.remove("trackIds");
            properties.remove("track");
        }
        for (String legacyKey :
                List.of(
                        "effect-type",
                        "eventType",
                        "effectType",
                        "start-tick",
                        "visible",
                        "note-types",
                        "track-ids",
                        "trackIds",
                        "track",
                        "hologram-loc",
                        "hologram-contents",
                        "displayId",
                        "content",
                        "loc",
                        "durationTicks",
                        "effect-id",
                        "potion-effect",
                        "potion",
                        "effect",
                        "time-of-day",
                        "world-time",
                        "client-time",
                        "clientTime",
                        "value")) properties.remove(legacyKey);
        converted.add("properties", properties); return converted;
    }
    private static void convertRhythmc2Hologram(JsonObject properties, JsonObject old) {
        JsonElement legacyLocation = firstJsonElement(old, properties, "hologram-loc");
        JsonElement sourceLocation =
                legacyLocation != null
                        ? legacyLocation
                        : firstJsonElement(old, properties, "location", "loc", "position");
        JsonArray location = vectorArray(sourceLocation, 0.0, 1.5, 0.0);
        if (legacyLocation != null) location.set(1, new com.google.gson.JsonPrimitive(location.get(1).getAsDouble() + 0.5));
        properties.add("location", location);
        String id =
                firstJsonString(
                        old, "id", "displayId", firstJsonString(properties, "id", "displayId", ""));
        properties.addProperty(
                "id",
                id.isBlank()
                        ? "RhyMCGameHologram_" + UUID.randomUUID().toString().replace("-", "")
                        : id);
        JsonElement sourceContents =
                firstJsonElement(old, properties, "hologram-contents", "contents");
        properties.add("contents", stringArray(sourceContents));
        double durationTicks =
                jsonNumber(old, "duration", jsonNumber(properties, "duration", 0)).doubleValue();
        properties.addProperty(
                "duration", durationTicks > 0.0 ? durationTicks * 50.0 : 31_536_000_000L);
    }
    private static void convertRhythmc2TextDisplay(JsonObject properties, JsonObject old) {
        String id =
                firstJsonString(
                        old, "id", "displayId", firstJsonString(properties, "id", "displayId", ""));
        properties.addProperty(
                "id", id.isBlank() ? "text_" + UUID.randomUUID().toString().replace("-", "") : id);
        JsonElement text = firstJsonElement(old, properties, "text", "content");
        applyLegacyText(properties, text == null ? "" : text.getAsString());
        properties.add(
                "position",
                vectorArray(
                        firstJsonElement(old, properties, "position", "loc", "location"),
                        0.0,
                        1.5,
                        0.0));
        properties.add(
                "rotation",
                vectorArray(firstJsonElement(old, properties, "rotation"), 0.0, 0.0, 0.0));
        properties.add(
                "scale", vectorArray(firstJsonElement(old, properties, "scale"), 1.0, 1.0, 1.0));
        if (!properties.has("color") || properties.get("color").isJsonNull())
            properties.addProperty("color", "WHITE");
    }
    private static void convertRhythmc2TextDisplayTransformation(JsonObject properties, JsonObject old, String transformation) {
        String id =
                firstJsonString(
                        old, "id", "displayId", firstJsonString(properties, "id", "displayId", ""));
        properties.addProperty("id", id);
        String normalized =
                transformation == null || transformation.isBlank()
                        ? "LINEAR_TRANSFORMATION"
                        : transformation.toUpperCase(java.util.Locale.ROOT);
        if (normalized.equals("TRANSFORMATION")) normalized = "LINEAR_TRANSFORMATION";
        properties.addProperty("type", normalized);
        switch (normalized) {
            case "BACKGROUND_COLOR" -> {
                JsonElement color = firstJsonElement(old, properties, "color", "backgroundColor");
                if (color != null) properties.add("color", color.deepCopy());
            }
            case "SHADOW" ->
                    properties.addProperty(
                            "shadowed", jsonBoolean(old, properties, "shadowed", "shadow", true));
            case "GLOWING" ->
                    properties.addProperty(
                            "glowing", jsonBoolean(old, properties, "glowing", "glow", true));
            case "TEXT" -> {
                JsonElement text = firstJsonElement(old, properties, "text", "content");
                if (text != null) applyLegacyText(properties, text.getAsString());
                if (!properties.has("color") || properties.get("color").isJsonNull())
                    properties.addProperty("color", "WHITE");
            }
            case "OPACITY" -> {
                JsonElement opacity = firstJsonElement(old, properties, "targetOpacity", "opacity");
                if (opacity == null)
                    opacity = firstArrayElement(firstJsonElement(old, properties, "to"), 0);
                if (opacity != null) properties.add("targetOpacity", opacity.deepCopy());
            }
            case "LINEAR_TRANSFORMATION" -> {
                properties.add(
                        "position",
                        vectorArray(
                                firstJsonElement(old, properties, "position", "to"),
                                0.0,
                                0.0,
                                0.0));
                properties.add(
                        "rotation",
                        rotationArray(
                                firstJsonElement(old, properties, "rotation"),
                                firstJsonElement(old, properties, "rotate")));
                properties.add(
                        "scale",
                        vectorArray(firstJsonElement(old, properties, "scale"), 1.0, 1.0, 1.0));
            }
            default -> properties.addProperty("type", "LINEAR_TRANSFORMATION");
        }
        double durationTicks =
                jsonNumber(old, "duration", jsonNumber(properties, "duration", 0)).doubleValue();
        if (durationTicks > 0.0) properties.addProperty("duration", durationTicks * 50.0);
    }
    private static JsonElement firstJsonElement(JsonObject first, JsonObject second, String... keys) {
        for (String key : keys) {
            if (first != null && first.has(key)) return first.get(key);
            if (second != null && second.has(key)) return second.get(key);
        }
        return null;
    }
    private static JsonElement firstArrayElement(JsonElement element, int index) {
        return element != null && element.isJsonArray() && element.getAsJsonArray().size() > index ? element.getAsJsonArray().get(index) : null;
    }
    private static JsonArray vectorArray(JsonElement source, double defaultX, double defaultY, double defaultZ) {
        JsonArray result = new JsonArray(); result.add(defaultX); result.add(defaultY); result.add(defaultZ);
        if (source == null) return result;
        if (source.isJsonPrimitive() && source.getAsJsonPrimitive().isNumber()) {
            double value = source.getAsDouble(); result.set(0, new com.google.gson.JsonPrimitive(value)); result.set(1, new com.google.gson.JsonPrimitive(value)); result.set(2, new com.google.gson.JsonPrimitive(value)); return result;
        }
        if (!source.isJsonArray()) return result;
        JsonArray sourceArray = source.getAsJsonArray();
        for (int index = 0; index < Math.min(3, sourceArray.size()); index++) if (sourceArray.get(index).isJsonPrimitive() && sourceArray.get(index).getAsJsonPrimitive().isNumber()) result.set(index, sourceArray.get(index).deepCopy());
        return result;
    }
    private static JsonArray rotationArray(JsonElement rotation, JsonElement rotate) {
        if (rotation != null) return vectorArray(rotation, 0.0, 0.0, 0.0);
        JsonArray result = new JsonArray(); result.add(0.0); result.add(0.0); result.add(rotate != null && rotate.isJsonPrimitive() && rotate.getAsJsonPrimitive().isNumber() ? rotate.getAsDouble() : 0.0); return result;
    }
    private static JsonArray stringArray(JsonElement source) {
        JsonArray result = new JsonArray();
        if (source == null) return result;
        if (source.isJsonPrimitive()) { result.add(source.getAsString()); return result; }
        if (!source.isJsonArray()) return result;
        for (JsonElement value : source.getAsJsonArray()) if (value.isJsonPrimitive()) result.add(value.getAsString());
        return result;
    }
    private static boolean jsonBoolean(JsonObject first, JsonObject second, String firstKey, String secondKey, boolean fallback) {
        JsonElement value = firstJsonElement(first, second, firstKey, secondKey);
        try { return value != null ? value.getAsBoolean() : fallback; } catch (RuntimeException ignored) { return fallback; }
    }
    private static String normalizeWeather(String value) {
        String normalized =
                value == null
                        ? "CLEAR"
                        : value.trim()
                                .toUpperCase(java.util.Locale.ROOT)
                                .replace('-', '_')
                                .replace(' ', '_');
        return switch (normalized) {
            case "", "不设置", "UNSET" -> "UNSET";
            case "CLEAR", "SUNNY" -> "CLEAR";
            case "RAIN", "DOWNFALL" -> "RAIN";
            case "THUNDER", "THUNDERSTORM", "STORM" -> "THUNDER";
            case "SNOW", "SNOWY" -> "SNOW";
            default -> "CLEAR";
        };
    }
    private static int oldNoteType(String type) {
        return switch (type == null ? "" : type.toUpperCase(java.util.Locale.ROOT)) {
            case "NOTE_LOOK" -> 1;
            case "NOTE_HOLD" -> 2;
            case "NOTE_DO_NOT_CLICK" -> 3;
            default -> 0;
        };
    }
    private static String firstJsonString(JsonObject object, String first, String second, String fallback) {
        if (object.has(first) && object.get(first).isJsonPrimitive() && !object.get(first).getAsString().isBlank()) return object.get(first).getAsString();
        if (object.has(second) && object.get(second).isJsonPrimitive() && !object.get(second).getAsString().isBlank()) return object.get(second).getAsString();
        return fallback;
    }
    private static String stripExtension(String name) { int dot = name.lastIndexOf('.'); return dot > 0 ? name.substring(0, dot) : name; }
    private static String coverItemId(String value) {
        if (value == null || value.isBlank()) return "minecraft:note_block";
        String normalized = value.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
        return normalized.contains(":") ? normalized : "minecraft:" + normalized;
    }
    private static JsonObject readChartDocument(Path file) throws IOException {
        // Identify Zstandard from the same stream used by the parser. Neither
        // the packed file nor the entire decompressed text needs a second copy.
        try (var source = new java.io.BufferedInputStream(Files.newInputStream(file))) {
            source.mark(4);
            boolean zstd = source.read() == 0x28 && source.read() == 0xB5
                    && source.read() == 0x2F && source.read() == 0xFD;
            source.reset();
            try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(
                    zstd ? new ZstdInputStream(source) : source, StandardCharsets.UTF_8))) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (com.google.gson.JsonParseException | IllegalStateException failure) {
            throw new IOException("无法解析谱面 " + file.getFileName(), failure);
        }
    }
    @SuppressWarnings("unchecked")
    private static Map<String, Object> readYaml(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            var options = new org.yaml.snakeyaml.LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Object value = new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(options)).load(input);
            return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
        } catch (RuntimeException exception) {
            throw new IOException("无法解析 YAML：" + file.getFileName(), exception);
        }
    }
    private static String yamlString(Map<String, Object> values, String key, String fallback) { Object value = values.get(key); return value == null || value.toString().isBlank() ? fallback : value.toString(); }
    private static List<String> yamlStringList(Map<String, Object> values, String key) { Object value = values.get(key); if (!(value instanceof List<?> list)) return new ArrayList<>(); return list.stream().filter(java.util.Objects::nonNull).map(Object::toString).map(String::trim).filter(item -> !item.isBlank()).collect(java.util.stream.Collectors.toCollection(ArrayList::new)); }
    private static String sceneKey(Path file, String fallback) {
        try {
            return yamlString(readYaml(file), "name", fallback);
        } catch (IOException ignored) { return fallback; }
    }
    private static Number jsonNumber(JsonObject object, String key, Number fallback) { try { return object.has(key) ? object.get(key).getAsDouble() : fallback; } catch (RuntimeException ignored) { return fallback; } }
    static String difficultyFromFile(Path file) { String name = file.getFileName().toString().toLowerCase();
        return name.startsWith("nether")
                ? "NR"
                : name.startsWith("end") ? "ED" : name.startsWith("void") ? "VD" : "WD";
    }
    private static double snapImportedBeat(double beat) {
        if (!Double.isFinite(beat)) return 0.0;
        double target = Math.max(0.0, beat);
        double nearest = Math.rint(target);
        double smallestError = Math.abs(nearest - target);
        for (int denominator = 2; denominator <= 32; denominator++) {
            double candidate = Math.rint(target * denominator) / denominator;
            double error = Math.abs(candidate - target);
            if (error < smallestError) {
                nearest = candidate;
                smallestError = error;
            }
        }
        return nearest;
    }

    private static int calculateImportedTrackLength(ChartManifest chart) {
        double contentBeats = chart.notes == null ? 0.0 : chart.notes.stream()
                .filter(java.util.Objects::nonNull)
                .mapToDouble(note -> note.beat)
                .filter(Double::isFinite)
                .max()
                .orElse(0.0);
        if (chart.effects != null) {
            contentBeats =
                    Math.max(
                            contentBeats,
                            chart.effects.stream()
                                    .filter(java.util.Objects::nonNull)
                                    .mapToDouble(
                                            effect ->
                                                    effect.has("beat")
                                                            ? effect.get("beat").getAsDouble()
                                                            : 0.0)
                                    .filter(Double::isFinite)
                                    .max()
                                    .orElse(0.0));
        }
        double durationBeats = chart.durationSeconds > 0 && chart.bpm > 0
                ? ChartTiming.secondsToBeat(chart, chart.durationSeconds) : 0.0;
        double beats = Math.max(1.0, Math.max(contentBeats, durationBeats));
        chart.totalBeats = beats;
        chart.beatCount = Math.max(1, (int) Math.ceil(beats));
        return Math.max(8, chart.beatCount * Math.max(1, Math.min(32, chart.divisionsPerBeat)));
    }
    private static void ensureDefaultTrackSpeed(ChartManifest chart) {
        if (chart.tracks == null) chart.tracks = new ArrayList<>();
        ChartManifest.Track defaultTrack = chart.tracks.stream()
                .filter(track -> track != null && track.id == 0)
                .findFirst()
                .orElseGet(() -> {
                    ChartManifest.Track created = new ChartManifest.Track(0);
                                    created.unitSpeedInGaps = true;
                    chart.tracks.add(created);
                    return created;
                });
        double endBeat = Math.max(1.0, Math.max(chart.totalBeats,
                chart.durationSeconds > 0.0 ? ChartTiming.secondsToBeat(chart, chart.durationSeconds) : 0.0));
        for (ChartManifest.Track track : chart.tracks) {
            if (track == null) continue;
            if (track.speedEvents == null) track.speedEvents = new ArrayList<>();
            if (track.speedEvents.isEmpty() && !track.unitSpeedInGaps)
                track.speedEvents.add(new ChartManifest.NumEvent(0.0, endBeat, 1.0, 1.0, 0));
        }
        if (defaultTrack.speedEvents == null) defaultTrack.speedEvents = new ArrayList<>();
        chart.speedEvents = defaultTrack.speedEvents.stream()
                .map(event -> new ChartManifest.SpeedEvent(event.startBeat, event.endBeat, event.startValue, event.endValue, event.easingType))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    }
    private static void applyLegacyText(JsonObject properties, String source) {
        String value = source == null ? "" : source;
        String color = null;
        java.util.regex.Matcher colorMatcher =
                java.util.regex.Pattern.compile("&([0-9a-fA-F])").matcher(value);
        if (colorMatcher.find())
            color =
                    switch (Character.toLowerCase(colorMatcher.group(1).charAt(0))) {
                        case '0' -> "BLACK";
                        case '1' -> "DARK_BLUE";
                        case '2' -> "DARK_GREEN";
                        case '3' -> "DARK_AQUA";
                        case '4' -> "DARK_RED";
                        case '5' -> "DARK_PURPLE";
                        case '6' -> "GOLD";
                        case '7' -> "GRAY";
                        case '8' -> "DARK_GRAY";
                        case '9' -> "BLUE";
                        case 'a' -> "GREEN";
                        case 'b' -> "AQUA";
                        case 'c' -> "RED";
                        case 'd' -> "LIGHT_PURPLE";
                        case 'e' -> "YELLOW";
                        case 'f' -> "WHITE";
                        default -> null;
                    };
        value = value.replaceAll("&[0-9a-fA-Fk-oK-ORr]", "");
        value = value.replaceAll("<[^>]*>", "");
        properties.addProperty("text", value);
        if (color != null) properties.addProperty("color", color);
    }

    public static void create(MinecraftServer server, ChartManifest chart, Path stagedAudio) throws IOException {
        create(server, chart, stagedAudio, readAudioDuration(stagedAudio));
    }

    public static void create(MinecraftServer server, ChartManifest chart, Path stagedAudio, double audioDuration) throws IOException {
        create(server, chart, stagedAudio, audioDuration, null);
    }

    public static void create(MinecraftServer server, ChartManifest chart, Path stagedAudio, double audioDuration,
                              UUID operationPlayerId) throws IOException {
        create(server, chart, stagedAudio, audioDuration, operationPlayerId, true);
    }

    private static void create(MinecraftServer server, ChartManifest chart, Path stagedAudio, double audioDuration,
                               UUID operationPlayerId, boolean ensureReferencedScenes) throws IOException {
        if (chart.id == null || chart.id.isBlank()) chart.id = UUID.randomUUID().toString();
        if (chart.title == null || chart.title.isBlank()) throw new IOException("歌曲名称不能为空");
        if (chart.version == null || chart.version.isBlank()) chart.version = "1.0";
        if (chart.coverItemId == null || chart.coverItemId.isBlank())
            throw new IOException("必须选择曲绘物品");
        if (chart.difficulty == null || chart.difficulty.isBlank()) throw new IOException("必须选择难度");
        if (chart.bpm <= 0) throw new IOException("BPM 必须大于 0");
        if (chart.level < 0) throw new IOException("定数不能小于 0");
        if (chart.divisionsPerBeat <= 0) chart.divisionsPerBeat = RhythmcMaker.defaultDivisionsPerBeat();
        EditorTrackLayout.of(chart).applyTo(chart);
        if (stagedAudio == null || !Files.exists(stagedAudio)) throw new IOException("必须上传歌曲文件");

        String extension = extensionOf(stagedAudio.getFileName().toString());
        if (!Double.isFinite(audioDuration) || audioDuration < 0) throw new IOException("歌曲时长无效");
        chart.durationSeconds = audioDuration;
        calculateImportedTrackLength(chart);
        ensureDefaultTrackSpeed(chart);
        chart.audioFile = "audio." + extension;
        chart.lastEdited = "";
        Path localDirectory = chartDirectory(server, chart.id);
        if (Files.exists(localDirectory)) throw new IOException("谱面编号已存在，拒绝覆盖已有谱面");
        Files.createDirectories(localDirectory.getParent());
        Files.createDirectory(localDirectory);
        try {
            Files.move(stagedAudio, Files.createDirectories(localDirectory.resolve("audio")).resolve(chart.audioFile));
            writeLocalChart(server, chart);
            if (ensureReferencedScenes) {
                RhythmcMaker.queueOpeningStage(server, chart);
            }
        } catch (IOException | RuntimeException exception) {
            try { deleteTree(localDirectory); }
            catch (IOException cleanupFailure) { exception.addSuppressed(cleanupFailure); }
            throw exception;
        }
    }

    public static Path effectScenesDirectory(MinecraftServer server, String chartId) throws IOException {
        if (chartId == null || chartId.isBlank()) throw new IOException("谱面编号无效");
        Path directory = chartDirectoryPath(server, chartId).resolve("arenas");
        Files.createDirectories(directory);
        return directory;
    }
    private static double readAudioDuration(Path audio) throws IOException {
        Path executable = extractFfprobe();
        Process process =
                new ProcessBuilder(
                                executable.toString(),
                                "-v",
                                "error",
                                "-show_entries",
                                "format=duration",
                                "-of",
                                "default=noprint_wrappers=1:nokey=1",
                                audio.toAbsolutePath().toString())
                        .redirectErrorStream(true)
                        .start();
        String output;
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            output = reader.lines().reduce("", (left, right) -> left + right + "\n");
        }
        try {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("读取音频时长超时");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("读取音频时长被中断", exception);
        }
        if (process.exitValue() != 0) throw new IOException("FFmpeg 无法识别该音频文件");
        try {
            double duration = Double.parseDouble(output.trim());
            if (!Double.isFinite(duration) || duration <= 0) throw new NumberFormatException();
            return duration;
        } catch (NumberFormatException exception) {
            throw new IOException("无法读取音频时间长度");
        }
    }

    public static double audioDuration(Path audio) throws IOException {
        return readAudioDuration(audio);
    }


    private static Path extractFfprobe() throws IOException {
        if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
            throw new IOException("当前版本仅内置 Windows x64 音频解析组件");
        }
        String resource = "rhythmc_maker/native/windows-x86_64/ffprobe.exe";
        Path directory = Path.of(System.getProperty("java.io.tmpdir"), "rhythmc-maker", "native");
        Files.createDirectories(directory);
        Path executable = directory.resolve("ffprobe.exe");
        java.net.URL bundledResource = ChartStorage.class.getClassLoader().getResource(resource);
        if (bundledResource == null) throw new IOException("Mod 内置 FFmpeg 组件缺失");
        long bundledSize = bundledResource.openConnection().getContentLengthLong();
        if (Files.isRegularFile(executable) && Files.size(executable) == bundledSize) return executable;
        Path temporary = directory.resolve("ffprobe.exe.part");
        try (InputStream input = bundledResource.openStream()) {
            Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(temporary, executable, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        executable.toFile().setExecutable(true);
        return executable;
    }
    /** Resolve the world on its owning thread. Writers use no Minecraft APIs and
     * never recreate a chart deleted while an older snapshot was queued. */
    public static Writer writer(MinecraftServer server, String id) {
        if (id == null || !id.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("谱面编号无效");
        return new Writer(server.getSavePath(WorldSavePath.ROOT).resolve(ROOT_FOLDER)
                .resolve("projects").resolve(id).toAbsolutePath().normalize());
    }

    public static final class Writer {
        private final Path directory;
        private long committed = -1;

        Writer(Path directory) { this.directory = directory; }

        /** A synchronous operation may finish before a previously enqueued autosave. */
        public synchronized void save(long revision, ChartManifest snapshot) throws IOException {
            if (!directory.getFileName().toString().equals(snapshot.id)) throw new IOException("谱面写入目标不匹配");
            if (revision < committed) return;
            LocalProject.saveExisting(directory, snapshot);
            committed = revision;
        }
    }

    public static void update(MinecraftServer server, ChartManifest chart) throws IOException {
        if (chart == null
                || chart.id == null
                || chart.id.isBlank()
                || !chart.id.matches("[a-zA-Z0-9_-]+")) {
            throw new IOException("谱面编号无效");
        }
        migrateLegacyChart(server, chart.id);
        writeLocalChart(server, chart);
    }

    public static void updateMetadata(MinecraftServer server, ChartManifest metadata) throws IOException {
        if (metadata == null
                || metadata.id == null
                || metadata.id.isBlank()
                || !metadata.id.matches("[a-zA-Z0-9_-]+")) {
            throw new IOException("谱面编号无效");
        }
        migrateLegacyChart(server, metadata.id);
        LocalProject.updateMetadata(chartDirectory(server, metadata.id), metadata);
    }

    public static void applyMetadata(ChartManifest source, ChartManifest target) {
        target.title = source.title; target.artist = source.artist; target.charter = source.charter;
        target.alias = source.alias; target.description = source.description;
        target.comments = source.comments == null ? new ArrayList<>() : new ArrayList<>(source.comments);
        target.initialTime = source.initialTime; target.initialWeather = source.initialWeather;
        target.initialGlowColor = source.initialGlowColor; target.bpm = source.bpm;
        target.bpms = source.bpms == null ? new ArrayList<>() : source.bpms.stream()
                .map(event -> new ChartManifest.BpmEvent(event.beat, event.bpm)).toList();
        target.offsetMillis = source.offsetMillis; target.difficulty = source.difficulty; target.level = source.level;
        target.coverItemId = source.coverItemId; target.version = source.version;
        target.selectedStartBeat = source.selectedStartBeat;
        target.preciseStartBeat = source.preciseStartBeat;
    }

    public static ChartManifest find(MinecraftServer server, String chartId) throws IOException {
        if (chartId != null && ("setting".equalsIgnoreCase(chartId) || "charts".equalsIgnoreCase(chartId)
                || "manifests".equalsIgnoreCase(chartId) || "audio".equalsIgnoreCase(chartId)
                || "imports".equalsIgnoreCase(chartId) || "exports".equalsIgnoreCase(chartId)
                || "scene-editors".equalsIgnoreCase(chartId) || "scenes".equalsIgnoreCase(chartId))) return null;
        Path localManifest = localManifestPath(server, chartId);
        if (LocalProject.exists(localManifest.getParent()))
            return parseLocalChart(server, chartId);
        migrateLegacyChart(server, chartId);
        if (Files.isRegularFile(localManifest)) return parseLocalChart(server, chartId);
        Path path = manifestPath(server, chartId);
        if (!Files.exists(path)) {
            Path backup = backupPath(path);
            if (!Files.exists(backup)) return null;
            try {
                return parseManifest(backup);
            } catch (IOException | RuntimeException exception) {
                throw chartReadException(path, exception, null);
            }
        }
        try {
            return parseManifest(path);
        } catch (IOException | RuntimeException exception) {
            Path backup = backupPath(path);
            if (!Files.exists(backup)) throw chartReadException(path, exception, null);
            try {
                ChartManifest recovered = parseManifest(backup);
                if (recovered == null) throw new IOException("备份谱面为空");
                return recovered;
            } catch (IOException | RuntimeException backupException) {
                throw chartReadException(path, exception, backupException);
            }
        }
    }

    public static ChartManifest findByDimensionId(MinecraftServer server, String dimensionId) throws IOException {
        if (dimensionId == null || dimensionId.isBlank()) return null;
        Path chartRoot = root(server);
        Path projects = chartRoot.resolve("projects");
        if (Files.isDirectory(projects)) try (var entries = Files.list(projects)) {
            for (var dir : entries.filter(Files::isDirectory).toList()) {
                String id = dir.getFileName().toString();
                if (id.matches("[a-zA-Z0-9_-]+") && cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager
                        .stableDimensionId(id).equals(dimensionId)) return find(server, id);
            }
        }
        try (var entries = Files.list(chartRoot)) {
            Path chartDirectory = entries.filter(Files::isDirectory)
                    .filter(path -> cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.stableDimensionId(
                            path.getFileName().toString()).equals(dimensionId))
                    .findFirst()
                    .orElse(null);
            if (chartDirectory != null) return find(server, chartDirectory.getFileName().toString());
        }
        Path manifests = chartRoot.resolve("manifests");
        if (Files.isDirectory(manifests)) try (var entries = Files.list(manifests)) {
            Path manifest = entries.filter(path -> path.getFileName().toString().endsWith(".json"))
                    .filter(path -> cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.stableDimensionId(
                            stripExtension(path.getFileName().toString())).equals(dimensionId))
                    .findFirst()
                    .orElse(null);
            if (manifest != null) return parseManifest(manifest);
        }
        return null;
    }

    public record RefreshedChart(ChartManifest chart, java.nio.file.attribute.FileTime modified, long bytes) {}

    /** Read a committed project and its change stamp under the same lock used by autosave.
     * The caller resolves the world root before submitting the file task. */
    public static RefreshedChart readForRefresh(Path root, String dimension, String chartId) throws IOException {
        Path projects = root.resolve("projects");
        if (chartId == null && Files.isDirectory(projects)) {
            try (var dirs = Files.list(projects)) {
                chartId = dirs.filter(Files::isDirectory).map(dir -> dir.getFileName().toString())
                        .filter(id -> id.matches("[a-zA-Z0-9_-]+")
                                && cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.stableDimensionId(id).equals(dimension))
                        .findFirst().orElse(null);
            }
        }
        if (chartId == null || !chartId.matches("[a-zA-Z0-9_-]+")
                || !cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.stableDimensionId(chartId).equals(dimension)) return null;
        Path dir = projects.resolve(chartId);
        synchronized (LocalProject.class) {
            var chart = LocalProject.read(dir);
            if (!chartId.equals(chart.id)) throw new IOException("工程目录与谱面编号不一致");
            var attributes = Files.readAttributes(dir.resolve(LocalProject.INDEX), java.nio.file.attribute.BasicFileAttributes.class);
            return new RefreshedChart(chart, attributes.lastModifiedTime(), attributes.size());
        }
    }

    public static java.nio.file.attribute.BasicFileAttributes manifestAttributes(MinecraftServer server, String chartId) throws IOException {
        return Files.readAttributes(localManifestPath(server, chartId), java.nio.file.attribute.BasicFileAttributes.class);
    }

    public static void delete(MinecraftServer server, ChartManifest chart) throws IOException {
        if (chart == null
                || chart.id == null
                || chart.id.isBlank()
                || !chart.id.matches("[a-zA-Z0-9_-]+")) {
            throw new IOException("谱面编号无效");
        }
        migrateLegacyChart(server, chart.id);
        Path directory = chartDirectory(server, chart.id);
        synchronized (LocalProject.class) { deleteTree(directory); }
        Files.deleteIfExists(manifestPath(server, chart.id));
        Files.deleteIfExists(chartDocumentPath(server, chart.id));
    }

    public static ChartManifest duplicate(MinecraftServer server, ChartManifest source) throws IOException {
        if (source == null || source.id == null || source.id.isBlank())
            throw new IOException("原谱面无效");
        ChartManifest original = find(server, source.id);
        if (original == null) throw new IOException("原谱面不存在");
        ChartManifest copy = copy(original);
        MakerRmcd.clearWorldState(copy);
        copy.id = UUID.randomUUID().toString();
        copy.title = (original.title == null ? "未命名谱面" : original.title) + "-副本";
        copy.playbackStageInitialized = false;
        copy.editorTrackBuiltLength = 0;
        copy.editorTrackBuiltLaneCount = 0;
        copy.editorTrackBuiltDivisionsPerBeat = 0;
        copy.editorTrackBuiltHeight = 0;
        copy.editorTrackStyleStamp = null;
        Path sourceDirectory = chartDirectory(server, original.id);
        Path targetDirectory = chartDirectory(server, copy.id);
        if (!Files.isDirectory(sourceDirectory)) throw new IOException("原谱面文件不完整");
        try (var paths = Files.walk(sourceDirectory)) {
            for (Path path : paths.toList()) {
                Path relative = sourceDirectory.relativize(path);
                if (relative.getNameCount() > 0 && !relative.toString().isEmpty()
                        && !relative.startsWith("audio") && !relative.startsWith("arenas")) continue;
                Path target = targetDirectory.resolve(relative).normalize();
                if (!target.startsWith(targetDirectory.normalize()))
                    throw new IOException("复制路径无效");
                if (Files.isDirectory(path)) Files.createDirectories(target);
                else Files.copy(path, target, StandardCopyOption.COPY_ATTRIBUTES);
            }
        } catch (IOException | RuntimeException exception) {
            deleteTree(targetDirectory);
            throw exception;
        }
        try {
            writeLocalChart(server, copy);
            return copy;
        } catch (IOException | RuntimeException exception) {
            deleteTree(targetDirectory);
            throw exception;
        }
    }

    public static Path root(MinecraftServer server) throws IOException {
        Path root = server.getSavePath(WorldSavePath.ROOT).resolve(ROOT_FOLDER);
        Files.createDirectories(root);
        return root;
    }

    public static Path audioPath(MinecraftServer server, ChartManifest chart) throws IOException {
        if (chart == null || chart.audioFile == null || chart.audioFile.isBlank())
            throw new IOException("audio missing");
        if (!chart.audioFile.matches("[a-zA-Z0-9_-]+[.][a-zA-Z0-9]+")) throw new IOException("invalid audio name");
        Path local = chartDirectoryPath(server, chart.id).resolve("audio").resolve(chart.audioFile).toAbsolutePath().normalize();
        if (Files.isRegularFile(local)) return local;
        Path audioRoot = audioDirectory(server).toAbsolutePath().normalize();
        Path legacy = audioRoot.resolve(chart.audioFile).normalize();
        if (!legacy.startsWith(audioRoot)) throw new IOException("invalid audio path");
        return legacy;
    }

    public static Path temporaryDirectory(MinecraftServer server) throws IOException {
        Path directory = root(server).resolve(TEMP_FOLDER);
        Files.createDirectories(directory);
        return directory;
    }
    public static Path chartDirectoryPath(MinecraftServer server, String chartId) throws IOException {
        migrateLegacyChart(server, chartId);
        return chartDirectory(server, chartId);
    }

    private static Path manifestsDirectory(MinecraftServer server) throws IOException {
        return root(server).resolve("manifests");
    }

    private static Path audioDirectory(MinecraftServer server) throws IOException {
        return root(server).resolve("audio");
    }

    private static Path importsDirectory(MinecraftServer server) throws IOException {
        Path directory = root(server).resolve("imports");
        Files.createDirectories(directory);
        return directory;
    }
    private static Path chartDirectory(MinecraftServer server) throws IOException {
        return root(server).resolve("charts");
    }

    private static Path manifestPath(MinecraftServer server, String chartId) throws IOException {
        return manifestsDirectory(server).resolve(chartId + ".json");
    }

    private static Path chartDocumentPath(MinecraftServer server, String chartId) throws IOException {
        return chartDirectory(server).resolve(chartId + ".rmcc");
    }

    private static Path chartDirectory(MinecraftServer server, String chartId) throws IOException {
        if (chartId == null || !chartId.matches("[a-zA-Z0-9_-]+")) throw new IOException("谱面目录无效");
        Path base = root(server).resolve("projects").toAbsolutePath().normalize();
        Path directory = base.resolve(chartId).normalize();
        if (!directory.startsWith(base)) throw new IOException("谱面目录无效");
        return directory;
    }

    private static Path localManifestPath(MinecraftServer server, String chartId) throws IOException {
        return chartDirectory(server, chartId).resolve(LocalProject.INDEX);
    }

    private static void readManifest(Path path, List<ChartManifest> charts) {
        try {
            ChartManifest chart = parseManifest(path);
            if (chart != null && chart.id != null) charts.add(chart);
        } catch (IOException | RuntimeException exception) {
            try {
                ChartManifest backup = parseManifest(backupPath(path));
                if (backup != null && backup.id != null) charts.add(backup);
            } catch (IOException | RuntimeException ignored) {
            }
        }
    }

    private static void writeManifest(Path path, ChartManifest chart) throws IOException {
        writeJsonAtomically(path, GSON.toJson(metadataOnly(chart)));
    }

    private static void writeChartDocument(Path path, ChartManifest chart) throws IOException {
        String document = serializeChartDocument(chart);
        writeJsonAtomically(
                path.resolveSibling("editor.rmcd"),
                cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft.serialize(chart));
        writeJsonAtomically(path, document);
    }

    private static void writeLocalChart(MinecraftServer server, ChartManifest chart) throws IOException {
        LocalProject.save(chartDirectory(server, chart.id), chart);
    }

    static ChartManifest metadataOnly(ChartManifest source) {
        ChartManifest metadata = new ChartManifest();
        metadata.id = source.id;
        metadata.partialSnapshot = true;
        metadata.title = source.title;
        metadata.artist = source.artist;
        metadata.charter = source.charter;
        metadata.alias = source.alias;
        metadata.description = source.description;
        metadata.comments = source.comments == null ? new ArrayList<>() : new ArrayList<>(source.comments);
        metadata.bpm = source.bpm;
        metadata.editorBpmAtStart = source.editorBpmAtStart;
        if (source.bpms != null) for (var bpm : source.bpms)
            metadata.bpms.add(bpm == null ? null : new ChartManifest.BpmEvent(bpm.beat, bpm.bpm));
        metadata.offsetMillis = source.offsetMillis;
        metadata.playbackStageInitialized = source.playbackStageInitialized;
        metadata.sceneImportIncomplete = source.sceneImportIncomplete;
        metadata.difficulty = source.difficulty;
        metadata.level = source.level;
        metadata.divisionsPerBeat = source.divisionsPerBeat;
        metadata.laneCount = source.laneCount;
        metadata.trackHeight = source.trackHeight;
        metadata.beatsPerMeasure = source.beatsPerMeasure;
        metadata.coverItemId = source.coverItemId;
        metadata.version = source.version;
        metadata.initialTime = source.initialTime;
        metadata.initialWeather = source.initialWeather;
        metadata.initialGlowColor = source.initialGlowColor;
        metadata.audioFile = source.audioFile;
        metadata.lastEdited = source.lastEdited;
        metadata.durationSeconds = source.durationSeconds;
        metadata.totalBeats = source.totalBeats;
        metadata.beatCount = source.beatCount;
        metadata.trackLength = source.trackLength;
        metadata.editorTrackBuiltLength = source.editorTrackBuiltLength;
        metadata.editorTrackBuiltLaneCount = source.editorTrackBuiltLaneCount;
        metadata.editorTrackBuiltDivisionsPerBeat = source.editorTrackBuiltDivisionsPerBeat;
        metadata.editorTrackBuiltHeight = source.editorTrackBuiltHeight;
        metadata.editorTrackStyleStamp = source.editorTrackStyleStamp;
        metadata.dimensionId = source.dimensionId;
        metadata.selectedStartBeat = source.selectedStartBeat;
        metadata.preciseStartBeat = source.preciseStartBeat;
        metadata.authoring = Authoring.copy(source.authoring);
        metadata.noteDisplayRevision = source.noteDisplayRevision;
        metadata.noteDisplayCleanupTrackLength = source.noteDisplayCleanupTrackLength;
        metadata.noteDisplayCleanupLaneCount = source.noteDisplayCleanupLaneCount;
        metadata.effectEditorLayout = source.effectEditorLayout;
        metadata.initialArena = source.initialArena;
        metadata.arenaBindings = source.arenaBindings == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(source.arenaBindings);
        metadata.noteAnimations = source.noteAnimations;
        metadata.editorActiveTrack = source.editorActiveTrack;
        metadata.editorNextTrackId = source.editorNextTrackId;
        metadata.tracks = new ArrayList<>();
        metadata.notes = new ArrayList<>();
        metadata.effects = new ArrayList<>();
        metadata.speedEvents = new ArrayList<>();
        return metadata;
    }

    /** Detached fields used by the chart menu and note editor. Only a full
     * chart snapshot may be exported or used to replace the project. */
    private static ChartManifest editorMetadata(ChartManifest source) {
        ChartManifest snapshot = metadataOnly(source);
        snapshot.effectEditorLayout = null;
        snapshot.noteAnimations = new java.util.LinkedHashMap<>();
        return snapshot;
    }

    public record MenuData(ChartManifest chart, boolean fractional, double maximumY, double maximumAbsoluteX) {}

    public static MenuData menuData(ChartManifest source) {
        boolean fractional = false;
        double x = 0, y = 0;
        if (source.notes != null) for (var note : source.notes) {
            if (note == null || note.visualOnly) continue;
            if (Math.abs(note.z - Math.rint(note.z)) > 1e-6) fractional = true;
            x = Math.max(x, Math.abs(note.x));
            if (note.type != 2) y = Math.max(y, note.y);
        }
        return new MenuData(editorMetadata(source), fractional, y, x);
    }

    public static ChartManifest noteEditingSnapshot(ChartManifest source, ChartManifest.Note selected) {
        ChartManifest snapshot = editorMetadata(source);
        java.util.List<ChartManifest.Note> notes = selected.holdGroup < 0
                ? java.util.List.of(selected)
                : HoldGroupRules.members(source, selected.trackId, selected.holdGroup);
        snapshot.notes = notes.stream().map(ChartStorage::copyNote).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        return snapshot;
    }

    static ChartManifest.Note copyNote(ChartManifest.Note source) {
        return source == null ? null : NoteChanges.copy(source);
    }

    public static List<String> referencedSceneNames(ChartManifest chart) throws IOException {
        List<String> names = new ArrayList<>();
        if (chart == null) return names;
        if (chart.initialArena != null && !chart.initialArena.isBlank()) names.add(chart.initialArena);
        if (chart.effects == null) return names;
        for (JsonObject effect : chart.effects) {
            if (effect == null) continue;
            JsonObject properties =
                    effect.has("properties") && effect.get("properties").isJsonObject()
                            ? effect.getAsJsonObject("properties")
                            : effect;
            String eventType = firstJsonString(effect, "effectType", "eventType", "");
            if (!eventType.equalsIgnoreCase("ARENA") && !eventType.equalsIgnoreCase("CHANGE_ARENA"))
                continue;
            if (!properties.has("arena")
                    || !properties.get("arena").isJsonPrimitive()
                    || !properties.getAsJsonPrimitive("arena").isString()) {
                throw new IOException("场景引用无效：ARENA 特效缺少非空字符串 arena");
            }
            String name = properties.get("arena").getAsString().trim();
            if (name.isBlank()) throw new IOException("场景引用无效：ARENA 特效的 arena 不能为空");
            if (!names.contains(name)) names.add(name);
        }
        return names;
    }

    public static List<String> referencedDisplayNames(ChartManifest chart) throws IOException {
        return referencedSceneNames(chart).stream()
                .filter(name -> !name.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}"))
                .toList();
    }

    private static ChartManifest parseLocalChart(MinecraftServer server, String chartId) throws IOException {
        var chart = LocalProject.read(chartDirectory(server, chartId));
        if (!chartId.equals(chart.id)) throw new IOException("工程目录与谱面编号不一致");
        return chart;
    }

    static ChartManifest readChartDirectory(Path directory) throws IOException {
        if (LocalProject.exists(directory)) return LocalProject.read(directory);
        ChartManifest chart = parseManifest(directory.resolve("manifests.json"));
        JsonObject root =
                JsonParser.parseString(
                                Files.readString(
                                        directory.resolve("chart.rmcc"), StandardCharsets.UTF_8))
                        .getAsJsonObject();
        migrateBeatFields(root);
        if (root.has("meta") && root.get("meta").isJsonObject())
            chart = GSON.fromJson(root.get("meta"), CHART_TYPE);
        if (root.has("tracks") && root.get("tracks").isJsonArray())
            chart.tracks =
                    GSON.fromJson(
                            root.get("tracks"),
                            new TypeToken<List<ChartManifest.Track>>() {}.getType());
        if (root.has("notes") && root.get("notes").isJsonArray())
            chart.notes =
                    GSON.fromJson(
                            root.get("notes"),
                            new TypeToken<List<ChartManifest.Note>>() {}.getType());
        if (root.has("effects") && root.get("effects").isJsonArray())
            chart.effects =
                    GSON.fromJson(
                            root.get("effects"), new TypeToken<List<JsonObject>>() {}.getType());
        if (root.has("speedEvents") && root.get("speedEvents").isJsonArray())
            chart.speedEvents =
                    GSON.fromJson(
                            root.get("speedEvents"),
                            new TypeToken<List<ChartManifest.SpeedEvent>>() {}.getType());
        if (root.has("layout") && root.get("layout").isJsonObject()) {
            JsonObject layout = root.getAsJsonObject("layout");
            if (layout.has("divisionsPerBeat"))
                chart.divisionsPerBeat = layout.get("divisionsPerBeat").getAsInt();
            if (layout.has("laneCount")) chart.laneCount = layout.get("laneCount").getAsInt();
            if (layout.has("trackHeight")) chart.trackHeight = layout.get("trackHeight").getAsInt();
            if (layout.has("beatsPerMeasure"))
                chart.beatsPerMeasure = layout.get("beatsPerMeasure").getAsInt();
            if (layout.has("selectedStartBeat"))
                chart.selectedStartBeat = layout.get("selectedStartBeat").getAsInt();
        }
        cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel.getInstance().initializeRoles(chart);
        Path draft = directory.resolve("editor.rmcd");
        if (Files.isRegularFile(draft)) cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft.apply(Files.readString(draft, StandardCharsets.UTF_8), chart);
        cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.upgradeSharedTargets(chart);
        return chart;
    }

    private static synchronized void migrateLegacyChart(MinecraftServer server, String chartId) throws IOException {
        Path local = chartDirectory(server, chartId);
        if (Files.isRegularFile(localManifestPath(server, chartId))) return;
        if (Files.exists(local.resolve("recovery/previous/project.json"))) return;
        Path old = root(server).resolve(chartId);
        if (Files.isRegularFile(old.resolve("chart.rmcc")) && Files.isRegularFile(old.resolve("manifests.json"))) {
            Path temp = Files.createTempDirectory(temporaryDirectory(server), ".upgrade-");
            try {
                LocalProject.convertCopy(old, temp);
                Files.createDirectories(local.getParent());
                Files.move(temp, local, StandardCopyOption.ATOMIC_MOVE);
                // Keep the original outside the active list, including its .bak files.
                Files.move(old, local.resolve("recovery/original"), StandardCopyOption.ATOMIC_MOVE);
            } finally { deleteTree(temp); }
            return;
        }
        Path oldManifest = manifestPath(server, chartId), oldChart = chartDocumentPath(server, chartId);
        if (!Files.isRegularFile(oldManifest) || !Files.isRegularFile(oldChart)) return;
        ChartManifest chart = GSON.fromJson(Files.readString(oldManifest, StandardCharsets.UTF_8), CHART_TYPE);
        Path temporary =
                root(server)
                        .resolve(".migration-tmp-" + UUID.randomUUID())
                        .toAbsolutePath()
                        .normalize();
        try {
            Files.createDirectories(temporary);
            Path oldAudio = null;
            if (chart.audioFile != null && !chart.audioFile.isBlank()) {
                Path audioRoot = audioDirectory(server).toAbsolutePath().normalize();
                oldAudio = audioRoot.resolve(chart.audioFile).normalize();
                if (!oldAudio.startsWith(audioRoot))
                    throw new IOException("legacy audio path invalid");
                if (!Files.isRegularFile(oldAudio))
                    throw new IOException("legacy chart audio missing; migration aborted");
                chart.audioFile = "audio." + extensionOf(oldAudio.getFileName().toString());
                Files.copy(oldAudio, temporary.resolve(chart.audioFile));
            }
            Files.copy(oldManifest, temporary.resolve("manifests.json"));
            Files.copy(oldChart, temporary.resolve("chart.rmcc"));
            var decoded = readChartDirectory(temporary);
            decoded.audioFile = chart.audioFile;
            if (!chartId.equals(decoded.id)) throw new IOException("历史谱面编号不一致");
            SceneEditStorage.migrateLegacySceneDirectory(
                    server, chartId, root(server).resolve("scenes").resolve(chartId));
            LocalProject.upgrade(temporary, decoded);
            Files.createDirectories(local.getParent());
            Files.move(temporary, local, StandardCopyOption.ATOMIC_MOVE);
            ChartManifest migrated = parseLocalChart(server, chartId);
            if (migrated == null || !chartId.equals(migrated.id))
                throw new IOException("migrated chart validation failed");
            Files.deleteIfExists(oldManifest);
            Files.deleteIfExists(oldChart);
            // Legacy charts may share one audio file. Leave the original available to them.
            deleteDirectoryIfEmpty(oldManifest.getParent());
            deleteDirectoryIfEmpty(oldChart.getParent());
        } finally { deleteTree(temporary); }
    }

    private static void deleteDirectoryIfEmpty(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return;
        try (var entries = Files.list(directory)) {
            if (entries.findAny().isEmpty()) Files.deleteIfExists(directory);
        }
    }

    static void deleteTree(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> { try { Files.deleteIfExists(path); } catch (IOException exception) { throw new RuntimeException(exception); } });
        } catch (RuntimeException exception) {
            if (exception.getCause() instanceof IOException io) throw io;
            throw exception;
        }
    }

    private static ChartManifest parseManifest(Path path) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        migrateBeatFields(root);
        return GSON.fromJson(root, CHART_TYPE);
    }

    private static void migrateBeatFields(JsonObject root) {
        migrateIntegerField(root, "divisionsPerBeat", "divisionsPerChunk");
        migrateIntegerField(root, "beatCount", "chunkCount");
        migrateIntegerField(root, "selectedStartBeat", "selectedStartChunk");
        if (root.has("meta") && root.get("meta").isJsonObject())
            migrateBeatFields(root.getAsJsonObject("meta"));
        if (root.has("charts") && root.get("charts").isJsonArray()) {
            for (com.google.gson.JsonElement chart : root.getAsJsonArray("charts")) {
                if (chart.isJsonObject()) migrateBeatFields(chart.getAsJsonObject());
            }
        }
    }

    private static void migrateIntegerField(JsonObject root, String currentField, String legacyField) {
        if (!root.has(currentField) && root.has(legacyField)) root.add(currentField, root.get(legacyField).deepCopy());
        root.remove(legacyField);
    }

    private static Path backupPath(Path path) {
        return path.resolveSibling(path.getFileName() + ".bak");
    }

    private static IOException chartReadException(Path path, Exception primary, Exception backup) {
        String message = "谱面文件解析失败：" + path;
        if (primary.getMessage() != null && !primary.getMessage().isBlank())
            message += "（" + primary.getMessage() + "）";
        if (backup != null)
            message +=
                    "；备份也无法恢复："
                            + (backup.getMessage() == null
                                    ? backup.getClass().getSimpleName()
                                    : backup.getMessage());
        return new IOException(message, primary);
    }

    private static void writeJsonAtomically(Path path, String json) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            Files.writeString(temporary, json, StandardCharsets.UTF_8);
            if (Files.exists(path)) Files.copy(path, backupPath(path), StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (RuntimeException exception) {
            throw new IOException("谱面 JSON 校验失败：" + path, exception);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static boolean isSupportedAudioExtension(String extension) {
        return switch (extension.toLowerCase()) {
            case "mp3", "flac", "wav", "ogg", "m4a", "aac" -> true;
            default -> false;
        };
    }

    private static String extensionOf(String filename) throws IOException {
        int index = filename.lastIndexOf('.');
        if (index < 1 || index == filename.length() - 1) throw new IOException("文件没有可用扩展名");
        return filename.substring(index + 1).toLowerCase();
    }

    static String serializeChartDocument(ChartManifest chart) {
        return GSON.toJson(new ChartDocument(chart));
    }

    private record ChartDocument(ChartManifest meta, List<ChartManifest.Track> tracks, List<ChartManifest.Note> notes, List<com.google.gson.JsonObject> effects, List<ChartManifest.SpeedEvent> speedEvents) {
        private ChartDocument(ChartManifest chart) {
            this(metadataOnly(chart), chart.tracks == null ? List.of() : chart.tracks, cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel.getInstance().runtimeNotes(chart),
                    chart.effects == null ? List.of() : chart.effects, chart.speedEvents == null ? List.of() : chart.speedEvents);
        }
    }
}
