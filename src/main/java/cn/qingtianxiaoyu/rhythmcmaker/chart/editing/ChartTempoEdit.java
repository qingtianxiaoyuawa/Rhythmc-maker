package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.BpmEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft;

import java.util.*;
import java.util.function.DoubleUnaryOperator;

/**
 * Global tempo points; Charter inserts in the time domain, but edits/deletions keep beat positions.
 */
public final class ChartTempoEdit {
    private ChartTempoEdit() {}

    public enum Mode {
        ADD,
        SET,
        REMOVE
    }

    public record Edit(Mode mode, double beat, double bpm) {}

    private static final double EPS = 1e-6;

    public static List<BpmEvent> points(ChartManifest c) {
        var result = new ArrayList<BpmEvent>();
        double base = c.bpm > 0 && Double.isFinite(c.bpm) ? c.bpm : 120;
        BpmEvent initial = new BpmEvent(0, base);
        if (c.bpms != null)
            for (var e : c.bpms) {
                if (e == null
                        || !Double.isFinite(e.beat)
                        || e.beat < 0
                        || !Double.isFinite(e.bpm)
                        || e.bpm <= 0) throw new IllegalArgumentException("原谱 BPM 表无效");
                if (e.beat == 0) {
                    if (c.editorBpmAtStart) initial.bpm = e.bpm;
                } else result.add(new BpmEvent(e.beat, e.bpm));
            }
        result.add(initial);
        result.sort(Comparator.comparingDouble(e -> e.beat));
        return result;
    }

    public static boolean visible(BpmEvent p, boolean startOverride) {
        return p.beat != 0 || startOverride;
    }

    public static double current(List<BpmEvent> points, double beat) {
        if (points.isEmpty()) return 120;
        double value = points.getFirst().bpm;
        for (var e : points) {
            if (e.beat > beat) break;
            value = e.bpm;
        }
        return value;
    }

    private static double checked(double beat) {
        if (!Double.isFinite(beat) || beat < 0 || beat > 1_000_000)
            throw new IllegalArgumentException("BPM 改动使拍点超出可编辑范围");
        return beat;
    }

    /** Whole-table transaction. BPM anchors are coordinates, never retimed content. */
    public static ChartManifest replace(ChartManifest source,List<BpmEvent> draft) {
        if(draft==null || draft.isEmpty() || draft.size()>2048)
            throw new IllegalArgumentException("BPM 表应包含 1～2048 个点");
        var points=new ArrayList<BpmEvent>();
        for(var p:draft) {
            if(p==null || !Double.isFinite(p.bpm) || p.bpm<=0 || !Double.isFinite(60/p.bpm))
                throw new IllegalArgumentException("BPM 必须是有效正数");
            points.add(new BpmEvent(checked(p.beat), p.bpm));
        }
        points.sort(Comparator.comparingDouble(e->e.beat));
        if(points.getFirst().beat!=0) throw new IllegalArgumentException("不可移除起始 BPM");
        var old=ChartTiming.prepare(points(source),source.bpm);
        var timing=ChartTiming.prepare(points,points.getFirst().bpm);
        var bound = source.durationSeconds>0 ? timing.secondsToBeat(Math.max(0,source.durationSeconds-source.offsetMillis*.001)) : 1_000_000;
        for(var p:points) if(p.beat>bound+EPS && source.bpms.stream().noneMatch(e->Math.abs(e.beat-p.beat)<EPS))
            throw new IllegalArgumentException("新增 BPM 点超过歌曲末尾");
        return apply(source,points,false,true,old,-1,true);
    }

    // Legacy single-operation documents remain readable with their original semantics.
    public static ChartManifest plan(ChartManifest source, Edit edit) {
        if (edit == null
                || edit.mode == null
                || !Double.isFinite(edit.beat)
                || edit.beat < 0
                || edit.beat > 1_000_000
                || edit.mode != Mode.REMOVE && (!Double.isFinite(edit.bpm) || edit.bpm <= 0))
            throw new IllegalArgumentException("拍点必须有效，BPM 必须是大于零的有限数值");
        var points = points(source);
        int div = Math.clamp(source.divisionsPerBeat, 1, 32);
        double at =
                edit.mode == Mode.REMOVE ? edit.beat : Math.round(edit.beat * div) / (double) div;
        // A later anchor itself can land off-grid after a seconds-preserving insert. Editing that
        // listed point must not create another one.
        if (edit.mode == Mode.SET)
            for (var point : points)
                if (visible(point, source.editorBpmAtStart)
                        && Math.abs(point.beat - edit.beat) <= EPS) {
                    at = point.beat;
                    break;
                }
        final double target = at;
        BpmEvent existing =
                points.stream()
                        .filter(e -> Math.abs(e.beat - target) <= EPS)
                        .findFirst()
                        .orElse(null);
        boolean hidden = existing != null && !visible(existing, source.editorBpmAtStart);
        if (edit.mode == Mode.ADD && existing != null && !hidden)
            throw new IllegalArgumentException("该网格拍点已有 BPM，请使用覆盖");
        if (edit.mode == Mode.REMOVE && (existing == null || hidden))
            throw new IllegalArgumentException("该拍没有可删除的 BPM 事件");
        boolean inserted = existing == null;
        boolean override = source.editorBpmAtStart;
        var old = ChartTiming.prepare(points, points.getFirst().bpm);
        if (inserted) {
            if (points.size() >= 2048) throw new IllegalArgumentException("BPM 点过多");
            double prevSec = old.beatToSeconds(at), prevBeat = at, rate = edit.bpm;
            for (var e : points)
                if (e.beat > at) {
                    double sec = old.beatToSeconds(e.beat);
                    e.beat = checked(prevBeat + (sec - prevSec) * rate / 60);
                    prevSec = sec;
                    prevBeat = e.beat;
                    rate = e.bpm;
                }
            points.add(new BpmEvent(at, edit.bpm));
            points.sort(Comparator.comparingDouble(e -> e.beat));
        } else if (edit.mode == Mode.REMOVE) {
            if (existing.beat == 0) {
                override = false;
                existing.bpm = source.bpm;
            } else points.remove(existing);
        } else {
            existing.bpm = edit.bpm;
            if (existing.beat == 0) override = true;
        }
        return apply(source,points,override,inserted,old,target,false);
    }

