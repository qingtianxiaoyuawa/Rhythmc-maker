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
import java.util.concurrent.ConcurrentHashMap;

public final class SceneEditStorage {
    public static final int SCENE_CENTER_BASE_X = 600;
    public static final int SCENE_CENTER_Y = 65;
    public static final int SCENE_CENTER_Z = 0;
    public static final int SCENE_CENTER_SPACING = 400;
    private static final Map<Path, List<Scene>> PENDING = new ConcurrentHashMap<>();
    private static final Map<Path, Map<String, ScenePackageStorage.PackageSnapshot>> RESTORED_DRAFTS = new ConcurrentHashMap<>();

    private SceneEditStorage() {}

    public static List<Scene> list(MinecraftServer server, String chartId) throws IOException {
        Path root = localRoot(server, chartId);
        if (Files.exists(indexPath(server, chartId))) throw legacy("旧版场景索引", indexPath(server, chartId));
        List<Path> packages = new ArrayList<>();
        if (Files.isDirectory(root)) try (var entries = Files.list(root)) {
            for (Path file : entries.toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".rma") && Files.isRegularFile(file)) packages.add(file);
                else if (name.equals(".scene-runtime-cache") || name.equals("scene-drafts") || name.startsWith(".delete-")) continue;
                else throw legacy("旧版场景文件", file);
            }
        }
        packages.sort(Comparator.comparing(file -> file.getFileName().toString()));
        List<Scene> scenes = new ArrayList<>();
        for (Path file : packages) {
            var pack = ScenePackageStorage.read(file);
            if (!file.getFileName().toString().equals(pack.manifest().id() + ".rma")) throw new IOException("RMA 文件名必须与场景 ID 一致");
            var restored = RESTORED_DRAFTS.getOrDefault(root, Map.of()).get(pack.manifest().id());
            Scene scene = fromManifest(restored == null ? pack.manifest() : restored.manifest(), scenes.size() + 1);
            scene.previewPresent = pack.preview() != null;
            var draft = ScenePackageStorage.readDraftState(root.resolve("scene-drafts"), scene.sceneId);
            scene.draftRecoveryRequired = restored == null && draft != null && draft.requiresRecovery(pack.manifest().structureHash());
            scenes.add(scene);
        }
        for (Scene scene : PENDING.getOrDefault(root, List.of())) if (scenes.stream().noneMatch(saved -> saved.sceneId.equals(scene.sceneId))) scenes.add(copy(scene));
        normalize(scenes);
        return scenes;
    }

    public static List<Scene> list(MinecraftServer server) throws IOException { return list(server, "global"); }

    public static void save(MinecraftServer server, String chartId, List<Scene> scenes) throws IOException {
        Path root = localRoot(server, chartId);
        List<Scene> values = scenes.stream().filter(java.util.Objects::nonNull).map(SceneEditStorage::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        normalize(values);
        for (int i = 0; i < values.size(); i++) for (int j = i + 1; j < values.size(); j++) {
            if (values.get(i).displayName.equals(values.get(j).displayName)) throw new IOException("场景显示名称重复，无法确定唯一场景，请先重命名");
        }
        List<Scene> pending = new ArrayList<>();
        for (Scene scene : values) {
            Path file = packagePath(root, scene.sceneId);
            if (!Files.isRegularFile(file)) { pending.add(scene); continue; }
            var previous = ScenePackageStorage.read(file);
            var old = previous.manifest();
            Map<String, ScenePackageStorage.PackageSnapshot> restoredDrafts = RESTORED_DRAFTS.get(root);
            ScenePackageStorage.PackageSnapshot restored = restoredDrafts == null ? null : restoredDrafts.get(scene.sceneId);
            if (restored != null) {
                var base = restored.manifest();
                var requested = new SceneManifest("rma", 2, base.id(), base.revision(), scene.displayName, scene.icon, false, base.size(), base.anchor(), SceneStageCoordinates.toOfficial(scene.stage), updatePalette(base.colors(), scene.colors, restored.structure()), base.structureHash(), base.createdAt(), java.time.Instant.now().toString(), scene.author, scene.description, scene.contributors, base.derivedFromName(), scene.playerVisible);
                var saved = ScenePackageStorage.saveAtomic(file, requested, restored.structure(), restored.preview(), restored.license());
                deleteTree(root.resolve("scene-drafts").resolve(scene.sceneId));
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
                var requested = new SceneManifest("rma", 2, old.id(), old.revision(), scene.displayName, scene.icon, false, old.size(), old.anchor(), SceneStageCoordinates.toOfficial(scene.stage), updatePalette(old.colors(), scene.colors, previous.structure()), old.structureHash(), old.createdAt(), java.time.Instant.now().toString(), scene.author, scene.description, scene.contributors, old.derivedFromName(), scene.playerVisible);
                var saved = ScenePackageStorage.saveAtomic(file, requested, previous.structure(), previous.preview(), previous.license());
                scene.manifest = saved.manifest();
                scene.saved = true;
            }
        }
        PENDING.put(root, new ArrayList<>(pending));
    }

    public static boolean hasPackage(MinecraftServer server, String chartId, String id) throws IOException {
        return Files.isRegularFile(packagePath(localRoot(server, chartId), id));
    }

    public static Path schematicPath(MinecraftServer server, String chartId, int index) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> value.index == index).findFirst().orElseThrow(() -> new IOException("场景不存在：" + index));
        return schematicPath(server, chartId, scene.sceneId);
    }

    public static Path schematicPath(MinecraftServer server, String chartId, String id) throws IOException {
        Scene scene = list(server, chartId).stream().filter(value -> id.equals(value.sceneId)).findFirst().orElseThrow(() -> new IOException("谱面中不存在场景 ID：" + id));
        Path root = localRoot(server, chartId);
        var pack = ScenePackageStorage.read(packagePath(root, scene.sceneId));
        Path cache = root.resolve(".scene-runtime-cache").resolve(scene.sceneId + ".schem");
        Files.createDirectories(cache.getParent());
        if (!Files.isRegularFile(cache) || !ScenePackageStorage.sha256(Files.readAllBytes(cache)).equals(pack.manifest().structureHash())) writeAtomic(cache, pack.structure());
        return cache;
    }

    public static SceneManifest manifest(MinecraftServer server, String chartId, String id) throws IOException {
        return ScenePackageStorage.read(packagePath(localRoot(server, chartId), id)).manifest();
    }

    public static Path packagePath(MinecraftServer server, String chartId, String id) throws IOException {
        return packagePath(localRoot(server, chartId), id);
    }

    public static void moveSchematic(MinecraftServer server, String chartId, int from, int to) throws IOException {
        if (list(server, chartId).stream().noneMatch(scene -> scene.index == from) || list(server, chartId).stream().noneMatch(scene -> scene.index == to)) throw new IOException("场景排序目标无效");
    }

    public static void deleteSceneFiles(MinecraftServer server, String chartId, Scene scene) throws IOException {
        Path root = localRoot(server, chartId);
        Path file = packagePath(root, scene.sceneId), draft = root.resolve("scene-drafts").resolve(scene.sceneId), cache = root.resolve(".scene-runtime-cache").resolve(scene.sceneId + ".schem");
        Path backup = root.resolve(".delete-" + scene.sceneId + "-" + UUID.randomUUID());
        Files.createDirectories(backup);
        try {
            if (Files.exists(file)) Files.copy(file, backup.resolve("scene.rma"), StandardCopyOption.COPY_ATTRIBUTES);
            if (Files.exists(draft)) copyTree(draft, backup.resolve("draft"));
            try { Files.deleteIfExists(file); deleteTree(draft); Files.deleteIfExists(cache); }
            catch (IOException failure) {
                if (Files.exists(backup.resolve("scene.rma"))) Files.copy(backup.resolve("scene.rma"), file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                if (Files.exists(backup.resolve("draft"))) copyTree(backup.resolve("draft"), draft);
                throw failure;
            }
        } finally { deleteTree(backup); }
        PENDING.computeIfPresent(root, (key, list) -> list.stream().filter(value -> !scene.sceneId.equals(value.sceneId)).toList());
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
        Path file = packagePath(root, id);
        if (!Files.isRegularFile(file)) throw new IOException("场景包不存在");
        ScenePackageStorage.replacePreviewAtomic(file, preview);
    }

    public static SceneManifest importPackageAt(Path root, Path source) throws IOException {
        var imported = ScenePackageStorage.read(source);
        var manifest = imported.manifest();
        Path target = packagePath(root, manifest.id());
        if (Files.isRegularFile(target)) throw new IOException("场景 ID 已存在：" + manifest.id());
        var requested = new SceneManifest("rma", 2, manifest.id(), manifest.revision(), manifest.name(), manifest.icon(), false, manifest.size(), manifest.anchor(), manifest.stage(), manifest.colors(), manifest.structureHash(), manifest.createdAt(), manifest.updatedAt(), manifest.author(), manifest.description(), manifest.contributors(), manifest.derivedFromName(), manifest.playerVisible());
        return ScenePackageStorage.saveAtomic(target, requested, imported.structure(), imported.preview(), imported.license()).manifest();
    }

    public static SceneManifest copyPackage(MinecraftServer server, String chartId, String id) throws IOException {
        return copyPackageAt(localRoot(server, chartId), id);
    }

    public static SceneManifest copyPackageAt(Path root, String id) throws IOException {
        var pack = ScenePackageStorage.read(packagePath(root, id));
        var old = pack.manifest();
        var requested = new SceneManifest("rma", 2, SceneManifest.newId(), 1, old.name() + "-副本", old.icon(), false,
                old.size(), old.anchor(), old.stage(), old.colors(), old.structureHash(), java.time.Instant.now().toString(), java.time.Instant.now().toString(),
                old.author(), old.description(), old.contributors(), old.derivedFromName(), old.playerVisible());
        return ScenePackageStorage.saveAtomic(packagePath(root, requested.id()), requested, pack.structure(), pack.preview(), pack.license()).manifest();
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
                defaults.structure(), defaults.anchor(), scene.stage, defaults.structure().captureFrameBlocks(scene.colors)));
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
        SceneManifest.Size size = new SceneManifest.Size(
                Math.max(1, Math.min(SceneManifest.MAX_SIZE, width)),
                Math.max(1, Math.min(SceneManifest.MAX_SIZE, height)),
                Math.max(1, Math.min(SceneManifest.MAX_SIZE, length)));
        SceneStructure capture = SceneStructure.captured(size, Map.copyOf(palette), blockData.clone());
        SceneManifest.Colors colors = capture.captureFrameBlocks(settings.colors());
        SceneManifest.Anchor anchor = new SceneManifest.Anchor(
                Math.max(0, Math.min(size.width() - 1, anchorX)),
                Math.max(0, Math.min(size.height() - 1, anchorY)),
                Math.max(0, Math.min(size.length() - 1, anchorZ)));
        saveStructure(server, chartId, scene, new SceneStructure.Cropped(capture, anchor,
                settings.stage(), colors));
    }

    public static void writeDraft(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        var snapshot = ScenePackageStorage.read(packagePath(root, id));
        ScenePackageStorage.writeDraft(root.resolve("scene-drafts"), snapshot, snapshot.manifest().structureHash());
    }

    public static ScenePackageStorage.DraftState draftState(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        var state = ScenePackageStorage.readDraftState(root.resolve("scene-drafts"), id);
        if (state == null) return null;
        var formal = ScenePackageStorage.read(packagePath(root, id));
        var draft = ScenePackageStorage.readDraft(root.resolve("scene-drafts"), id);
        if (!draft.manifest().structureHash().equals(state.draftStructureHash())) throw new IOException("草稿状态与 RMA 草稿哈希不匹配");
        return new ScenePackageStorage.DraftState(formal.manifest().structureHash(), state.draftStructureHash(), state.updatedAt());
    }

    public static void restoreDraft(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        var draft = ScenePackageStorage.readDraft(root.resolve("scene-drafts"), id);
        RESTORED_DRAFTS.computeIfAbsent(root, ignored -> new ConcurrentHashMap<>()).put(id, draft);
    }

    public static void discardDraft(MinecraftServer server, String chartId, String id) throws IOException {
        Path root = localRoot(server, chartId);
        Map<String, ScenePackageStorage.PackageSnapshot> restored = RESTORED_DRAFTS.get(root);
        if (restored != null) restored.remove(id);
        deleteTree(root.resolve("scene-drafts").resolve(id));
    }

    public static void migrateLegacySceneDirectory(MinecraftServer server, String chartId, Path oldRoot) throws IOException {
        if (Files.exists(oldRoot)) throw legacy("旧版场景目录不支持迁移", oldRoot);
    }

    private static void saveStructure(MinecraftServer server, String chartId, Scene scene, SceneStructure.Cropped cropped) throws IOException {
        Path root = localRoot(server, chartId), target = packagePath(root, scene.sceneId);
        byte[] bytes = cropped.structure().write();
        String now = java.time.Instant.now().toString();
        ScenePackageStorage.PackageSnapshot previousPackage = Files.isRegularFile(target) ? ScenePackageStorage.read(target) : null;
        SceneManifest previous = previousPackage == null ? null : previousPackage.manifest();
        var requested = new SceneManifest("rma", 2, scene.sceneId, previous == null ? 1 : previous.revision(), scene.displayName, scene.icon, false,
                cropped.structure().size(), cropped.anchor(), SceneStageCoordinates.toOfficial(cropped.stage()), cropped.colors(), ScenePackageStorage.sha256(bytes), previous == null ? now : previous.createdAt(), now,
                scene.author, scene.description, scene.contributors, previous == null ? scene.derivedFromName : previous.derivedFromName(), scene.playerVisible);
        var saved = ScenePackageStorage.saveAtomic(target, requested, bytes, null,
                previousPackage == null ? null : previousPackage.license());
        scene.manifest = saved.manifest(); scene.stage = SceneStageCoordinates.toMaker(saved.manifest().stage()); scene.saved = true;
        scene.colors = saved.manifest().colors();
        Map<String, ScenePackageStorage.PackageSnapshot> restored = RESTORED_DRAFTS.get(root);
        if (restored != null) restored.remove(scene.sceneId);
        deleteTree(root.resolve("scene-drafts").resolve(scene.sceneId));
        PENDING.computeIfPresent(root, (key, list) -> list.stream().filter(value -> !scene.sceneId.equals(value.sceneId)).toList());
    }

    private static Scene fromManifest(SceneManifest manifest, int index) {
        Scene scene = new Scene(index);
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
            return SceneStructure.read(savedStructure).captureFrameBlocks(selected);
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
            if (scene.sceneId == null || !scene.sceneId.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}")) {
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
        if (id == null || !id.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}")) throw new IOException("场景 ID 无效");
        Path result = root.resolve(id + ".rma").toAbsolutePath().normalize();
        if (!result.startsWith(root.toAbsolutePath().normalize())) throw new IOException("场景包路径无效");
        return result;
    }

    private static Path localRoot(MinecraftServer server, String chartId) throws IOException {
        validateChartId(chartId);
        return server.getSavePath(WorldSavePath.ROOT).resolve("rhythmc maker").resolve(chartId).resolve("scene").toAbsolutePath().normalize();
    }
    private static Path indexPath(MinecraftServer server, String chartId) throws IOException {
        validateChartId(chartId);
        return server.getSavePath(WorldSavePath.ROOT).resolve("rhythmc maker").resolve("scene-editors").resolve(chartId + ".json").toAbsolutePath().normalize();
    }
    private static void validateChartId(String chartId) throws IOException {
        if (chartId == null || !chartId.matches("[a-zA-Z0-9._-]+")) throw new IOException("谱面编号无效");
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
    private static void copyTree(Path source, Path target) throws IOException {
        try (var paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path destination = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else { Files.createDirectories(destination.getParent()); Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES); }
            }
        }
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
