package cn.qingtianxiaoyu.rhythmcmaker.config;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Instance preferences only. Chart, scene and workshop paths deliberately live outside this API. */
public final class MakerPaths {
    private MakerPaths() {}

    public static Path root() { return Holder.ROOT; }

    private static final class Holder {
        static final Path ROOT = initialize();
        private static Path initialize() {
            var loader = FabricLoader.getInstance();
            Path dir = loader.getGameDir().resolve("rhythmc maker").toAbsolutePath().normalize();
            try {
                migrate(loader.getConfigDir().toAbsolutePath().normalize(), dir);
            } catch (IOException | RuntimeException failure) {
                LoggerFactory.getLogger("Maker/Settings").warn("Shared settings migration incomplete. Originals retained, will retry next launch.", failure);
            }
            return dir;
        }
    }

    /** Only recognized names are imported. The marker prevents deleted presets from reappearing. */
    static void migrate(Path legacy, Path dir) throws IOException {
        directory(dir);
        directory(dir.resolve("presets"));
        Path marker = dir.resolve(".shared-v1");
        if (Files.isRegularFile(marker, NOFOLLOW_LINKS)) return;
        copy(legacy.resolve("rhythmc-maker-note-configs.json"), dir.resolve("presets/notes.json"));
        copy(legacy.resolve("rhythmc-maker-studio.json"), dir.resolve("presets/studio.json"));
        copy(legacy.resolve("rhythmc-maker-imgui.ini"), dir.resolve("imgui.ini"));
        copy(legacy.resolve("rhythmc-maker-effect-camera.json"), dir.resolve("editor-camera.json"));
        Path export = legacy.resolve("rhythmc-maker");
        if (Files.isDirectory(export, NOFOLLOW_LINKS))
            copy(export.resolve("export-directory.txt"), dir.resolve("export-directory.txt"));
        Path appearance = legacy.resolve("rhythmc_maker");
        if (Files.isDirectory(appearance, NOFOLLOW_LINKS)) {
            copy(appearance.resolve("personalization.json"), dir.resolve("personalization.json"));
            Path styles = appearance.resolve("styles");
            if (Files.isDirectory(styles, NOFOLLOW_LINKS)) {
                directory(dir.resolve("styles"));
                try (var files = Files.newDirectoryStream(styles, "*.rmstyle")) {
                    for (var file : files) {
                        String name = file.getFileName().toString();
                        if (uuid(name.substring(0, name.length() - 8))) copy(file, dir.resolve("styles").resolve(name));
                    }
                }
            }
            Path players = appearance.resolve("playtest");
            if (Files.isDirectory(players, NOFOLLOW_LINKS)) {
                directory(dir.resolve("playtest"));
                try (var paths = Files.newDirectoryStream(players)) {
                    for (var player : paths) {
                        String id = player.getFileName().toString();
                        if (uuid(id) && Files.isDirectory(player, NOFOLLOW_LINKS))
                            copy(player.resolve("options.json"), dir.resolve("playtest").resolve(id + ".json"));
                    }
                }
            }
        }
        Path regions = legacy.resolve("rhythmc-maker-regions");
        if (Files.isDirectory(regions, NOFOLLOW_LINKS)) {
            Path dest = dir.resolve("presets/regions");
            directory(dest);
            try (var players = Files.newDirectoryStream(regions)) {
                for (var player : players) {
                    String id = player.getFileName().toString();
                    if (!uuid(id) || !Files.isDirectory(player, NOFOLLOW_LINKS)) continue;
                    directory(dest.resolve(id));
                    try (var files = Files.newDirectoryStream(player, "*.json")) {
                        for (var file : files) {
                            String name = file.getFileName().toString();
                            int start = name.startsWith("blocks-") ? 7 : name.startsWith("notes-") ? 6 : -1;
                            if (start > 0 && name.length() == start + 41 && uuid(name.substring(start, start + 36)))
                                copy(file, dest.resolve(id).resolve(name));
                        }
                    }
                }
            }
        }
        Files.writeString(marker, "1\n", StandardOpenOption.CREATE_NEW);
    }

    private static boolean uuid(String value) {
        try { return value.length() == 36 && UUID.fromString(value).toString().equalsIgnoreCase(value); }
        catch (IllegalArgumentException badId) { return false; }
    }

    private static void directory(Path path) throws IOException {
        if (Files.notExists(path, NOFOLLOW_LINKS)) Files.createDirectories(path);
        if (!Files.isDirectory(path, NOFOLLOW_LINKS)) throw new IOException("Invalid Maker settings directory");
    }

    private static void copy(Path from, Path to) throws IOException {
        if (!Files.isRegularFile(from, NOFOLLOW_LINKS) || Files.exists(to, NOFOLLOW_LINKS)) return;
        Path tmp = Files.createTempFile(to.getParent(), ".import-", ".tmp");
        try {
            try (var out = Files.newOutputStream(tmp)) { Files.copy(from, out); }
            if (Files.size(tmp) != Files.size(from)) throw new IOException("Settings source changed during migration");
            Files.move(tmp, to); // Same directory, no REPLACE_EXISTING, including concurrent launches.
        } finally { Files.deleteIfExists(tmp); }
    }

    public static void write(Path path, String text) throws IOException {
        if (text.isBlank()) throw new IOException("Empty settings");
        writePrepared(path, temp -> Files.writeString(temp, text));
    }

    @FunctionalInterface
    public interface Prepare { void write(Path temporary) throws IOException; }

    /** Stage, close and validate before replacing a shared preset library. */
    public static void writePrepared(Path path, Prepare prepare) throws IOException {
        directory(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(), ".settings-", ".tmp");
        try {
            prepare.write(tmp);
            if (Files.size(tmp) == 0) throw new IOException("Empty settings");
            publish(tmp, path);
        } finally { Files.deleteIfExists(tmp); }
    }

    // Windows may reject two simultaneous replacements of the same file.
    // Keep only the final check + rename in the critical section.
    private static synchronized void publish(Path tmp, Path path) throws IOException {
        if (Files.exists(path, NOFOLLOW_LINKS) && !Files.isRegularFile(path, NOFOLLOW_LINKS))
            throw new IOException("Invalid Maker settings target");
        try { Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
