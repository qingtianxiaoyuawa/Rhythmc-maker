package cn.qingtianxiaoyu.rhythmcmaker;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Scans one scene's cuboid on the server thread. The X/Y endpoints of a scene
 * can cut straight through a chunk section. A neighbouring block in that same
 * section must never be erased, included in the crop, or counted as progress.
 */
final class SceneArea {
    private static final int MAX_COLUMNS_PER_TICK = 16;
    private static final int MAX_SCANNED_PER_TICK = 262_144;
    private static final int MAX_CLEARED_PER_TICK = 16_384;
    private static final long TICK_BUDGET_NANOS = 6_000_000L;
    private final int x0, y0, z0, x1, y1, z1;
    private final int chunkX, chunkY, chunkZ, columnsX, columnsZ, layers;
    private final ChunkSection[] source;
    private final BlockPos.Mutable position = new BlockPos.Mutable();
    private int column, layer, offset, requested, waiting;
    private volatile int completed;
    private int minX, minY, minZ, maxX, maxY, maxZ;

    SceneArea(int centerX, int centerY, int width, int height, int length, boolean capture) {
        x0 = centerX - width / 2;
        y0 = centerY - height / 2;
        z0 = -length / 2;
        x1 = x0 + width;
        y1 = y0 + height;
        z1 = z0 + length;
        chunkX = x0 >> 4;
        chunkY = y0 >> 4;
        chunkZ = z0 >> 4;
        columnsX = ((x1 - 1) >> 4) - chunkX + 1;
        columnsZ = ((z1 - 1) >> 4) - chunkZ + 1;
        layers = ((y1 - 1) >> 4) - chunkY + 1;
        source = capture ? new ChunkSection[columnsX * columnsZ * layers] : null;
        minX = x1;
        minY = y1;
        minZ = z1;
        maxX = x0 - 1;
        maxY = y0 - 1;
        maxZ = z0 - 1;
    }

    int completed() { return completed; }
    int volume() { return (x1 - x0) * (y1 - y0) * (z1 - z0); }
    boolean hasBlocks() { return maxX >= minX; }
    int minX() { return minX; }
    int minY() { return minY; }
    int minZ() { return minZ; }
    int width() { return maxX - minX + 1; }
    int height() { return maxY - minY + 1; }
    int length() { return maxZ - minZ + 1; }

    void include(double px, double py, double pz) {
        int x = (int) Math.floor(px), y = (int) Math.floor(py), z = (int) Math.floor(pz);
        if (x >= x0 && x < x1 && y >= y0 && y < y1 && z >= z0 && z < z1) extend(x, y, z);
    }

    private void extend(int x, int y, int z) {
        minX = Math.min(minX, x); maxX = Math.max(maxX, x);
        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
    }

    boolean step(ServerWorld world, boolean drain) {
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        int scanned = 0, cleared = 0, loaded = 0;
        var manager = world.getChunkManager();
        if (!drain) {
            // The shared preview ticket expires automatically. Request a small window ahead
            // so generation can use the vanilla worker pool instead of blocking once per column.
            int end = Math.min(columnsX * columnsZ, column + 48);
            while (requested < end) {
                int x = chunkX + requested % columnsX, z = chunkZ + requested / columnsX;
                if (manager.getWorldChunk(x, z) == null)
                    RhythmcMaker.preloadSceneColumn(world, new ChunkPos(x, z));
                requested++;
            }
        }
        while (column < columnsX * columnsZ) {
            int cx = chunkX + column % columnsX, cz = chunkZ + column / columnsX;
            WorldChunk chunk = manager.getWorldChunk(cx, cz);
            if (chunk == null) {
                if (!drain && ++waiting <= 8) return false;
                chunk = world.getChunk(cx, cz);
            }
            waiting = 0;
            loaded++;
            int left = Math.max(x0, cx << 4), right = Math.min(x1, (cx + 1) << 4);
            int near = Math.max(z0, cz << 4), far = Math.min(z1, (cz + 1) << 4);
            int width = right - left, plane = width * (far - near);
            while (layer < layers) {
                int cy = chunkY + layer;
                int bottom = Math.max(y0, cy << 4), top = Math.min(y1, (cy + 1) << 4);
                int cells = plane * (top - bottom);
                int index = chunk.sectionCoordToIndex(cy);
                var sections = chunk.getSectionArray();
                ChunkSection section = index < 0 || index >= sections.length ? null : sections[index];
                if (section == null || section.isEmpty()) {
                    completed += cells - offset;
                } else {
                    if (source != null) source[column * layers + layer] = section;
                    // Stop at row boundaries to avoid re-reading the last row on the next tick.
                    while (offset < cells) {
                        int y = bottom + offset / plane, z = near + (offset % plane) / width;
                        for (int x = left; x < right; x++) {
                            var state = section.getBlockState(x & 15, y & 15, z & 15);
                            if (state.isAir()) continue;
                            if (source != null) extend(x, y, z);
                            else {
                                world.setBlockState(position.set(x, y, z), Blocks.AIR.getDefaultState(), 2);
                                cleared++;
                            }
                        }
                        offset += width;
                        completed += width;
                        scanned += width;
                        if (!drain && (cleared >= MAX_CLEARED_PER_TICK || scanned >= MAX_SCANNED_PER_TICK
                                || (scanned & 255) < width && System.nanoTime() >= deadline)) return false;
                    }
                }
                offset = 0;
                layer++;
            }
            layer = 0;
            column++;
            if (!drain && column < columnsX * columnsZ &&
                    (loaded >= MAX_COLUMNS_PER_TICK || System.nanoTime() >= deadline)) return false;
        }
        return true;
    }

    /** Valid only during the frozen capture phase on the server thread. */
    BlockState state(int x, int y, int z) {
        int column = ((z >> 4) - chunkZ) * columnsX + ((x >> 4) - chunkX);
        var section = source[column * layers + (y >> 4) - chunkY];
        return section == null ? Blocks.AIR.getDefaultState() : section.getBlockState(x & 15, y & 15, z & 15);
    }
}
