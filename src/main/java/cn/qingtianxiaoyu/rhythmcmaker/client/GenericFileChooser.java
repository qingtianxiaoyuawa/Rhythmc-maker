package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;

final class GenericFileChooser {
    private GenericFileChooser() {}

    static void choose(String filter, Consumer<Path> selected) {
        MinecraftClient client = MinecraftClient.getInstance();
        Thread.ofPlatform().daemon().name("rhythmc-maker-file-chooser").start(() -> {
            try {
                Path path = openFileDialog(filter);
                if (path != null) client.execute(() -> selected.accept(path));
            } catch (RuntimeException | LinkageError exception) {
                client.execute(() -> ClientChartAccess.status("无法打开文件选择窗口：" + exception.getMessage()));
            }
        });
    }

    static void chooseDirectory(Consumer<Path> selected) {
        MinecraftClient client = MinecraftClient.getInstance();
        Thread.ofPlatform().daemon().name("rhythmc-maker-file-chooser").start(() -> {
            try {
                Path path = openDirectoryDialog();
                if (path != null) client.execute(() -> selected.accept(path));
            } catch (RuntimeException | LinkageError exception) {
                client.execute(() -> ClientChartAccess.status("无法打开目录选择窗口：" + exception.getMessage()));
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

    private static Path openFileDialog(String filter) {
        String[] supportedExtensions = extensions(filter);
        String title = filter.contains("|") ? filter.substring(0, filter.indexOf('|')) : "选择文件";
        String path;
        if (supportedExtensions.length == 0) {
            path = TinyFileDialogs.tinyfd_openFileDialog(title, "", null, title, false);
        } else {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filters = stack.mallocPointer(supportedExtensions.length);
                for (String extension : supportedExtensions) filters.put(stack.UTF8("*." + extension));
                filters.flip();
                path = TinyFileDialogs.tinyfd_openFileDialog(title, "", filters, title, false);
            }
        }
        return path == null || path.isBlank() ? null : Path.of(path);
    }

    private static Path openDirectoryDialog() {
        String path = TinyFileDialogs.tinyfd_selectFolderDialog("选择谱面根目录", "");
        return path == null || path.isBlank() ? null : Path.of(path);
    }

    private static String[] extensions(String filter) {
        int separator = filter.indexOf('|');
        if (separator < 0) return new String[0];
        return Arrays.stream(filter.substring(separator + 1).split(";"))
                .map(pattern -> pattern.trim().substring(pattern.trim().lastIndexOf('.') + 1).toLowerCase(Locale.ROOT))
                .filter(extension -> !extension.isBlank() && !extension.equals("*"))
                .distinct()
                .toArray(String[]::new);
    }
}
