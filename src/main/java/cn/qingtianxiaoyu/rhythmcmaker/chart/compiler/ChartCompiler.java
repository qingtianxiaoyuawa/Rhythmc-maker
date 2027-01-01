package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;

/** Runtime-only compilation. The authoring snapshot is never supplied to optimization passes. */
public final class ChartCompiler {
    private ChartCompiler() {}

    public record Result(String json, ExportOptions.Tier tier, String changes) {}

    public static Result compile(JsonObject runtime, double endBeat, double songEnd, ExportOptions options)
            throws IOException {
        GlyphMetrics.clearCache();
        var raw = (JSONObject) JSONObject.convert(runtime);
        var read = RmccReadBack.read(raw);
        if (!read.ok()) throw new IOException("谱面数据无效 " + read.errors().getFirst());
        var source = new ExportIr();
        source.meta = raw.getJSONObject("meta");
        source.bpms = read.bpms();
        source.endBeat = endBeat;
        source.songEndBeat = songEnd;
        source.noteAnimations.putAll(read.animations());
        int n = 0;
        for (var track : read.tracks()) {
            var t = ExportIr.IrTrack.of(track, "", track.studioInternal(), Msg.of("track", track.id()));
            for (var note : track.notes()) t.notes.add(new ExportIr.IrNote(note, n, Msg.of("note", n++)));
            source.tracks.add(t);
        }
        int i = 0;
        for (var e : read.effects())
            source.effects.add(new ExportIr.IrEffect(e.eventType(), e.beat(), e.properties(), Msg.of("effect", i++)));
        source.effects.sort(Comparator.comparingDouble(e -> e.beat));
        var reference = source.copy();
        reference.effects.removeIf(e -> e.beat > songEnd + LosslessPasses.EPS);
        try {
            return optimize(source, reference, options, false);
        } catch (IOException | RuntimeException failure) {
            if (options.tier() == ExportOptions.Tier.SAFE) throw failure;
            org.slf4j.LoggerFactory.getLogger(ChartCompiler.class).warn("RMCC verification failed, trying SAFE", failure);
            return optimize(source, reference, options.withTier(ExportOptions.Tier.SAFE), true);
        }
    }

    private static Result optimize(ExportIr source, ExportIr reference, ExportOptions options, boolean fallback)
            throws IOException {
        var ir = source.copy();
        var sink = new Diagnostic.Sink();
        LosslessPasses.canonicalizeEvents(ir);
        LosslessPasses.cleanEffects(ir, sink);
        LosslessPasses.cleanNotes(ir, options.removeDuplicateNotes(), sink);
        if (!ir.removedNoteOrigins.isEmpty()) checkHolds(source, ir);
        OptimizerPipeline.run(ir, reference, options, sink, new ArrayList<>());
        // A chart with no notes still needs a playable default track in Maker.
        var first = ir.tracks.isEmpty() ? null : ir.tracks.getFirst();
        LosslessPasses.pruneTracks(ir);
        if (ir.tracks.isEmpty() && first != null) ir.tracks.add(first);
        LosslessPasses.cleanAnimationDefinitions(ir);
        if (sink.hasErrors()) throw new IOException("谱面检查未通过 " + sink.sorted().getFirst().code());
        var errors = EquivalenceChecker.check(reference, ir, options, 1);
        if (!errors.isEmpty()) throw new IOException("导出等价检查失败 " + errors.getFirst().line());
        String json = RmccWriter.write(ir);
        var back = RmccReadBack.read(json);
        if (!back.ok()) throw new IOException("导出回读失败 " + back.errors().getFirst());
        var changes = new StringJoiner("，");
        if (fallback) changes.add("校验未通过，已回退到安全档");
        delta(changes, "音符", source.noteCount(), ir.noteCount());
        delta(changes, "轨道", source.tracks.size(), ir.tracks.size());
        delta(changes, "轨道事件", events(source), events(ir));
        delta(changes, "特效", source.effects.size(), ir.effects.size());
        delta(changes, "入场预设", source.noteAnimations.size(), ir.noteAnimations.size());
        return new Result(json, options.tier(), changes.toString());
    }

    private static void checkHolds(ExportIr source, ExportIr output) throws IOException {
        for (var track : source.tracks) {
            var counts = new HashMap<Integer,Integer>();
            var kept = new HashMap<Integer,Integer>();
            for (var n : track.notes) {
                int group = n.note().holdGroup();
                if (group < 0 || n.note().noteType() != NoteType.HOLD) continue;
                counts.merge(group, 1, Integer::sum);
                if (!output.removedNoteOrigins.contains(n.origin())) kept.merge(group, 1, Integer::sum);
            }
            for (var entry : counts.entrySet())
                if (entry.getValue() > 1 && kept.getOrDefault(entry.getKey(), 0) == 1)
                    throw new IOException("移除相同音符会破坏 HOLD 组，请关闭去重或调整重叠音符");
        }
    }

    private static int events(ExportIr ir) {
        return ir.tracks.stream().flatMap(t -> t.channels.stream()).mapToInt(List::size).sum();
    }

    private static void delta(StringJoiner changes, String label, int before, int after) {
        if (before != after) changes.add(label + " " + before + " → " + after);
    }
}
