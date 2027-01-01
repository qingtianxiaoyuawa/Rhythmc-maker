package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** Maker settings are optional for official charts. An explicitly selected project is all-or-nothing. */
public final class MakerProject {
    public static final String INDEX = "maker/project.json";
    private static final String FORMAT = "rhythmc-maker";
    private static final int VERSION = 2;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<String> SECTIONS = List.of("workspace", "track-editor", "effect-editor", "effect-studio");

    private MakerProject() {}

    public record Settings(EditorTrackLayout grid, JsonObject state, JsonObject workspace,
                           int activeTrack, int nextTrack, JsonObject trackNames, String sourceHash) {
        public void restore(ChartManifest chart) {
            EditorTrackLayoutFile.restore(state, chart);
            chart.editorActiveTrack = activeTrack;
            chart.editorActiveTrack = ChartTrackRules.active(chart);
            chart.editorNextTrackId = nextTrack;
            for (var track : chart.tracks) {
                String id = Integer.toString(track.id);
                if (trackNames.has(id)) track.name = trackNames.get(id).getAsString();
            }
            chart.version = text(workspace, "chartVersion", chart.version);
        }
    }

    /** Called only inside the unpublished export directory. All paths in the index are song-relative. */
    public static void write(Path folder, String difficulty, String audio, List<String> arenas,
                             ChartManifest chart, double horizon) throws IOException {
        String key = key(difficulty);
        Path maker = folder.resolve("maker");
        Path directory = maker.resolve(key);
        Files.createDirectories(directory);
        var documents = sections(chart, horizon, key);
        var source = cn.qingtianxiaoyu.rhythmcmaker.chart.MakerRmcd.encode(chart, true);
        Files.writeString(directory.resolve("chart.rmcd"), source, StandardOpenOption.CREATE_NEW);
        var index = new JsonObject();
        index.addProperty("format", FORMAT);
        index.addProperty("formatVersion", VERSION);
        index.addProperty("chartId", chart.id);
        index.addProperty("title", chart.title);
        index.addProperty("exportedAt", Instant.now().toString());
        index.addProperty("manifest", "manifest.yml");
        index.addProperty("audio", audio);
        index.add("arenas", JSON.toJsonTree(arenas));
        var entry = new JsonObject();
        entry.addProperty("chart", difficulty);
        entry.addProperty("source", "maker/" + key + "/chart.rmcd");
        entry.addProperty("sha256", cn.qingtianxiaoyu.rhythmcmaker.chart.MakerRmcd.hash(source));
        var checksums = new JsonObject();
        for (var item : documents.entrySet()) {
            String file = item.getKey() + ".json";
            entry.addProperty(item.getKey(), "maker/" + key + "/" + file);
            Files.writeString(directory.resolve(file), item.getValue(), StandardOpenOption.CREATE_NEW);
            checksums.addProperty(item.getKey(), cn.qingtianxiaoyu.rhythmcmaker.chart.MakerRmcd.hash(item.getValue()));
        }
        entry.add("sections", checksums);
        var difficulties = new JsonObject();
        difficulties.add(key, entry);
        index.add("difficulties", difficulties);
        writeJson(folder.resolve(INDEX), index);
    }

    public static java.util.Map<String,String> sections(ChartManifest chart, double horizon, String key) {
        var state = EditorTrackLayoutFile.encode(chart, horizon);
        var workspace = new JsonObject();
        workspace.add("trackWidth", state.remove("laneCount"));
        move(state, "divisionsPerBeat", workspace);
        move(state, "trackHeight", workspace);
        move(state, "playbackStartBeat", workspace);
        move(state, "tempoOrigin", workspace);
        workspace.addProperty("chartVersion", chart.version);
        state.addProperty("activeTrack", ChartTrackRules.active(chart));
        state.addProperty("nextTrackId", chart.editorNextTrackId);
        var names = new JsonObject();
        if (chart.tracks != null) for (var track : chart.tracks) {
            if (track != null && track.name != null && !track.name.isBlank())
                names.addProperty(Integer.toString(track.id), track.name);
        }
        state.add("trackNames", names);
        var classic = state.has("effectEditors") ? state.remove("effectEditors").getAsJsonObject() : new JsonObject();
        var studio = new JsonObject();
        move(classic, "groups", studio);
        if (classic.has("second")) studio.add("layout", classic.remove("second"));

        var files = new java.util.LinkedHashMap<String,String>();
        var sections = List.of(workspace, state, classic, studio);
        for (int i = 0; i < SECTIONS.size(); i++) {
            var document = sections.get(i);
            document.addProperty("section", SECTIONS.get(i));
            document.addProperty("difficulty", key);
            document.addProperty("formatVersion", VERSION);
            files.put(SECTIONS.get(i), JSON.toJson(document) + "\n");
        }
        return files;
    }

