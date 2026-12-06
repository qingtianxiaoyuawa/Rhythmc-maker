package cn.qingtianxiaoyu.rhythmcmaker;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartStorage;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTimePolicy;
import net.casual.arcade.dimensions.ArcadeDimensions;
import net.casual.arcade.dimensions.level.CustomLevel;
import net.casual.arcade.dimensions.level.LevelPersistence;
import net.casual.arcade.dimensions.level.builder.CustomLevelBuilder;
import net.casual.arcade.dimensions.utils.impl.VoidChunkGenerator;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import net.minecraft.world.rule.GameRules;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

public final class ChartDimensionManager {
    private static final String CHART_PREFIX = "chart_";

    private ChartDimensionManager() {
    }

    public static RegistryKey<World> key(ChartManifest chart) throws IOException {
        if (chart == null || chart.id == null || chart.id.isBlank()) {
            throw new IOException("谱面没有有效编号");
        }
        String expectedDimensionId = stableDimensionId(chart.id);
        if (!expectedDimensionId.equals(chart.dimensionId)) chart.dimensionId = expectedDimensionId;
        return RegistryKey.of(RegistryKeys.WORLD, Identifier.of(RhythmcMaker.MOD_ID, chart.dimensionId));
    }

    public static RegistryKey<World> key(String chartId) throws IOException {
        if (chartId == null || chartId.isBlank()) throw new IOException("谱面没有有效编号");
        return RegistryKey.of(RegistryKeys.WORLD, Identifier.of(RhythmcMaker.MOD_ID, stableDimensionId(chartId)));
    }

    public static boolean isChartWorld(RegistryKey<World> key) {
        if (key == null || !RhythmcMaker.MOD_ID.equals(key.getValue().getNamespace())) return false;
        String path = key.getValue().getPath();
        return path.startsWith(CHART_PREFIX) && !path.startsWith("chart_slot_");
    }

    /** Some clients see the spoofed charter dimension; its name alone never identifies a chart. */
    public static boolean matchesEditorView(RegistryKey<World> key, String expected, String confirmed) {
        if (isChartWorld(key)) return expected == null || key.getValue().getPath().equals(stableDimensionId(expected));
        return RhythmcMaker.CHARTER_DIMENSION.equals(key) && confirmed != null && (expected == null || expected.equals(confirmed));
    }

    public static ServerWorld getOrCreate(MinecraftServer server, ChartManifest chart) throws IOException {
        RegistryKey<World> dimensionKey = key(chart);
        ServerWorld existing = server.getWorld(dimensionKey);
        if (existing != null) {
            configureTime(existing, server);
            return existing;
        }

        CustomLevel loaded = ArcadeDimensions.load(server, dimensionKey);
        if (loaded != null) {
            configureTime(loaded, server);
            return loaded;
        }

        CustomLevel created = ArcadeDimensions.add(server, new CustomLevelBuilder()
                .dimensionKey(dimensionKey)
                .spoofedDimensionKey(RhythmcMaker.CHARTER_DIMENSION)
                .dimensionType(server.getOverworld().getDimensionEntry())
                .chunkGenerator(new VoidChunkGenerator(server))
                .seed(0L)
                .tickTime(ChartTimePolicy.advancesNaturally(true))
                .generateStructures(false)
                .persistence(LevelPersistence.Persistent));
        if (created == null) throw new IOException("无法创建谱面动态维度：" + dimensionKey.getValue());
        configureTime(created, server);
        return created;
    }

    private static void configureTime(ServerWorld world, MinecraftServer server) {
        boolean advance = ChartTimePolicy.advancesNaturally(true);
        if (world.getGameRules().getValue(GameRules.ADVANCE_TIME) != advance) {
            world.getGameRules().setValue(GameRules.ADVANCE_TIME, advance, server);
        }
    }

    public static void preloadCharts(MinecraftServer server) {
        RhythmcMaker.LOGGER.debug("Skipped eager Rhythmc chart dimension creation; dimensions are created on demand");
    }

    public static String stableDimensionId(String chartId) {
        String normalized = chartId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
        if (normalized.length() > 40) normalized = normalized.substring(0, 40);
        return CHART_PREFIX + normalized + "_" + shortHash(chartId);
    }

    private static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(12);
            for (int index = 0; index < 6; index++) result.append(String.format(Locale.ROOT, "%02x", digest[index]));
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
