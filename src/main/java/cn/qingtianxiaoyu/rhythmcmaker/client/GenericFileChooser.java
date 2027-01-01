package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

final class GenericFileChooser {
    private GenericFileChooser() {}

    static void choose(String filter, Consumer<Path> selected) {
        choose(filter, null, selected, () -> {});
    }

    static void choose(String filter, Path initial, Consumer<Path> selected, Runnable dismissed) {
        choosePaths(filter, initial, false, false, files -> selected.accept(files.getFirst()), dismissed);
    }

    static void chooseFolder(Path initial, Consumer<Path> selected, Runnable dismissed) {
        chooseFolder("选择 3.0 歌曲文件夹", initial, selected, dismissed);
    }

    static void chooseFolder(String title, Path initial, Consumer<Path> selected, Runnable dismissed) {
        choosePaths(title, initial, true, false, files -> selected.accept(files.getFirst()), dismissed);
    }

    static void chooseMany(String filter, Path initial, Consumer<List<Path>> selected, Runnable dismissed) {
        choosePaths(filter, initial, false, true, selected, dismissed);
    }

    private static void choosePaths(String filter, Path initial, boolean folder, boolean multiple,
                                    Consumer<List<Path>> selected, Runnable dismissed) {
        MinecraftClient client = MinecraftClient.getInstance();
        Thread.ofPlatform().daemon().name("rhythmc-maker-file-chooser").start(() -> {
            try {
                String start = initial == null ? "" : initial.toAbsolutePath().toString();
                if (initial != null && java.nio.file.Files.isDirectory(initial)) start += java.io.File.separator;
                String path = folder ? TinyFileDialogs.tinyfd_selectFolderDialog(filter, start)
                        : openFileDialog(filter, start, multiple);
                if (path == null || path.isBlank()) { client.execute(dismissed); return; }
                List<Path> files = multiple ? Arrays.stream(path.split("\\|")).map(Path::of).distinct().toList()
                        : List.of(Path.of(path));
                client.execute(() -> selected.accept(files));
            } catch (RuntimeException | LinkageError exception) {
                client.execute(() -> {
                    dismissed.run();
                    ClientChartAccess.status("无法打开文件选择窗口：" + exception.getMessage());
                });
            }
        });
    }

    static void chooseSave(String filter, Consumer<Path> selected) {
        chooseSave(filter, "scene.rma", selected);
    }

    static void chooseSave(String filter, String suggestedName, Consumer<Path> selected) {
        MinecraftClient client = MinecraftClient.getInstance();
        Thread.ofPlatform().daemon().name("rhythmc-maker-save-file-chooser").start(() -> {
            try {
                String path = TinyFileDialogs.tinyfd_saveFileDialog("导出文件",
                        suggestedName == null || suggestedName.isBlank() ? "scene.rma" : suggestedName, null, filter);
                if (path != null && !path.isBlank()) client.execute(() -> selected.accept(Path.of(path)));
            } catch (RuntimeException | LinkageError exception) {
                client.execute(() -> ClientChartAccess.status("无法打开文件保存窗口：" + exception.getMessage()));
            }
        });
    }

    private static String openFileDialog(String filter, String initialPath, boolean multiple) {
        String[] patterns = patterns(filter);
        String title = filter.contains("|") ? filter.substring(0, filter.indexOf('|')) : "选择文件";
        String path;
        if (patterns.length == 0) {
            path = TinyFileDialogs.tinyfd_openFileDialog(title, initialPath, null, title, multiple);
        } else {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filters = stack.mallocPointer(patterns.length);
                for (String extension : patterns) filters.put(stack.UTF8(extension));
                filters.flip();
                path = TinyFileDialogs.tinyfd_openFileDialog(title, initialPath, filters, title, multiple);
            }
        }
        return path;
    }

    private static String[] patterns(String filter) {
        int separator = filter.indexOf('|');
        if (separator < 0) return new String[0];
        return Arrays.stream(filter.substring(separator + 1).split(";"))
                .map(String::trim)
                .filter(extension -> !extension.isBlank() && !extension.equals("*"))
                .distinct()
                .toArray(String[]::new);
    }
}