    private static void writeJson(Path path, JsonObject document) throws IOException {
        Files.writeString(path, JSON.toJson(document) + "\n", StandardOpenOption.CREATE_NEW);
    }

    private static void move(JsonObject from, String name, JsonObject to) {
        if (from.has(name)) to.add(name, from.remove(name));
    }

    private static String key(String difficulty) throws IOException {
        if (!difficulty.matches("(?i)[a-z0-9_-]+\\.rmcc")) throw new IOException("无效的难度文件名");
        return difficulty.substring(0, difficulty.length() - 5).toLowerCase(Locale.ROOT);
    }

    private static String text(JsonObject value, String name, String fallback) {
        return value.has(name) && !value.get(name).isJsonNull() ? value.get(name).getAsString() : fallback;
    }

    private static JsonObject readJson(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("缺少 Maker 文件 " + file.getFileName());
        try (var reader = Files.newBufferedReader(file)) {
            var data = JsonParser.parseReader(reader).getAsJsonObject();
            if (!data.has("formatVersion") || !List.of("1", "2").contains(data.get("formatVersion").toString()))
                throw new IOException("不支持的 Maker 文件版本 " + file.getFileName());
            return data;
        } catch (RuntimeException malformed) {
            throw new IOException("无法读取 Maker 文件 " + file.getFileName(), malformed);
        }
    }

