package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;

/** Reversible region edits and detached copies for chart snapshots. */
public final class NoteChanges {
    private NoteChanges() {}

    public record Plan(Map<String,Note> before, Map<String,Note> after) {
        public void apply(ChartManifest chart) {
            var result = new ArrayList<Note>(); var added = new HashSet<String>();
            for (var n : chart.notes) {
                if (n == null || !before.containsKey(n.id)) result.add(n);
                else if (after.containsKey(n.id)) { result.add(after.get(n.id)); added.add(n.id); }
            }
            after.forEach((id,n) -> { if (!added.contains(id)) result.add(n); }); chart.notes = result;
        }
    }
    public static Note copy(Note n) {
        var c=new Note(); c.id=n.id;c.trackId=n.trackId;c.type=n.type;c.beat=n.beat;c.time=n.time;c.editorBeat=n.editorBeat;
        c.x=n.x;c.y=n.y;c.z=n.z;c.sourceX=n.sourceX;c.sourceY=n.sourceY;c.sourceZ=n.sourceZ;
        c.scaleX=n.scaleX;c.scaleY=n.scaleY;c.scaleZ=n.scaleZ;c.rotationX=n.rotationX;c.rotationY=n.rotationY;c.rotationZ=n.rotationZ;
        c.animationDelayBeats=n.animationDelayBeats;c.animationDisabled=n.animationDisabled;c.holdGroup=n.holdGroup;c.holdRole=n.holdRole;c.visualOnly=n.visualOnly;return c;
    }
    public static Plan reverse(Plan plan){return new Plan(plan.after,plan.before);}
}
