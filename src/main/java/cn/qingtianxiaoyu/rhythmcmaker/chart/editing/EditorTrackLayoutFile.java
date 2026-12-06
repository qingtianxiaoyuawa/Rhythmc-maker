package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** 与难度文件同目录的制谱器轨道布局旁挂文件；RhythMC 运行时只读固定文件名，不会读取它。 */
public final class EditorTrackLayoutFile {
    public static final String FILE_NAME = "layout.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private EditorTrackLayoutFile() {
    }

    public static EditorTrackLayout read(Path file) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        String divisionsField =
                root.has("divisionsPerBeat") ? "divisionsPerBeat" : "divisionsPerChunk";
        if (!root.has("laneCount") || !root.has(divisionsField)) {
            throw new IOException("轨道布局文件缺少字段：" + file.getFileName());
        }
        EditorTrackLayout layout =
                EditorTrackLayout.of(
                        root.get("laneCount").getAsInt(),
                        root.get(divisionsField).getAsInt(),
                        root.has("trackHeight")
                                ? root.get("trackHeight").getAsInt()
                                : EditorTrackLayout.DEFAULT_HEIGHT);
        if (root.has("divisionsPerChunk")) {
            root.remove("divisionsPerChunk");
            root.addProperty("divisionsPerBeat", layout.divisionsPerBeat());
            writeJson(file, root); }
        return layout;
    }

    public static void write(Path file, EditorTrackLayout layout) throws IOException {
        write(file, layout, null);
    }

    public static void write(Path file, EditorTrackLayout layout, cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout editor) throws IOException {
        JsonObject root = new JsonObject();
        if (editor != null
                && (editor.second != null || editor.groups != null && !editor.groups.isEmpty()))
            root.add("effectEditors", GSON.toJsonTree(editor));
        root.addProperty("laneCount", layout.laneCount());
        root.addProperty("divisionsPerBeat", layout.divisionsPerBeat());
        root.addProperty("trackHeight", layout.trackHeight());
        writeJson(file, root);
    }

    public static void restoreEffects(Path file, cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest chart) throws IOException {
        if (!Files.isRegularFile(file)) return;
        JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        if (!root.has("effectEditors")) return;
        try {
            chart.effectEditorLayout =
                    GSON.fromJson(
                            root.get("effectEditors"),
                            cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout
                                    .class);
            if (chart.effectEditorLayout != null) {
                var valid = cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.groups(chart);
                if (chart.effectEditorLayout.groups != null && valid.size()!=chart.effectEditorLayout.groups.size()) chart.effectEditorLayout.second=null;
                chart.effectEditorLayout.groups = valid;
                cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips
                        .upgradeSharedTargets(chart);
            }
        } catch (RuntimeException invalid) { chart.effectEditorLayout = null; }
    }

    private static void writeJson(Path file, JsonObject root) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(root), StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
