package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage;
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
        write(file, layout, editor, null, null, null, null);
    }

    public static void write(Path file, cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest chart)
            throws IOException {
        write(file, chart, Double.NaN);
    }

    public static void write(
            Path file, cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest chart, double horizon)
            throws IOException {
        JsonObject origin = null;
        if (chart.editorBpmAtStart) {
            origin = new JsonObject();
            origin.addProperty("baseBpm", chart.bpm);
            origin.addProperty("effectiveBpm", ChartTempoEdit.points(chart).getFirst().bpm);
        }
        JsonObject authored = null;
        if (Double.isFinite(horizon) && chart.tracks != null) {
            authored = new JsonObject();
            for (var t : chart.tracks)
                if (t != null && t.unitSpeedInGaps && t.speedEvents != null
                        && (t.speedEvents.isEmpty() || t.speedEvents.getFirst() != null && t.speedEvents.getFirst().pointDivision == null)) {
                    var entry = new JsonObject();
                    entry.addProperty("throughBeat", horizon);
                    entry.add("events", GSON.toJsonTree(t.speedEvents));
                    authored.add(Integer.toString(t.id), entry);
                }
        }
        write(file, EditorTrackLayout.of(chart), chart.effectEditorLayout, origin, authored, pointLayout(chart, horizon),chart.playbackStart(chart.selectedStartBeat));
    }

    private static JsonObject pointLayout(ChartManifest chart, double horizon) {
        if (chart.tracks == null || chart.tracks.isEmpty()) return null;
        JsonObject layout = new JsonObject(), tracks = new JsonObject();
        layout.addProperty("version", 1);
        layout.addProperty("throughBeat", Double.isFinite(horizon) ? horizon : 0);
        layout.add("tracks", tracks);
        for (var track : chart.tracks) {
            if (track == null) continue;
            var model = new TrackPoints(track, chart.divisionsPerBeat);
            var lanes = new JsonObject();
            tracks.add(Integer.toString(track.id), lanes);
            for (var ch : TrackEventChannel.values()) {
                var lane = new JsonObject();
                lanes.add(ch.jsonKey(), lane);
                if (model.locked(ch)) {
                    lane.addProperty("preserveOriginal", true);
                    continue;
                }
                var raw = ch.events(track);
                lane.addProperty("authored", !raw.isEmpty() && raw.getFirst().pointDivision != null);
                lane.addProperty("fixedStart", true);
                lane.add("points", GSON.toJsonTree(model.row(ch)));
            }
        }
        return layout;
    }

    private static void restorePoints(JsonObject root, ChartManifest chart) {
        if (chart.tracks == null || !root.has("trackPoints")) return;
        JsonObject tracks;
        double horizon;
        try {
            var layout = root.getAsJsonObject("trackPoints");
            if (layout.get("version").getAsInt() != 1) return;
            horizon = layout.get("throughBeat").getAsDouble();
            if (!Double.isFinite(horizon) || horizon < 0) return;
            tracks = layout.getAsJsonObject("tracks");
        } catch (RuntimeException invalid) { return; }
        for (var track : chart.tracks) {
            if (track == null || tracks == null || !tracks.has(Integer.toString(track.id))) continue;
            for (var ch : TrackEventChannel.values()) try {
                var lane = tracks.getAsJsonObject(Integer.toString(track.id)).getAsJsonObject(ch.jsonKey());
                if (lane == null || !lane.has("authored") || !lane.get("authored").getAsBoolean()) continue;
                var array = lane.getAsJsonArray("points");
                if (array.size() > TrackPoints.LIMIT) continue;
                var points = java.util.Arrays.asList(GSON.fromJson(array, TrackPoints.Point[].class));
                if (points.stream().anyMatch(p -> p == null || p.channel != ch
                        || p.position != null && !p.position.represents(p.beat))) continue;
                var events = ChartTrackRules.validatedEvents(ch, TrackPoints.segments(points));
                // The external difficulty always wins. Compare each lane independently.
                if (EditorSpeedCoverage.changed(TrackPoints.through(events, horizon), ch.events(track))) continue;
                ch.setEvents(track, events);
                if (ch == TrackEventChannel.SPEED) {
                    track.unitSpeedInGaps = true;
                    if (track.id == 0) chart.speedEvents = events.stream()
                            .map(e -> new ChartManifest.SpeedEvent(e.startBeat, e.endBeat, e.startValue, e.endValue, e.easingType))
                            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
                }
            } catch (RuntimeException malformed) {
                // Ignore just this stale or malformed lane.
            }
        }
    }

    private static void write(
            Path file,
            EditorTrackLayout layout,
            cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout editor,
            JsonObject origin,
            JsonObject authored,
            JsonObject points, Double playbackStart)
            throws IOException {
        JsonObject root = new JsonObject();
        if (points != null) root.add("trackPoints", points);
        if(playbackStart!=null&&playbackStart>0)root.addProperty("playbackStartBeat",playbackStart);
        if (origin != null) root.add("tempoOrigin", origin);
        if (authored != null && !authored.isEmpty()) root.add("unitSpeedTracks", authored);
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
        if (root.has("unitSpeedTracks")
                && root.get("unitSpeedTracks").isJsonObject()
                && chart.tracks != null) {
            var entries = root.getAsJsonObject("unitSpeedTracks");
            for (var track : chart.tracks)
                try {
                    if (track == null || !entries.has(Integer.toString(track.id))) continue;
                    var item = entries.getAsJsonObject(Integer.toString(track.id));
                    double through = item.get("throughBeat").getAsDouble();
                    if (!Double.isFinite(through) || through < 0) continue;
                    var array = item.getAsJsonArray("events");
                    if (array.size() > 2048) continue;
                    var authored =
                            ChartTrackRules.validatedEvents(
                                    cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel
                                            .SPEED,
                                    java.util.Arrays.asList(
                                            GSON.fromJson(
                                                    array,
                                                    cn.qingtianxiaoyu.rhythmcmaker.chart
                                                                            .ChartManifest.NumEvent
                                                                    []
                                                            .class)));
                    var expanded =
                            cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage
                                    .through(authored, through);
                    if (cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage.changed(
                            expanded, track.speedEvents)) continue;
                    track.speedEvents = new java.util.ArrayList<>(authored);
                    track.unitSpeedInGaps = true;
                    if (track.id == 0)
                        chart.speedEvents =
                                authored.stream()
                                        .map(
                                                e ->
                                                        new cn.qingtianxiaoyu.rhythmcmaker.chart
                                                                .ChartManifest.SpeedEvent(
                                                                e.startBeat,
                                                                e.endBeat,
                                                                e.startValue,
                                                                e.endValue,
                                                                e.easingType))
                                        .collect(
                                                java.util.stream.Collectors.toCollection(
                                                        java.util.ArrayList::new));
                } catch (RuntimeException malformed) {
                    /* Edited official speed records win over stale layout. */
                }
        }
        restorePoints(root, chart);
        if(root.has("playbackStartBeat"))try{
            double beat=root.get("playbackStartBeat").getAsDouble();
            if(Double.isFinite(beat)&&beat>=0&&beat<=1_000_000){
                chart.selectedStartBeat=Math.min(Math.max(1,chart.beatCount),(int)Math.round(beat)+1);
                chart.preciseStartBeat=beat;
            }
        }catch(RuntimeException ignored){ /* Optional Maker marker. */ }
        if (root.has("tempoOrigin"))
            try {
                var o = root.getAsJsonObject("tempoOrigin");
                double base = o.get("baseBpm").getAsDouble(),
                        active = o.get("effectiveBpm").getAsDouble();
                if (Double.isFinite(base)
                        && base > 0
                        && chart.bpms != null
                        && chart.bpms.stream()
                                .anyMatch(e -> e != null && e.beat == 0 && e.bpm == active)) {
                    chart.bpm = base;
                    chart.editorBpmAtStart = true;
                }
            } catch (RuntimeException malformed) {
                /* Keep official tempo authoritative. */
            }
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
