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

    public static SceneStructure read(byte[] bytes) throws IOException {
        NbtCompound nbt = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtSizeTracker.of(256L * 1024 * 1024));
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
        return decode(size, ordered, nbt.getByteArray("BlockData").orElseThrow(() -> new IOException("缺少 BlockData")));
    }

    private static SceneStructure decode(SceneManifest.Size size, List<String> palette, byte[] data) throws IOException {
        if (size.width() < 1 || size.height() < 1 || size.length() < 1
                || size.width() > SceneManifest.MAX_SIZE || size.height() > SceneManifest.MAX_SIZE
                || size.length() > SceneManifest.MAX_SIZE || palette.isEmpty() || palette.contains("")) {
            throw new IOException("场景结构尺寸或 Palette 无效");
        }
        int[] blocks = new int[size.width() * size.height() * size.length()];
        int cursor = 0;
        for (int index = 0; index < blocks.length; index++) {
            int value = 0, shift = 0;
            while (true) {
                if (cursor >= data.length || shift >= 35) throw new IOException("BlockData 损坏");
                int next = data[cursor++] & 255;
                value |= (next & 127) << shift;
                if ((next & 128) == 0) break;
                shift += 7;
            }
            if (value < 0 || value >= palette.size()) throw new IOException("BlockData 引用无效 Palette");
            blocks[index] = value;
        }
        if (cursor != data.length) throw new IOException("BlockData 长度不匹配");
        return new SceneStructure(size, palette, blocks);
    }

    public Cropped crop(SceneManifest.Anchor anchor, SceneManifest.Stage stage, SceneManifest.Colors colors) throws IOException {
        int minX = size.width(), minY = size.height(), minZ = size.length(), maxX = -1, maxY = -1, maxZ = -1;
        for (int index = 0; index < blocks.length; index++) {
            if (air(palette.get(blocks[index]))) continue;
            int x = index % size.width(), z = index / size.width() % size.length(), y = index / (size.width() * size.length());
            minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
        }
        if (maxX < 0) throw new IOException("空结构拒绝保存，不覆盖正式场景");
        SceneManifest.Size croppedSize = new SceneManifest.Size(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
        int[] cropped = new int[croppedSize.width() * croppedSize.height() * croppedSize.length()];
        List<SceneManifest.FrameBlock> frames = new ArrayList<>();
        for (int y = 0; y < croppedSize.height(); y++) for (int z = 0; z < croppedSize.length(); z++) for (int x = 0; x < croppedSize.width(); x++) {
            int value = blocks[(y + minY) * size.width() * size.length() + (z + minZ) * size.width() + x + minX];
            cropped[y * croppedSize.width() * croppedSize.length() + z * croppedSize.width() + x] = value;
            String block = palette.get(value).split("\\[", 2)[0];
            if (block.equals(colors.border())) frames.add(new SceneManifest.FrameBlock(x, y, z));
        }
        int anchorX = Math.max(0, Math.min(croppedSize.width() - 1, anchor.x() - minX));
        int anchorY = Math.max(0, Math.min(croppedSize.height() - 1, anchor.y() - minY));
        int anchorZ = Math.max(0, Math.min(croppedSize.length() - 1, anchor.z() - minZ));
        double dx = anchor.x() - minX - anchorX, dy = anchor.y() - minY - anchorY, dz = anchor.z() - minZ - anchorZ;
        SceneManifest.Spawn spawn = stage.spawn(); SceneManifest.Point judge = stage.judge();
        SceneManifest.Stage adjusted = new SceneManifest.Stage(new SceneManifest.Spawn(spawn.x() + dx, spawn.y() + dy, spawn.z() + dz, spawn.yaw()), new SceneManifest.Point(judge.x() + dx, judge.y() + dy, judge.z() + dz));
        return new Cropped(new SceneStructure(croppedSize, palette, cropped), new SceneManifest.Anchor(anchorX, anchorY, anchorZ), adjusted, new SceneManifest.Colors(colors.border(), colors.frames(), frames));
    }

    public SceneManifest.Colors captureFrameBlocks(SceneManifest.Colors colors) {
        boolean[] framePalette = new boolean[palette.size()];
        for (int index = 0; index < palette.size(); index++) {
            String state = palette.get(index);
            int properties = state.indexOf('[');
            framePalette[index] = colors.border().equals(properties < 0 ? state : state.substring(0, properties));
        }
        List<SceneManifest.FrameBlock> frames = new ArrayList<>();
        for (int index = 0; index < blocks.length; index++) {
            if (framePalette[blocks[index]]) {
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
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (int block : blocks) { int value = block; while ((value & ~127) != 0) { data.write((value & 127) | 128); value >>>= 7; } data.write(value); }
        nbt.putByteArray("BlockData", data.toByteArray());
        ByteArrayOutputStream output = new ByteArrayOutputStream(); NbtIo.writeCompressed(nbt, output); return output.toByteArray();
    }

    public boolean hasContent() { for (int block : blocks) if (!air(palette.get(block))) return true; return false; }
    private static boolean air(String block) { return block.equals("minecraft:air") || block.equals("minecraft:cave_air") || block.equals("minecraft:void_air"); }
}
