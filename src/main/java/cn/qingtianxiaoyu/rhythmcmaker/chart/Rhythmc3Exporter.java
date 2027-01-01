package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.MakerProject;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackDistance;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ChartCompiler;
import cn.qingtianxiaoyu.rhythmcmaker.chart.compiler.ExportOptions;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Writes one Maker chart as a RhythMC 3.0-compatible song folder. */
public final class Rhythmc3Exporter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int SCENE_MIN_X = 136;
    private static final int SCENE_MIN_Y = 1;
    private static final int SCENE_MIN_Z = -64;
    private static final int SCENE_SIZE = 128;

    private Rhythmc3Exporter() {
    }

    public static Path export(MinecraftServer server, ChartManifest chart, java.util.function.BiConsumer<String, Integer> progress) throws IOException {
        return export(source(server, chart), progress, ExportOptions.defaults(), null, ignored -> {});
    }

    /** Capture server-owned paths on the server thread. Only detached data crosses into the IO executor. */
    public record Source(Path directory, Path audio, ChartManifest snapshot) {}

    public static Source source(MinecraftServer server, ChartManifest chart) throws IOException {
        if (chart == null || chart.id == null || chart.id.isBlank()) throw new IOException("谱面不存在");
        Path directory = ChartStorage.chartDirectoryPath(server, chart.id);
        if (Files.exists(ChartStorage.root(server).resolve("scene-editors").resolve(chart.id + ".json")))
            throw new IOException("不支持旧版场景索引");
        return new Source(directory, ChartStorage.audioPath(server, chart), chart);
    }

    public static Path export(Source source, java.util.function.BiConsumer<String, Integer> progress,
                              ExportOptions options, Path customRoot, java.util.function.Consumer<String> changes) throws IOException {
        ChartManifest chart = source.snapshot();
        progress.accept("校验谱面与场景引用", 10);
        Path exportRoot = (customRoot == null ? source.directory().resolve("exports")
                : customRoot).toAbsolutePath().normalize();
        if (customRoot != null && !Files.isDirectory(exportRoot)) throw new IOException("指定的导出目录不可用");
        String songFolderName = safeExportName(chart.title);
        String initialSceneId = chart.initialArena == null ? "" : chart.initialArena.trim();
        Files.createDirectories(exportRoot);
        String timestamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path folder = uniqueExportFolder(exportRoot, songFolderName + " - " + timestamp);
        Path temporary = exportRoot.resolve(".tmp-" + java.util.UUID.randomUUID()).normalize();
        if (!temporary.startsWith(exportRoot)) throw new IOException("导出目录无效");
        Files.createDirectories(temporary);

        try {
            progress.accept("打包场景文件", 30);
            var arenas = exportScenes(source.directory().resolve("arenas"), temporary);
            if (!initialSceneId.isBlank() && arenas.stream().noneMatch(scene -> initialSceneId.equals(scene.id())))
                throw new IOException("谱面初始场景引用不存在");
            progress.accept("写入谱面和编辑器设置", 55);
            changes.accept(writePackage(temporary, chart, initialSceneId, arenas, options).changes());
            progress.accept("复制歌曲音频", 80);
            Files.copy(source.audio(), temporary.resolve("audio." + extension(chart.audioFile)));
            progress.accept("校验导出文件", 95);
            var files = Rhythmc3Files.discover(temporary.resolve(MakerProject.INDEX));
            files.validate();
            var settings = MakerProject.read(files.project(), files.difficulty());
            Path rmcd = temporary.resolve("maker").resolve(difficultyFile(chart.difficulty)).resolve(LocalProject.SOURCE);
            if (!MakerRmcd.fileHash(rmcd).equals(settings.sourceHash())) throw new IOException("导出工程校验失败");
            Files.move(temporary, folder, StandardCopyOption.ATOMIC_MOVE);
            return folder;
        } catch (IOException | RuntimeException exception) {
            replaceDirectory(temporary);
            throw exception;
        }
    }

    private static Path uniqueExportFolder(Path root, String base) throws IOException {
        Path candidate = root.resolve(base).normalize();
        int suffix = 1;
        while (Files.exists(candidate)) candidate = root.resolve(base + "-" + suffix++).normalize();
        if (!candidate.startsWith(root)) throw new IOException("导出目录无效");
        return candidate;
    }

    private static List<SceneManifest> exportScenes(Path root, Path folder) throws IOException {
        if (!Files.isDirectory(root)) return List.of();
        var attached = new java.util.ArrayList<SceneManifest>();
        try (var entries = Files.list(root)) {
            for (Path file : entries.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.equals("drafts") || name.equals(".scene-runtime-cache") || name.startsWith(".delete-")) continue;
                if (!name.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}[.]rma")
                        || !Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("场景包文件名无效 " + name);
                Path copy = Files.copy(file, Files.createDirectories(folder.resolve("arenas")).resolve(name));
                var manifest = cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage.read(copy).manifest();
                if (!name.equals(manifest.id() + ".rma")) throw new IOException("场景 RMA ID 不匹配 " + name);
                Files.move(copy, folder.resolve(arenaFile(manifest)));
                attached.add(manifest);
            }
        }
        return List.copyOf(attached);
    }

    static String arenaFile(SceneManifest scene) {
        return "arenas/" + scene.id() + ".r" + scene.revision() + ".rma";
    }

    static void writePackage(Path folder, ChartManifest chart, String initialSceneId, List<SceneManifest> scenes)
            throws IOException {
        writePackage(folder, chart, initialSceneId, scenes, ExportOptions.defaults());
    }

    static ChartCompiler.Result writePackage(Path folder, ChartManifest chart, String initialSceneId,
                                             List<SceneManifest> scenes, ExportOptions options) throws IOException {
        var references = ChartStorage.referencedSceneNames(chart);
        for (String id : references) {
            if (id.startsWith("arena_") && scenes.stream().noneMatch(scene -> id.equals(scene.id())))
                throw new IOException("谱面引用了未保存的场景 " + id);
        }
        writeManifest(folder, chart);
        // Keep unreferenced work-in-progress scenes in the project, outside the runtime dependency list.
        var runtime = runtimeDocument(chart, initialSceneId, scenes.stream().filter(s -> references.contains(s.id())).toList());
        double songEnd = chart.durationSeconds > 0 ? ChartTiming.prepare(chart).secondsToBeat(
                (Math.round(chart.durationSeconds * 1000) - (double) chart.offsetMillis) / 1000d)
                : Double.POSITIVE_INFINITY;
        var result = ChartCompiler.compile(runtime, exportEndBeat(chart), songEnd, options);
        Files.writeString(folder.resolve(difficultyFile(chart.difficulty) + ".rmcc"), result.json(), StandardCharsets.UTF_8);
        MakerProject.write(folder, difficultyFile(chart.difficulty) + ".rmcc", "audio." + extension(chart.audioFile),
                scenes.stream().map(Rhythmc3Exporter::arenaFile).toList(), chart, exportEndBeat(chart));
        return result;
    }

    private static String extension(String file) { int index = file == null ? -1 : file.lastIndexOf('.'); return index < 0 ? "mp3" : file.substring(index + 1); }
    static void writeManifest(Path folder, ChartManifest chart) throws IOException {
        var song = new LinkedHashMap<String, Object>();
        song.put("name", blank(chart.title, "Untitled"));
        song.put("composer", chart.artist == null ? "" : chart.artist);
        song.put("icon", bukkitMaterial(chart.coverItemId));
        song.put("alias", chart.alias == null ? "" : chart.alias);
        song.put("length", Math.clamp(Math.round(chart.durationSeconds * 1000.0), 1, Integer.MAX_VALUE));
        song.put("description", chart.description == null ? "" : chart.description);
        song.put("song_id", 0);
        song.put("version", "1");
        song.put("comments", chart.comments == null ? List.of() : chart.comments);
        song.put("player-alias", List.of());
        song.put("albums", List.of());
        song.put("default_locale", "en-us");
        song.replaceAll((key, value) -> value instanceof String text ? yamlText(text) : value);
        if (chart.comments != null) song.put("comments", chart.comments.stream().map(Rhythmc3Exporter::yamlText).toList());
        var options = new org.yaml.snakeyaml.DumperOptions();
        options.setDefaultFlowStyle(org.yaml.snakeyaml.DumperOptions.FlowStyle.BLOCK);
        options.setSplitLines(false);
        options.setAllowUnicode(true);
        options.setWidth(Integer.MAX_VALUE);
        options.setIndent(4);
        options.setIndicatorIndent(2);
        Files.writeString(folder.resolve("manifest.yml"), new org.yaml.snakeyaml.Yaml(options).dump(song));
    }

    private static String yamlText(String text) {
        return text == null ? "" : text.replace((char) 0x85, ' ').replace((char) 0x2028, ' ').replace((char) 0x2029, ' ');
    }

    static void writeChart(Path folder, ChartManifest chart, String initialArenaId) throws IOException {
        Files.writeString(folder.resolve(difficultyFile(chart.difficulty) + ".rmcc"),
                GSON.toJson(runtimeDocument(chart, initialArenaId, List.of())), StandardCharsets.UTF_8);
    }

    private static JsonObject runtimeDocument(ChartManifest chart, String initialArenaId, List<SceneManifest> scenes)
            throws IOException {
        double endBeat = exportEndBeat(chart);
        JsonObject root = new JsonObject();
        JsonObject meta = new JsonObject();
        JsonArray charters = new JsonArray();
        charters.add(blank(chart.charter, "Unknown"));
        meta.add("charters", charters);
        meta.addProperty("level", chart.level);
        meta.addProperty("offset", chart.offsetMillis);
        meta.addProperty("uid", 0);
        meta.addProperty("initialArena", initialArenaId);
        Rhythmc3InitialState.write(meta, chart);
        meta.add("comments", GSON.toJsonTree(chart.comments == null ? List.of() : chart.comments));
        JsonArray bpms = new JsonArray();
        if (chart.bpms == null || chart.bpms.isEmpty()) {
            JsonObject bpm = new JsonObject();
            bpm.addProperty("beat", 0.0);
            bpm.addProperty("bpm", chart.bpm);
            bpms.add(bpm);
        } else for (ChartManifest.BpmEvent event : chart.bpms) {
            if (event == null || event.bpm <= 0) continue;
            JsonObject bpm = new JsonObject();
            bpm.addProperty("beat", event.beat);
            bpm.addProperty("bpm", event.bpm);
            bpms.add(bpm);
        }
        meta.add("bpms", bpms);
        if (!scenes.isEmpty()) {
            var refs = new JsonArray();
            for (var scene : scenes) {
                var ref = new JsonObject();
                ref.addProperty("ref", scene.id());
                ref.addProperty("revision", scene.revision());
                ref.addProperty("structureHash", scene.structureHash());
                ref.addProperty("file", arenaFile(scene));
                refs.add(ref);
            }
            meta.add("arenaRefs", refs);
        }
        root.add("meta", meta);
        root.add("i18n", new JsonObject());

        JsonArray tracks = new JsonArray();
        java.util.Map<Integer, ChartManifest.Track> trackDefinitions = new java.util.LinkedHashMap<>();
        if (chart.tracks != null) for (ChartManifest.Track value : chart.tracks) if (value != null) trackDefinitions.put(value.id, value);
        trackDefinitions.computeIfAbsent(0, ChartManifest.Track::new);
        if (chart.notes != null) for (ChartManifest.Note note : chart.notes) if (note != null) trackDefinitions.computeIfAbsent(note.trackId, ChartManifest.Track::new);
        var definitions = new JsonObject();
        if (chart.noteAnimations != null) chart.noteAnimations.forEach((name, definition) -> definitions.add(name, GSON.toJsonTree(definition)));
        for (ChartManifest.Track track : trackDefinitions.values()) {
            var data = trackJson(chart, track, endBeat);
            var animation = NoteEntranceAnimation.definition(track.entrance);
            if (animation != null) {
                var value = GSON.toJsonTree(animation);
                String preset = track.entrance.preset;
                if (definitions.has(preset) && !definitions.get(preset).equals(value)) {
                    preset = "maker-track-" + track.id;
                    while (definitions.has(preset) && !definitions.get(preset).equals(value)) preset += "_";
                }
                definitions.add(preset, value);
                data.add("noteAnimation", NoteEntranceAnimation.binding(track.entrance, preset));
            }
            tracks.add(data);
        }
        if (definitions.size() > 128) throw new IOException("入场预设超过官方格式的 128 个上限");
        if (!definitions.isEmpty()) root.add("noteAnimations", definitions);
        root.add("tracks", tracks);
        JsonArray effects = new JsonArray();
        var timing = ChartTiming.prepare(chart);
        final List<JsonObject> playable;
        try { playable = cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.PictureTrack.runtime(chart); }
        catch (IllegalArgumentException invalid) { throw new IOException("画面跟随轨道无效：" + invalid.getMessage(), invalid); }
        if (playable != null) for (JsonObject effect : playable)
            if (effect != null) try {
                effects.add(Rhythmc3EffectTiming.write(effect, timing));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("特效参数校验失败：" + invalid.getMessage(), invalid);
            }
        root.add("effects", effects);
        return root;
    }

    private static double noteHeightBase(int type) { return type == 2 ? 65.0 : 66.0; }

    private static double exportBeat(ChartManifest.Note note) {
        if (note == null || !Double.isFinite(note.beat)) return 0.0;
        return note.beat;
    }

    static JsonObject trackJson(ChartManifest chart, ChartManifest.Track track, double endBeat) {
        JsonObject result = new JsonObject(); result.addProperty("id", track.id);
        for (TrackEventChannel channel : TrackEventChannel.values()) {
            JsonArray fallback = new JsonArray();
            if (channel == TrackEventChannel.SPEED) fallback = track.id == 0 ? speedEventList(chart, endBeat) : eventList(0, endBeat, 1);
            var authored = cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackPoints.through(
                    channel.events(track), endBeat);
            if (channel == TrackEventChannel.SPEED
                    && track.unitSpeedInGaps
                    && authored != null
                    && !authored.isEmpty()) {
                authored =
                        cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage.through(
                                authored.stream()
                                        .filter(java.util.Objects::nonNull)
                                        .sorted(
                                                java.util.Comparator.comparingDouble(
                                                        e -> e.startBeat))
                                        .toList(),
                                endBeat);
            }
            result.add(channel.jsonKey(), numEventList(authored, fallback));
        }
        JsonArray notes = new JsonArray(); if (chart.notes != null) for (ChartManifest.Note note : chart.notes) if (note != null && !note.visualOnly && note.trackId == track.id) {
            JsonObject value = new JsonObject(); value.addProperty("noteType", Math.max(0, Math.min(3, note.type))); value.addProperty("beat", exportBeat(note));
            value.add("pos", relativeNotePosition(note));
            if (note.animationDisabled || note.animationDelayBeats > 0) {
                var animation = new JsonObject();
                if (note.animationDisabled) animation.addProperty("disabled", true);
                if (note.animationDelayBeats > 0) animation.addProperty("delayBeats", note.animationDelayBeats);
                value.add("animation", animation);
            }
            JsonArray scale = new JsonArray(); scale.add(note.scaleX); scale.add(note.scaleY); scale.add(note.scaleZ); value.add("scale", scale);
            JsonArray rotation = new JsonArray(); rotation.add(note.rotationX); rotation.add(note.rotationY); rotation.add(note.rotationZ); value.add("rotation", rotation); if (note.type == 2 && note.holdGroup >= 0) value.addProperty("holdGroup", note.holdGroup); notes.add(value);
        }
        result.add("notes", notes); return result;
    }

    static double exportEndBeat(ChartManifest chart) {
        ChartTiming.Prepared timing = ChartTiming.prepare(chart);
        double endBeat = Math.max(8.0, timing.secondsToBeat(Math.max(0.0, chart.durationSeconds)));
        if (chart.notes != null)
            for (ChartManifest.Note note : chart.notes)
                if (note != null) endBeat = Math.max(endBeat, exportBeat(note) + 8.0);
        return endBeat;
    }
    static JsonArray relativeNotePosition(ChartManifest.Note note) {
        JsonArray position = new JsonArray();
        position.add(note.sourceX == null ? note.x : note.sourceX);
        position.add(note.sourceY == null ? note.y - noteHeightBase(note.type) : note.sourceY);
        position.add(note.sourceZ == null ? 0.0 : note.sourceZ);
        return position;
    }
    private static JsonArray numEventList(java.util.List<ChartManifest.NumEvent> events, JsonArray fallback) {
        if (events == null || events.isEmpty()) return fallback;
        JsonArray result = new JsonArray(); for (ChartManifest.NumEvent event : events) if (event != null) { JsonObject value = new JsonObject(); value.addProperty("startBeat", event.startBeat); value.addProperty("endBeat", event.endBeat); value.addProperty("startValue", event.startValue); value.addProperty("endValue", event.endValue); value.addProperty("easingType", event.easingType); result.add(value); } return result;
    }

    private static JsonArray speedEventList(ChartManifest chart, double endBeat) {
        JsonArray events = new JsonArray();
        if (chart.speedEvents == null || chart.speedEvents.isEmpty()) return eventList(0.0, endBeat, 1.0);
        for (ChartManifest.SpeedEvent event : PlaybackDistance.sortedEvents(chart.speedEvents)) {
            if (event == null) continue;
            JsonObject value = new JsonObject();
            value.addProperty("startBeat", event.startBeat);
            value.addProperty("endBeat", event.endBeat);
            value.addProperty("startValue", event.startValue);
            value.addProperty("endValue", event.endValue);
            value.addProperty("easingType", event.easing);
            events.add(value);
        }
        return events.isEmpty() ? eventList(0.0, endBeat, 1.0) : events;
    }
    private static JsonArray eventList(double startBeat, double endBeat, double value) {
        JsonObject event = new JsonObject();
        event.addProperty("startBeat", startBeat); event.addProperty("endBeat", endBeat);
        event.addProperty("startValue", value); event.addProperty("endValue", value); event.addProperty("easingType", 0);
        JsonArray events = new JsonArray(); events.add(event); return events;
    }

    private static void writeScene(Path sceneFolder, ServerWorld world, ChartManifest chart, String arenaKey) throws IOException {
        Files.createDirectories(sceneFolder);
        String yaml = "name: " + yaml(arenaKey) + "\n"
            + "display-name: " + yaml(chart.title + " 场景") + "\n"
            + "author: " + yaml(blank(chart.charter, "Unknown")) + "\n"
            + "description: \"\"\n"
            + "icon: " + bukkitMaterial(chart.coverItemId) + "\n"
            + "border: CYAN_CONCRETE\n"
            + "success: GREEN_CONCRETE\n"
            + "schematic: arena.schem\n"
            + "hide: false\n";
        Files.writeString(sceneFolder.resolve("metadata.yml"), yaml, StandardCharsets.UTF_8);

        Map<String, Integer> palette = new LinkedHashMap<>();
        ByteArrayOutputStream blockData = new ByteArrayOutputStream(SCENE_SIZE * SCENE_SIZE);
        for (int y = 0; y < SCENE_SIZE; y++) for (int z = 0; z < SCENE_SIZE; z++) for (int x = 0; x < SCENE_SIZE; x++) {
            BlockState state = world.getBlockState(new BlockPos(SCENE_MIN_X + x, SCENE_MIN_Y + y, SCENE_MIN_Z + z));
            String stateId = stateId(state);
            int paletteIndex = palette.computeIfAbsent(stateId, ignored -> palette.size());
            writeVarInt(blockData, paletteIndex);
        }
        NbtCompound paletteTag = new NbtCompound();
        for (Map.Entry<String, Integer> entry : palette.entrySet()) paletteTag.putInt(entry.getKey(), entry.getValue());
        NbtCompound root = new NbtCompound();
        root.putInt("Version", 2);
        root.putInt("DataVersion", 0);
        root.putShort("Width", (short) SCENE_SIZE);
        root.putShort("Height", (short) SCENE_SIZE);
        root.putShort("Length", (short) SCENE_SIZE);
        root.putIntArray("Offset", new int[]{-64, -65, -64});
        root.put("Palette", paletteTag);
        root.putInt("PaletteMax", palette.size());
        root.putByteArray("BlockData", blockData.toByteArray());
        NbtCompound metadata = new NbtCompound();
        metadata.putString("Name", safeFolderName(chart) + " scene");
        metadata.putString("Author", blank(chart.charter, "Unknown"));
        metadata.putString("Date", Long.toString(System.currentTimeMillis()));
        root.put("Metadata", metadata);
        NbtIo.writeCompressed(root, sceneFolder.resolve("arena.schem"));
    }

    private static String stateId(BlockState state) {
        StringBuilder value = new StringBuilder(Registries.BLOCK.getId(state.getBlock()).toString());
        Collection<Property<?>> properties = state.getProperties();
        if (!properties.isEmpty()) {
            value.append('[');
            int index = 0;
            for (Property<?> property : properties) {
                if (index++ > 0) value.append(',');
                value.append(property.getName()).append('=').append(propertyValue(state, property));
            }
            value.append(']');
        }
        return value.toString();
    }

    private static <T extends Comparable<T>> String propertyValue(BlockState state, Property<T> property) {
        return property.name(state.get(property));
    }

    private static void writeVarInt(ByteArrayOutputStream output, int value) {
        while ((value & ~0x7F) != 0) { output.write((value & 0x7F) | 0x80); value >>>= 7; }
        output.write(value);
    }

    private static void replaceDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var walk = Files.walk(directory)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> { try { Files.delete(path); } catch (IOException exception) { throw new ExportDeleteException(exception); } });
        } catch (ExportDeleteException exception) { throw exception.cause; }
    }

    private static String difficultyFile(String difficulty) { return switch (difficulty == null ? "" : difficulty) { case "NR" -> "nether"; case "ED" -> "end"; case "VD" -> "void"; default -> "world"; }; }
    private static int difficultyIndex(String difficulty) { return switch (difficulty == null ? "" : difficulty) { case "NR" -> 2; case "ED" -> 3; case "VD" -> 4; default -> 1; }; }
    private static String safeExportName(String name) {
        String value = blank(name, "untitled").replace((char) 92, '_').replaceAll("[\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        value = value.replace("..", "_");
        return value.isBlank() ? "untitled" : value;
    }

    private static String safeFolderName(ChartManifest chart) { return (blank(chart.title, "untitled") + "-" + chart.id).replaceAll("[^a-zA-Z0-9 _.-]", "_").trim(); }
    private static String safeArenaKey(ChartManifest chart) { return safeFolderName(chart).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_"); }
    private static String bukkitMaterial(String itemId) { try { Identifier id = Identifier.of(blank(itemId, "minecraft:note_block")); return id.getPath().toUpperCase(Locale.ROOT); } catch (RuntimeException ignored) { return "NOTE_BLOCK"; } }
    private static String blank(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
    private static String yaml(String value) { return "\"" + blank(value, "Unknown").replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
    private static String number(double value) { return Double.isFinite(value) ? String.format(Locale.ROOT, "%.3f", value) : "0.000"; }

    private static final class ExportDeleteException extends RuntimeException {
        private final IOException cause;
        private ExportDeleteException(IOException cause) { this.cause = cause; }
    }
}
