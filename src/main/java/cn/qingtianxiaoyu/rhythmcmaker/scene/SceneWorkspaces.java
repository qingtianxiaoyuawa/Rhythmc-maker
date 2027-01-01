package cn.qingtianxiaoyu.rhythmcmaker.scene;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/**
 * Local world geometry is independent of the sorted scene menu. A scene imported with
 * an older TypeID must never displace another builder's area. Not part of an RMA, RMCD
 * or backup: a restored project gets a fresh dimension and uses the normal slot order.
 */
final class SceneWorkspaces {
    private static final String HEADER = "maker-scenes-v1 ";
    private static final int LIMIT = (29_999_984 - 128 - SceneEditStorage.SCENE_CENTER_BASE_X)
            / SceneEditStorage.SCENE_CENTER_SPACING + 1;

    private SceneWorkspaces() {}

    private static Path file(Path root) {
        return root.resolveSibling("editor").resolve("scene-workspaces.txt");
    }

    static void assign(Path root, List<SceneEditStorage.Scene> scenes) throws IOException {
        if (scenes.size() > LIMIT) throw new IOException("场景搭建位置超出世界边界");
        Path file = file(root);
        if (Files.notExists(file)) return; // The pre-index layout was ordered by TypeID.
        Map<String, Integer> assigned = read(file);
        BitSet used = new BitSet();
        for (var scene : scenes) {
            Integer slot = assigned.get(scene.sceneId);
            if (slot != null) used.set(slot);
        }
        int next = 1;
        for (var scene : scenes) {
            Integer slot = assigned.get(scene.sceneId);
            if (slot == null) {
                slot = used.nextClearBit(next);
                used.set(slot);
                next = slot + 1;
            }
            scene.x = SceneEditStorage.centerX(slot);
        }
    }

    /** Freeze current locations before changing membership. Unpublished packages
     * have no entry. An interrupted delete therefore cannot renumber survivors. */
    static int reserve(Path root, List<SceneEditStorage.Scene> scenes) throws IOException {
        StringBuilder content = new StringBuilder();
        BitSet used = new BitSet();
        for (var scene : scenes) {
            int slot = 1 + (scene.x - SceneEditStorage.SCENE_CENTER_BASE_X) / SceneEditStorage.SCENE_CENTER_SPACING;
            if (slot < 1 || slot > LIMIT || SceneEditStorage.centerX(slot) != scene.x || used.get(slot)
                    || !SceneEditStorage.validId(scene.sceneId)) throw damaged();
            used.set(slot);
            content.append(slot).append(' ').append(scene.sceneId).append('\n');
        }
        var file = file(root);
        if (!scenes.isEmpty() || Files.exists(file)) {
            String body = content.toString();
            String data = HEADER + checksum(body) + "\n" + body;
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp-" + UUID.randomUUID());
            try {
                Files.writeString(temp, data);
                Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        int next = used.nextClearBit(1);
        return next > LIMIT ? -1 : SceneEditStorage.centerX(next);
    }

    private static Map<String, Integer> read(Path file) throws IOException {
        if (Files.size(file) > LIMIT * 40L + 128) throw damaged();
        String data = Files.readString(file);
        int newline = data.indexOf('\n');
        if (newline < 0) throw damaged();
        String body = data.substring(newline + 1);
        if (!data.substring(0, newline).equals(HEADER + checksum(body))) throw damaged();
        var slots = new HashMap<String, Integer>();
        var used = new BitSet();
        for (String row : body.lines().toList()) {
            int split = row.indexOf(' ');
            if (split < 1) throw damaged();
            String id = row.substring(split + 1);
            int slot;
            try { slot = Integer.parseInt(row, 0, split, 10); }
            catch (NumberFormatException invalid) { throw damaged(); }
            if (slot < 1 || slot > LIMIT || used.get(slot) || !SceneEditStorage.validId(id)
                    || slots.put(id, slot) != null) throw damaged();
            used.set(slot);
        }
        return slots;
    }

    private static String checksum(String body) throws IOException {
        return ScenePackageStorage.sha256(body.getBytes(StandardCharsets.US_ASCII));
    }

    private static IOException damaged() {
        return new IOException("场景搭建位置记录损坏，已保留场景文件与原有搭建");
    }
}