    public static JsonObject index(Path project) throws IOException {
        if (!project.getFileName().toString().equalsIgnoreCase("project.json")
                || !Files.isDirectory(project.toAbsolutePath().getParent(), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("请选择 maker/project.json，不支持旧布局文件");
        var data = readJson(project);
        if (!data.has("format") || !data.get("format").isJsonPrimitive()
                || !FORMAT.equals(data.get("format").getAsString()) || !data.has("difficulties")
                || !data.get("difficulties").isJsonObject() || data.getAsJsonObject("difficulties").isEmpty())
            throw new IOException("Maker 项目索引无效");
        if (!data.has("manifest") || !data.get("manifest").isJsonPrimitive()
                || !"manifest.yml".equals(data.get("manifest").getAsString())
                || !data.has("audio") || !data.get("audio").isJsonPrimitive()
                || !data.get("audio").getAsString().matches("(?i)audio[.][a-z0-9]+")
                || !data.has("arenas") || !data.get("arenas").isJsonArray())
            throw new IOException("Maker 项目缺少有效的歌曲或场景索引");
        for (var arena : data.getAsJsonArray("arenas")) {
            if (!arena.isJsonPrimitive() || !arena.getAsString().matches("arenas/[A-Za-z0-9_-]+[.]r[1-9][0-9]*[.]rma"))
                throw new IOException("Maker 项目场景路径无效");
        }
        return data;
    }

    public static Settings read(Path project, Path difficulty) throws IOException {
        String key = key(difficulty.getFileName().toString());
        var index = index(project);
        Path directory = project.toAbsolutePath().getParent().resolve(key);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Maker 项目缺少 " + key + " 难度的编辑器目录");
        try {
            var entry = index.getAsJsonObject("difficulties").getAsJsonObject(key);
            if (entry == null || !difficulty.getFileName().toString().equalsIgnoreCase(text(entry,"chart","")))
                throw new IOException("Maker 项目与所选难度不匹配");
            String hash = null;
            if (index.get("formatVersion").getAsInt() == VERSION) {
                hash = text(entry, "sha256", "");
                if (!("maker/" + key + "/chart.rmcd").equals(text(entry, "source", ""))
                        || !hash.matches("[0-9a-f]{64}") || !entry.has("sections")
                        || !Files.isRegularFile(directory.resolve("chart.rmcd"), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("缺少或无效的 Maker RMCD 工程");
            } else if (entry.has("source") || entry.has("sections")) {
                throw new IOException("Maker 索引版本不匹配");
            }
            var workspace = section(directory, entry, "workspace");
            int width = workspace.get("trackWidth").getAsBigDecimal().intValueExact();
            int height = workspace.get("trackHeight").getAsBigDecimal().intValueExact();
            int divisions = workspace.get("divisionsPerBeat").getAsBigDecimal().intValueExact();
            if (!EditorTrackLayout.isSupportedLaneCount(width) || !EditorTrackLayout.isSupportedHeight(height)
                    || !EditorTrackLayout.isSupportedDivisionsPerBeat(divisions))
                throw new IOException("工作区轨道宽度、高度或每 Beat 分数超出范围");
            var tracks = section(directory, entry, "track-editor");
            var classic = section(directory, entry, "effect-editor");
            var studio = section(directory, entry, "effect-studio");
            int active = tracks.get("activeTrack").getAsBigDecimal().intValueExact();
            int next = tracks.get("nextTrackId").getAsBigDecimal().intValueExact();
            if (next < 1 || next == Integer.MAX_VALUE) throw new IOException("轨道编辑器的下一轨道编号无效");
            var names = tracks.getAsJsonObject("trackNames");
            for (var entryName : names.entrySet()) {
                var value = entryName.getValue().getAsJsonPrimitive();
                if (!value.isString() || value.getAsString().length() > 48
                        || value.getAsString().codePoints().anyMatch(Character::isISOControl))
                    throw new IOException("轨道编辑器的轨道名称无效");
            }
            var points = tracks.getAsJsonObject("trackPoints");
            if (points == null || points.get("version").getAsInt() != 1 || !points.get("tracks").isJsonObject()
                    || !Double.isFinite(points.get("throughBeat").getAsDouble())
                    || points.get("throughBeat").getAsDouble() < 0
                    || tracks.has("unitSpeedTracks") && !tracks.get("unitSpeedTracks").isJsonObject())
                throw new IOException("轨道编辑器的控制点数据无效");
            if (classic.has("groups") || classic.has("second")
                    || studio.has("groups") && !studio.get("groups").isJsonArray()
                    || studio.has("layout") && !studio.get("layout").isJsonObject())
                throw new IOException("特效编辑器的布局或分组无效");
            var state = new JsonObject();
            move(workspace, "playbackStartBeat", state);
            move(workspace, "tempoOrigin", state);
            move(tracks, "trackPoints", state);
            move(tracks, "unitSpeedTracks", state);
            move(studio, "groups", classic);
            if (studio.has("layout")) classic.add("second", studio.remove("layout"));
            if (!classic.isEmpty()) {
                // Validate the editor layout before publication, including nested studio keyframes.
                JSON.fromJson(classic, EffectEditorLayout.class);
                state.add("effectEditors", classic);
            }
            return new Settings(EditorTrackLayout.of(width, divisions, height), state, workspace, active, next, names, hash);
        } catch (RuntimeException invalid) {
            throw new IOException("Maker 编辑器配置无效，请检查 " + key + " 难度", invalid);
        }
    }

    private static JsonObject section(Path directory, JsonObject entry, String name) throws IOException {
        String key = directory.getFileName().toString();
        String file = name + ".json";
        // Never resolve a path supplied by an imported JSON document.
        if (!("maker/" + key + "/" + file).equals(text(entry, name, "")))
            throw new IOException("Maker 项目索引中的文件路径不匹配 " + file);
        var document = readJson(directory.resolve(file));
        if (document.get("formatVersion").getAsInt() != (entry.has("sections") ? VERSION : 1))
            throw new IOException("编辑器文件版本与索引不匹配 " + file);
        if (entry.has("sections") && !cn.qingtianxiaoyu.rhythmcmaker.chart.MakerRmcd.hash(Files.readString(directory.resolve(file)))
                .equals(text(entry.getAsJsonObject("sections"), name, "")))
            throw new IOException("编辑器文件校验失败 " + file);
        if (!name.equals(text(document,"section","")) || !key.equals(text(document,"difficulty","")))
            throw new IOException("编辑器类型或难度不匹配 " + file);
        document.remove("formatVersion");
        document.remove("section");
        document.remove("difficulty");
        return document;
    }
}
