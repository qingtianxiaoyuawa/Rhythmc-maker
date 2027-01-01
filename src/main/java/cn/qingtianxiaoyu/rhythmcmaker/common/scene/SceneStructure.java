package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record SceneStructure(SceneManifest.Size size, List<String> palette, int[] blocks) {
    public SceneStructure {
        if (size == null || palette == null || blocks == null) throw new IllegalArgumentException("结构数据不能为空");
        if (size.width() < 1 || size.height() < 1 || size.length() < 1
                || size.width() > SceneManifest.MAX_SIZE || size.height() > SceneManifest.MAX_SIZE
                || size.length() > SceneManifest.MAX_SIZE) throw new IllegalArgumentException("结构尺寸无效");
        if ((long) size.width() * size.height() * size.length() != blocks.length || palette.isEmpty()) throw new IllegalArgumentException("结构方块数据长度无效");
        palette = List.copyOf(palette);
        blocks = blocks.clone();
        for (int block : blocks) if (block < 0 || block >= palette.size()) throw new IllegalArgumentException("结构方块索引越界");
    }
    @Override public int[] blocks() { return blocks.clone(); }
    public record Cropped(SceneStructure structure, SceneManifest.Anchor anchor, SceneManifest.Stage stage, SceneManifest.Colors colors) {}

    public static SceneStructure captured(Map<String, Integer> palette, byte[] data) throws IOException {
        return captured(new SceneManifest.Size(128, 128, 128), palette, data);
    }

    public static SceneStructure captured(SceneManifest.Size size, Map<String, Integer> palette, byte[] data) throws IOException {
        List<String> ordered = new ArrayList<>(java.util.Collections.nCopies(palette.size(), ""));
        for (var entry : palette.entrySet()) {
            if (entry.getValue() < 0 || entry.getValue() >= ordered.size()) throw new IOException("Palette 索引无效");
            ordered.set(entry.getValue(), entry.getKey());
        }
        return decode(size, ordered, data);
    }

    private record Encoded(SceneManifest.Size size, List<String> palette, byte[] data) {}
    record Inspection(SceneManifest.Size size, boolean hasContent) {}

    public static SceneStructure read(byte[] bytes) throws IOException {
        Encoded input = parse(bytes);
        return decode(input.size, input.palette, input.data);
    }

    // Verifying a package still checks every varint and palette entry, but never materializes
    // two 64 MiB int arrays just to obtain its bounds and whether it contains a solid block.
    static Inspection inspect(byte[] bytes) throws IOException {
        Encoded input = parse(bytes);
        int count = checkedVolume(input.size, input.palette, input.data);
        return new Inspection(input.size, unpack(input.palette, input.data, count, null));
    }

    private static Encoded parse(byte[] bytes) throws IOException {
        NbtCompound nbt;
        try {
            nbt = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtSizeTracker.of(256L * 1024 * 1024));
        } catch (RuntimeException invalidNbt) {
            // Minecraft wraps e.g. incomplete compound payloads in CrashException.
            throw new IOException("structure.schem 数据损坏或超过大小限制", invalidNbt);
        }
        if (nbt.getInt("Version", -1) != 2) throw new IOException("structure.schem 必须是 Sponge Schematic v2");
        SceneManifest.Size size = new SceneManifest.Size(nbt.getShort("Width", (short) 0), nbt.getShort("Height", (short) 0), nbt.getShort("Length", (short) 0));
        NbtCompound tag = nbt.getCompoundOrEmpty("Palette");
        Map<String, Integer> values = new java.util.LinkedHashMap<>();
        for (String key : tag.getKeys()) values.put(key, tag.getInt(key, -1));
        List<String> ordered = new ArrayList<>(java.util.Collections.nCopies(values.size(), ""));
        for (var entry : values.entrySet()) {
            if (entry.getValue() < 0 || entry.getValue() >= ordered.size() || !ordered.get(entry.getValue()).isEmpty()) throw new IOException("Palette 索引重复或越界");
            ordered.set(entry.getValue(), entry.getKey());
        }
        return new Encoded(size, ordered, nbt.getByteArray("BlockData").orElseThrow(() -> new IOException("缺少 BlockData")));
    }

    private static SceneStructure decode(SceneManifest.Size size, List<String> palette, byte[] data) throws IOException {
        int[] blocks = new int[checkedVolume(size, palette, data)];
        unpack(palette, data, blocks.length, blocks);
        return new SceneStructure(size, palette, blocks);
    }

    private static int checkedVolume(SceneManifest.Size size, List<String> palette, byte[] data) throws IOException {
        if (size.width() < 1 || size.height() < 1 || size.length() < 1
                || size.width() > SceneManifest.MAX_SIZE || size.height() > SceneManifest.MAX_SIZE
                || size.length() > SceneManifest.MAX_SIZE || palette.isEmpty() || palette.contains("")) {
            throw new IOException("场景结构尺寸或 Palette 无效");
        }
        int count = size.width() * size.height() * size.length();
        if (data.length < count || data.length > count * 5) throw new IOException("BlockData 长度不匹配");
        return count;
    }

    private static boolean unpack(List<String> palette, byte[] data, int count, int[] output) throws IOException {
        int cursor = 0;
        boolean solid = false;
        boolean[] empty = airPalette(palette);
        for (int index = 0; index < count; index++) {
            int value = 0, shift = 0;
            while (true) {
                if (cursor >= data.length || shift >= 35) throw new IOException("BlockData 损坏");
                int next = data[cursor++] & 255;
                if (shift == 28 && next > 7) throw new IOException("BlockData 索引溢出");
                value |= (next & 127) << shift;
                if ((next & 128) == 0) break;
                shift += 7;
            }
            if (value < 0 || value >= palette.size()) throw new IOException("BlockData 引用无效 Palette");
            if (output != null) output[index] = value;
            solid |= !empty[value];
        }
        if (cursor != data.length) throw new IOException("BlockData 长度不匹配");
        return solid;
    }

    public Cropped crop(SceneManifest.Anchor anchor, SceneManifest.Stage stage, SceneManifest.Colors colors) throws IOException {
        int minX = size.width(), minY = size.height(), minZ = size.length(), maxX = -1, maxY = -1, maxZ = -1;
        boolean[] empty = airPalette(palette);
        for (int index = 0; index < blocks.length; index++) {
            if (empty[blocks[index]]) continue;
            int x = index % size.width(), z = index / size.width() % size.length(), y = index / (size.width() * size.length());
            minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
        }
        if (maxX < 0) throw new IOException("空结构拒绝保存，不覆盖正式场景");
        SceneManifest.Size croppedSize = new SceneManifest.Size(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
        SceneStructure result = this;
        if (!size.equals(croppedSize)) {
            int[] cropped = new int[croppedSize.width() * croppedSize.height() * croppedSize.length()];
            int dest = 0;
            for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
                int offset = (y * size.length() + z) * size.width() + minX;
                System.arraycopy(blocks, offset, cropped, dest, croppedSize.width());
                dest += croppedSize.width();
            }
            result = new SceneStructure(croppedSize, palette, cropped);
        }
        int anchorX = Math.max(0, Math.min(croppedSize.width() - 1, anchor.x() - minX));
        int anchorY = Math.max(0, Math.min(croppedSize.height() - 1, anchor.y() - minY));
        int anchorZ = Math.max(0, Math.min(croppedSize.length() - 1, anchor.z() - minZ));
        double dx = anchor.x() - minX - anchorX, dy = anchor.y() - minY - anchorY, dz = anchor.z() - minZ - anchorZ;
        SceneManifest.Spawn spawn = stage.spawn(); SceneManifest.Point judge = stage.judge();
        SceneManifest.Stage adjusted = new SceneManifest.Stage(new SceneManifest.Spawn(spawn.x() + dx, spawn.y() + dy, spawn.z() + dz, spawn.yaw()), new SceneManifest.Point(judge.x() + dx, judge.y() + dy, judge.z() + dz));
        return new Cropped(result, new SceneManifest.Anchor(anchorX, anchorY, anchorZ), adjusted,
                result.captureFrameBlocksForSave(colors));
    }

    public SceneManifest.Colors captureFrameBlocksForSave(SceneManifest.Colors colors) throws IOException {
        SceneManifest.Colors captured = captureFrames(colors, SceneManifest.MAX_FRAME_BLOCKS);
        if (captured == null) throw new IOException("判定框坐标超过 " + SceneManifest.MAX_FRAME_BLOCKS + " 个，请更换判定框材质");
        return captured;
    }

    public SceneManifest.Colors captureFrameBlocks(SceneManifest.Colors colors) {
        return captureFrames(colors, Integer.MAX_VALUE);
    }

    private SceneManifest.Colors captureFrames(SceneManifest.Colors colors, int limit) {
        boolean[] framePalette = new boolean[palette.size()];
        for (int index = 0; index < palette.size(); index++) {
            String state = palette.get(index);
            int properties = state.indexOf('[');
            framePalette[index] = colors.border().equals(properties < 0 ? state : state.substring(0, properties));
        }
        List<SceneManifest.FrameBlock> frames = new ArrayList<>();
        for (int index = 0; index < blocks.length; index++) {
            if (framePalette[blocks[index]]) {
                if (frames.size() >= limit) return null;
                frames.add(new SceneManifest.FrameBlock(index % size.width(), index / (size.width() * size.length()),
                        index / size.width() % size.length()));
            }
        }
        return new SceneManifest.Colors(colors.border(), colors.frames(), frames);
    }

    public byte[] write() throws IOException {
        NbtCompound nbt = new NbtCompound();
        nbt.putInt("Version", 2); nbt.putInt("DataVersion", 0);
        nbt.putShort("Width", (short) size.width()); nbt.putShort("Height", (short) size.height()); nbt.putShort("Length", (short) size.length());
        nbt.putIntArray("Offset", new int[]{0, 0, 0});
        NbtCompound paletteTag = new NbtCompound();
        for (int index = 0; index < palette.size(); index++) paletteTag.putInt(palette.get(index), index);
        nbt.put("Palette", paletteTag); nbt.putInt("PaletteMax", palette.size());
        int length = blocks.length;
        if (palette.size() > 128) for (int block : blocks) {
            for (int value = block >>> 7; value != 0; value >>>= 7) length++;
        }
        byte[] data = new byte[length];
        int cursor = 0;
        for (int block : blocks) {
            while ((block & ~127) != 0) {
                data[cursor++] = (byte) (block | 128);
                block >>>= 7;
            }
            data[cursor++] = (byte) block;
        }
        nbt.putByteArray("BlockData", data);
        ByteArrayOutputStream output = new ByteArrayOutputStream(); NbtIo.writeCompressed(nbt, output); return output.toByteArray();
    }

    private static boolean[] airPalette(List<String> palette) {
        boolean[] empty = new boolean[palette.size()];
        for (int index = 0; index < empty.length; index++) empty[index] = air(palette.get(index));
        return empty;
    }
    /** Read-only access for incremental mesh rendering. Index order is Y, Z, X. */
    public int paletteIndex(int index) { return blocks[index]; }

    /** Only the client resolves model opacity. The volume walk uses immutable palette data on a worker. */
    public java.util.BitSet exposedBlocks(boolean[] opaque) {
        if (opaque.length != palette.size()) throw new IllegalArgumentException("方块遮挡表大小无效");
        var result = new java.util.BitSet(blocks.length);
        boolean[] empty = airPalette(palette);
        int w = size.width(), d = size.length(), h = size.height(), layer = w * d;
        int i = 0;
        for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) {
            boolean interior = y > 0 && y + 1 < h && z > 0 && z + 1 < d;
            for (int x = 0; x < w; x++, i++) {
                if (empty[blocks[i]]) continue;
                if (interior && x > 0 && x + 1 < w
                        && opaque[blocks[i-1]] && opaque[blocks[i+1]]
                        && opaque[blocks[i-layer]] && opaque[blocks[i+layer]]
                        && opaque[blocks[i-w]] && opaque[blocks[i+w]]) continue;
                result.set(i);
            }
        }
        return result;
    }

    public boolean hasContent() {
        boolean[] empty = airPalette(palette);
        for (int block : blocks) if (!empty[block]) return true;
        return false;
    }
    private static boolean air(String block) { return block.equals("minecraft:air") || block.equals("minecraft:cave_air") || block.equals("minecraft:void_air"); }
}
