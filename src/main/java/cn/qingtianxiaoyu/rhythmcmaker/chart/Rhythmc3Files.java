package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.MakerProject;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Single-level discovery: a song does not own neighbouring backups or other export directories. */
public record Rhythmc3Files(Path difficulty, Path manifest, Path project, Path audio, List<Path> scenes) {
    public Rhythmc3Files {
        scenes = List.copyOf(scenes);
    }

    private static String name(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT);
    }

    private static boolean regular(Path path) {
        return path != null && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean audioFile(Path file) {
        String name = name(file);
        int dot = name.lastIndexOf('.');
        return dot > 0 && ChartStorage.isSupportedAudioExtension(name.substring(dot + 1));
    }

    static void rejectLegacy(Path root) throws IOException {
        if (Files.exists(root.resolve("maker/layout.json")) || Files.exists(root.resolve("layout.json"))
                || Files.exists(root.resolve("export.json")))
            throw new IOException("不支持旧版 Maker 导出目录，请使用新版项目或独立的官方 3.0 歌曲包");
    }

    public static Rhythmc3Files discover(Path choice) throws IOException {
        Path selected = choice.toAbsolutePath().normalize();
        boolean directory = Files.isDirectory(selected, LinkOption.NOFOLLOW_LINKS);
        if (!directory && !regular(selected)) throw new IOException("请选择歌曲文件夹或有效的谱面文件");
        Path root = directory ? selected : selected.getParent();
        boolean pickedChart = !directory && name(selected).endsWith(".rmcc");
        if (!directory && !pickedChart && !name(selected).equals("manifest.yml")) {
            if (!name(selected).equals("project.json") || root == null || !name(root).equals("maker"))
                throw new IOException("请选择 .rmcc、manifest.yml 或 maker/project.json");
            root = root.getParent();
        }
        if (root == null || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("歌曲目录无效");
        rejectLegacy(root);
        Path index = root.resolve(MakerProject.INDEX);
        JsonObject project = null;
        if (Files.exists(index, LinkOption.NOFOLLOW_LINKS)) project = MakerProject.index(index);
        else if (Files.exists(root.resolve("maker"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Maker 项目不完整，缺少 maker/project.json");
        List<Path> files;
        try (var list = Files.list(root)) {
            files = list.filter(Rhythmc3Files::regular).sorted().toList();
        }
        var charts = files.stream().filter(p -> name(p).endsWith(".rmcc")).toList();
        if (charts.isEmpty()) throw new IOException("歌曲目录缺少 .rmcc 难度文件");
        if (!pickedChart && charts.size() != 1)
            throw new IOException("目录中有多个难度，请直接选择要导入的 .rmcc 文件");
        Path chart = pickedChart ? selected : charts.getFirst();
        Path manifest = root.resolve("manifest.yml");
        Path audio = null;
        var scenes = new ArrayList<Path>();
        Path arenaFolder = root.resolve("arenas");
        if (Files.exists(arenaFolder, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(arenaFolder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("场景目录无效");
        if (project != null) {
            MakerProject.read(index, chart);
            String song = project.get("audio").getAsString();
            audio = files.stream().filter(p -> audioFile(p) && p.getFileName().toString().equals(song))
                    .findFirst().orElseThrow(() -> new IOException("歌曲目录缺少索引指定的音频文件"));
            for (var arena : project.getAsJsonArray("arenas")) {
                String relative = arena.getAsString();
                Path file = root.resolve(relative);
                if (!regular(file) || scenes.contains(file)) throw new IOException("场景文件缺失或重复 " + relative);
                scenes.add(file);
            }
        } else {
            var songs = files.stream().filter(Rhythmc3Files::audioFile).toList();
            var preferred = songs.stream().filter(p -> name(p).startsWith("audio.")).toList();
            if (preferred.size() == 1) audio = preferred.getFirst();
            else if (songs.size() == 1) audio = songs.getFirst();
            if (Files.isDirectory(arenaFolder)) {
                try (var list = Files.list(arenaFolder)) {
                    scenes.addAll(list.filter(p -> regular(p) && name(p).endsWith(".rma")).sorted().toList());
                }
            }
        }
        return new Rhythmc3Files(chart, regular(manifest) ? manifest : null, project == null ? null : index, audio, scenes);
    }

    public void validate() throws IOException {
        if (!regular(difficulty) || !name(difficulty).endsWith(".rmcc")) throw new IOException("请选择 .rmcc 难度文件");
        rejectLegacy(difficulty.toAbsolutePath().getParent());
        if (!regular(manifest) || !name(manifest).equals("manifest.yml")) throw new IOException("请选择 manifest.yml 歌曲信息");
        if (!regular(audio) || !audioFile(audio) || Files.size(audio) == 0) throw new IOException("请选择有效的歌曲音频");
        if (project != null && (!regular(project) || !name(project).equals("project.json")))
            throw new IOException("请选择 maker/project.json，不支持旧布局文件");
    }

    /** Match stable identities and the declared revision even when a manual selection was renamed. */
    static void validateScenes(JsonObject meta, List<Path> paths) throws IOException {
        var scenes = new HashMap<String, cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest>();
        for (Path path : paths) {
            if (!regular(path) || !name(path).endsWith(".rma")) throw new IOException("请选择有效的 .rma 场景包");
            var scene = ScenePackageStorage.read(path).manifest();
            if (scenes.putIfAbsent(scene.id(), scene) != null) throw new IOException("重复的场景 ID " + scene.id());
        }
        if (!meta.has("arenaRefs")) return;
        for (var value : meta.getAsJsonArray("arenaRefs")) {
            var ref = value.getAsJsonObject();
            String id = ref.get("ref").getAsString();
            var scene = scenes.get(id);
            if (scene == null || scene.revision() != ref.get("revision").getAsBigDecimal().intValueExact()
                    || !scene.structureHash().equals(ref.get("structureHash").getAsString()))
                throw new IOException("缺少匹配版本的场景包 " + id);
        }
    }
}
