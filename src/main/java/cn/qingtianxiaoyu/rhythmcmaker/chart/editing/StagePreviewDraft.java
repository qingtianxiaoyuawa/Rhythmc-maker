package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashSet;

/** The playback stage never owns an editable or persistable chart. An empty document means no overrides. */
public final class StagePreviewDraft {
    private static final Gson JSON = new Gson();
    private StagePreviewDraft() {}

    public static ChartManifest prepare(ChartManifest source, boolean track, String document) {
        if (document.length() > TrackEditorPackets.MAX_DOCUMENT) throw new IllegalArgumentException("预览草稿过大，请先保存");
        var chart = NoteEditorDraft.liveSnapshot(source);
        if (document.isEmpty()) return chart;
        var edits = JsonParser.parseString(document).getAsJsonArray();
        if (!track) {
            var effects = new ArrayList<JsonObject>(edits.size());
            for (var entry : edits) effects.add(entry.getAsJsonObject());
            // Compiles 2.0 strips and leaves unrelated 1.0 effects in the same official stream.
            EffectClips.save(chart, true, effects, null);
            return chart;
        }
        if (edits.size() > chart.tracks.size()) throw new IllegalArgumentException("轨道草稿已失效");
        var ids = new HashSet<Integer>();
        for (var entry : edits) {
            var changed = JSON.fromJson(entry, ChartManifest.Track.class);
            var original = ChartTrackRules.find(chart, changed.id);
            if (original == null || !ids.add(changed.id)) throw new IllegalArgumentException("轨道草稿已失效");
            ChartTrackRules.validate(changed, original);
            changed.unitSpeedInGaps |= original.unitSpeedInGaps || EditorSpeedCoverage.changed(original.speedEvents, changed.speedEvents);
            chart.tracks.set(chart.tracks.indexOf(original), changed);
            if (changed.id == 0) {
                chart.speedEvents = new ArrayList<>(changed.speedEvents.size());
                for (var e : changed.speedEvents) chart.speedEvents.add(new ChartManifest.SpeedEvent(e.startBeat, e.endBeat, e.startValue, e.endValue, e.easingType));
            }
        }
        return chart;
    }
}
