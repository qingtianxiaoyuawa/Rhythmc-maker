package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Instance-local backup archives. A restore becomes visible only after validation and an atomic move. */
public final class ChartBackupStorage {
    private static final Gson GSON = new Gson();
    private static final int FORMAT_VERSION = 1;
    private static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    private static final long MAX_CHART_BYTES = 128L * 1024 * 1024;
    private static final int MAX_METADATA_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ENTRIES = 4096;
    private static final String BACKUP_INFO = "backup.json";
    private static final String MANIFEST = "manifests.json";
    private static final String CHART = "chart.rmcc";
    private static final String DRAFT = "editor.rmcd";
    private static final String SCENE_ID = "[a-zA-Z0-9_-]{1,128}";
    private static final Pattern SCENE_FILE = Pattern.compile("scene/(?:" + SCENE_ID
            + "\\.rma|scene-drafts/" + SCENE_ID + "/(?:draft\\.rma|state\\.json))");
    private static final Pattern ARENA_FILE = Pattern.compile("arenas/(?:" + SCENE_ID
            + "[.]rma|drafts/" + SCENE_ID + "/(?:draft[.]rma|state[.]json))");
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss-SSS").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private record Header(int format, String worldName, String timestamp) { }

    public record Entry(Path archive, String worldName, Instant createdAt, String title,
                        String difficulty, double level, String coverItemId, String version) {
        public String displayTime() { return DISPLAY_TIME.format(createdAt); }
    }

    public record Listing(List<Entry> entries, int unreadable) {
        public Listing { entries = List.copyOf(entries); }
    }

    private ChartBackupStorage() { }

