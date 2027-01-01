package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Exercises the 256-cube editing boundary in a constrained JVM, without opening a save. */
public final class SceneVolumeRegression {
    private static final SceneManifest.Size FULL = new SceneManifest.Size(256, 256, 256);
    private static final SceneManifest.Anchor CENTER = new SceneManifest.Anchor(128, 128, 128);
    private static final SceneManifest.Colors COLORS = SceneManifest.Colors.defaults();
    private static final SceneManifest.Stage STAGE = SceneManifest.Stage.defaults();

    public static void main(String[] args) throws Exception {
        long start = System.nanoTime();
        reject(() -> SceneStructure.captured(FULL, Map.of("minecraft:air", 0), new byte[100]));
        reject(() -> SceneStructure.captured(new SceneManifest.Size(1, 1, 1), Map.of("minecraft:stone", 0),
                new byte[]{-128, -128, -128, -128, 16}));
        reject(() -> SceneStructure.captured(new SceneManifest.Size(1, 1, 1), Map.of("minecraft:air", 0), new byte[]{0, 0}));
        testThumbnail();
        testPalette();
        testCropping();
        testFull(false);
        testFull(true);
        System.out.println("SceneVolumeRegression OK sparse + dense 256^3, invalid varints, frame limit, atomic recovery "
                + (System.nanoTime() - start) / 1_000_000 + "ms");
    }

    private static void testThumbnail() throws IOException {
        var size = new SceneManifest.Size(1, 1, 1);
        var block = new SceneStructure(size, List.of("minecraft:stone"), new int[]{0}).write();
        String time = Instant.now().toString(), hash = ScenePackageStorage.sha256(block);
        var manifest = new SceneManifest("rma", 2, SceneManifest.newId(), 1, "preview", null, false, size,
                new SceneManifest.Anchor(0, 0, 0), STAGE, COLORS, hash, time, time);
        var path = Files.createTempDirectory(java.nio.file.Path.of("."), "thumbnail-").resolve(manifest.id() + ".rma");
        try {
            ScenePackageStorage.saveAtomic(path, manifest, block, null, null);
            var before = ScenePackageStorage.overview(path);
            require(!before.previewPresent() && ScenePackageStorage.overview(path) == before, "listing reread unchanged package");
            var art = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var stream = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(art, "png", stream);
            byte[] png = stream.toByteArray();
            reject(() -> ScenePackageStorage.saveMissingPreview(path, png, "outdated"));
            require(ScenePackageStorage.readPreview(path) == null, "stale thumbnail written");
            ScenePackageStorage.saveMissingPreview(path, png, hash);
            byte[] accepted = Files.readAllBytes(path);
            var after = ScenePackageStorage.overview(path);
            require(after.previewPresent() && after.manifest().equals(before.manifest()), "stale listing after preview");
            require(Arrays.equals(ScenePackageStorage.readPreview(path), png), "PNG not saved");
            art.setRGB(3, 5, 0xff23def6);
            stream.reset();
            javax.imageio.ImageIO.write(art, "png", stream);
            ScenePackageStorage.saveMissingPreview(path, stream.toByteArray(), hash);
            require(Arrays.equals(accepted, Files.readAllBytes(path)), "existing thumbnail replaced");
            // All compressed entries can still be present when the final directory is missing.
            for (int tail : new int[]{1, 22, 32, 80}) {
                byte[] incomplete = Arrays.copyOf(accepted, accepted.length - tail);
                Files.write(path, incomplete);
                reject(() -> ScenePackageStorage.read(path));
                reject(() -> ScenePackageStorage.overview(path));
                reject(() -> ScenePackageStorage.saveAtomic(path, manifest, block, null, null));
                require(Arrays.equals(incomplete, Files.readAllBytes(path)), "truncated original was replaced");
            }
            var damaged = accepted.clone();
            var directory = java.nio.ByteBuffer.wrap(damaged).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            int start = directory.getInt(damaged.length - 6);
            require(directory.getInt(start) == 0x02014b50, "missing central index");
            damaged[start + 16] ^= 1;
            Files.write(path, damaged);
            reject(() -> ScenePackageStorage.read(path));
            Files.write(path, accepted);
            require(Arrays.equals(ScenePackageStorage.read(path).structure(), block), "recovery ignored repaired package");
            var edited = ScenePackageStorage.saveAtomic(path, manifest, block, png, null);
            require(ScenePackageStorage.overview(path).manifest().revision() == edited.manifest().revision(), "stale revision");
            Files.delete(path);
            reject(() -> ScenePackageStorage.saveMissingPreview(path, png, hash));
            require(!Files.exists(path), "late thumbnail recreated deleted scene");
        } finally {
            Files.deleteIfExists(path);
            Files.deleteIfExists(path.getParent());
        }
    }

