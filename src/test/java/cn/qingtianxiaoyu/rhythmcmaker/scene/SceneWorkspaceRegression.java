package cn.qingtianxiaoyu.rhythmcmaker.scene;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public final class SceneWorkspaceRegression {
    public static void main(String[] args) throws IOException {
        var dir = Files.createTempDirectory("maker-workspaces");
        try {
            Path root = Files.createDirectory(dir.resolve("arenas"));
            var first = new SceneEditStorage.Scene(1);
            var second = new SceneEditStorage.Scene(2);
            var early = new SceneEditStorage.Scene(1);
            early.sceneId = "arena_" + "0".repeat(26);
            var ordered = List.of(first, second);
            SceneWorkspaces.assign(root, ordered);
            require(first.x == 600 && second.x == 1000, "legacy locations");
            require(SceneWorkspaces.reserve(root, ordered) == 1400, "new slot");
            var inserted = List.of(early, first, second);
            SceneWorkspaces.assign(root, inserted);
            require(first.x == 600 && second.x == 1000 && early.x == 1400, "insert earlier TypeID");
            SceneWorkspaces.reserve(root, inserted);
            var remaining = List.of(early, second);
            SceneWorkspaces.assign(root, remaining);
            require(early.x == 1400 && second.x == 1000, "delete original");
            require(SceneWorkspaces.reserve(root, remaining) == 600, "reuse deleted slot");
            var index = dir.resolve("editor/scene-workspaces.txt");
            String data = Files.readString(index);
            Files.writeString(index, data.substring(0, data.length() - 2));
            reject(() -> SceneWorkspaces.assign(root, remaining));
            Files.writeString(index, data);
            first.x = second.x;
            reject(() -> SceneWorkspaces.reserve(root, ordered));
            require(Files.readString(index).equals(data), "invalid position replaced index");

            var file = root.resolve(first.sceneId + ".rma");
            var size = new SceneManifest.Size(1, 1, 1);
            var bytes = new SceneStructure(size, List.of("minecraft:gold_block"), new int[]{0}).write();
            String now = Instant.now().toString();
            String name = "甲".repeat(60) + "🌙结尾";
            var colors = new SceneManifest.Colors("minecraft:blue_concrete", java.util.Map.of(), List.of());
            var manifest = new SceneManifest("rma", 2, first.sceneId, 1, name, "minecraft:stone", false, size,
                    new SceneManifest.Anchor(0, 0, 0), SceneManifest.Stage.defaults(), colors,
                    ScenePackageStorage.sha256(bytes), now, now);
            var saved = ScenePackageStorage.saveAtomic(file, manifest, bytes, null, "license");
            var original = Files.readAllBytes(file);
            var copy = SceneEditStorage.prepareAddition(file, saved.manifest(), Set.of(name), Set.of(first.sceneId));
            require(copy.manifest().name().equals("甲".repeat(60) + "-副本"), "split surrogate");
            require(!copy.manifest().id().equals(first.sceneId) && copy.license().equals("license")
                    && copy.manifest().colors().equals(colors) && Arrays.equals(copy.structure(), bytes), "lost data");
            var next = SceneEditStorage.prepareAddition(file, saved.manifest(), Set.of(copy.manifest().name()), Set.of());
            require(next.manifest().name().equals("甲".repeat(60) + "-副本2"), "duplicate name");
            var imported = SceneEditStorage.prepareAddition(file, null, Set.of(name), Set.of());
            require(imported.manifest().id().equals(first.sceneId) && !imported.manifest().name().equals(name), "identity");
            reject(() -> SceneEditStorage.prepareAddition(file, null, Set.of(), Set.of(first.sceneId)));
            reject(() -> ScenePackageStorage.installNew(file, imported));
            require(Arrays.equals(original, Files.readAllBytes(file)), "existing package changed");
            System.out.println("Scene workspace regression passed");
        } finally {
            try (var paths = Files.walk(dir)) {
                for (Path file : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }

    @FunctionalInterface private interface Operation { void run() throws IOException; }
    private static void reject(Operation op) throws IOException {
        try { op.run(); } catch (IOException expected) { return; }
        throw new AssertionError("invalid operation accepted");
    }
    private static void require(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