    public static Entry create(Path backupDirectory, Path chartDirectory, String worldName, ChartManifest snapshot) throws IOException {
        ChartManifest chart = snapshot == null ? ChartStorage.readChartDirectory(chartDirectory) : snapshot;
        if (chart == null || chart.partialSnapshot || chart.id == null || chart.title == null || chart.title.isBlank() || chart.sceneImportIncomplete) {
            throw new IOException("谱面不完整，无法备份");
        }
        String audioFile = audioName(chart.audioFile);
        boolean modern = LocalProject.exists(chartDirectory);
        Path audio = chartDirectory.resolve(modern ? "audio/" + audioFile : audioFile);
        if (!Files.isRegularFile(audio, LinkOption.NOFOLLOW_LINKS) || Files.size(audio) == 0) throw new IOException("谱面歌曲文件缺失");
        Path directory = ensureDirectory(backupDirectory);
        Instant now = Instant.now();
        Header header = new Header(modern ? 2 : FORMAT_VERSION, worldName, now.toString());
        Path destination = directory.resolve(filePart(worldName) + "_" + filePart(chart.title) + "_" + FILE_TIME.format(now) + ".zip");
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) throw new IOException("同一时刻的备份已存在，请重试");
        Path temporary = Files.createTempFile(directory, ".chart-backup-", ".part");
        try {
            long total = 0;
            int count = modern ? LocalProject.CONTENT.size() + 3 : 5;
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                total += writeText(zip, BACKUP_INFO, GSON.toJson(header));
                if (modern) {
                    // Stream directly into the archive. A large project should not
                    // need the RMCD as both a UTF-16 string and a UTF-8 byte array.
                    var source = new ZipEntry(LocalProject.SOURCE);
                    zip.putNextEntry(source);
                    String hash = MakerRmcd.writeLocal(zip, chart);
                    zip.closeEntry();
                    if (source.getSize() <= 0 || source.getSize() > MAX_CHART_BYTES)
                        throw new IOException("备份谱面大小超出限制");
                    total += source.getSize();
                    for (var doc : LocalProject.editorFiles(chart, 1, hash).entrySet())
                        total += writeText(zip, doc.getKey(), doc.getValue());
                } else {
                    total += writeText(zip, MANIFEST, GSON.toJson(ChartStorage.metadataOnly(chart)));
                    total += writeText(zip, CHART, ChartStorage.serializeChartDocument(chart));
                    total += writeText(zip, DRAFT, NoteEditorDraft.serialize(chart));
                }
                total += writeFile(zip, modern ? "audio/" + audioFile : audioFile, audio, MAX_BYTES - total);
                Path sceneDirectory = chartDirectory.resolve(modern ? "arenas" : "scene");
                if (Files.isDirectory(sceneDirectory, LinkOption.NOFOLLOW_LINKS)) try (var files = Files.walk(sceneDirectory)) {
                    for (var iterator = files.iterator(); iterator.hasNext();) {
                        Path file = iterator.next();
                        String name = chartDirectory.relativize(file).toString().replace('\\', '/');
                        if (!(modern ? ARENA_FILE : SCENE_FILE).matcher(name).matches()) continue;
                        if (++count > MAX_ENTRIES || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("场景备份文件无效");
                        total += writeFile(zip, name, file, MAX_BYTES - total);
                    }
                }
            }
            Entry entry;
            try (ZipFile zip = new ZipFile(temporary.toFile())) {
                entry = inspect(zip, destination);
                validateEntries(zip, audioFile);
            }
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            return entry;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static Listing list(Path backupDirectory) throws IOException {
        Path directory = ensureDirectory(backupDirectory);
        List<Entry> entries = new ArrayList<>();
        int unreadable = 0;
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(ChartBackupStorage::isArchive).toList()) {
                try (ZipFile zip = new ZipFile(file.toFile())) {
                    // Other ZIPs in bak are not chart backups.
                    if (zip.getEntry(BACKUP_INFO) == null) continue;
                    Entry entry = inspect(zip, file);
                    validateEntries(zip, audioName(readManifest(zip).audioFile));
                    entries.add(entry);
                } catch (IOException exception) { unreadable++; }
            }
        }
        entries.sort(Comparator.comparing(Entry::createdAt).reversed().thenComparing(Entry::archive));
        return new Listing(entries, unreadable);
    }

    public static void delete(Path backupDirectory, Entry entry) throws IOException {
        Path archive = resolveEntry(backupDirectory, entry);
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            requireUnchanged(zip, archive, entry);
        }
        Files.delete(archive);
    }

    public static ChartManifest restore(Path backupDirectory, Entry entry, Path worldRoot, IntConsumer progress) throws IOException {
        return restore(backupDirectory, entry, worldRoot, progress, false);
    }

    public static ChartManifest restoreProject(Path backupDirectory, Entry entry, Path worldRoot, IntConsumer progress) throws IOException {
        return restore(backupDirectory, entry, worldRoot, progress, true);
    }

    private static ChartManifest restore(Path backupDirectory, Entry entry, Path worldRoot, IntConsumer progress, boolean project) throws IOException {
        Path archive = resolveEntry(backupDirectory, entry);
        Path root = worldRoot.toAbsolutePath().normalize();
        String id = UUID.randomUUID().toString();
        boolean modern;
        Path staging = null;
        ChartManifest chart;
        try {
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                requireUnchanged(zip, archive, entry);
                modern = modern(zip);
                String audio = audioName(readManifest(zip).audioFile);
                List<ZipEntry> files = validateEntries(zip, audio);
                progress.accept(12);
                Path temporaryRoot = ensureDirectory(root.resolve(ChartStorage.TEMP_FOLDER));
                staging = Files.createTempDirectory(temporaryRoot, ".backup-restore-");
                RestoreProgress extraction = new RestoreProgress(files.stream().filter(file -> !BACKUP_INFO.equals(file.getName()))
                        .mapToLong(ZipEntry::getSize).sum(), progress);
                for (ZipEntry file : files) {
                    if (BACKUP_INFO.equals(file.getName())) continue;
                    Path target = staging.resolve(file.getName());
                    Files.createDirectories(target.getParent());
                    extract(zip, file, target, extraction);
                }
                chart = validateRestoredChart(staging, audio, modern);
            }
            progress.accept(88);
            chart.id = id;
            chart.title += "-备份副本";
            MakerRmcd.clearWorldState(chart);
            Path destination = (modern || project ? ensureDirectory(root.resolve("projects")) : root).resolve(id);
            if (modern) {
                // The extracted copy is private until its new ID, sidecars and
                // file hashes have all passed validation. Never edit the archive.
                String hash;
                try (var stream = Files.newOutputStream(staging.resolve(LocalProject.SOURCE),
                        java.nio.file.StandardOpenOption.TRUNCATE_EXISTING, java.nio.file.StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS)) {
                    hash = MakerRmcd.writeLocal(stream, chart);
                }
                for (var doc : LocalProject.editorFiles(chart, 1, hash).entrySet())
                    Files.writeString(staging.resolve(doc.getKey()), doc.getValue());
                LocalProject.checked(staging);
            } else if (project) {
                LocalProject.upgrade(staging, chart);
            } else {
                Files.writeString(staging.resolve(MANIFEST), GSON.toJson(ChartStorage.metadataOnly(chart)));
                Files.writeString(staging.resolve(CHART), ChartStorage.serializeChartDocument(chart));
                Files.writeString(staging.resolve(DRAFT), NoteEditorDraft.serialize(chart));
            }
            progress.accept(97);
            if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) throw new IOException("目标谱面 ID 已存在");
            Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE);
            staging = null;
        } finally {
            if (staging != null) ChartStorage.deleteTree(staging);
        }
        return chart;
    }

    private static ChartManifest validateRestoredChart(Path staging, String audio, boolean modern) throws IOException {
        try {
            if (!modern) {
                var document = JsonParser.parseString(Files.readString(staging.resolve(CHART))).getAsJsonObject();
                if (!document.has("meta") || !document.get("meta").isJsonObject()) throw new IOException("备份缺少谱面元数据");
                for (String key : List.of("tracks", "notes", "effects", "speedEvents")) {
                    if (!document.has(key) || !document.get(key).isJsonArray()) throw new IOException("备份缺少谱面数据：" + key);
                }
            }
            Path song = staging.resolve(modern ? "audio/" + audio : audio);
            if (!Files.isRegularFile(song) || Files.size(song) == 0) throw new IOException("歌曲文件为空");
            ChartManifest chart = modern ? LocalProject.checked(staging) : ChartStorage.readChartDirectory(staging);
            if (chart.id == null || chart.title == null || chart.title.isBlank() || chart.sceneImportIncomplete
                    || !audio.equals(chart.audioFile) || !Double.isFinite(chart.bpm) || chart.bpm <= 0) {
                throw new IOException("备份谱面与歌曲信息不一致或不完整");
            }
            Path scene = staging.resolve(modern ? "arenas" : "scene");
            if (Files.isDirectory(scene)) try (var files = Files.list(scene)) {
                for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".rma")).toList()) {
                    if (!file.getFileName().toString().equals(ScenePackageStorage.read(file).manifest().id() + ".rma")) {
                        throw new IOException("场景文件名与场景 ID 不一致");
                    }
                }
            }
            Path drafts = scene.resolve(modern ? "drafts" : "scene-drafts");
            if (Files.isDirectory(drafts)) try (var files = Files.list(drafts)) {
                for (Path draft : files.toList()) {
                    String sceneId = draft.getFileName().toString();
                    var snapshot = ScenePackageStorage.readDraft(drafts, sceneId);
                    var state = ScenePackageStorage.readDraftState(drafts, sceneId);
                    if (state == null || !snapshot.manifest().structureHash().equals(state.draftStructureHash())) throw new IOException("场景草稿不完整");
                }
            }
            return chart;
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException exception) {
            throw new IOException("备份内的谱面或场景数据无效", exception);
        }
    }

    private static List<ZipEntry> validateEntries(ZipFile zip, String audio) throws IOException {
        if (zip.size() > MAX_ENTRIES) throw new IOException("备份文件数量超出限制");
        boolean modern = modern(zip);
        Set<String> required = new HashSet<>(modern ? Set.of(BACKUP_INFO, LocalProject.INDEX, "audio/" + audio)
                : Set.of(BACKUP_INFO, MANIFEST, CHART, DRAFT, audio));
        if (modern) required.addAll(LocalProject.CONTENT);
        Set<String> names = new HashSet<>();
        List<ZipEntry> entries = new ArrayList<>();
        long total = 0;
        for (var iterator = zip.entries(); iterator.hasMoreElements();) {
            ZipEntry item = iterator.nextElement();
            String name = item.getName();
            long size = item.getSize();
            if (item.isDirectory() || (!required.contains(name) && !(modern ? ARENA_FILE : SCENE_FILE).matcher(name).matches())
                    || size <= 0 || size > MAX_BYTES - total
                    || ((CHART.equals(name) || DRAFT.equals(name) || LocalProject.CONTENT.contains(name)) && size > MAX_CHART_BYTES)
                    || !names.add(name.toLowerCase(java.util.Locale.ROOT))) {
                throw new IOException("备份包含无效、重复或超出限制的文件");
            }
            entries.add(item);
            total += size;
        }
        for (String name : required) if (zip.getEntry(name) == null) throw new IOException("备份缺少文件：" + name);
        return entries;
    }

    private static Entry inspect(ZipFile zip, Path file) throws IOException {
        Header header = readMetadata(zip, BACKUP_INFO, Header.class);
        ChartManifest chart = readManifest(zip);
        if (header == null || (header.format() != FORMAT_VERSION && header.format() != 2) || header.worldName() == null || header.worldName().isBlank()
                || header.timestamp() == null) throw new IOException("备份版本不受支持或信息不完整");
        try {
            return new Entry(file, header.worldName(), Instant.parse(header.timestamp()), chart.title,
                    chart.difficulty, chart.level, chart.coverItemId, chart.version);
        } catch (java.time.DateTimeException exception) { throw new IOException("备份时间无效", exception); }
    }

    private static boolean modern(ZipFile zip) throws IOException {
        Header header = readMetadata(zip, BACKUP_INFO, Header.class);
        if (header == null || (header.format() != 1 && header.format() != 2)) throw new IOException("不支持的备份版本");
        return header.format() == 2;
    }

    private static ChartManifest readManifest(ZipFile zip) throws IOException {
        ChartManifest chart = modern(zip) ? LocalProject.parse(metadataText(zip, LocalProject.INDEX)).summary()
                : readMetadata(zip, MANIFEST, ChartManifest.class);
        if (chart == null || chart.title == null || chart.title.isBlank()) throw new IOException("备份缺少曲目信息");
        return chart;
    }

    private static String metadataText(ZipFile zip, String name) throws IOException {
        ZipEntry item = zip.getEntry(name);
        if (item == null || item.getSize() <= 0 || item.getSize() > MAX_METADATA_BYTES) throw new IOException("备份元数据无效");
        try (InputStream in = zip.getInputStream(item)) {
            byte[] bytes = in.readNBytes(MAX_METADATA_BYTES + 1);
            CRC32 crc = new CRC32();
            crc.update(bytes);
            if (bytes.length != item.getSize() || crc.getValue() != item.getCrc()) throw new IOException("备份元数据校验失败");
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        }
    }

    private static <T> T readMetadata(ZipFile zip, String name, Class<T> type) throws IOException {
        try {
            T value = GSON.fromJson(metadataText(zip, name), type);
            if (value == null) throw new IOException("备份元数据为空");
            return value;
        } catch (JsonParseException | IllegalStateException exception) { throw new IOException("备份元数据不合法", exception); }
    }

    private static void extract(ZipFile zip, ZipEntry item, Path target, RestoreProgress progress) throws IOException {
        CRC32 crc = new CRC32();
        try (InputStream in = zip.getInputStream(item); OutputStream out = Files.newOutputStream(target)) {
            if (transfer(in, out, item.getSize(), crc, progress) != item.getSize() || crc.getValue() != item.getCrc()) {
                throw new IOException("备份文件校验失败：" + item.getName());
            }
        }
    }

    private static final class RestoreProgress {
        private final long total;
        private final IntConsumer report;
        private long completed;
        private int last = 12;

        private RestoreProgress(long total, IntConsumer report) {
            this.total = total;
            this.report = report;
        }

        private void advance(int count) {
            completed += count;
            int percent = 12 + (int) (66 * completed / total);
            if (percent > last) {
                last = percent;
                report.accept(percent);
            }
        }
    }

    private static long transfer(InputStream in, OutputStream out, long limit, CRC32 crc, RestoreProgress progress) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int count; (count = in.read(buffer)) != -1;) {
            if (count > limit - total) throw new IOException("备份文件大小超出限制");
            if (crc != null) crc.update(buffer, 0, count);
            out.write(buffer, 0, count);
            total += count;
            if (progress != null) progress.advance(count);
        }
        return total;
    }

    private static int writeText(ZipOutputStream zip, String name, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
        return bytes.length;
    }

    private static long writeFile(ZipOutputStream zip, String name, Path file, long limit) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        long length;
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            length = transfer(in, zip, limit, null, null);
        }
        zip.closeEntry();
        return length;
    }

    private static Path ensureDirectory(Path directory) throws IOException {
        Path normalized = directory.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalized) || Files.isSymbolicLink(normalized.getParent())) throw new IOException("备份或暂存目录不能是符号链接");
        Files.createDirectories(normalized);
        return normalized;
    }

    private static Path resolveEntry(Path directory, Entry entry) throws IOException {
        Path archive = entry.archive().toAbsolutePath().normalize();
        if (!ensureDirectory(directory).equals(archive.getParent()) || !isArchive(archive)) throw new IOException("备份文件不存在或路径无效");
        return archive;
    }

    private static void requireUnchanged(ZipFile zip, Path archive, Entry entry) throws IOException {
        if (!inspect(zip, archive).equals(entry)) throw new IOException("备份已变更，请刷新列表后重试");
    }

    private static boolean isArchive(Path file) {
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                && file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".zip");
    }

    private static String audioName(String name) throws IOException {
        if (name == null || !name.matches("[a-zA-Z0-9_-]{1,96}\\.[a-zA-Z0-9]{1,5}")
                || !ChartStorage.isSupportedAudioExtension(name.substring(name.lastIndexOf('.') + 1))) {
            throw new IOException("备份歌曲文件名无效");
        }
        return name;
    }

    private static String filePart(String value) {
        String clean = value.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_").strip().replaceAll("[. ]+$", "");
        if (clean.isEmpty()) return "未命名";
        return clean.substring(0, clean.offsetByCodePoints(0, Math.min(32, clean.codePointCount(0, clean.length()))));
    }
}
