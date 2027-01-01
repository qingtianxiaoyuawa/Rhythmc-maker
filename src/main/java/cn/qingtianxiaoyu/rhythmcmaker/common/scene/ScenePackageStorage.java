package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonSerializer;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class ScenePackageStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
            .registerTypeAdapter(SceneManifest.FrameBlock.class, (JsonSerializer<SceneManifest.FrameBlock>) (block, type, context) -> {
                JsonArray array = new JsonArray(); array.add(block.x()); array.add(block.y()); array.add(block.z()); return array;
            })
            .registerTypeAdapter(SceneManifest.FrameBlock.class, (JsonDeserializer<SceneManifest.FrameBlock>) (json, type, context) -> {
                if (json.isJsonArray() && json.getAsJsonArray().size() == 3) {
                    JsonArray array = json.getAsJsonArray();
                    return new SceneManifest.FrameBlock(frameCoordinate(array.get(0)), frameCoordinate(array.get(1)), frameCoordinate(array.get(2)));
                }
                if (json.isJsonObject()) {
                    JsonObject object = json.getAsJsonObject();
                    return new SceneManifest.FrameBlock(frameCoordinate(object.get("x")), frameCoordinate(object.get("y")), frameCoordinate(object.get("z")));
                }
                throw new com.google.gson.JsonParseException("frameBlocks 必须为三整数坐标");
            }).create();
    private static int frameCoordinate(com.google.gson.JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()
                || !element.getAsString().matches("-?[0-9]+")) throw new com.google.gson.JsonParseException("frameBlocks 坐标必须为整数");
        return Integer.parseInt(element.getAsString());
    }

    private static final long MAX_PACKAGE_BYTES = 64L * 1024 * 1024;
    private static final int MAX_MANIFEST_BYTES = 1024 * 1024;
    private static final int MAX_STRUCTURE_BYTES = 256 * 1024 * 1024;
    private static final int MAX_PREVIEW_BYTES = 2 * 1024 * 1024;
    private static final int MAX_LICENSE_BYTES = 16 * 1024;
    private static final Set<String> ALLOWED_ENTRIES = Set.of("arena.json", "structure.schem", "preview.png", "LICENSE.txt");

    private ScenePackageStorage() {}

    public record PackageSnapshot(SceneManifest manifest, byte[] structure, byte[] preview, String license) {
        public PackageSnapshot {
            structure = structure.clone();
            preview = preview == null ? null : preview.clone();
        }
        @Override public byte[] structure() { return structure.clone(); }
        @Override public byte[] preview() { return preview == null ? null : preview.clone(); }
    }

    public record DraftState(String formalStructureHash, String draftStructureHash, String updatedAt) {
        public boolean requiresRecovery(String currentFormalHash) {
            return draftStructureHash != null && !draftStructureHash.equals(currentFormalHash);
        }
    }

    public static PackageSnapshot savePreviewAtomic(Path file, byte[] preview) throws IOException {
        return updatePreview(file, preview, null, false);
    }

    public static PackageSnapshot replacePreviewAtomic(Path file, byte[] preview) throws IOException {
        return updatePreview(file, preview, null, true);
    }

    public static void saveMissingPreview(Path file, byte[] preview, String sourceHash) throws IOException {
        updatePreview(file, preview, sourceHash, false);
    }

    private static PackageSnapshot updatePreview(Path file, byte[] preview, String sourceHash,
                                                  boolean replace) throws IOException {
        var original = state(file);
        var current = read(file);
        if (sourceHash != null && !current.manifest().structureHash().equals(sourceHash))
            throw new IOException("场景已更新，忽略旧缩略图");
        if (!replace && current.preview != null) return current;
        validatePreviewPng(preview);
        Path absolute = file.toAbsolutePath().normalize();
        Path temporary = absolute.resolveSibling(absolute.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            writePackage(temporary, current.manifest(), current.structure, preview, current.license());
            PackageSnapshot verified = read(temporary);
            if (!verified.manifest().equals(current.manifest()) || !java.util.Arrays.equals(verified.structure, current.structure)) throw new IOException("缩略图包校验失败");
            publish(temporary, absolute, original);
            return verified;
        } finally { Files.deleteIfExists(temporary); }
    }

    public static byte[] readPreview(Path file) throws IOException {
        try (var zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            var entry = zip.getEntry("preview.png");
            if (entry == null) return null;
            if (entry.getSize() < 1 || entry.getSize() > MAX_PREVIEW_BYTES) throw new IOException("preview.png 大小无效");
            try (InputStream input = zip.getInputStream(entry)) {
                byte[] preview = readEntry(input, entry, MAX_PREVIEW_BYTES);
                CRC32 crc = new CRC32();
                crc.update(preview);
                if (crc.getValue() != entry.getCrc()) throw new IOException("preview.png 校验失败");
                validatePreviewPng(preview);
                return preview;
            }
        }
    }

    private static void validatePreviewPng(byte[] preview) throws IOException {
        if (preview == null || preview.length < 24 || preview.length > MAX_PREVIEW_BYTES
                || preview[0] != (byte) 137 || preview[1] != 80 || preview[2] != 78 || preview[3] != 71
                || preview[4] != 13 || preview[5] != 10 || preview[6] != 26 || preview[7] != 10
                || java.nio.ByteBuffer.wrap(preview, 8, 4).getInt() != 13
                || preview[12] != 73 || preview[13] != 72 || preview[14] != 68 || preview[15] != 82) throw new IOException("preview.png 不是有效 PNG");
        int width = java.nio.ByteBuffer.wrap(preview, 16, 4).getInt();
        int height = java.nio.ByteBuffer.wrap(preview, 20, 4).getInt();
        if (width < 1 || height < 1 || width > 4096 || height > 4096 || (long) width * height > 4_194_304L) throw new IOException("preview.png 尺寸超出限制");
    }

    /** Only for listing scenes. Structural reads and every write always verify the whole package. */
    public record Overview(SceneManifest manifest, boolean previewPresent) {}
    private record Listed(FileState state, Overview details) {}
    private static final java.util.LinkedHashMap<Path, Listed> LISTED = new java.util.LinkedHashMap<>(64, .75f, true);

    public static Overview overview(Path file) throws IOException {
        Path key = file.toAbsolutePath().normalize();
        FileState before = state(key);
        if (before == null) throw new java.nio.file.NoSuchFileException(key.toString());
        synchronized (LISTED) {
            Listed cached = LISTED.get(key);
            if (cached != null && before.equals(cached.state)) return cached.details;
        }
        PackageSnapshot pack = read(key);
        Overview result = new Overview(pack.manifest, pack.preview != null);
        // Never pin structures, PNGs or unusually large custom palettes for a menu.
        if (pack.manifest.colors().frameBlocks().size() <= 1024 && pack.manifest.colors().frames().size() <= 64
                && pack.manifest.contributors().size() <= 64 && before.equals(state(key))) {
            synchronized (LISTED) {
                LISTED.put(key, new Listed(before, result));
                if (LISTED.size() > 256) LISTED.pollFirstEntry();
            }
        }
        return result;
    }

    public static PackageSnapshot read(Path file) throws IOException {
        long archiveSize = Files.size(file);
        if (archiveSize <= 0 || archiveSize > MAX_PACKAGE_BYTES) throw new IOException("RMA 包大小超出限制");
        var entries = new java.util.HashMap<String, byte[]>();
        Set<String> seen = new HashSet<>();
        // A streaming reader alone accepts a file with a truncated or missing directory.
        // Keep its local-header and CRC checks, and verify against the independent ZIP index.
        try (ZipFile directory = new ZipFile(file.toFile(), StandardCharsets.UTF_8);
             var zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8)) {
            if (directory.size() < 2 || directory.size() > ALLOWED_ENTRIES.size())
                throw new IOException("RMA 目录条目数量无效");
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || !ALLOWED_ENTRIES.contains(name) || !seen.add(name)) throw new IOException("RMA 包含重复、目录或未支持条目: " + name);
                int limit = switch (name) {
                    case "arena.json" -> MAX_MANIFEST_BYTES;
                    case "structure.schem" -> MAX_STRUCTURE_BYTES;
                    case "preview.png" -> MAX_PREVIEW_BYTES;
                    case "LICENSE.txt" -> MAX_LICENSE_BYTES;
                    default -> throw new IOException("RMA 条目无效");
                };
                ZipEntry indexed = directory.getEntry(name);
                if (indexed == null || indexed.getMethod() != entry.getMethod())
                    throw new IOException("RMA 条目与目录不符: " + name);
                entries.put(name, readEntry(zip, indexed, limit));
                zip.closeEntry();
                if (indexed.getCrc() != entry.getCrc() || indexed.getCompressedSize() != entry.getCompressedSize())
                    throw new IOException("RMA 条目校验失败: " + name);
            }
            if (seen.size() != directory.size()) throw new IOException("RMA 目录不完整");
        } catch (IllegalArgumentException exception) {
            throw new IOException("RMA 条目格式无效", exception);
        }
        byte[] manifestBytes = entries.get("arena.json");
        byte[] structureBytes = entries.get("structure.schem");
        if (manifestBytes == null || structureBytes == null) throw new IOException("RMA v2 必须包含 arena.json 与 structure.schem");
        JsonObject json;
        try { json = JsonParser.parseString(new String(manifestBytes, StandardCharsets.UTF_8)).getAsJsonObject(); }
        catch (RuntimeException exception) { throw new IOException("arena.json 无效", exception); }
        if (json.has("namespace") || json.has("publisher")) throw new IOException("RMA v2 不支持 namespace/publisher 字段");
        SceneManifest manifest;
        try { manifest = GSON.fromJson(json, SceneManifest.class); }
        catch (RuntimeException exception) { throw new IOException("arena.json 字段无效", exception); }
        if (manifest == null) throw new IOException("arena.json 缺失");
        if (manifest.stage() == null || manifest.stage().spawn() == null || manifest.stage().judge() == null) {
            manifest = new SceneManifest(manifest.format(), manifest.version(), manifest.id(), manifest.revision(),
                    manifest.name(), manifest.icon(), manifest.initial(), manifest.size(), manifest.anchor(),
                    SceneManifest.Stage.defaults(), manifest.colors(), manifest.structureHash(),
                    manifest.createdAt(), manifest.updatedAt(), manifest.author(), manifest.description(),
                    manifest.contributors(), manifest.derivedFromName(), manifest.playerVisible());
        }
        if (manifest.colors() == null) manifest = manifest.withColors(SceneManifest.Colors.defaults());
        manifest.validate();
        if (!sha256(structureBytes).equals(manifest.structureHash())) throw new IOException("structureHash 与 structure.schem 不匹配");
        var structure = SceneStructure.inspect(structureBytes);
        if (!structure.size().equals(manifest.size())) throw new IOException("arena.json 尺寸与 structure.schem 不一致");
        if (!structure.hasContent()) throw new IOException("空结构拒绝读取或保存");
        return new PackageSnapshot(manifest, structureBytes, entries.get("preview.png"), entries.containsKey("LICENSE.txt") ? new String(entries.get("LICENSE.txt"), StandardCharsets.UTF_8) : null);
    }

    public static PackageSnapshot saveAtomic(Path target, SceneManifest requested, byte[] structureBytes, byte[] preview, String license) throws IOException {
        return saveAtomic(target, requested, structureBytes, preview, license, null);
    }

    /** A capture prepared in the background must never roll back newer scene settings. */
    public static PackageSnapshot saveAtomic(Path target, SceneManifest requested, byte[] structureBytes,
                                             byte[] preview, String license, SceneManifest expected) throws IOException {
        return saveAtomic(target, requested, structureBytes, preview, license, expected, false);
    }

    public static PackageSnapshot installNew(Path target, PackageSnapshot pack) throws IOException {
        return saveAtomic(target, pack.manifest, pack.structure, pack.preview, pack.license, null, true);
    }

    private static PackageSnapshot saveAtomic(Path target, SceneManifest requested, byte[] structureBytes,
            byte[] preview, String license, SceneManifest expected, boolean createOnly) throws IOException {
        var original = state(target);
        if (createOnly && original != null) throw new IOException("场景 ID 已存在：" + requested.id());
        var structure = SceneStructure.inspect(structureBytes);
        if (!structure.hasContent()) throw new IOException("空结构拒绝保存，不覆盖正式场景");
        String hash = sha256(structureBytes);
        String now = java.time.Instant.now().toString();
        int revision = 1;
        String createdAt = now;
        if (expected != null && original == null) throw new IOException("场景已删除");
        if (original != null) {
            PackageSnapshot previous = read(target);
            if (expected != null && !expected.equals(previous.manifest())) throw new IOException("场景已更新，请刷新后重试");
            if (!previous.manifest().id().equals(requested.id())) throw new IOException("禁止通过保存操作更换场景 ID");
            revision = previous.manifest().revision() + 1;
            createdAt = previous.manifest().createdAt();
        }
        SceneManifest manifest = new SceneManifest("rma", 2, requested.id(), revision, requested.name(), requested.icon(), requested.initial(),
                structure.size(), requested.anchor(), requested.stage(), requested.colors(), hash, createdAt, now,
                requested.author(), requested.description(), requested.contributors(), requested.derivedFromName(), requested.playerVisible());
        manifest.validate();
        if (preview != null && preview.length > MAX_PREVIEW_BYTES) throw new IOException("preview.png 超过大小限制");
        if (license != null && license.getBytes(StandardCharsets.UTF_8).length > MAX_LICENSE_BYTES) throw new IOException("LICENSE.txt 超过大小限制");
        Path absolute = target.toAbsolutePath().normalize();
        Files.createDirectories(absolute.getParent());
        Path temporary = absolute.resolveSibling(absolute.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            writePackage(temporary, manifest, structureBytes, preview, license);
            PackageSnapshot verified = read(temporary);
            if (!verified.manifest().equals(manifest)) throw new IOException("临时 RMA 包校验失败");
            publish(temporary, absolute, original);
            return verified;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static Path writeDraft(Path draftRoot, PackageSnapshot snapshot, String formalStructureHash) throws IOException {
        Path directory = draftRoot.resolve(snapshot.manifest().id());
        Files.createDirectories(directory);
        Path draft = directory.resolve("draft.rma");
        writePackageAtomic(draft, snapshot);
        DraftState state = new DraftState(formalStructureHash, snapshot.manifest().structureHash(), java.time.Instant.now().toString());
        writeBytesAtomic(directory.resolve("state.json"), GSON.toJson(state).getBytes(StandardCharsets.UTF_8));
        return draft;
    }

    public static DraftState readDraftState(Path draftRoot, String id) throws IOException {
        Path file = draftRoot.resolve(id).resolve("state.json");
        if (!Files.isRegularFile(file)) return null;
        try {
            DraftState state = GSON.fromJson(Files.readString(file), DraftState.class);
            if (state == null || state.draftStructureHash() == null || !state.draftStructureHash().matches("[0-9a-f]{64}")) throw new IOException("场景草稿状态无效");
            return state;
        } catch (RuntimeException exception) { throw new IOException("场景草稿状态无效", exception); }
    }

    public static PackageSnapshot readDraft(Path draftRoot, String id) throws IOException {
        Path draft = draftRoot.resolve(id).resolve("draft.rma");
        PackageSnapshot snapshot = read(draft);
        if (!snapshot.manifest().id().equals(id)) throw new IOException("草稿场景 ID 不匹配");
        return snapshot;
    }

    public static String fileHash(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            for (int n; (n = input.read(buffer)) != -1;) digest.update(buffer, 0, n);
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException unavailable) { throw new IOException(unavailable); }
    }

    public static String sha256(byte[] bytes) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) { throw new IOException("SHA-256 unavailable", exception); }
    }

    private static void writePackageAtomic(Path target, PackageSnapshot snapshot) throws IOException {
        Path temp = target.resolveSibling(target.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            writePackage(temp, snapshot.manifest(), snapshot.structure(), snapshot.preview(), snapshot.license());
            read(temp);
            moveReplace(temp, target);
        } finally { Files.deleteIfExists(temp); }
    }

    private static void writePackage(Path target, SceneManifest manifest, byte[] structure, byte[] preview, String license) throws IOException {
        try (OutputStream output = Files.newOutputStream(target); ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            byte[] metadata = GSON.toJson(manifest).getBytes(StandardCharsets.UTF_8);
            if (metadata.length > MAX_MANIFEST_BYTES) throw new IOException("arena.json 超过大小限制");
            put(zip, "arena.json", metadata, false);
            put(zip, "structure.schem", structure, true);
            if (preview != null) put(zip, "preview.png", preview, true);
            if (license != null) put(zip, "LICENSE.txt", license.getBytes(StandardCharsets.UTF_8), false);
        }
        if (Files.size(target) > MAX_PACKAGE_BYTES) throw new IOException("RMA 包超过 64 MiB");
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes, boolean stored) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        if (stored) {
            CRC32 crc = new CRC32(); crc.update(bytes);
            entry.setMethod(ZipEntry.STORED); entry.setSize(bytes.length); entry.setCompressedSize(bytes.length); entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry); zip.write(bytes); zip.closeEntry();
    }

    private static byte[] readEntry(InputStream input, ZipEntry entry, int max) throws IOException {
        long size = entry.getSize();
        if (size < 0 || size > max) throw new IOException("RMA 条目大小无效");
        // Compressed .schem files are normally STORED. Avoid multiple large buffer copies.
        byte[] bytes;
        if (entry.getMethod() == ZipEntry.STORED && size <= MAX_PACKAGE_BYTES || size <= 1024 * 1024) {
            bytes = new byte[(int) size];
            if (input.readNBytes(bytes, 0, bytes.length) != bytes.length) throw new IOException("RMA 条目已截断");
        } else {
            bytes = input.readNBytes((int) size);
        }
        if (bytes.length != size || input.read() != -1) throw new IOException("RMA 条目与目录长度不符");
        return bytes;
    }

    private static void writeBytesAtomic(Path target, byte[] bytes) throws IOException {
        Path temp = target.resolveSibling(target.getFileName() + ".tmp-" + UUID.randomUUID());
        try { Files.write(temp, bytes); moveReplace(temp, target); }
        finally { Files.deleteIfExists(temp); }
    }

    private record FileState(Object key, java.nio.file.attribute.FileTime created,
                             java.nio.file.attribute.FileTime modified, long size) {}

    private static FileState state(Path path) throws IOException {
        try {
            var s = Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class);
            return new FileState(s.fileKey(), s.creationTime(), s.lastModifiedTime(), s.size());
        } catch (java.nio.file.NoSuchFileException absent) { return null; }
    }

    private static synchronized void publish(Path source, Path target, FileState previous) throws IOException {
        if (!java.util.Objects.equals(previous, state(target))) throw new IOException("场景已更新，请刷新后重试");
        if (previous == null) Files.move(source, target);
        else moveReplace(source, target);
        synchronized (LISTED) { LISTED.remove(target.toAbsolutePath().normalize()); }
    }

    private static void moveReplace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
