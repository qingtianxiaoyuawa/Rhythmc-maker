package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Stress only disposable projects, never existing worlds. */
public final class ProjectIntegrityRegression {
    private interface Action { void run() throws IOException; }

    private static void require(boolean passes, String reason) {
        if (!passes) throw new AssertionError(reason);
    }

    private static void refused(Action action) {
        try { action.run(); throw new AssertionError("unsafe operation accepted"); }
        catch (IOException expected) { /* no partial replacement */ }
    }

    private static ChartManifest sample(int notes) {
        ChartManifest c = new ChartManifest();
        c.id = "shared_name"; c.title = "画面 🎵"; c.difficulty = "ED"; c.bpm = 128;
        c.audioFile = "audio.wav"; c.dimensionId = "test:editor"; c.durationSeconds = 12;
        c.bpms.add(new ChartManifest.BpmEvent(4, 100));
        c.tracks.add(new ChartManifest.Track(0));
        c.tracks.getFirst().yRotateEvents.add(new ChartManifest.NumEvent(1, 4, -15, 15, 2));
        c.noteAnimations.put("1", NoteEntranceAnimation.builtin("pop"));
        for (int i = 0; i < notes; i++) {
            var n = new ChartManifest.Note();
            n.id = "n"+i; n.y = 66; n.x = i%3; n.z = i;
            n.beat = i/8d; n.type = i%4;
            if (i%17 == 0) n.editorBeat = new EditorBeat(i/8, i%8, 8);
            n.animationDisabled = i%7 == 0;
            c.notes.add(n);
        }
        return c;
    }

    private static void snapshots() throws Exception {
        var missing = sample(0);
        missing.notes = null;
        var broken = NoteEditorDraft.snapshot(missing);
        require(broken.notes == null, "missing list silently became an empty chart");
        refused(() -> MakerRmcd.encode(broken, false));
        missing.tracks = null;
        missing.speedEvents = null;
        missing.effects = null;
        var partial = NoteEditorDraft.snapshot(missing);
        require(partial.tracks == null && partial.speedEvents == null && partial.effects == null, "missing arrays fabricated");
        var c = sample(6);
        c.notes.get(1).editorBeat = new EditorBeat(9, 0, 1);
        var item = JsonParser.parseString("{\"effectType\":\"TITLE\",\"properties\":{\"title\":\"test\"}}").getAsJsonObject();
        c.effects.add(item);
        c.effectEditorLayout = new EffectEditorLayout();
        var layout = c.effectEditorLayout;
        layout.groups = List.of(new EffectClips.Group(0, item, List.of(item)));
        layout.second = new EffectEditorLayout();
        var track = new EffectEditorLayout.Track("A", "TEXT_DISPLAY");
        track.picture = true; track.height = 48; track.foldedVectors = 7; track.expanded = true;
        layout.second.tracks.add(track);
        layout.second.positions.add(new EffectEditorLayout.Position("A", 1.25, 4));
        layout.second.keyframes.add(new EffectEditorLayout.KeyframePosition(0, 2, 3, .1, 10));
        var snapshot = NoteEditorDraft.snapshot(c);
        require(MakerRmcd.encode(c,false).equals(MakerRmcd.encode(snapshot,false)), "snapshot not lossless");
        require(snapshot.notes.get(1).editorBeat == null && snapshot.notes.get(0).editorBeat != null, "fraction validation");
        var old = MakerRmcd.encode(snapshot, false);
        c.notes.getFirst().beat = 3;
        c.tracks.getFirst().yRotateEvents.clear();
        c.bpms.getFirst().bpm = 99;
        c.noteAnimations.clear();
        item.getAsJsonObject("properties").addProperty("title", "changed");
        track.alias = "renamed"; layout.second.keyframes.clear(); layout.second.positions.get(0).beat = 2;
        require(MakerRmcd.encode(snapshot,false).equals(old), "pending snapshot mutated");
        snapshot.effects.getFirst().addProperty("x", 1);
        require(!snapshot.effectEditorLayout.groups.getFirst().events().getFirst().has("x"), "compiled sidecar aliased");
    }

