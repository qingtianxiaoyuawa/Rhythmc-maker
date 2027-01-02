package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.MakerProject;
import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static java.nio.file.StandardCopyOption.*;

/** A committed index names a complete generation. Never combine files from two revisions. */
final class LocalProject {
    static final String INDEX = "project.json", SOURCE = "chart.rmcd";
    static final List<String> CONTENT = List.of(SOURCE, "editor/workspace.json", "editor/track-editor.json",
            "editor/effect-editor.json", "editor/effect-studio.json");
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String FORMAT = "rhythmc-maker-local";
    private LocalProject() {}

    record Index(String format, int formatVersion, long revision, ChartManifest summary,
                 int tracks, int notes, int effects, Map<String,String> hashes) {}

    static Index parse(String text) throws IOException {
        try {
            Index index = JSON.fromJson(text, Index.class);
            if (!FORMAT.equals(index.format) || index.formatVersion != 2 || index.revision < 1
                    || index.summary.id == null || !index.summary.id.matches("[a-zA-Z0-9_-]+")
                    || !index.hashes.keySet().equals(Set.copyOf(CONTENT)))
                throw new IOException("本地工程索引无效");
            index.summary.partialSnapshot = true;
            return index;
        } catch (RuntimeException ex) { throw new IOException("无法解析工程索引", ex); }
    }

    private static Index index(Path dir) throws IOException { return parse(Files.readString(dir.resolve(INDEX))); }

    private static Path previous(Path dir) { return dir.resolve("recovery/previous"); }

    static java.nio.file.attribute.BasicFileAttributes attributes(Path dir) throws IOException {
        var type = java.nio.file.attribute.BasicFileAttributes.class;
        try {
            return Files.readAttributes(dir.resolve(INDEX), type);
        } catch (NoSuchFileException missing) {
            return Files.readAttributes(previous(dir).resolve(INDEX), type);
        }
    }

    static boolean exists(Path dir) {
        return Files.isRegularFile(dir.resolve(INDEX), LinkOption.NOFOLLOW_LINKS)
                || Files.isRegularFile(previous(dir).resolve(INDEX), LinkOption.NOFOLLOW_LINKS);
    }

    static synchronized ChartManifest summary(Path dir) throws IOException {
        try { return index(dir).summary; }
        catch (IOException failure) { return index(previous(dir)).summary; }
    }

    static synchronized ChartManifest read(Path dir) throws IOException {
        try { return checked(dir); }
        catch (IOException failure) {
            if (!Files.exists(previous(dir).resolve(INDEX))) throw failure;
            try {
                var recovered = checked(previous(dir));
                if (!dir.getFileName().toString().equals(recovered.id)) throw failure;
                org.slf4j.LoggerFactory.getLogger(LocalProject.class).warn("Recovering previous Maker revision for {}", recovered.id);
                return recovered;
            } catch (IOException ex) {
                if (ex != failure) failure.addSuppressed(ex);
                throw failure;
            }
        }
    }

    static ChartManifest checked(Path dir) throws IOException {
        return checked(dir, index(dir));
    }

    // A hash identifies the RMCD bytes, but project.json stores its own counts.
    // Retain only a small immutable signature. Every save still checks all files.
    private record SourceStamp(String hash, String id, int tracks, int notes, int effects) {
        SourceStamp(Index index) {
            this(index.hashes.get(SOURCE), index.summary.id, index.tracks, index.notes, index.effects);
        }
    }
    private static volatile SourceStamp lastVerified;

