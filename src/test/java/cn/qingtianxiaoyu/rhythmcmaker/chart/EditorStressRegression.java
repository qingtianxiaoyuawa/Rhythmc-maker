package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteTargetIndex;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;

public final class EditorStressRegression {
    private static final Bounds BOX = new Bounds(new Point(-2, 65, -500003), new Point(2, 68, -3), 4, 125000, 0, "test");

    private static ChartManifest chart(int count) {
        var c = new ChartManifest();
        c.id = "editor-stress";
        c.bpm = 120;
        c.title = "压力测试";
        c.audioFile = "audio.wav";
        c.difficulty = "ED";
        c.durationSeconds = count / 8.0 + 10;
        c.tracks.add(new ChartManifest.Track(0));
        for (int i = 0; i < count; i++) {
            var n = new Note();
            n.id = "n" + i;
            n.editorBeat = new EditorBeat(i / 4, (i % 4) * 3, 12);
            n.beat = n.editorBeat.value();
            n.time = n.beat / 2;
            n.sourceX = n.x = 1;
            n.y = 66;
            n.sourceY = 0.0;
            n.z = -3 - i;
            c.notes.add(n);
        }
        return c;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void tempo() {
        var c = chart(0);
        var random = new Random(217);
        for (int i = 0; i < 10000; i++) c.bpms.add(new ChartManifest.BpmEvent(i * .25, 45 + random.nextInt(240)));
        var timing = ChartTiming.prepare(c);
        double elapsed = 0;
        for (var event : c.bpms) {
            check(Math.abs(timing.beatToSeconds(event.beat) - elapsed) < 1e-8, "tempo boundary");
            for (int j = 0; j < 100; j++) {
                double beat = event.beat + j / 400.0;
                double seconds = elapsed + (beat - event.beat) * 60 / event.bpm;
                check(Math.abs(timing.secondsToBeat(seconds) - beat) < 1e-8
                        && Math.abs(timing.beatToSeconds(beat) - seconds) < 1e-8, "tempo drift");
            }
            elapsed += 15 / event.bpm;
        }
        c.bpms.getFirst().bpm = 300;
        check(Math.abs(ChartTiming.prepare(c).beatToSeconds(.25) - .05) < 1e-9, "stale tempo");
        System.out.println("PASS 10000 tempo boundaries and 1000000 conversions each way");
    }

    private static void targets(int count) {
        var c = chart(count);
        var index = NoteTargetIndex.build(c);
        var other = NoteChanges.copy(c.notes.getFirst());
        other.id = "other";
        other.trackId = 1;
        c.notes.add(other);
        index.add(c, other);
        int stale = 0;
        for (var n : c.notes) {
            if (n == other) continue;
            var previous = NoteChanges.copy(n);
            if ((int)n.z % 2 == 0) n.x = -1;
            else n.rotationY = 45;
            index.remove(previous);
            index.add(c, n);
            if (index.find(0, null, 1, 66, (int)n.z) != null) stale++;
            check(index.findById(n.id) == n, "lost id");
            if (n.x == -1) check(index.find(0, null, -1, 66, (int)n.z) == n, "missing new position");
        }
        check(index.find(1, null, 1, 66, -3) == other, "cross-track removal");
        check(stale == 0, "stale block targets " + stale + "/" + count);
        var second = NoteChanges.copy(other);
        second.id = "second";
        c.notes.add(second);
        index.add(c, second);
        index.remove(NoteChanges.copy(other));
        check(index.find(1, null, 1, 66, -3) == second, "lost overlapping owner");
        index.remove(NoteChanges.copy(second));
        check(index.find(1, null, 1, 66, -3) == null, "last owner retained");
    }

    private static void edit(ChartManifest c, RegionNotes history, Settings s, int revision) {
        var plan = history.plan(c, BOX, s, new Feedback(), revision, false, Map.of());
        plan.apply(c);
        history.accepted(s, plan, revision + 1);
    }

    private static void batch(int count, boolean testRedo) {
        var c = chart(count);
        var history = new RegionNotes();
        c.notes.getFirst().sourceX = null;
        var s = new Settings();
        s.a = new Point(1, 66, -3);
        s.b = new Point(1, 66, -2-count);
        s.op = Op.ATTR;
        s.attributes = 1;
        s.scales[0] = 1.5;
        edit(c, history, s, 0);
        check(c.notes.getFirst().sourceX == null, "attribute edit changed source coordinates");
        if (!testRedo) {
            for (int i = 0; i < count; i++) {
                var n = c.notes.get(i);
                check(n.scaleX == 1.5 && new EditorBeat(i/4, i%4*3, 12).equals(n.editorBeat),
                        "lost fraction during attribute edit at " + i);
            }
            s.op = Op.MOVE;
            s.shift = .25;
            edit(c, history, s, 1);
            check(c.notes.stream().allMatch(n -> n.editorBeat == null || n.editorBeat.represents(n.beat)), "stale fraction");
            return;
        }
        s.op = Op.UNDO;
        edit(c, history, s, 1);
        s.op = Op.ATTR;
        s.scales[0] = 1;
        edit(c, history, s, 2);
        check(history.rows().size() == 1 && history.rows().getFirst().undone(), "no-op erased redo");
        for (int i = 0; i < 40; i++) {
            s.op = i % 2 == 0 ? Op.REDO : Op.UNDO;
            edit(c, history, s, 3+i);
            double expected = s.op == Op.REDO ? 1.5 : 1;
            check(c.notes.size() == count && c.notes.stream().allMatch(n -> n.scaleX == expected), "history drift");
        }
    }

    private static void storage(int count, boolean refresh) throws Exception {
        var root = Files.createTempDirectory("maker-save-stress-");
        try {
            var c = chart(count);
            var dir = root.resolve("projects").resolve(c.id);
            LocalProject.save(dir, c);
            if (count == 1 && !refresh) {
                for (int i = 0; i < 100; i++) {
                    c.artist = "artist" + i;
                    LocalProject.saveExisting(dir, c);
                    LocalProject.saveExisting(dir, c);
                    check(LocalProject.parse(Files.readString(dir.resolve(LocalProject.INDEX))).revision() == i + 2,
                            "unchanged resave rotated backup");
                    check(c.artist.equals(LocalProject.checked(dir).artist), "metadata drift");
                }
            }
            c.title = "second";
            LocalProject.save(dir, c);
            var index = dir.resolve(LocalProject.INDEX);
            if (refresh) {
                Files.delete(index);
                var result = ChartStorage.readForRefresh(root, ChartDimensionManager.stableDimensionId(c.id), c.id);
                var previous = dir.resolve("recovery/previous/project.json");
                check(result.chart().title.equals("压力测试") && result.bytes() == Files.size(previous)
                        && result.modified().equals(Files.getLastModifiedTime(previous)), "wrong recovered stamp");
                check(Files.notExists(index), "refresh changed disk");
                return;
            }
            var json = JsonParser.parseString(Files.readString(index)).getAsJsonObject();
            json.addProperty("notes", count + 1);
            Files.writeString(index, json.toString());
            var recovered = LocalProject.read(dir);
            check(recovered.title.equals("压力测试"), "failed first recovery");
            recovered.title = "repaired";
            LocalProject.save(dir, recovered);
            var saved = LocalProject.checked(dir);
            check(saved.title.equals("repaired") && saved.notes.size() == count
                    && saved.notes.getLast().editorBeat.equals(c.notes.getLast().editorBeat), "round trip");
            Files.writeString(dir.resolve(LocalProject.SOURCE), "{");
            check(LocalProject.read(dir).title.equals("压力测试"), "lost previous good generation");
        } finally {
            ChartStorage.deleteTree(root);
        }
    }

    public static void main(String[] args) throws Exception {
        tempo();
        var errors = new ArrayList<String>();
        for (int scale : new int[]{1, 4096}) {
            for (String test : List.of("targets", "fractions", "history", "storage", "refresh")) {
                long start = System.nanoTime();
                try {
                    switch (test) {
                        case "targets" -> targets(scale == 1 ? 1 : 100000);
                        case "fractions" -> batch(scale, false);
                        case "history" -> batch(scale, true);
                        case "storage", "refresh" -> storage(scale, test.equals("refresh"));
                    }
                    int size = test.equals("targets") && scale > 1 ? 100000 : scale;
                    System.out.println("PASS " + test + " " + size + " in " + (System.nanoTime()-start)/1000000 + " ms");
                } catch (Exception | AssertionError failure) {
                    errors.add(test + " " + scale + " " + failure);
                }
            }
        }
        if (!errors.isEmpty()) throw new AssertionError(errors);
    }
}
