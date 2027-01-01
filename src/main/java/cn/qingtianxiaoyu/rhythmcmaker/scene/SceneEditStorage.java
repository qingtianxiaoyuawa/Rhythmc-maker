package cn.qingtianxiaoyu.rhythmcmaker.scene;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneSettings;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStageCoordinates;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

public final class SceneEditStorage {
    public static final int SCENE_CENTER_BASE_X = 600;
    public static final int SCENE_CENTER_Y = 65;
    public static final int SCENE_CENTER_Z = 0;
    public static final int SCENE_CENTER_SPACING = 400;
    private static final Map<Path, List<Scene>> PENDING = new ConcurrentHashMap<>();
    private static final Map<Path, Map<String, ScenePackageStorage.PackageSnapshot>> RESTORED_DRAFTS = new ConcurrentHashMap<>();

    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}");
    private static final java.util.regex.Pattern WRITING = java.util.regex.Pattern.compile(ID.pattern() + "\\.rma\\.tmp-[0-9a-f-]{36}");

    private SceneEditStorage() {}

    static boolean validId(String id) { return id != null && ID.matcher(id).matches(); }

    public static int reserveWorkspace(Path root, List<Scene> scenes) throws IOException {
        int center = SceneWorkspaces.reserve(root, scenes);
        if (center < 0) throw new IOException("场景搭建位置超出世界边界");
        return center;
    }

    /** Formal packages and recoverable draft files are independent of these per-server views. */
    public static void releaseViews() {
        RESTORED_DRAFTS.clear();
        PENDING.clear();
    }

    public static List<Scene> list(MinecraftServer server, String chartId) throws IOException {
        Path root = localRoot(server, chartId);
        if (Files.exists(indexPath(server, chartId))) throw legacy("旧版场景索引", indexPath(server, chartId));
        List<Path> packages = new ArrayList<>();
        if (Files.isDirectory(root)) try (var entries = Files.list(root)) {
            for (Path file : entries.toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".rma") && Files.isRegularFile(file)) packages.add(file);
                else if (name.equals(".scene-runtime-cache") || name.equals("drafts") || name.startsWith(".delete-")
                        || WRITING.matcher(name).matches()) continue;
                else throw legacy("旧版场景文件", file);
            }
        }
        List<Scene> scenes = new ArrayList<>();
        for (Path file : packages) {
            var pack = ScenePackageStorage.overview(file);
            if (!file.getFileName().toString().equals(pack.manifest().id() + ".rma")) throw new IOException("RMA 文件名必须与场景 ID 一致");
            var restored = RESTORED_DRAFTS.getOrDefault(root, Map.of()).get(pack.manifest().id());
            Scene scene = fromManifest(restored == null ? pack.manifest() : restored.manifest(), scenes.size() + 1);
            scene.previewPresent = pack.previewPresent();
            var draft = ScenePackageStorage.readDraftState(root.resolve("drafts"), scene.sceneId);
            scene.draftRecoveryRequired = restored == null && draft != null && draft.requiresRecovery(pack.manifest().structureHash());
            scenes.add(scene);
        }
        var pending = PENDING.getOrDefault(root, List.of());
        if (!pending.isEmpty()) {
            var ids = new java.util.HashSet<String>();
            for (var scene : scenes) ids.add(scene.sceneId);
            for (var scene : pending) if (ids.add(scene.sceneId)) scenes.add(copy(scene));
        }
        normalize(scenes);
        SceneWorkspaces.assign(root, scenes);
        return scenes;
    }

    public static List<Scene> list(MinecraftServer server) throws IOException { return list(server, "global"); }

    public static void save(MinecraftServer server, String chartId, List<Scene> scenes) throws IOException {
        Path root = localRoot(server, chartId);
        List<Scene> values = scenes.stream().filter(java.util.Objects::nonNull).map(SceneEditStorage::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        normalize(values);
        var names = new java.util.HashSet<String>();
        for (Scene scene : values) {
            if (!names.add(scene.displayName)) throw new IOException("场景显示名称重复，无法确定唯一场景，请先重命名");
        }
        List<Scene> pending = new ArrayList<>();
        for (Scene scene : values) {
            Path file = packagePath(root, scene.sceneId);
            if (!Files.isRegularFile(file)) { pending.add(scene); continue; }
            var old = ScenePackageStorage.overview(file).manifest();
            Map<String, ScenePackageStorage.PackageSnapshot> restoredDrafts = RESTORED_DRAFTS.get(root);
            ScenePackageStorage.PackageSnapshot restored = restoredDrafts == null ? null : restoredDrafts.get(scene.sceneId);
            if (restored != null) {
                var base = restored.manifest();
                var requested = new SceneManifest("rma", 2, base.id(), base.revision(), scene.displayName, scene.icon, false, base.size(), base.anchor(), SceneStageCoordinates.toOfficial(scene.stage), updatePalette(base.colors(), scene.colors, restored.structure()), base.structureHash(), base.createdAt(), java.time.Instant.now().toString(), scene.author, scene.description, scene.contributors, base.derivedFromName(), scene.playerVisible);
                var saved = ScenePackageStorage.saveAtomic(file, requested, restored.structure(), restored.preview(), restored.license(), old);
                deleteTree(root.resolve("drafts").resolve(scene.sceneId));
                restoredDrafts.remove(scene.sceneId);
                scene.manifest = saved.manifest();
                scene.saved = true;
                continue;
            }
            if (!old.name().equals(scene.displayName) || !java.util.Objects.equals(old.icon(), scene.icon)
                    || !java.util.Objects.equals(old.author(), scene.author) || !java.util.Objects.equals(old.description(), scene.description)
                    || !old.contributors().equals(scene.contributors) || old.playerVisible() != scene.playerVisible
                    || !java.util.Objects.equals(old.stage(), SceneStageCoordinates.toOfficial(scene.stage))
                    || !sameFramePalette(old.colors(), scene.colors)) {
                var previous = ScenePackageStorage.read(file);
                var requested = new SceneManifest("rma", 2, old.id(), old.revision(), scene.displayName, scene.icon, false, old.size(), old.anchor(), SceneStageCoordinates.toOfficial(scene.stage), updatePalette(old.colors(), scene.colors, previous.structure()), old.structureHash(), old.createdAt(), java.time.Instant.now().toString(), scene.author, scene.description, scene.contributors, old.derivedFromName(), scene.playerVisible);
                var saved = ScenePackageStorage.saveAtomic(file, requested, previous.structure(), previous.preview(), previous.license(), old);
                scene.manifest = saved.manifest();
                scene.saved = true;
            }
        }
        if (pending.isEmpty()) PENDING.remove(root);
        else PENDING.put(root, List.copyOf(pending));
    }

    public static boolean hasPackage(MinecraftServer server, String chartId, String id) throws IOException {
        return Files.isRegularFile(packagePath(localRoot(server, chartId), id));
    }

    public static Path schematicPath(MinecraftServer server, String chartId, int index) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> value.index == index).findFirst().orElseThrow(() -> new IOException("场景不存在：" + index));
        return schematicPath(server, chartId, scene.sceneId);
    }

    public static Path schematicPath(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        Path packageFile = packagePath(root, id);
        if (!Files.isRegularFile(packageFile)) throw new IOException("谱面中不存在场景 ID：" + id);
        var pack = ScenePackageStorage.overview(packageFile);
        if (!id.equals(pack.manifest().id())) throw new IOException("场景包 ID 不匹配");
        Path cache = root.resolve(".scene-runtime-cache").resolve(id + ".schem");
        Files.createDirectories(cache.getParent());
        if (!Files.isRegularFile(cache) || Files.size(cache) > 256L * 1024 * 1024
                || !ScenePackageStorage.fileHash(cache).equals(pack.manifest().structureHash())) {
            var verified = ScenePackageStorage.read(packageFile);
            writeAtomic(cache, verified.structure());
        }
        return cache;
    }

    public static SceneManifest manifest(MinecraftServer server, String chartId, String id) throws IOException {
        return ScenePackageStorage.overview(packagePath(localRoot(server, chartId), id)).manifest();
    }

    public static Path packagePath(MinecraftServer server, String chartId, String id) throws IOException {
        return packagePath(localRoot(server, chartId), id);
    }

    public static void moveSchematic(MinecraftServer server, String chartId, int from, int to) throws IOException {
        int count = list(server, chartId).size();
        if (from < 1 || from > count || to < 1 || to > count) throw new IOException("场景排序目标无效");
    }

    public static void deleteSceneFiles(MinecraftServer server, String chartId, Scene scene) throws IOException {
        Path root = localRoot(server, chartId);
        Path file = packagePath(root, scene.sceneId), draft = root.resolve("drafts").resolve(scene.sceneId);
        Path cache = root.resolve(".scene-runtime-cache").resolve(scene.sceneId + ".schem");
        Path backup = root.resolve(".delete-" + scene.sceneId + "-" + UUID.randomUUID());
        Files.createDirectories(backup);
        boolean movedDraft = false, movedPackage = false;
        try {
            if (Files.exists(draft)) { Files.move(draft, backup.resolve("draft")); movedDraft = true; }
            if (Files.exists(file)) { Files.move(file, backup.resolve("scene.rma")); movedPackage = true; }
            Files.deleteIfExists(cache);
        } catch (IOException failure) {
            // Never discard the only copy if another process prevents restoration.
            try { if (movedPackage) Files.move(backup.resolve("scene.rma"), file); }
            catch (IOException rollback) { failure.addSuppressed(rollback); }
            try { if (movedDraft) Files.move(backup.resolve("draft"), draft); }
            catch (IOException rollback) { failure.addSuppressed(rollback); }
            try { Files.deleteIfExists(backup); }
            catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
        forget(root, scene.sceneId);
        try { deleteTree(backup); }
        catch (IOException leftover) {
            org.slf4j.LoggerFactory.getLogger(SceneEditStorage.class).warn("场景已移除，无法清理暂存文件", leftover);
        }
    }

    private static void forget(Path root, String id) {
        PENDING.computeIfPresent(root, (key, list) -> {
            var pending = list.stream().filter(value -> !id.equals(value.sceneId)).toList();
            return pending.isEmpty() ? null : pending;
        });
        RESTORED_DRAFTS.computeIfPresent(root, (key, values) -> {
            values.remove(id);
            return values.isEmpty() ? null : values;
        });
    }

    public static void deleteSchematic(MinecraftServer server, String chartId, int index) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> value.index == index).findFirst().orElseThrow(() -> new IOException("场景不存在"));
        deleteSceneFiles(server, chartId, scene);
    }

    public static SceneManifest importPackage(MinecraftServer server, String chartId, Path source) throws IOException {
        return importPackageAt(localRoot(server, chartId), source);
    }

    public static Path sceneRoot(MinecraftServer server, String chartId) throws IOException { return localRoot(server, chartId); }

    public static byte[] readPreview(Path root, String id) throws IOException {
        Path file = packagePath(root, id);
        return Files.isRegularFile(file) ? ScenePackageStorage.readPreview(file) : null;
    }

    public static byte[] packageStructure(Path root, String id) throws IOException {
        Path file = packagePath(root, id);
        if (!Files.isRegularFile(file)) throw new IOException("场景包不存在");
        return ScenePackageStorage.read(file).structure();
    }

    public static double[] anchorWorld(Scene scene) {
        // The local anchor maps to the fixed editor origin regardless of crop size.
        return new double[]{scene.x, SCENE_CENTER_Y, 0};
    }

    public static double[] stageSpawnWorld(Scene scene) {
        SceneManifest.Stage stage = scene.stage == null ? SceneStageCoordinates.makerDefaults() : scene.stage;
        double[] anchor = anchorWorld(scene);
        return new double[]{anchor[0] + 0.5 + stage.spawn().x(), anchor[1] + stage.spawn().y(),
                anchor[2] + 0.5 + stage.spawn().z()};
    }

    public static double[] stageJudgeWorld(Scene scene) {
        SceneManifest.Stage stage = scene.stage == null ? SceneStageCoordinates.makerDefaults() : scene.stage;
        double[] anchor = anchorWorld(scene);
        return new double[]{anchor[0] + 0.5 + stage.judge().x(), anchor[1] + stage.judge().y(),
                anchor[2] + 0.5 + stage.judge().z()};
    }

    public static void savePreview(Path root, String id, byte[] preview) throws IOException {
        ScenePackageStorage.replacePreviewAtomic(packagePath(root, id), preview);
    }

    public static void saveMissingPreview(Path root, String id, String sourceHash, byte[] preview) throws IOException {
        ScenePackageStorage.saveMissingPreview(packagePath(root, id), preview, sourceHash);
    }

    public static SceneManifest importPackageAt(Path root, Path source) throws IOException {
        var imported = ScenePackageStorage.read(source);
        var manifest = imported.manifest();
        Path target = packagePath(root, manifest.id());
        if (Files.isRegularFile(target)) throw new IOException("场景 ID 已存在：" + manifest.id());
        var requested = new SceneManifest("rma", 2, manifest.id(), manifest.revision(), manifest.name(), manifest.icon(), false, manifest.size(), manifest.anchor(), manifest.stage(), manifest.colors(), manifest.structureHash(), manifest.createdAt(), manifest.updatedAt(), manifest.author(), manifest.description(), manifest.contributors(), manifest.derivedFromName(), manifest.playerVisible());
        return ScenePackageStorage.installNew(target, new ScenePackageStorage.PackageSnapshot(
                requested, imported.structure(), imported.preview(), imported.license())).manifest();
    }

    /** Build an immutable package for a single scene operation. Publication is deferred
     * until its editor workspace has been checked and populated by the server. */
    public static ScenePackageStorage.PackageSnapshot prepareAddition(Path source, SceneManifest copySource,
            java.util.Set<String> names, java.util.Set<String> ids) throws IOException {
        var pack = ScenePackageStorage.read(source);
        var old = pack.manifest();
        boolean copy = copySource != null;
        if (copy && !copySource.equals(old)) throw new IOException("原场景已更新，请刷新后重试");
        if (!copy && ids.contains(old.id())) throw new IOException("场景 ID 已存在：" + old.id());
        String id = copy ? SceneManifest.newId() : old.id();
        String name = copy || names.contains(old.name()) ? uniqueName(old.name(), copy ? "-副本" : "-导入", names) : old.name();
        var requested = new SceneManifest("rma", 2, id, 1, name, old.icon(), false, old.size(), old.anchor(),
                old.stage(), old.colors(), old.structureHash(), old.createdAt(), old.updatedAt(),
                old.author(), old.description(), old.contributors(), old.derivedFromName(), old.playerVisible());
        requested.validate();
        return new ScenePackageStorage.PackageSnapshot(requested, pack.structure(), pack.preview(), pack.license());
    }

    private static String uniqueName(String base, String label, java.util.Set<String> names) {
        for (int i = 1; ; i++) {
            String suffix = i == 1 ? label : label + i;
            int length = Math.min(base.length(), 64 - suffix.length());
            if (length > 0 && Character.isHighSurrogate(base.charAt(length - 1))) length--;
            String candidate = base.substring(0, length).stripTrailing() + suffix;
            if (!names.contains(candidate)) return candidate;
        }
    }

    public static void exportPackage(MinecraftServer server, String chartId, String id, Path target) throws IOException {
        exportPackageAt(localRoot(server, chartId), id, target);
    }

    public static void exportPackageAt(Path root, String id, Path target) throws IOException {
        Path source = packagePath(root, id);
        ScenePackageStorage.PackageSnapshot packageSnapshot = ScenePackageStorage.read(source);
        SceneManifest manifest = packageSnapshot.manifest();
        SceneManifest.Stage normalizedStage = SceneStageCoordinates.normalizeStored(manifest.stage());
        if (!java.util.Objects.equals(manifest.stage(), normalizedStage)) {
            SceneManifest normalized = new SceneManifest(manifest.format(), manifest.version(), manifest.id(), manifest.revision(),
                    manifest.name(), manifest.icon(), manifest.initial(), manifest.size(), manifest.anchor(), normalizedStage,
                    manifest.colors(), manifest.structureHash(), manifest.createdAt(), manifest.updatedAt(), manifest.author(),
                    manifest.description(), manifest.contributors(), manifest.derivedFromName(), manifest.playerVisible());
            packageSnapshot = ScenePackageStorage.saveAtomic(source, normalized, packageSnapshot.structure(),
                    packageSnapshot.preview(), packageSnapshot.license());
        }
        Path absolute = target.toAbsolutePath().normalize();
        if (!absolute.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".rma")) absolute = absolute.resolveSibling(absolute.getFileName() + ".rma");
        Files.createDirectories(absolute.getParent());
        Path temporary = absolute.resolveSibling(absolute.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
            ScenePackageStorage.read(temporary);
            try { Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException exception) { Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    public static void copySchematic(MinecraftServer server, String chartId, int index, Path source) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> value.index == index).findFirst().orElseThrow(() -> new IOException("场景不存在"));
        SceneStructure structure = SceneStructure.read(Files.readAllBytes(source));
        var anchor = new SceneManifest.Anchor(structure.size().width() / 2, structure.size().height() / 2, structure.size().length() / 2);
        saveStructure(server, chartId, scene, structure.crop(anchor, scene.stage, scene.colors));
    }

    public static void saveGeneratedScene(MinecraftServer server, String chartId, Scene scene,
                                          SceneStructure.Cropped defaults) throws IOException {
        if (hasPackage(server, chartId, scene.sceneId)) throw new IOException("场景已存在，不能覆盖");
        saveStructure(server, chartId, scene, new SceneStructure.Cropped(
                defaults.structure(), defaults.anchor(), scene.stage, defaults.structure().captureFrameBlocksForSave(scene.colors)));
    }

    public static void writeDefaultPlaceholder(MinecraftServer server, String chartId, int index) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> value.index == index).findFirst().orElseThrow(() -> new IOException("场景不存在"));
        saveStructure(server, chartId, scene, defaultPlaceholder());
    }

    public static SceneStructure.Cropped defaultPlaceholder() {
        SceneStructure structure = new SceneStructure(new SceneManifest.Size(1, 1, 1),
                java.util.List.of("minecraft:barrier"), new int[] {0});
        return new SceneStructure.Cropped(structure, new SceneManifest.Anchor(0, 0, 0),
                SceneManifest.Stage.defaults(), SceneManifest.Colors.defaults());
    }

    public static void writeSchematic(MinecraftServer server, String chartId, int index,
                                      int width, int height, int length,
                                      int anchorX, int anchorY, int anchorZ,
                                      Map<String, Integer> palette, byte[] blockData) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> value.index == index).findFirst()
                .orElseThrow(() -> new IOException("场景不存在"));
        writeSchematic(server, chartId, scene.sceneId, new SceneSettings(scene.stage, scene.colors),
                width, height, length, anchorX, anchorY, anchorZ, palette, blockData);
    }

    public static void writeSchematic(MinecraftServer server, String chartId, String sceneId,
                                      SceneSettings settings, int width, int height, int length,
                                      int anchorX, int anchorY, int anchorZ,
                                      Map<String, Integer> palette, byte[] blockData) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> sceneId.equals(value.sceneId)).findFirst().orElseThrow(() -> new IOException("场景不存在"));
        saveCapture(localRoot(server, chartId), scene, settings, width, height, length,
                anchorX, anchorY, anchorZ, Map.copyOf(palette), blockData.clone(), false);
    }

    /** Resolve the root here; the worker owns the block buffer and never calls a world/server method.
     * A capture may update only the exact scene revision from which the editor was opened. */
    public static CompletableFuture<Void> writeCaptureAsync(MinecraftServer server, String chartId, Scene source,
            int width, int height, int length, int anchorX, int anchorY, int anchorZ,
            Map<String, Integer> palette, java.io.ByteArrayOutputStream data, Executor executor) throws IOException {
        Path root = localRoot(server, chartId);
        Scene scene = copy(source);
        SceneSettings settings = new SceneSettings(scene.stage, scene.colors);
        Map<String, Integer> frozen = Map.copyOf(palette);
        byte[] blockData = data.toByteArray();
        return CompletableFuture.runAsync(() -> {
            try {
                saveCapture(root, scene, settings, width, height, length, anchorX, anchorY, anchorZ,
                        frozen, blockData, true);
            } catch (IOException failure) { throw new CompletionException(failure); }
        }, executor);
    }

    private static void saveCapture(Path root, Scene scene, SceneSettings settings,
                                    int width, int height, int length, int anchorX, int anchorY, int anchorZ,
                                    Map<String, Integer> palette, byte[] blockData, boolean requireCurrent) throws IOException {
        SceneManifest.Size size = new SceneManifest.Size(
                Math.max(1, Math.min(SceneManifest.MAX_SIZE, width)),
                Math.max(1, Math.min(SceneManifest.MAX_SIZE, height)),
                Math.max(1, Math.min(SceneManifest.MAX_SIZE, length)));
        SceneStructure capture = SceneStructure.captured(size, palette, blockData);
        SceneManifest.Colors colors = capture.captureFrameBlocksForSave(settings.colors());
        SceneManifest.Anchor anchor = new SceneManifest.Anchor(
                Math.max(0, Math.min(size.width() - 1, anchorX)),
                Math.max(0, Math.min(size.height() - 1, anchorY)),
                Math.max(0, Math.min(size.length() - 1, anchorZ)));
        saveStructure(root, scene, new SceneStructure.Cropped(capture, anchor, settings.stage(), colors), requireCurrent);
    }

    public static void writeDraft(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        var snapshot = ScenePackageStorage.read(packagePath(root, id));
        ScenePackageStorage.writeDraft(root.resolve("drafts"), snapshot, snapshot.manifest().structureHash());
    }

    public static ScenePackageStorage.DraftState draftState(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        var state = ScenePackageStorage.readDraftState(root.resolve("drafts"), id);
        if (state == null) return null;
        var formal = ScenePackageStorage.read(packagePath(root, id));
        var draft = ScenePackageStorage.readDraft(root.resolve("drafts"), id);
        if (!draft.manifest().structureHash().equals(state.draftStructureHash())) throw new IOException("草稿状态与 RMA 草稿哈希不匹配");
        return new ScenePackageStorage.DraftState(formal.manifest().structureHash(), state.draftStructureHash(), state.updatedAt());
    }

    public static void restoreDraft(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        var draft = ScenePackageStorage.readDraft(root.resolve("drafts"), id);
        RESTORED_DRAFTS.computeIfAbsent(root, ignored -> new ConcurrentHashMap<>()).put(id, draft);
    }

    public static void discardDraft(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        Map<String, ScenePackageStorage.PackageSnapshot> restored = RESTORED_DRAFTS.get(root);
        if (restored != null) restored.remove(id);
        deleteTree(root.resolve("drafts").resolve(id));
    }

    public static void migrateLegacySceneDirectory(MinecraftServer server, String chartId, Path oldRoot) throws IOException {
        if (Files.exists(oldRoot)) throw legacy("旧版场景目录不支持迁移", oldRoot);
    }

    private static void saveStructure(MinecraftServer server, String chartId, Scene scene, SceneStructure.Cropped cropped) throws IOException {
        saveStructure(localRoot(server, chartId), scene, cropped, false);
    }

    private static void saveStructure(Path root, Scene scene, SceneStructure.Cropped cropped,
                                      boolean requireCurrent) throws IOException {
        Path target = packagePath(root, scene.sceneId);
        byte[] bytes = cropped.structure().write();
        String now = java.time.Instant.now().toString();
        ScenePackageStorage.PackageSnapshot previousPackage = Files.isRegularFile(target) ? ScenePackageStorage.read(target) : null;
        SceneManifest previous = previousPackage == null ? null : previousPackage.manifest();
        if (requireCurrent && (previous == null || scene.manifest == null
                || previous.revision() != scene.manifest.revision()
                || !previous.structureHash().equals(scene.manifest.structureHash()))) {
            throw new IOException("场景已删除或更新，请刷新后重试");
        }
        var requested = new SceneManifest("rma", 2, scene.sceneId, previous == null ? 1 : previous.revision(), scene.displayName, scene.icon, false,
                cropped.structure().size(), cropped.anchor(), SceneStageCoordinates.toOfficial(cropped.stage()), cropped.colors(), ScenePackageStorage.sha256(bytes), previous == null ? now : previous.createdAt(), now,
                scene.author, scene.description, scene.contributors, previous == null ? scene.derivedFromName : previous.derivedFromName(), scene.playerVisible);
        byte[] preview = previous != null && previous.structureHash().equals(requested.structureHash())
                ? previousPackage.preview() : null;
        var saved = ScenePackageStorage.saveAtomic(target, requested, bytes, preview,
                previousPackage == null ? null : previousPackage.license(), previous);
        scene.manifest = saved.manifest(); scene.stage = SceneStageCoordinates.toMaker(saved.manifest().stage()); scene.saved = true;
        scene.colors = saved.manifest().colors();
        forget(root, scene.sceneId);
        deleteTree(root.resolve("drafts").resolve(scene.sceneId));
    }

    private static Scene fromManifest(SceneManifest manifest, int index) {
        Scene scene = new Scene();
        scene.index = index;
        scene.x = centerX(index);
        scene.sceneId = manifest.id(); scene.name = manifest.id(); scene.displayName = manifest.name();
        scene.icon = manifest.icon() == null || manifest.icon().isBlank() ? "minecraft:grass_block" : manifest.icon();
        scene.author = manifest.author(); scene.description = manifest.description(); scene.contributors = new ArrayList<>(manifest.contributors());
        scene.derivedFromName = manifest.derivedFromName(); scene.playerVisible = manifest.playerVisible();
        scene.stage = SceneStageCoordinates.toMaker(manifest.stage());
        scene.colors = manifest.colors();
        scene.sizeWidth = manifest.size().width(); scene.sizeHeight = manifest.size().height(); scene.sizeLength = manifest.size().length();
        scene.manifest = manifest; scene.saved = true;
        return scene;
    }

    private static SceneManifest.Colors updatePalette(SceneManifest.Colors previous, SceneManifest.Colors selected,
                                                       byte[] savedStructure) throws IOException {
        if (!previous.border().equals(selected.border())) {
            return SceneStructure.read(savedStructure).captureFrameBlocksForSave(selected);
        }
        return new SceneManifest.Colors(selected.border(), selected.frames(), previous.frameBlocks());
    }

    private static boolean sameFramePalette(SceneManifest.Colors first, SceneManifest.Colors second) {
        return first != null && second != null && first.border().equals(second.border())
                && first.frames().equals(second.frames());
    }

    private static void normalize(List<Scene> scenes) {
        scenes.sort(Comparator.comparing(scene -> scene.sceneId == null ? "" : scene.sceneId));
        int effectIndex = 0;
        for (int i = 0; i < scenes.size(); i++) {
            Scene scene = scenes.get(i);
            scene.index = ++effectIndex;
            scene.x = centerX(scene.index);
            if (!validId(scene.sceneId)) {
                scene.sceneId = SceneManifest.newId();
                scene.saved = false;
            }
            scene.name = scene.sceneId;
            if (scene.displayName == null || scene.displayName.isBlank()) scene.displayName = "arena_" + scene.index;
            if (scene.icon == null || scene.icon.isBlank()) scene.icon = "minecraft:grass_block";
            boolean hasSavedSize = scene.saved || scene.manifest != null;
            scene.sizeWidth = hasSavedSize ? Math.max(1, Math.min(SceneManifest.MAX_SIZE, scene.sizeWidth)) : 0;
            scene.sizeHeight = hasSavedSize ? Math.max(1, Math.min(SceneManifest.MAX_SIZE, scene.sizeHeight)) : 0;
            scene.sizeLength = hasSavedSize ? Math.max(1, Math.min(SceneManifest.MAX_SIZE, scene.sizeLength)) : 0;
        }
    }

    private static Scene copy(Scene source) {
        Scene scene = new Scene(); scene.index = source.index; scene.name = source.name; scene.displayName = source.displayName;
        scene.icon = source.icon; scene.x = source.x; scene.saved = source.saved; scene.sceneId = source.sceneId; scene.manifest = source.manifest; scene.draftRecoveryRequired = source.draftRecoveryRequired;
        scene.author = source.author; scene.description = source.description; scene.contributors = new ArrayList<>(source.contributors);
        scene.derivedFromName = source.derivedFromName; scene.playerVisible = source.playerVisible; scene.previewPresent = source.previewPresent;
        scene.stage = source.stage;
        scene.colors = source.colors;
        scene.settingsRevision = source.settingsRevision;
        scene.sizeWidth = source.sizeWidth; scene.sizeHeight = source.sizeHeight; scene.sizeLength = source.sizeLength; return scene;
    }

    private static Path packagePath(Path root, String id) throws IOException {
        if (!validId(id)) throw new IOException("场景 ID 无效");
        Path result = root.resolve(id + ".rma").toAbsolutePath().normalize();
        if (!result.startsWith(root.toAbsolutePath().normalize())) throw new IOException("场景包路径无效");
        return result;
    }

    private static Path localRoot(MinecraftServer server, String chartId) throws IOException {
        validateChartId(chartId);
        return cn.qingtianxiaoyu.rhythmcmaker.chart.ChartStorage.chartDirectoryPath(server, chartId).resolve("arenas");
    }
    private static Path indexPath(MinecraftServer server, String chartId) throws IOException {
        validateChartId(chartId);
        return server.getSavePath(WorldSavePath.ROOT).resolve("rhythmc maker").resolve("scene-editors").resolve(chartId + ".json").toAbsolutePath().normalize();
    }
    private static void validateChartId(String chartId) throws IOException {
        if (chartId == null || chartId.equals(".") || chartId.equals("..") || !chartId.matches("[a-zA-Z0-9._-]+")) throw new IOException("谱面编号无效");
    }
    private static IOException legacy(String kind, Path path) { return new IOException(kind + "不受支持，仅支持官方 RMA v2，文件未修改：" + path); }
    private static void writeAtomic(Path target, byte[] data) throws IOException {
        Path temp = target.resolveSibling(target.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            Files.write(temp, data);
            try { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException exception) { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path); }
    }

    public static SceneManifest.Stage normalizeMakerStage(SceneManifest.Stage stage) {
        return SceneStageCoordinates.legacyMakerDefaults().equals(stage)
                ? SceneStageCoordinates.makerDefaults() : SceneStageCoordinates.toMaker(stage);
    }

    public static int centerX(int sceneIndex) {
        return SCENE_CENTER_BASE_X + SCENE_CENTER_SPACING * (sceneIndex - 1);
    }

    public static String nextDefaultName(List<Scene> scenes) {
        var names = scenes.stream().map(scene -> scene.displayName).collect(java.util.stream.Collectors.toSet());
        int suffix = 1;
        while (names.contains("arena_" + suffix)) suffix++;
        return "arena_" + suffix;
    }

    public static final class Scene {
        public int index;
        public String name;
        public String displayName;
        public String icon;
        public int x;
        public boolean saved;
        public String sceneId;
        public int sizeWidth;
        public int sizeHeight;
        public int sizeLength;
        public transient SceneManifest manifest;
        public boolean draftRecoveryRequired;
        public String author = "";
        public String description = "";
        public List<SceneManifest.Contributor> contributors = new ArrayList<>();
        public String derivedFromName;
        public boolean playerVisible;
        public boolean previewPresent;
        public SceneManifest.Stage stage = SceneStageCoordinates.makerDefaults();
        public SceneManifest.Colors colors = SceneManifest.Colors.defaults();
        public int settingsRevision;

        public void updateMetadataFrom(Scene draft) {
            displayName = draft.displayName;
            icon = draft.icon;
            author = draft.author;
            description = draft.description;
            contributors = new ArrayList<>(draft.contributors);
        }

        public Scene() {}
        public Scene(int index) {
            this.index = index; this.sceneId = SceneManifest.newId(); this.name = sceneId;
            this.displayName = "arena_" + index;
            this.icon = "minecraft:grass_block";
            this.x = centerX(index);
        }
    }
}
