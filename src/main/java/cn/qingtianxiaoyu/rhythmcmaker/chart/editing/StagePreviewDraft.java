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
        return apply(NoteEditorDraft.liveSnapshot(source), track, document);
    }

    /** Overlay for a running stage. No copying notes, editor world indexes, or unrelated channels. */
    public static ChartManifest refresh(ChartManifest source, boolean track, String document) {
        if (document.length() > TrackEditorPackets.MAX_DOCUMENT) throw new IllegalArgumentException("预览草稿过大");
        var chart = new ChartManifest();
        chart.bpm = source.bpm;
        chart.bpms = source.bpms;
        chart.offsetMillis = source.offsetMillis;
        chart.divisionsPerBeat = source.divisionsPerBeat;
        chart.tracks = new ArrayList<>(source.tracks);
        chart.speedEvents = source.speedEvents;
        if (!track) {
            chart.initialTime = source.initialTime;
            chart.effects = new ArrayList<>(source.effects);
            var layout = source.effectEditorLayout;
            if (layout != null) {
                // EffectClips.save replaces groups/second on its outer layout. Never use the saved owner.
                chart.effectEditorLayout = new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout();
                chart.effectEditorLayout.groups = layout.groups;
                chart.effectEditorLayout.second = layout.second;
            }
        }
        return apply(chart, track, document);
    }

    private static ChartManifest apply(ChartManifest chart, boolean track, String document) {
        if (document.isEmpty()) return chart;
        var root = JsonParser.parseString(document);
        boolean solo = !track&&root.isJsonObject()&&root.getAsJsonObject().has("studioOnly");
        boolean classic = !track && root.isJsonObject()&&!solo;
        var edits = solo ? root.getAsJsonObject().getAsJsonArray("studioOnly")
                : classic ? root.getAsJsonObject().getAsJsonArray("classic") : root.getAsJsonArray();
        if (edits == null) throw new IllegalArgumentException("无效的预览草稿");
        if (!track) {
            if(solo){
                chart.effects=new ArrayList<>();
                chart.effectEditorLayout=new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout();
            }
            var effects = new ArrayList<JsonObject>(edits.size());
            for (var entry : edits) effects.add(entry.getAsJsonObject());
            // Compiles 2.0 strips and leaves unrelated 1.0 effects in the same official stream.
            EffectClips.save(chart, !classic, effects, classic
                    ? new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout() : null);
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