    private static void testCropping() throws IOException {
        int[] grid = new int[10 * 9 * 7];
        grid[(4 * 7 + 5) * 10 + 3] = 3;
        grid[(6 * 7 + 6) * 10 + 8] = 4;
        grid[0] = 2;
        grid[1] = 1;
        var source = new SceneStructure(new SceneManifest.Size(10, 9, 7),
                List.of("minecraft:air", "minecraft:void_air", "minecraft:cave_air", "minecraft:stone",
                        COLORS.border() + "[axis=y]"), grid);
        var occupied = source.exposedBlocks(new boolean[5]);
        require(occupied.cardinality() == 2 && source.paletteIndex(occupied.nextSetBit(0)) == 3,
                "preview treated cave air as a block");
        occupied.clear();
        require(source.exposedBlocks(new boolean[5]).cardinality() == 2, "mutable preview mask leaked");
        var cropped = source.crop(new SceneManifest.Anchor(5, 5, 5), STAGE, COLORS);
        require(cropped.structure().size().equals(new SceneManifest.Size(6, 3, 2)), "bad crop");
        require(cropped.anchor().equals(new SceneManifest.Anchor(2, 1, 0)), "bad anchor");
        require(cropped.colors().frameBlocks().equals(List.of(new SceneManifest.FrameBlock(5, 2, 1))), "border lost");
        require(cropped.structure().blocks()[0] == 3 && cropped.structure().blocks()[35] == 4, "YZX order");
        require(Arrays.equals(source.blocks(), grid), "mutated source");
        var limit = new SceneStructure(new SceneManifest.Size(128, 1, 128), List.of(COLORS.border()), new int[16384]);
        require(limit.captureFrameBlocksForSave(COLORS).frameBlocks().size() == 16384, "legal limit rejected");
        var over = new SceneStructure(new SceneManifest.Size(128, 1, 129), List.of(COLORS.border()), new int[16512]);
        reject(() -> over.captureFrameBlocksForSave(COLORS));
        reject(() -> over.crop(CENTER, STAGE, COLORS));
    }

    private static void testPalette() throws IOException {
        var palette = new ArrayList<String>();
        for (int i = 0; i <= 16384; i++) palette.add("sample:state_" + i);
        int[] blocks = {0, 1, 127, 128, 255, 1024, 16383, 16384};
        var s = new SceneStructure(new SceneManifest.Size(2, 2, 2), palette, blocks);
        var bytes = s.write();
        require(Arrays.equals(SceneStructure.read(bytes).blocks(), blocks), "multi-byte palette");
        require(SceneStructure.inspect(bytes).hasContent(), "empty palette");
    }

    private static byte[] full(boolean dense) throws IOException {
        int[] blocks = new int[256 * 256 * 256];
        if (dense) Arrays.fill(blocks, 1);
        blocks[0] = 1;
        blocks[blocks.length - 1] = 2;
        var structure = new SceneStructure(FULL, List.of("minecraft:air", "minecraft:stone", COLORS.border()), blocks);
        var cropped = structure.crop(CENTER, STAGE, COLORS);
        require(cropped.structure().size().equals(FULL), "cropped legal edges");
        require(cropped.colors().frameBlocks().equals(List.of(new SceneManifest.FrameBlock(255, 255, 255))), "last block lost");
        return cropped.structure().write();
    }

    private static void testFull(boolean dense) throws IOException {
        byte[] bytes = full(dense);
        var summary = SceneStructure.inspect(bytes);
        require(summary.size().equals(FULL) && summary.hasContent(), "bad header");
        String now = Instant.now().toString();
        var original = new SceneManifest("rma", 2, SceneManifest.newId(), 1, "edge", null, false, FULL,
                CENTER, STAGE, COLORS, ScenePackageStorage.sha256(bytes), now, now);
        var path = Files.createTempDirectory(java.nio.file.Path.of("."), "volume-").resolve(original.id() + ".rma");
        try {
            ScenePackageStorage.saveAtomic(path, original, bytes, null, null);
            byte[] old = Files.readAllBytes(path);
            reject(() -> ScenePackageStorage.saveAtomic(path, original, Arrays.copyOf(bytes, bytes.length / 2), null, null));
            require(Arrays.equals(old, Files.readAllBytes(path)), "corruption overwrote the prior file");
            var restored = SceneStructure.read(ScenePackageStorage.read(path).structure());
            var shell = restored.exposedBlocks(new boolean[]{false, true, true});
            require(shell.cardinality() == (dense ? 256 * 256 * 256 - 254 * 254 * 254 : 2),
                    "incorrect preview surface");
            require(restored.exposedBlocks(new boolean[3]).cardinality() == (dense ? 256 * 256 * 256 : 2),
                    "transparent neighbours suppressed visible blocks");
            var grid = restored.blocks();
            require(grid[0] == 1 && grid[grid.length - 1] == 2 && grid[1234567] == (dense ? 1 : 0), "wrong cells");
        } finally {
            Files.deleteIfExists(path);
            Files.deleteIfExists(path.getParent());
        }
    }

    private interface Checked { void run() throws IOException; }
    private static void reject(Checked code) {
        try { code.run(); throw new AssertionError("accepted invalid scene"); }
        catch (IOException expected) { /* expected */ }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
