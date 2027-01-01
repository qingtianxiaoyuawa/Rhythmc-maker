package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import com.google.gson.*;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** The streaming fingerprint must continue matching existing play histories. */
public final class ScoreFingerprintRegression {
    private static final Gson JSON = new Gson();
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    // Reference projection used by 2.4.207. Only used for small inputs.
    private static String previous(ChartManifest chart, Path scenes, Path audio) throws Exception {
        var data = JSON.toJsonTree(chart).getAsJsonObject();
        data.keySet().retainAll(Set.of("bpm","bpms","offsetMillis","laneCount","trackHeight","speedEvents",
                "tracks","noteAnimations","effects","notes","initialArena","arenaBindings","initialTime",
                "initialWeather","initialGlowColor"));
        for (var element : data.getAsJsonArray("notes")) if (element.isJsonObject()) {
            var note = element.getAsJsonObject();
            for (var name : List.of("id","z","time")) note.remove(name);
        }
        var digest = MessageDigest.getInstance("SHA-256");
        digest.update(data.toString().getBytes(StandardCharsets.UTF_8));
        var refs = new TreeSet<String>();
        if (chart.initialArena != null) refs.add(chart.initialArena);
        refs.addAll(chart.arenaBindings.values());
        if (scenes != null) {
            String effects = JSON.toJson(chart.effects);
            try (var paths = Files.newDirectoryStream(scenes, "*.rma")) {
                for (var path : paths) {
                    var name = path.getFileName().toString().replace(".rma","");
                    if (effects.contains(name)) refs.add(name);
                }
            }
            for (var name : refs) if (name.matches("arena_[a-z0-9]{26}")) {
                Path file = scenes.resolve(name + ".rma");
                if (Files.isRegularFile(file)) digest.update(Files.readAllBytes(file));
            }
        }
        if (audio != null) digest.update(Files.readAllBytes(audio));
        return HexFormat.of().formatHex(digest.digest());
    }

    private static ChartManifest chart(int count) {
        var c = new ChartManifest();
        c.id = "same-id"; c.difficulty = "WD"; c.bpm = 131.25; c.offsetMillis = -120;
        c.bpms.add(new ChartManifest.BpmEvent(14.0, 100));
        var track = new ChartManifest.Track(0);
        track.name = "😀 中文 <note> '&' \"=\\\u2028\u2029";
        track.yRotateEvents.add(new ChartManifest.NumEvent(2, 3, -0.0, Math.PI, 2));
        c.tracks.add(track);
        c.noteAnimations.put("0", NoteEntranceAnimation.builtin("pop"));
        for (int i = 0; i < count; i++) {
            var n = new ChartManifest.Note();
            n.id = "n"+i; n.type = i % 4; n.x = i % 7; n.y = 66; n.beat = i / 12d;
            n.time = i / 24d; n.z = i; n.sourceX = i%2 == 0 ? null : Math.sin(i);
            n.animationDisabled = i%3 == 0;
            c.notes.add(n);
        }
        return c;
    }

