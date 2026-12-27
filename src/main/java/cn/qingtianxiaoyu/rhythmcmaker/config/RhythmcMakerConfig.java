package cn.qingtianxiaoyu.rhythmcmaker.config;

import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;

public final class RhythmcMakerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final double DEFAULT_AUTOSAVE_INTERVAL_SECONDS = 300.0;

    public double autosaveIntervalSeconds = DEFAULT_AUTOSAVE_INTERVAL_SECONDS;
    public double sidebarRefreshIntervalSeconds = 0.05;
    public int defaultDivisionsPerBeat = 12;
    public double playerSpeed = 1.0;
    public int noteAppearDistance = PlaybackScore.DEFAULT_APPEAR_DISTANCE;
    public double musicVolumeMultiplier = 1.0;
    public double noteJudgementVolumeMultiplier = 1.0;
    public String playbackMode = "formal";
    public double playbackPitchPercent = 100.0;
    public String lobbySidebarContent = "可以在设置修改此处显示内容~";

    public RhythmcMakerConfig() {
    }

    public static RhythmcMakerConfig load(MinecraftServer server) {
        RhythmcMakerConfig config = new RhythmcMakerConfig();
        try {
            Path path = path(server);
            if (Files.exists(path)) {
                JsonObject settings = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                migrateIntegerField(settings, "defaultDivisionsPerBeat", "defaultDivisionsPerChunk");
                if (!settings.has("playbackPitchPercent") && settings.has("playbackSpeed")) {
                    settings.addProperty("playbackPitchPercent", settings.get("playbackSpeed").getAsDouble() * 100.0);
                }
                settings.remove("playbackSpeed");
                // A malformed distance must not cause Gson to discard all other preferences.
                if (settings.has("noteAppearDistance")) {
                    var value = settings.get("noteAppearDistance");
                    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                            || value.getAsDouble() != (int)value.getAsDouble()) settings.remove("noteAppearDistance");
                }
                RhythmcMakerConfig loaded = GSON.fromJson(settings, RhythmcMakerConfig.class);
                if (loaded != null) config = loaded;
            }
            config.normalize();
            config.save(server);
        } catch (IOException | RuntimeException exception) {
            config.normalize();
        }
        return config;
    }

    public void save(MinecraftServer server) throws IOException {
        normalize();
        Path path = path(server);
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(this), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path path(MinecraftServer server) {
        return server.getSavePath(WorldSavePath.ROOT).resolve("rhythmc maker").resolve("settings.json");
    }

    private static void migrateIntegerField(JsonObject root, String currentField, String legacyField) {
        if (!root.has(currentField) && root.has(legacyField)) root.add(currentField, root.get(legacyField).deepCopy());
        root.remove(legacyField);
    }
    private void normalize() {
        autosaveIntervalSeconds = Math.max(0.05, Math.min(86400.0, autosaveIntervalSeconds));
        sidebarRefreshIntervalSeconds = Math.max(0.05, Math.min(3600.0, sidebarRefreshIntervalSeconds));
        defaultDivisionsPerBeat = Math.max(1, Math.min(32, defaultDivisionsPerBeat));
        noteAppearDistance = PlaybackScore.clampDistance(noteAppearDistance);
        playerSpeed = Double.isFinite(playerSpeed) ? Math.max(0.1, Math.min(5.0, playerSpeed)) : 1.0;
        musicVolumeMultiplier = Double.isFinite(musicVolumeMultiplier) ? Math.max(0.1, Math.min(2.0, musicVolumeMultiplier)) : 1.0;
        noteJudgementVolumeMultiplier = Double.isFinite(noteJudgementVolumeMultiplier) ? Math.max(0.1, Math.min(5.0, noteJudgementVolumeMultiplier)) : 1.0;
        playbackPitchPercent = Double.isFinite(playbackPitchPercent)
                ? Math.max(1.0, Math.min(1000.0, playbackPitchPercent))
                : 100.0;
        if (!"scroll".equals(playbackMode) && !"track".equals(playbackMode)) playbackMode = "formal";
        if (lobbySidebarContent == null || lobbySidebarContent.isBlank()) lobbySidebarContent = "可以在设置修改此处显示内容~";
        if (lobbySidebarContent.length() > 120) lobbySidebarContent = lobbySidebarContent.substring(0, 120);
    }
}
