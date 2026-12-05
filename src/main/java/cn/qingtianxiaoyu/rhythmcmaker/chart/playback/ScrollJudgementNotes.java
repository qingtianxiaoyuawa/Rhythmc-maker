package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldInterval;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class ScrollJudgementNotes {
    private ScrollJudgementNotes() {}

    public static List<ChartManifest.Note> schedule(ChartManifest chart, boolean effectPreview,
                                                    Map<ChartManifest.Note, Boolean> holdBoundaries) {
        int active = ChartTrackRules.active(chart);
        var notes = new ArrayList<ChartManifest.Note>();
        for (var note : HoldGroupModel.getInstance().runtimeNotes(chart)) {
            if ((effectPreview || note.trackId == active) && note.id != null && Double.isFinite(note.beat)
                    && (note.type != 2 || note.holdGroup < 0)) notes.add(note);
        }
        for (var hold : HoldInterval.fromChart(chart)) {
            if (!effectPreview && hold.trackId() != active) continue;
            var head = hold.members().getFirst();
            notes.add(head);
            holdBoundaries.put(head, true);
            if (hold.hasEndJudgementBoundary()) {
                var tail = hold.members().getLast();
                notes.add(tail);
                holdBoundaries.put(tail, false);
            }
        }
        notes.sort(Comparator.comparingDouble(note -> note.beat));
        return notes;
    }
}
