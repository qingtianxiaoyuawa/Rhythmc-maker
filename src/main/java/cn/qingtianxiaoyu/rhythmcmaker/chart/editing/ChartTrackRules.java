package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ChartTrackRules {
    private static final Gson JSON = new Gson();
    private ChartTrackRules() {}

    public static ChartManifest.Track find(ChartManifest chart, int id) {
        if (chart.tracks != null) for (var track : chart.tracks) if (track != null && track.id == id) return track;
        return null;
    }

    public static int active(ChartManifest chart) {
        if (find(chart, chart.editorActiveTrack) != null) return chart.editorActiveTrack;
        if (chart.tracks != null) for (var track : chart.tracks) if (track != null) return track.id;
        return 0;
    }

    public static String label(ChartManifest.Track track) {
        return track.name == null || track.name.isBlank() ? "Track " + track.id : track.name;
    }

    public static ChartManifest.Track copy(ChartManifest.Track track) {
        return JSON.fromJson(JSON.toJsonTree(track), ChartManifest.Track.class);
    }

    public static boolean referenced(List<? extends JsonElement> effects, int track) {
        if (effects == null) return false;
        for (var effect : effects) {
            if (effect == null || !effect.isJsonObject()) continue;
            var event = effect.getAsJsonObject();
            if (hasTrackReference(event, track)) return true;
            var p = event.get("properties");
            if (p != null && p.isJsonObject() && hasTrackReference(p.getAsJsonObject(), track)) return true;
        }
        return false;
    }

    private static boolean hasTrackReference(com.google.gson.JsonObject event, int id) {
        return List.of("track", "trackId", "tracks", "trackIds", "track-ids").stream().anyMatch(key -> references(event.get(key), id));
    }

    private static boolean references(JsonElement value, int id) {
        if (value == null || value.isJsonNull()) return false;
        if (value.isJsonArray()) {
            for (var node : value.getAsJsonArray()) if (references(node, id)) return true;
            return false;
        }
        if (!value.isJsonPrimitive()) return false;
        try { return value.getAsDouble() == id; } catch (RuntimeException ignored) { return false; }
    }

    public static void validate(ChartManifest.Track track) {
        if (track == null || track.name == null || track.name.length() > 48 || track.name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("轨道名称无效（最多 48 个字符）");
        }
        track.name = track.name.strip();
        var entrance = track.entrance;
        if (entrance != null && (entrance.preset == null || !entrance.preset.matches("[A-Za-z0-9._-]{1,64}")
                || !Double.isFinite(entrance.lead) || !Double.isFinite(entrance.duration) || entrance.duration <= 0
                || entrance.duration > entrance.lead)) {
            throw new IllegalArgumentException("入场动画应在判定拍前完成");
        }
        if (entrance != null) cn.qingtianxiaoyu.rhythmcmaker.chart.NoteEntranceAnimation.validate(
                cn.qingtianxiaoyu.rhythmcmaker.chart.NoteEntranceAnimation.definition(entrance));
        for (var channel : TrackEventChannel.values()) {
            var events = channel.events(track);
            if (events == null || events.size() > 2048) throw new IllegalArgumentException("轨道通道事件过多或无效");
            var sorted = new ArrayList<>(events);
            for (var event : sorted) {
                if (event == null || !Double.isFinite(event.startBeat) || !Double.isFinite(event.endBeat)
                        || event.startBeat < 0 || event.endBeat < event.startBeat || event.endBeat > 1_000_000
                        || !Double.isFinite(event.startValue) || !Double.isFinite(event.endValue)
                        || Math.abs(event.startValue) > 10_000 || Math.abs(event.endValue) > 10_000
                        || event.easingType < 0 || event.easingType > 33) throw new IllegalArgumentException("轨道事件的拍点、数值或缓动无效");
            }
            sorted.sort(Comparator.comparingDouble(event -> event.startBeat));
            double end = -1, lastStart = -1;
            for (var event : sorted) {
                if (event.startBeat < end || event.startBeat == lastStart) throw new IllegalArgumentException(channel.label() + "事件不能重叠");
                end = event.endBeat; lastStart = event.startBeat;
            }
            channel.setEvents(track, sorted);
        }
    }

    public static double entranceProgress(ChartManifest.TrackEntrance entrance, double noteBeat, double now) {
        if (entrance == null || entrance.duration <= 0) return 1;
        return Math.clamp((now - (noteBeat - entrance.lead)) / entrance.duration, 0.0, 1.0);
    }
}
