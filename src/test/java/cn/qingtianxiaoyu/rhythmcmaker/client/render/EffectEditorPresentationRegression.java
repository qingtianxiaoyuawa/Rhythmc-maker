package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class EffectEditorPresentationRegression {
    private static final Path SOURCES = Path.of("src/main/java/cn/qingtianxiaoyu/rhythmcmaker");

    public static void main(String[] args) throws Exception {
        String viewport = Files.readString(SOURCES.resolve("client/render/EffectPreviewViewport.java"));
        int mask = viewport.indexOf("drawList.addRectFilled(left, top, left + width, top + height");
        int emptyFrame = viewport.indexOf("if (colorTexture == 0");
        int image = viewport.indexOf("drawList.addImage(colorTexture");
        require(mask >= 0 && mask < emptyFrame && emptyFrame < image,
                "the opaque viewport must cover the original world even when the preview image is missing or letterboxed");
        require(viewport.contains("GL11.GL_RGB8"), "copied preview pixels must not expose the original world through alpha");

        String effectScreen = Files.readString(SOURCES.resolve("client/EffectTrackScreen.java"));
        require(effectScreen.contains("openEffectEditorCamera();") && effectScreen.contains("closeEffectEditorCamera();"),
                "the screen must own the editor camera life cycle");
        String client = Files.readString(SOURCES.resolve("client/RhythmcMakerClient.java"));
        String stopPreview = client.substring(client.indexOf("static void stopEffectEditorPreview()"),
                client.indexOf("static void openEffectEditorCamera()"));
        require(!stopPreview.contains("effectEditorCameraLocked =") && !stopPreview.contains("restoreEffectEditorPerspective()"),
                "stopping preview transport for a track rebuild must leave the camera active");

        var scene = new SceneEditStorage.Scene(0);
        var stage = new SceneManifest.Stage(new SceneManifest.Spawn(2, 1, 5, 90), new SceneManifest.Point(1, 2, 3.5));
        scene.stage = stage;
        scene.settingsRevision = 7;
        var staleDraft = new SceneEditStorage.Scene(0);
        staleDraft.displayName = "更新的名称";
        staleDraft.contributors = new ArrayList<>(List.of(new SceneManifest.Contributor("123", "贡献者", "builder")));
        var colors = scene.colors;
        scene.updateMetadataFrom(staleDraft);
        staleDraft.contributors.clear();
        require(scene.stage == stage && scene.settingsRevision == 7 && scene.colors == colors,
                "saving scene metadata must not overwrite live stage, palette, or settings revision");
        require(scene.displayName.equals("更新的名称") && scene.contributors.size() == 1,
                "metadata changes must be applied and the contributor list must be copied");
        System.out.println("Effect editor presentation and scene metadata regression passed");
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