    private static long allocated() {
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled())
            return bean.getThreadAllocatedBytes(Thread.currentThread().threadId());
        return -1;
    }

    private static void compare(Path dir) throws Exception {
        Path audio = Files.write(dir.resolve("silent.bin"), new byte[]{3,7,12});
        var c = chart(3000);
        String a = "arena_" + "a".repeat(26), b = "arena_" + "3".repeat(26), d = "arena_" + "z".repeat(26);
        c.initialArena = d;
        c.arenaBindings.put("A", a);
        for (String name : List.of(a, b, d, "arena_" + "q".repeat(26), "unknown"))
            Files.writeString(dir.resolve(name + ".rma"), name);
        var e = new JsonObject();
        e.addProperty("text", "<test> " + b + "\n" + b + " 中&英");
        e.add("payload", JsonParser.parseString("{\"n\":null,\"k\":[3.30,1.4e-3,null]}"));
        c.effects.add(e);
        c.notes.add(null);
        c.effectEditorLayout = new EffectEditorLayout();
        c.effectEditorLayout.groups = Collections.nCopies(300, new EffectClips.Group(0, e, List.of(e)));
        var ref = previous(c, dir, audio);
        check(ref.equals(PlayTestRecords.fingerprint(c, dir, audio)), "historical score no longer recognized");
        c.notes.get(0).id = "changed"; c.notes.get(0).z = 998; c.notes.get(0).time = 43;
        c.title = "renamed"; c.effectEditorLayout = null; c.divisionsPerBeat = 8;
        check(ref.equals(PlayTestRecords.fingerprint(c, dir, audio)), "non-gameplay data");
        Files.writeString(dir.resolve(b + ".rma"), "updated");
        check(!ref.equals(PlayTestRecords.fingerprint(c, dir, audio)), "referenced scene ignored");
        check(previous(c, dir, audio).equals(PlayTestRecords.fingerprint(c, dir, audio)), "updated scene");
        var before = allocated();
        var legacy = previous(c, null, null);
        var middle = allocated();
        String current = PlayTestRecords.fingerprint(c, null, null);
        var after = allocated();
        check(legacy.equals(current), "score without audio");
        if (before >= 0) {
            check(after - middle < middle - before, "streaming should allocate less");
            System.out.println("Score projection allocated bytes (3000 notes) " + (middle-before) + " -> " + (after-middle));
        }
    }

    private static void longHistory(Path dir) throws Exception {
        var c=chart(4);
        c.notes.getFirst().visualOnly=true;
        var book=new PlayTestRecords(c,dir.resolve("records"),null).load(null).join();
        check(book.noteCount()==3, "visual note included in tally");
        var setup=new PlayTest.Setup(false,0,1,1,false,1,false);
        var auto=new PlayTest.Setup(true,0,1,1,false,1,false);
        var expected=new PlayTestRecords.Result(11,"谱","WD",book.version,setup,false,true,6,
                new int[][]{{9,1,0,0},{0,0,0,0},{0,0,0,0},{0,0,0,0}},List.of());
        book.save(expected).join();
        book.save(new PlayTestRecords.Result(12,"谱","WD",book.version,setup,false,false,10,expected.counts(),List.of())).join();
        var perfect=new int[4][4];
        perfect[1][0]=100;
        book.save(new PlayTestRecords.Result(13,"谱","WD",book.version,auto,false,false,100,perfect,List.of())).join();
        book.save(new PlayTestRecords.Result(14,"谱","WD","old",setup,false,true,100,perfect,List.of())).join();
        book.save(new PlayTestRecords.Result(15,"谱","WD",book.version,setup,true,false,100,perfect,List.of())).join();
        var counts=new int[4][4];counts[2][3]=120000;
        List<PlayTest.Hit> issues=new ArrayList<>(120000);
        for(int i=0;i<120000;i++)issues.add(new PlayTest.Hit("h"+i,2,0,i*.25,1,65,3,i,"横向位置偏离"));
        long start=System.nanoTime();
        book.save(new PlayTestRecords.Result(16,"谱","WD",book.version,setup,false,false,0,counts,issues)).join();
        issues.clear();
        Files.writeString(book.history.resolve("broken.json"),"{");
        var invalid=new int[4][4];
        invalid[0][0]=Integer.MAX_VALUE;invalid[3][0]=Integer.MAX_VALUE;invalid[2][2]=3;
        book.save(new PlayTestRecords.Result(17,"谱","WD",book.version,setup,false,false,1,invalid,List.of())).join();
        var read=new PlayTestRecords(c,dir.resolve("records"),null).load(null).join();
        check(read.skipped==2 && read.entries.size()==6,"invalid history should be skipped");
        check(Files.readString(book.history.resolve("broken.json")).equals("{"),"damaged original changed");
        var all=read.entries.getFirst();
        check(all.timestamp()==16 && all.issues().size()==120000 && all.issues().getLast().delta()==119999,"large issues roundtrip");
        check(read.best().timestamp()==11 && read.bestCombo()==10 && read.best().acc()==95,"tied PB and independent combo");
        check(read.best().date().length()==19 && read.entries.getLast().timestamp()==11,"date and order");
        System.out.println("120000 recorded deviations written and loaded in "+(System.nanoTime()-start)/1000000+" ms");
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory(Path.of("."), "score-");
        try {
            compare(dir);
            longHistory(dir);
            var chart = chart(120000);
            long start = System.nanoTime();
            String first = PlayTestRecords.fingerprint(chart, null, null);
            check(first.equals(PlayTestRecords.fingerprint(chart, null, null)), "unstable large score");
            chart.notes.getLast().rotationX = 1;
            check(!first.equals(PlayTestRecords.fingerprint(chart, null, null)), "last note lost");
            System.out.println("ScoreFingerprintRegression OK: 3 x 120000 notes in " + (System.nanoTime()-start)/1000000 + " ms");
        } finally {
            PlayTestRecords.flush();
            try(var files=Files.walk(dir)){
                for(var file:files.sorted(Comparator.reverseOrder()).toList())Files.delete(file);
            }
        }
    }
}