    private static ChartManifest apply(ChartManifest source,List<BpmEvent> points,boolean override,
            boolean inserted,ChartTiming.Prepared old,double target,boolean whole) {
        for (int i = 1; i < points.size(); i++)
            if (points.get(i).beat - points.get(i - 1).beat < 1e-9)
                throw new IllegalArgumentException("变更后两个 BPM 点过近");
        var next = NoteEditorDraft.snapshot(source);
        next.bpms = points;
        next.editorBpmAtStart = override;
        if(whole) next.bpm=points.getFirst().bpm;
        var timing = ChartTiming.prepare(next);
        DoubleUnaryOperator map =
                b ->
                        !inserted || b <= target
                                ? b
                                : checked(timing.secondsToBeat(old.beatToSeconds(b)));
        double end =
                Math.max(
                        1,
                        checked(
                                Math.max(
                                        0,
                                        timing.secondsToBeat(
                                                Math.max(
                                                        0,
                                                        next.durationSeconds
                                                                - next.offsetMillis / 1000d)))));
        for (var point : points) end = Math.max(end, point.beat);
        if(whole) retimeEntrances(next,old,timing);
        for (var note : next.notes)
            if (note != null) {
                double oldBeat = note.beat;
                note.beat = map.applyAsDouble(oldBeat);
                note.time = timing.beatToSeconds(note.beat);
                if (!Double.isFinite(note.time)) throw new IllegalArgumentException("BPM 时长超出范围");
                if (oldBeat != note.beat) {
                    note.z = PlaybackCoordinates.editorWorldZAtBeat(next, note.beat) - .5;
                    note.editorBeat = null;
                }
                end = Math.max(end, note.beat);
            }
        for (var track : next.tracks)
            if (track != null)
                for (var ch : TrackEventChannel.values()) {
                    var events = ch.events(track);
                    if (events != null)
                        for (var e : events)
                            if (e != null) {
                                e.startBeat = map.applyAsDouble(e.startBeat);
                                e.endBeat = map.applyAsDouble(e.endBeat);
                            }
                }
        if (next.speedEvents != null)
            for (var e : next.speedEvents)
                if (e != null) {
                    e.startBeat = map.applyAsDouble(e.startBeat);
                    e.endBeat = map.applyAsDouble(e.endBeat);
                }
        EffectClips.retime(source, next, map);
        // Do not shorten an authored chart with no audio duration (e.g. draft/fixture charts).
        if (next.durationSeconds <= 0) end = Math.max(end, map.applyAsDouble(source.totalBeats));
        for (var e : next.effects)
            if (e.has("beat")) end = Math.max(end, e.get("beat").getAsDouble());
        next.totalBeats = whole && next.durationSeconds>0 ? checked(EditorSongRange.audio(next)) : checked(end);
        next.beatCount = Math.max(1, (int) Math.ceil(end));
        next.trackLength = Math.max(8, Math.multiplyExact(next.beatCount, Math.clamp(next.divisionsPerBeat,1,32)));
        next.selectedStartBeat =
                Math.clamp(
                        (int)
                                        Math.round(
                                                map.applyAsDouble(
                                                        Math.max(0, source.selectedStartBeat - 1)))
                                + 1,
                        1,
                        next.beatCount);
        return next;
    }

    // Official tracks share one duration. Preserve every start via per-note delays,
    // and use the shortest required duration so no note finishes after its hit.
    private static void retimeEntrances(ChartManifest chart,ChartTiming.Prepared old,ChartTiming.Prepared next){
        var grouped=new HashMap<Integer,List<ChartManifest.Note>>();
        for(var n:chart.notes) if(n!=null&&!n.animationDisabled) grouped.computeIfAbsent(n.trackId,k->new ArrayList<>()).add(n);
        for(var track:chart.tracks){
            if(track==null||track.entrance==null||!grouped.containsKey(track.id))continue;
            var a=track.entrance;
            double lead=0,duration=Double.POSITIVE_INFINITY;
            for(var n:grouped.get(track.id)){
                double start=n.beat-a.lead+Math.clamp(n.animationDelayBeats,0,Math.max(0,a.lead-a.duration));
                double mapped=next.secondsToBeat(old.beatToSeconds(start));
                n.animationDelayBeats=next.secondsToBeat(old.beatToSeconds(n.beat))-mapped;
                lead=Math.max(lead,n.animationDelayBeats);
                duration=Math.min(duration,Math.min(n.animationDelayBeats,next.secondsToBeat(old.beatToSeconds(start+a.duration))-mapped));
            }
            if(!Double.isFinite(lead)||duration<=0)throw new IllegalArgumentException("入场动画时长超出范围");
            for(var n:grouped.get(track.id))n.animationDelayBeats=Math.max(0,lead-n.animationDelayBeats);
            a.lead=lead;a.duration=duration;
        }
    }
}