    private static ChartManifest checked(Path dir, Index index) throws IOException {
        for (String file : CONTENT) {
            if (SOURCE.equals(file)) continue;
            Path path = dir.resolve(file);
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    || !MakerRmcd.fileHash(path).equals(index.hashes.get(file)))
                throw new IOException("工程文件校验失败 " + file);
        }
        var chart = MakerRmcd.read(dir.resolve(SOURCE), index.hashes.get(SOURCE));
        if (!index.summary.id.equals(chart.id) || index.notes != chart.notes.size()
                || index.effects != chart.effects.size() || index.tracks != chart.tracks.size())
            throw new IOException("RMCD 与本地工程索引不匹配");
        lastVerified = new SourceStamp(index);
        return chart;
    }

    /** Sidecars and the commit index refer to the bytes just written by the RMCD stream. */
    static Map<String,String> editorFiles(ChartManifest chart, long revision, String sourceHash) {
        var documents = new LinkedHashMap<String,String>();
        MakerProject.sections(chart, Rhythmc3Exporter.exportEndBeat(chart),
                Objects.toString(chart.difficulty, "WD")).forEach((key, value) -> documents.put("editor/" + key + ".json", value));
        var hashes = new LinkedHashMap<String,String>();
        hashes.put(SOURCE, sourceHash);
        documents.forEach((key, value) -> hashes.put(key, MakerRmcd.hash(value)));
        var summary = ChartStorage.metadataOnly(chart);
        summary.effectEditorLayout = null;
        summary.noteAnimations = new LinkedHashMap<>();
        int notes = (int) chart.notes.stream().filter(n -> n != null && !n.visualOnly).count();
        documents.put(INDEX, JSON.toJson(new Index(FORMAT, 2, revision, summary, chart.tracks.size(), notes,
                chart.effects.size(), hashes)));
        return documents;
    }

    static synchronized void updateMetadata(Path dir, ChartManifest metadata) throws IOException {
        var merged = read(dir);
        if (!metadata.id.equals(merged.id)) throw new IOException("工程编号不一致");
        ChartStorage.applyMetadata(metadata, merged);
        save(dir, merged);
    }

    static synchronized void saveExisting(Path dir, ChartManifest chart) throws IOException {
        if (!exists(dir))
            throw new IOException("谱面已移除或索引不可用");
        save(dir, chart);
    }

    static synchronized void save(Path dir, ChartManifest chart) throws IOException {
        if (chart == null || chart.partialSnapshot || chart.id == null || !chart.id.matches("[a-zA-Z0-9_-]+")
                || chart.notes == null || chart.effects == null || chart.tracks == null || chart.speedEvents == null
                || !Double.isFinite(chart.bpm) || chart.bpm <= 0)
            throw new IOException("不能保存不完整的工程");
        Files.createDirectories(dir);
        Path old = Files.exists(dir.resolve(INDEX)) ? dir : null;
        Index committed = null;
        if (old != null || Files.exists(previous(dir).resolve(INDEX))) {
            try {
                committed = index(dir);
                verifyFiles(dir, committed);
            } catch (IOException damaged) {
                old = previous(dir);
                committed = index(old);
                verifyFiles(old, committed);
            }
            if (!chart.id.equals(committed.summary.id)) throw new IOException("工程编号冲突");
            if ((committed.notes > 0 || committed.effects > 0 || committed.tracks > 0)
                    && chart.notes.isEmpty() && chart.effects.isEmpty() && chart.tracks.isEmpty())
                throw new IOException("拒绝用空工程覆盖已有数据");
        }
        boolean healthy = dir.equals(old);
        Path recovery = Files.createDirectories(dir.resolve("recovery"));
        Path stage = Files.createTempDirectory(recovery, ".save-");
        try {
            String sourceHash = MakerRmcd.writeNew(stage.resolve(SOURCE), chart, false);
            var data = editorFiles(chart, committed == null ? 1 : committed.revision + 1, sourceHash);
            var next = parse(data.get(INDEX));
            if (healthy && committed.hashes.equals(next.hashes)) return;
            var changed = new ArrayList<String>();
            if (!healthy || !sourceHash.equals(committed.hashes.get(SOURCE))) changed.add(SOURCE);
            for (var item : data.entrySet()) {
                String name = item.getKey();
                if (healthy && !name.equals(INDEX) && next.hashes.get(name).equals(committed.hashes.get(name))) continue;
                Path path = stage.resolve(name);
                Files.createDirectories(path.getParent());
                Files.writeString(path, item.getValue(), StandardOpenOption.CREATE_NEW);
                changed.add(name);
            }
            if (healthy) {
                Path backup = Files.createDirectories(stage.resolve("previous/editor")).getParent();
                for (String name : CONTENT) Files.copy(dir.resolve(name), backup.resolve(name));
                Files.copy(dir.resolve(INDEX), backup.resolve(INDEX));
                verifyFiles(backup, index(backup));
                if (Files.exists(previous(dir))) Files.move(previous(dir), stage.resolve("older"), ATOMIC_MOVE);
                Files.move(backup, previous(dir), ATOMIC_MOVE);
            }
            Files.createDirectories(dir.resolve("editor"));
            // Index is deliberately published last. A torn save can only open the verified previous generation.
            for (String name : changed) Files.move(stage.resolve(name), dir.resolve(name), ATOMIC_MOVE, REPLACE_EXISTING);
            lastVerified = new SourceStamp(next);
        } finally { ChartStorage.deleteTree(stage); }
    }

    private static void verifyFiles(Path dir, Index index) throws IOException {
        if (!new SourceStamp(index).equals(lastVerified)) {
            checked(dir, index);
            return;
        }
        for (String name : CONTENT) {
            if (!MakerRmcd.fileHash(dir.resolve(name)).equals(index.hashes.get(name)))
                throw new IOException("不能覆盖损坏的工程 " + name);
        }
    }

    static void convertCopy(Path old, Path temp) throws IOException {
        var chart = ChartStorage.readChartDirectory(old);
        if (chart.tracks == null || chart.notes == null || chart.effects == null || chart.speedEvents == null
                || !Files.isRegularFile(old.resolve("manifests.json"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("旧工程不完整，保留原件");
        if (!old.getFileName().toString().equals(chart.id)) throw new IOException("旧谱面编号不一致");
        try (var paths = Files.walk(old)) {
            for (Path path : paths.toList()) {
                if (Files.isSymbolicLink(path)) throw new IOException("不能迁移符号链接");
                Path target = temp.resolve(old.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(target);
                else Files.copy(path, target, COPY_ATTRIBUTES);
            }
        }
        upgrade(temp, chart);
    }

    /** Convert in an unpublished directory; keep user exports, layouts and original backups intact. */
    static void upgrade(Path dir, ChartManifest chart) throws IOException {
        if (chart.audioFile == null || !chart.audioFile.matches("[a-zA-Z0-9_-]+[.][a-zA-Z0-9]+"))
            throw new IOException("工程音频文件名无效");
        Files.createDirectories(dir.resolve("audio"));
        Files.move(dir.resolve(chart.audioFile), dir.resolve("audio").resolve(chart.audioFile));
        if (Files.isDirectory(dir.resolve("scene"))) Files.move(dir.resolve("scene"), dir.resolve("arenas"));
        Path drafts = dir.resolve("arenas/scene-drafts");
        if (Files.isDirectory(drafts)) Files.move(drafts, drafts.resolveSibling("drafts"));
        for (String name : List.of("manifests.json","chart.rmcc","editor.rmcd","layout.json")) {
            for (String suffix : List.of("", ".bak")) {
                Path item = dir.resolve(name + suffix);
                if (Files.isRegularFile(item)) Files.move(item, Files.createDirectories(dir.resolve("recovery/legacy")).resolve(item.getFileName()));
            }
        }
        save(dir, chart);
        var actual = checked(dir);
        if (!MakerRmcd.encode(chart, false).equals(MakerRmcd.encode(actual, false)))
            throw new IOException("迁移回读不一致 " + chart.id);
    }
}
