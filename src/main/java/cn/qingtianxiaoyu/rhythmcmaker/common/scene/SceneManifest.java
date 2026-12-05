package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record SceneManifest(String format, int version, String id, int revision, String name,
                            String icon, boolean initial, Size size, Anchor anchor, Stage stage, Colors colors,
                            String structureHash, String createdAt, String updatedAt, String author,
                            String description, List<Contributor> contributors, String derivedFromName,
                            boolean playerVisible) {
    public static final int MAX_SIZE = 256;
    public static final List<String> COLOR_NAMES = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    public record Contributor(String accountId, String displayName, String role) {}

    public SceneManifest(String format, int version, String id, int revision, String name,
                         String icon, boolean initial, Size size, Anchor anchor, Stage stage, Colors colors,
                         String structureHash, String createdAt, String updatedAt) {
        this(format, version, id, revision, name, icon, initial, size, anchor, stage, colors,
                structureHash, createdAt, updatedAt, "", "", List.of(), null, false);
    }

    public SceneManifest {
        author = author == null ? "" : author;
        description = description == null ? "" : description;
        contributors = contributors == null ? List.of() : List.copyOf(contributors);
    }

    public record Size(int width, int height, int length) {}
    public record Anchor(int x, int y, int z) {}
    public record Point(double x, double y, double z) {}
    public record Spawn(double x, double y, double z, double yaw) {}
    public record Stage(Spawn spawn, Point judge) {
        public Stage {
            spawn = spawn == null ? new Spawn(0, 0, 0, 180)
                    : new Spawn(Math.rint(spawn.x()), Math.rint(spawn.y()), Math.rint(spawn.z()), 180);
            judge = judge == null ? new Point(0, 0, -1.5)
                    : new Point(spawn.x(), spawn.y(), Math.round(judge.z() * 2.0) / 2.0);
        }
        public static Stage defaults() { return new Stage(new Spawn(0, 0, 0, 180), new Point(0, 0, -1.5)); }
        public double judgeDistance() { return spawn.z() - judge.z(); }
        public Stage withSpawnWorld(double worldX, double worldY, double worldZ, double centerX, double centerY, double centerZ) {
            double x = Math.floor(worldX) + 0.5 - centerX;
            double y = Math.rint(worldY) - centerY;
            double z = Math.floor(worldZ) + 0.5 - centerZ;
            double distance = Math.max(0.5, Math.min(64.0, judgeDistance()));
            return new Stage(new Spawn(x, y, z, 180), new Point(x, y, z - distance));
        }
        public Stage withJudgeDistance(double distance) {
            double normalized = Math.max(0.5, Math.min(64.0, Math.round(distance * 2.0) / 2.0));
            return new Stage(spawn, new Point(spawn.x(), spawn.y(), spawn.z() - normalized));
        }
        public static Stage snapped(Spawn spawn, Point judge) {
            return new Stage(new Spawn(Math.floor(spawn.x()) + .5, Math.rint(spawn.y()), Math.floor(spawn.z()) + .5, spawn.yaw()),
                    new Point(Math.round(judge.x() * 2) / 2.0, Math.round(judge.y() * 2) / 2.0, Math.round(judge.z() * 2) / 2.0));
        }
    }
    public record FrameBlock(int x, int y, int z) {}
    public record Colors(String border, Map<String, String> frames, List<FrameBlock> frameBlocks) {
        public Colors { frames = Map.copyOf(frames); frameBlocks = List.copyOf(frameBlocks); }
        public String resolve(String name) { return frames.containsKey(name) ? frames.get(name) : border; }
        public static Colors defaults() {
            Map<String, String> frames = new LinkedHashMap<>();
            for (String color : COLOR_NAMES) frames.put(color, "minecraft:" + color + "_concrete");
            return new Colors("minecraft:cyan_concrete", frames, List.of());
        }
    }

    public static String newId() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        long millis = System.currentTimeMillis();
        for (int index = 5; index >= 0; index--) { bytes[index] = (byte) millis; millis >>>= 8; }
        bytes[6] = (byte) ((bytes[6] & 15) | 112);
        bytes[8] = (byte) ((bytes[8] & 63) | 128);
        String alphabet = "0123456789abcdefghjkmnpqrstvwxyz";
        java.math.BigInteger value = new java.math.BigInteger(1, bytes);
        StringBuilder encoded = new StringBuilder();
        for (int index = 0; index < 26; index++) { encoded.append(alphabet.charAt(value.and(java.math.BigInteger.valueOf(31)).intValue())); value = value.shiftRight(5); }
        return "arena_" + encoded.reverse();
    }

    public static SceneManifest resolveUniqueName(java.util.Collection<SceneManifest> scenes, String name) throws IOException {
        SceneManifest match = null;
        for (SceneManifest scene : scenes) {
            if (!java.util.Objects.equals(scene.name(), name)) continue;
            if (match != null) throw new IOException("场景显示名称重复，引用存在歧义：" + name);
            match = scene;
        }
        return match;
    }

    public void validate() throws IOException {
        if (!"rma".equals(format) || version != 2) throw new IOException("仅支持官方 RMA v2 场景包，拒绝旧格式");
        if (id == null || !id.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}")) throw new IOException("场景 ID 必须为 arena_<26 位 TypeID>");
        if (revision < 1 || name == null || name.isBlank() || name.length() > 64) throw new IOException("场景名称或修订号无效");
        if (author.length() > 64 || description.length() > 2048) throw new IOException("场景作者或描述超出长度限制");
        if (contributors.size() > 32) throw new IOException("共创者数量超出限制");
        for (Contributor contributor : contributors) {
            if (contributor == null || contributor.accountId() == null || !contributor.accountId().matches("[0-9]{1,20}")
                    || contributor.displayName() == null || contributor.displayName().length() > 64) {
                throw new IOException("共创者信息无效");
            }
            List<String> roles = contributor.role() == null ? List.of()
                    : java.util.Arrays.stream(contributor.role().split(",")).filter(role -> !role.isBlank()).toList();
            if (roles.isEmpty() || roles.size() != new java.util.HashSet<>(roles).size()
                    || !List.of("build", "design", "detail", "other").containsAll(roles)) {
                throw new IOException("共创者身份无效");
            }
        }
        if (size == null || size.width < 1 || size.height < 1 || size.length < 1
                || size.width > MAX_SIZE || size.height > MAX_SIZE || size.length > MAX_SIZE) {
            throw new IOException("场景尺寸无效");
        }
        if (anchor == null || anchor.x < 0 || anchor.x >= size.width || anchor.y < 0 || anchor.y >= size.height || anchor.z < 0 || anchor.z >= size.length) throw new IOException("场景锚点必须位于结构内");
        if (stage == null || stage.spawn == null || stage.judge == null) throw new IOException("缺少 stage.spawn/judge");
        double[] coordinates = {stage.spawn.x, stage.spawn.y, stage.spawn.z, stage.spawn.yaw, stage.judge.x, stage.judge.y, stage.judge.z};
        for (double coordinate : coordinates) if (!Double.isFinite(coordinate)) throw new IOException("stage 坐标不是有限数值");
        if (colors == null || !blockId(colors.border) || colors.frames == null || colors.frames.size() != COLOR_NAMES.size() || !colors.frames.keySet().containsAll(COLOR_NAMES) || colors.frameBlocks == null) throw new IOException("判定框颜色字段无效");
        for (String block : colors.frames.values()) if (!blockId(block)) throw new IOException("判定框方块 ID 无效");
        for (FrameBlock block : colors.frameBlocks) if (block.x < 0 || block.x >= size.width || block.y < 0 || block.y >= size.height || block.z < 0 || block.z >= size.length) throw new IOException("frameBlocks 超出结构范围");
        if (structureHash == null || !structureHash.matches("[0-9a-f]{64}")) throw new IOException("结构 hash 无效");
        try { Instant.parse(createdAt); Instant.parse(updatedAt); } catch (RuntimeException exception) { throw new IOException("场景时间必须为 ISO-8601 UTC", exception); }
    }

    private static boolean blockId(String value) { return value != null && value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"); }
}