    private static void projections() {
        var c=sample(100000);
        c.editorBpmAtStart=true;
        c.effectEditorLayout=new EffectEditorLayout();
        var event=new JsonObject();
        c.effectEditorLayout.groups=Collections.nCopies(15000,new EffectClips.Group(0,event,List.of(event)));
        var extra=new ChartManifest.Note();
        extra.visualOnly=true; extra.x=-50; extra.y=90; extra.z=3.5;
        c.notes.add(extra);
        c.notes.get(2).y=85;
        c.notes.get(1).y=68;
        c.notes.get(1).x=-3;
        var data=ChartStorage.menuData(c);
        require(!data.fractional() && data.maximumY()==68 && data.maximumAbsoluteX()==3,
                "visual and HOLD exclusions in menu constraints");
        c.notes.getLast().visualOnly=false;
        require(ChartStorage.menuData(c).fractional(),"fractional note not detected");
        require(data.chart().notes.isEmpty() && data.chart().effectEditorLayout==null && data.chart().editorBpmAtStart,
                "menu copied full content or lost tempo");
        long start=System.nanoTime();
        for(int i=0;i<100;i++){
            var edit=ChartStorage.noteEditingSnapshot(c,c.notes.get(i));
            require(edit.notes.size()==1 && edit.effectEditorLayout==null && edit.noteAnimations.isEmpty(),
                    "note editor copied unrelated content");
            edit.notes.getFirst().x=25;
            edit.bpms.getFirst().bpm=50;
            require(c.notes.get(i).x!=25 && c.bpms.getFirst().bpm==100,"editor metadata aliased");
        }
        System.out.printf(Locale.ROOT,"100 note windows over 100000 notes and 15000 groups: %.2f ms%n",(System.nanoTime()-start)/1e6);
    }

