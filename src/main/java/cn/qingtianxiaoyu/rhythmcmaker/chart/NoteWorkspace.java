package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import java.util.*;

/** Selected ids always refer to real notes; a Hold group is one timeline item. */
public final class NoteWorkspace {
    private NoteWorkspace() {}
    public enum Action { FETCH, SET, TRANSFORM, SHIFT, DELETE, ADJUST, LIVE_SET, LIVE_SHIFT, LIVE_DELETE, UNDO, REDO, ENTRANCE_DELAY_TO, ENTRANCE_DISABLED_TO;
        public boolean entranceTo() { return this == ENTRANCE_DELAY_TO || this == ENTRANCE_DISABLED_TO; }
    }
    public record Edit(List<String> ids, int type, double x, double y, double z, double shift,
                       EditorBeat beat, double[] transform, double delay, boolean disabled) {}
    public record Item(Note head, Note tail, NoteKind kind) {
        public String id() { return head.id; }
        public double start() { return head.beat; }
        public double end() { return tail.beat; }
    }
    public static List<Item> items(Collection<Note> notes, int track) {
        var result = new ArrayList<Item>(); var groups = new LinkedHashMap<Integer,List<Note>>();
        for (var n : notes) {
            if (n == null || n.visualOnly || n.trackId != track || n.id == null) continue;
            if (NoteKind.of(n) == NoteKind.HOLD_GROUP) groups.computeIfAbsent(n.holdGroup, k -> new ArrayList<>()).add(n);
            else result.add(new Item(n,n,NoteKind.of(n)));
        }
        for (var members : groups.values()) {
            members.sort(Comparator.comparingDouble(n -> n.beat));
            var head = members.stream().filter(n -> n.holdRole == HoldRole.HEAD).findFirst().orElse(members.getFirst());
            var tail = members.stream().filter(n -> n.holdRole == HoldRole.TAIL).findFirst().orElse(members.getLast());
            result.add(new Item(head,tail,NoteKind.HOLD_GROUP));
        }
        result.sort(Comparator.comparingDouble(Item::start).thenComparing(Item::id)); return result;
    }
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
    public static boolean same(Note a,Note b){return a!=null && b!=null && a.trackId==b.trackId&&a.type==b.type&&a.holdGroup==b.holdGroup&&a.holdRole==b.holdRole
            &&a.visualOnly==b.visualOnly&&a.x==b.x&&a.y==b.y&&a.z==b.z&&a.beat==b.beat&&Objects.equals(a.editorBeat,b.editorBeat)
            &&Objects.equals(a.sourceX,b.sourceX)&&Objects.equals(a.sourceY,b.sourceY)&&Objects.equals(a.sourceZ,b.sourceZ)
            &&a.scaleX==b.scaleX&&a.scaleY==b.scaleY&&a.scaleZ==b.scaleZ&&a.rotationX==b.rotationX&&a.rotationY==b.rotationY&&a.rotationZ==b.rotationZ
            &&a.animationDisabled==b.animationDisabled&&a.animationDelayBeats==b.animationDelayBeats;}
    private static void require(boolean valid, String text) { if (!valid) throw new IllegalArgumentException(text); }
    public static Plan plan(ChartManifest chart, int track, Action action, Edit edit) {
        boolean liveSet=action==Action.LIVE_SET;
        if(liveSet) action=Action.SET;
        if(action==Action.LIVE_SHIFT) action=Action.SHIFT;
        if(action==Action.LIVE_DELETE) action=Action.DELETE;
        require(edit != null && edit.ids != null && !edit.ids.isEmpty() && edit.ids.size() <= 4096, "每次请选择 1–4096 项");
        Set<String> ids = new HashSet<>(edit.ids); Set<Integer> groups = new HashSet<>(); int found = 0;
        for (var n : chart.notes) if (n != null && n.trackId == track && !n.visualOnly && ids.contains(n.id)) {
            found++; if (n.type == 2 && n.holdGroup >= 0) groups.add(n.holdGroup);
        }
        require(found == ids.size() && found == edit.ids.size(), "选择已变化，请刷新音符");
        var before = new LinkedHashMap<String,Note>(); var work = new ChartManifest();
        work.bpm=chart.bpm; work.bpms=chart.bpms; work.laneCount=chart.laneCount; work.trackHeight=chart.trackHeight; work.divisionsPerBeat=chart.divisionsPerBeat;
        for (var n : chart.notes) if (n != null && n.trackId == track && (ids.contains(n.id) || n.type==2 && groups.contains(n.holdGroup))) {
            before.put(n.id,n);
            if (!n.visualOnly) { var copy=copy(n); work.notes.add(copy); }
        }
        if (action == Action.DELETE) return new Plan(before,Map.of());
        var groupCharts=new HashMap<Integer,ChartManifest>();
        for (var n : work.notes) if (n.type==2 && n.holdGroup>=0) {
            var group=groupCharts.computeIfAbsent(n.holdGroup,k->{var c=new ChartManifest();c.bpm=work.bpm;c.bpms=work.bpms;c.divisionsPerBeat=work.divisionsPerBeat;return c;});
            group.notes.add(n);
        }
        for (var g : groupCharts.values()) require(HoldGroupRules.isValidGroup(g,g.notes.getFirst()),"Hold 组首尾无效，不能修改");
        // A To edit replaces only the requested field. Do not copy the other override from the first item.
        if (action.entranceTo()) {
            if (action == Action.ENTRANCE_DELAY_TO) require(Double.isFinite(edit.delay) && edit.delay >= 0, "入场延迟须为有限非负数");
            var after = new LinkedHashMap<String,Note>();
            for (var n : before.values()) {
                var copy = copy(n);
                if (action == Action.ENTRANCE_DELAY_TO) copy.animationDelayBeats = edit.delay;
                else copy.animationDisabled = edit.disabled;
                after.put(copy.id, copy);
            }
            return new Plan(before, after);
        }
        if (action == Action.SET) {
            require(ids.size()==1,"请选择一个音符"); var n=work.notes.stream().filter(t -> ids.contains(t.id)).findFirst().orElseThrow();
            var model=NoteEditingModel.getInstance(); require(model.canEdit(work,n),"只能编辑 Hold 组首尾");
            require(edit.type==n.type || model.setType(work,n,edit.type),"音符类型无效");
            double ry=n.type==2?0:NoteEditRules.editorRelativeY(n.y,n.type);
            if (n.x!=edit.x || ry!=edit.y) require(model.setPosition(work,n,edit.x,edit.y,n.beat),"坐标超出轨道或不符合 0.05 格步长");
            if (edit.beat!=null) require(model.setBeat(work,n,edit.beat),"分数拍点无效或 Hold 首尾次序不正确");
            require(edit.transform!=null && edit.transform.length==6,"变换参数不完整");
            for (var f: NoteTransformField.values()) if(f.get(n)!=edit.transform[f.ordinal()]) {
                double v=edit.transform[f.ordinal()];
                if(liveSet){require(Double.isFinite(v)&&v>=f.minimum()&&v<=f.maximum()&&Math.abs(v*10-Math.rint(v*10))<1e-6,"变换超出范围或步长不正确");f.set(n,v);}
                else require(model.setTransform(work,n,f,v),"变换超出范围或步长不正确");
            }
            require(Double.isFinite(edit.delay)&&edit.delay>=0,"入场延迟须为非负数"); n.animationDelayBeats=edit.delay; n.animationDisabled=edit.disabled;
        } else if (action==Action.SHIFT || action==Action.TRANSFORM || action==Action.ADJUST) {
            var layout=EditorTrackLayout.of(work); var timing=ChartTiming.prepare(work);
            if(action!=Action.SHIFT) require(edit.transform!=null && edit.transform.length==6,"变换参数不完整");
            for(var n:work.notes) {
                if(action==Action.SHIFT) {
                    double b=n.beat+edit.shift; require(Double.isFinite(b)&&b>=0&&b<=EditorBeat.MAX_WHOLE,"所选音符超出时间轴范围");
                    if(edit.shift!=0){n.beat=b;n.time=timing.beatToSeconds(b);n.z=PlaybackCoordinates.editorWorldZAtBeat(work,b)-.5;n.editorBeat=null;}
                } else {
                    double x=n.x+edit.x, y=NoteEditRules.editorRelativeY(n.y,n.type)+edit.y;
                    if(edit.x!=0){require(Double.isFinite(x)&&Math.abs(x)<=layout.halfWidth(),"X 位移超出轨道");n.x=x;n.sourceX=x;}
                    if(edit.y!=0){require(n.type!=2 && Double.isFinite(y)&&y>=0&&y<=layout.maximumRelativeY(),"Y 位移超出轨道或选区包含高度固定的 Hold");n.y=NoteEditRules.editorAbsoluteY(y,n.type);n.sourceY=y;}
                    if(edit.z!=0){double z=(n.sourceZ==null?0:n.sourceZ)+edit.z;require(Double.isFinite(z)&&Math.abs(z)<=10000,"播放深度偏移无效");n.sourceZ=z;}
                    for(var f:NoteTransformField.values()) {
                        int i=f.ordinal(); double arg=edit.transform[i]; if(arg==(action==Action.TRANSFORM && i<3?1:0)) continue;
                        double v=action==Action.TRANSFORM && i<3?f.get(n)*arg:f.get(n)+arg;
                        require(Double.isFinite(v)&&v>=f.minimum()-1e-8&&v<=f.maximum()+1e-8,"所选音符的缩放或旋转超出范围");
                        f.set(n,action==Action.ADJUST ? Math.clamp(v,f.minimum(),f.maximum()) : NoteGeometry.stepped(v,f.minimum(),f.maximum(),f.step()));
                    }
                }
            }
        } else throw new IllegalArgumentException("未知音符操作");
        var after=new LinkedHashMap<String,Note>(); for(var n:work.notes) if(!n.visualOnly) after.put(n.id,n);
        for(var entry:groupCharts.entrySet()) {
            var g=entry.getValue(); HoldGroupModel.getInstance().reconcileGroup(g,track,entry.getKey());
            for(var n:g.notes) if(n.visualOnly) after.put(n.id,n);
            require(after.size()<=100_000,"本次修改影响的实体过多，请缩小选区");
        }
        return new Plan(before,after);
    }
}
