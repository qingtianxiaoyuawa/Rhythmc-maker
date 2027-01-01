package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import net.minecraft.client.texture.NativeImage;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** One job per open scene manager. No background callback resolves the active world or chart. */
final class ScenePreviewCapture {
    private record Source(Path root, String id, String hash, String key) {}
    private record Prepared(ScenePreviewTextures.PixelData pixels, SceneStructure scene) {}
    private final Set<String> failed = new HashSet<>();
    private final Path root;
    private Source current;
    private CompletableFuture<Prepared> reading;
    private SceneThumbRenderer.Palette palette;
    private CompletableFuture<java.util.BitSet> surface;
    private SceneThumbRenderer.GalleryRender render;

    ScenePreviewCapture(Path root) { this.root = root; }

    int texture(SceneEditStorage.Scene scene) {
        if (root == null || scene.manifest == null || !scene.saved) return 0;
        String hash = scene.manifest.structureHash();
        String key = root + "/" + scene.sceneId + "/" + hash;
        int texture = ScenePreviewTextures.cached(key);
        if (texture == 0 && current == null && !failed.contains(key)) {
            Source source = new Source(root, scene.sceneId, hash, key);
            current = source;
            reading = CompletableFuture.supplyAsync(() -> read(source));
        }
        return texture;
    }

    private static Prepared read(Source source) {
        try {
            try {
                byte[] existing = SceneEditStorage.readPreview(source.root, source.id);
                if (existing != null) {
                    try (NativeImage image = NativeImage.read(existing)) {
                        return new Prepared(new ScenePreviewTextures.PixelData(image.getWidth(), image.getHeight(),
                                image.copyPixelsArgb()), null);
                    }
                }
            } catch (IOException | RuntimeException invalidPreview) {
                // The verified structure can still be rendered. Never overwrite an embedded preview.
                org.slf4j.LoggerFactory.getLogger("rhythmc_maker").debug("无法解码缩略图，改用场景模型", invalidPreview);
            }
            byte[] bytes = SceneEditStorage.packageStructure(source.root, source.id);
            if (!source.hash.equals(ScenePackageStorage.sha256(bytes))) throw new IOException("场景已更新");
            SceneStructure scene = SceneStructure.read(bytes);
            return new Prepared(null, scene);
        } catch (IOException exception) { throw new UncheckedIOException(exception); }
    }

    void drawBatch() {
        Source source = current;
        if (source == null) return;
        try {
            if (reading != null) {
                if (!reading.isDone()) return;
                Prepared data = reading.join();
                reading = null;
                if (data.pixels != null) {
                    ScenePreviewTextures.upload(source.key, data.pixels);
                    current = null;
                    return;
                }
                palette = new SceneThumbRenderer.Palette(data.scene);
            }
            if (palette != null) {
                if (surface == null) {
                    if (!palette.resolve()) return;
                    surface = CompletableFuture.supplyAsync(palette::exposed);
                }
                if (!surface.isDone()) return;
                render = new SceneThumbRenderer.GalleryRender(palette, surface.join());
                surface = null;
                palette = null;
            }
            if (render == null || !render.draw()) return;
            render.finish(pixels -> {
                if (current != source) return;
                current = null;
                var data = new ScenePreviewTextures.PixelData(SceneThumbView.WIDTH, SceneThumbView.HEIGHT, pixels);
                ScenePreviewTextures.upload(source.key, data);
                CompletableFuture.runAsync(() -> save(source, data));
            });
            // The readback now owns the framebuffer even if the screen closes before completion.
            render = null;
        } catch (RuntimeException failure) {
            failed.add(source.key);
            close();
            org.slf4j.LoggerFactory.getLogger("rhythmc_maker").warn("场景缩略图加载失败", failure);
        }
    }

    private static void save(Source source, ScenePreviewTextures.PixelData data) {
        try {
            var image = new BufferedImage(data.width(), data.height(), BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, data.width(), data.height(), data.pixels(), 0, data.width());
            var bytes = new ByteArrayOutputStream();
            try (var output = new MemoryCacheImageOutputStream(bytes)) {
                if (!ImageIO.write(image, "png", output)) throw new IOException("无法编码场景缩略图");
            }
            SceneEditStorage.saveMissingPreview(source.root, source.id, source.hash, bytes.toByteArray());
        } catch (IOException | RuntimeException failure) {
            // A concurrent save or delete wins. Its package must never be replaced with an old capture.
            org.slf4j.LoggerFactory.getLogger("rhythmc_maker").debug("未写入场景缩略图", failure);
        }
    }

    void close() {
        current = null;
        if (reading != null) reading.cancel(false);
        reading = null;
        if (surface != null) surface.cancel(false);
        surface = null;
        palette = null;
        if (render != null) render.dispose();
        render = null;
    }
}