    private static void order(Path root) throws Exception {
        var c = sample(8);
        Path a = root.resolve("世界甲/projects").resolve(c.id);
        Path b = root.resolve("世界乙/projects").resolve(c.id);
        LocalProject.save(a, c);
        c.title = "world B";
        LocalProject.save(b, c);
        var writer = new ChartStorage.Writer(a);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var delayed = new CountDownLatch(1);
            var old = pool.submit(() -> {
                require(delayed.await(20, TimeUnit.SECONDS), "writer timeout");
                writer.save(1, sample(1));
                return true;
            });
            var jobs = new ArrayList<Future<?>>();
            try {
                for (int i = 2; i <= 80; i++) {
                    int revision = i;
                    var change = sample(i);
                    change.title = "rev" + revision;
                    jobs.add(pool.submit(() -> { writer.save(revision, change); return null; }));
                }
                for (var job : jobs) job.get();
            } finally { delayed.countDown(); }
            old.get();
        }
        var latest = LocalProject.checked(a);
        var dimension = cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.stableDimensionId(c.id);
        var refreshed = ChartStorage.readForRefresh(root.resolve("世界甲"), dimension, null);
        require(refreshed.chart().title.equals("rev80") && refreshed.bytes() == Files.size(a.resolve(LocalProject.INDEX))
                && refreshed.modified().equals(Files.getLastModifiedTime(a.resolve(LocalProject.INDEX))), "refresh mismatch");
        require(ChartStorage.readForRefresh(root.resolve("世界甲"), "chart_wrong", c.id) == null, "cross dimension leak");
        require(latest.title.equals("rev80") && latest.notes.size() == 80, "older snapshot won");
        require(LocalProject.checked(b).title.equals("world B") && LocalProject.checked(b).notes.size() == 8, "world leaked");
        String before = MakerRmcd.fileHash(a.resolve(LocalProject.INDEX));
        writer.save(81, latest);
        require(MakerRmcd.fileHash(a.resolve(LocalProject.INDEX)).equals(before), "unchanged save churned index");
        refused(() -> writer.save(82, LocalProject.summary(a)));
        var summary=LocalProject.summary(a);
        summary.tracks.add(new ChartManifest.Track(0));
        summary.notes.add(latest.notes.getFirst());
        refused(() -> writer.save(82, ChartStorage.copy(summary)));
        refused(() -> writer.save(82, ChartStorage.noteEditingSnapshot(latest,latest.notes.getFirst())));
        refused(() -> MakerRmcd.encode(ChartStorage.menuData(latest).chart(),true));
        var incomplete = sample(2); incomplete.effects = null;
        refused(() -> writer.save(82, incomplete));
        incomplete.effects = new ArrayList<>(); incomplete.bpm = Double.NaN;
        refused(() -> writer.save(82, incomplete));
        require(LocalProject.checked(a).notes.size() == 80, "refusal modified disk");
        ChartStorage.deleteTree(a);
        refused(() -> writer.save(83, latest));
        require(Files.notExists(a), "late write resurrected deleted chart");
    }

    private static void recovery(Path root) throws Exception {
        var files = new ArrayList<>(LocalProject.CONTENT);
        files.add(LocalProject.INDEX);
        for (int i = 0; i < files.size(); i++) {
            Path dir = root.resolve("crash"+i).resolve("shared_name");
            var c = sample(16);
            LocalProject.save(dir, c);
            String original = MakerRmcd.encode(c, false);
            c.title = "in progress"; c.notes.removeLast();
            LocalProject.save(dir, c);
            var broken = dir.resolve(files.get(i));
            if (i%2 == 0) Files.write(broken, new byte[]{123,34});
            else Files.delete(broken);
            require(MakerRmcd.encode(LocalProject.read(dir),false).equals(original), "mixed generation " + files.get(i));
            c.title = "recovered";
            LocalProject.save(dir, c);
            require(MakerRmcd.encode(LocalProject.checked(dir),false).equals(MakerRmcd.encode(c,false)), "resave after crash");
            Files.writeString(dir.resolve("recovery/previous/chart.rmcd"), "{}");
            Files.writeString(dir.resolve("chart.rmcd"), "{}");
            refused(() -> LocalProject.read(dir));
            refused(() -> LocalProject.save(dir, c));
            require(Files.readString(dir.resolve("chart.rmcd")).equals("{}"), "both damaged generations overwritten");
        }
    }

    private static void large(Path root) throws Exception {
        var c = sample(100000);
        long start = System.nanoTime();
        var copy = NoteEditorDraft.snapshot(c);
        long snap = System.nanoTime();
        Path dir = root.resolve("large").resolve(c.id);
        LocalProject.save(dir, copy);
        long wrote = System.nanoTime();
        var back = LocalProject.checked(dir);
        long read = System.nanoTime();
        require(back.notes.size() == c.notes.size(), "note count");
        for (int i = 0; i < back.notes.size(); i++) {
            var a = c.notes.get(i); var b = back.notes.get(i);
            require(a.id.equals(b.id) && a.beat == b.beat && a.animationDisabled == b.animationDisabled
                    && Objects.equals(a.editorBeat, b.editorBeat), "large chart content");
        }
        var source = dir.resolve("chart.rmcd");
        var size = Files.size(source);
        Files.writeString(source, " ", StandardOpenOption.APPEND);
        refused(() -> LocalProject.read(dir));
        System.out.printf(Locale.ROOT, "100000 notes, %d bytes, snapshot/save/load %.1f / %.1f / %.1f ms%n",
                size,(snap-start)/1e6,(wrote-snap)/1e6,(read-wrote)/1e6);
    }

    private static void largeBackup(Path root) throws Exception {
        Path dir=root.resolve("archive-source").resolve("shared_name");
        Path bak=root.resolve("archives");
        Path target=root.resolve("restore");
        Files.write(Files.createDirectories(dir.resolve("audio")).resolve("audio.wav"),new byte[]{1,9,5});
        var c=sample(100000);
        LocalProject.save(dir,c);
        c.title="待备份 2";
        LocalProject.save(dir,c);
        // Simulate an interruption before the very last index rename. A
        // backup remains possible from the verified previous generation.
        Files.delete(dir.resolve(LocalProject.INDEX));
        long start=System.nanoTime();
        var entry=ChartBackupStorage.create(bak,dir,"世界甲",null);
        require(entry.title().equals("画面 🎵"),"backup used incomplete generation");
        require(ChartBackupStorage.list(bak).entries().size()==1,"backup missing");
        String hash=MakerRmcd.fileHash(entry.archive());
        var restore=ChartBackupStorage.restoreProject(bak,entry,target,percent->{});
        require(restore.notes.size()==100000 && !restore.id.equals(c.id),"large restore count/ID");
        require(restore.notes.get(99999).id.equals("n99999") && restore.notes.get(17).editorBeat.equals(c.notes.get(17).editorBeat),
                "restored fractions or last note lost");
        require(hash.equals(MakerRmcd.fileHash(entry.archive())) && Files.notExists(dir.resolve(LocalProject.INDEX)),
                "restore wrote to source project or archive");
        require(Files.size(target.resolve("projects").resolve(restore.id).resolve("audio/audio.wav"))==3,"restored audio");
        System.out.printf(Locale.ROOT,"100000-note ZIP recovered, backed up and restored in %.1f ms (%d bytes)%n",
                (System.nanoTime()-start)/1e6,Files.size(entry.archive()));
        // A truncated archive must not publish a second project, nor disturb the first.
        try(var file=java.nio.channels.FileChannel.open(entry.archive(),StandardOpenOption.WRITE)){
            file.truncate(file.size()-500);
        }
        refused(()->ChartBackupStorage.restoreProject(bak,entry,target,percent->{}));
        try(var files=Files.list(target.resolve("projects"))){require(files.count()==1,"failed extraction was published");}
        require(LocalProject.checked(target.resolve("projects").resolve(restore.id)).notes.size()==100000,"failed restore disturbed earlier copy");
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("."), "rmcd-");
        try {
            snapshots(); projections(); order(root); recovery(root); large(root); largeBackup(root);
            System.out.println("ProjectIntegrityRegression OK: 80 interleaved saves, 6 interrupted writes, world isolation");
        } finally { ChartStorage.deleteTree(root); }
    }
}
