package cn.qingtianxiaoyu.rhythmcmaker.config;

import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.file.*;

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
    public WaveOptions waveform = new WaveOptions();
    public int snapshotMinutes=5;
    public int snapshotCount=30;
    public int snapshotDaily=14;
    public int snapshotMiB=1024;
    public int pathBeats=4;
    public boolean snapGrid=true,snapBookmarks=true;
    public int wheelKey=258;
    public String wheelOrder="0,1,2,3,4,5,6,7";

    public static final class WaveOptions {
        public boolean enabled;
        public int side=2, distance=64, color=0xffffd46a;
        public boolean bands;
        public float height=1, alpha=.75f, gap=.5f;
        public WaveOptions copy(){
            var w=new WaveOptions();
            w.enabled=enabled;w.bands=bands;w.side=Math.clamp(side,0,2);w.color=color;
            w.distance=Math.clamp(distance,16,128);
            w.height=Float.isFinite(height)?Math.clamp(height,.1f,3):1;
            w.alpha=Float.isFinite(alpha)?Math.clamp(alpha,.1f,1):.75f;
            w.gap=Float.isFinite(gap)?Math.clamp(gap,0,3):.5f;
            return w;
        }
    }
    public String lobbySidebarContent = "可以在设置修改此处显示内容~";

    public RhythmcMakerConfig() {
    }

    /** All preference values are scalars or immutable strings. */
    public RhythmcMakerConfig copy() {
        var draft = new RhythmcMakerConfig();
        draft.autosaveIntervalSeconds = autosaveIntervalSeconds;
        draft.sidebarRefreshIntervalSeconds = sidebarRefreshIntervalSeconds;
        draft.defaultDivisionsPerBeat = defaultDivisionsPerBeat;
        draft.playerSpeed = playerSpeed;
        draft.noteAppearDistance = noteAppearDistance;
        draft.musicVolumeMultiplier = musicVolumeMultiplier;
        draft.noteJudgementVolumeMultiplier = noteJudgementVolumeMultiplier;
        draft.playbackMode = playbackMode;
        draft.playbackPitchPercent = playbackPitchPercent;
        draft.waveform=waveform==null?new WaveOptions():waveform.copy();
        draft.snapshotMinutes=snapshotMinutes;draft.snapshotCount=snapshotCount;
        draft.snapshotDaily=snapshotDaily;draft.snapshotMiB=snapshotMiB;
        draft.snapGrid=snapGrid;draft.snapBookmarks=snapBookmarks;
        draft.pathBeats=pathBeats;draft.wheelKey=wheelKey;draft.wheelOrder=wheelOrder;
        draft.lobbySidebarContent = lobbySidebarContent;
        return draft;
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Maker/Settings");
    private static final String FILE = "settings.json";

    public static RhythmcMakerConfig load(MinecraftServer server) {
        return loadShared(MakerPaths.root(), server.getSavePath(WorldSavePath.ROOT));
    }

    static synchronized RhythmcMakerConfig loadShared(Path dir, Path activeWorld) {
        Path path = dir.resolve(FILE);
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            try { return read(path); }
            catch (IOException | RuntimeException failure) {
                LOG.warn("Shared settings unreadable, retaining original. Using defaults this session.");
                return new RhythmcMakerConfig();
            }
        }
        // Read legacy worlds once, newest usable file first, independent of world opening order.
        var candidates = new java.util.HashMap<Path, java.nio.file.attribute.FileTime>();
        collect(candidates, activeWorld.toAbsolutePath().normalize());
        Path saves = dir.getParent().resolve("saves");
        if (Files.isDirectory(saves, LinkOption.NOFOLLOW_LINKS)) {
            try (var worlds = Files.newDirectoryStream(saves)) {
                for (Path world : worlds) collect(candidates, world);
            } catch (IOException | DirectoryIteratorException failure) {
                LOG.warn("Could not enumerate old Maker preferences, retaining originals.");
                return new RhythmcMakerConfig();
            }
        }
        RhythmcMakerConfig result = null;
        for (var candidate : candidates.entrySet().stream()
                .sorted(java.util.Map.Entry.<Path, java.nio.file.attribute.FileTime>comparingByValue()
                        .reversed().thenComparing(java.util.Map.Entry::getKey)).toList()) {
            try { result = read(candidate.getKey()); break; }
            catch (IOException | RuntimeException invalid) { LOG.warn("Skipping invalid legacy Maker preferences."); }
        }
        if (result == null) {
            result = new RhythmcMakerConfig();
            if (!candidates.isEmpty()) return result;
        }
        try {
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) MakerPaths.write(path, GSON.toJson(result));
        } catch (IOException failure) { LOG.warn("Cannot persist shared Maker settings. Originals retained."); }
        return result;
    }

    private static void collect(java.util.Map<Path, java.nio.file.attribute.FileTime> files, Path world) {
        if (!Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS)) return;
        Path dir = world.resolve("rhythmc maker");
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        Path old = dir.resolve(FILE);
        try {
            if (Files.isRegularFile(old, LinkOption.NOFOLLOW_LINKS))
                files.put(old, Files.getLastModifiedTime(old, LinkOption.NOFOLLOW_LINKS));
        } catch (IOException ignored) { LOG.warn("Could not stat legacy Maker preferences."); }
    }

    private static RhythmcMakerConfig read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 1_048_576)
            throw new IOException("Invalid Maker settings file");
        JsonObject settings = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        if (!settings.has("defaultDivisionsPerBeat") && settings.has("defaultDivisionsPerChunk"))
            settings.add("defaultDivisionsPerBeat", settings.get("defaultDivisionsPerChunk"));
        settings.remove("defaultDivisionsPerChunk");
        if (!settings.has("playbackPitchPercent") && settings.has("playbackSpeed"))
            settings.addProperty("playbackPitchPercent", settings.get("playbackSpeed").getAsDouble() * 100.0);
        settings.remove("playbackSpeed");
        if (settings.has("noteAppearDistance")) {
            var value = settings.get("noteAppearDistance");
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                    || value.getAsDouble() != (int)value.getAsDouble()) settings.remove("noteAppearDistance");
        }
        if (java.util.Collections.disjoint(settings.keySet(), KNOWN_FIELDS)) throw new IOException("Missing Maker settings");
        RhythmcMakerConfig config = GSON.fromJson(settings, RhythmcMakerConfig.class);
        config.normalize();
        return config;
    }

    private static final java.util.Set<String> KNOWN_FIELDS =
            java.util.Set.copyOf(GSON.toJsonTree(new RhythmcMakerConfig()).getAsJsonObject().keySet());

    public void save(MinecraftServer server) throws IOException {
        saveShared(MakerPaths.root());
    }

    void saveShared(Path dir) throws IOException {
        normalize();
        Path path = dir.resolve(FILE);
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            try { read(path); }
            catch (IOException | RuntimeException invalid) {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("设置文件不可写");
                // Keep a damaged file for recovery before an explicit user save.
                Files.copy(path, path.resolveSibling("settings-unreadable-" + java.util.UUID.randomUUID() + ".json"));
            }
        }
        MakerPaths.write(path, GSON.toJson(this));
    }

    /** Keep the existing UTF-16 limit without splitting the last emoji. */
    public static String limitSidebar(String text) {
        if (text.length() <= 120) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(119)) ? 119 : 120);
    }

    private void normalize() {
        autosaveIntervalSeconds = Double.isFinite(autosaveIntervalSeconds) ? Math.clamp(autosaveIntervalSeconds, .05, 86400) : DEFAULT_AUTOSAVE_INTERVAL_SECONDS;
        sidebarRefreshIntervalSeconds = Double.isFinite(sidebarRefreshIntervalSeconds) ? Math.clamp(sidebarRefreshIntervalSeconds, .05, 3600) : .05;
        defaultDivisionsPerBeat = Math.max(1, Math.min(32, defaultDivisionsPerBeat));
        noteAppearDistance = PlaybackScore.clampDistance(noteAppearDistance);
        playerSpeed = Double.isFinite(playerSpeed) ? Math.max(0.1, Math.min(5.0, playerSpeed)) : 1.0;
        musicVolumeMultiplier = Double.isFinite(musicVolumeMultiplier) ? Math.max(0.1, Math.min(2.0, musicVolumeMultiplier)) : 1.0;
        noteJudgementVolumeMultiplier = Double.isFinite(noteJudgementVolumeMultiplier) ? Math.max(0.1, Math.min(5.0, noteJudgementVolumeMultiplier)) : 1.0;
        waveform=waveform==null?new WaveOptions():waveform.copy();
        snapshotMinutes=Math.clamp(snapshotMinutes,0,120);
        snapshotCount=Math.clamp(snapshotCount,1,200);
        snapshotDaily=Math.clamp(snapshotDaily,0,90);
        snapshotMiB=Math.clamp(snapshotMiB,64,16384);
        pathBeats=Math.clamp(pathBeats,1,8);
        playbackPitchPercent = Double.isFinite(playbackPitchPercent)
                ? Math.max(1.0, Math.min(1000.0, playbackPitchPercent))
                : 100.0;
        if (!"scroll".equals(playbackMode) && !"track".equals(playbackMode)) playbackMode = "formal";
        if (lobbySidebarContent == null || lobbySidebarContent.isBlank()) lobbySidebarContent = "可以在设置修改此处显示内容~";
        lobbySidebarContent = limitSidebar(lobbySidebarContent);
    }
}
