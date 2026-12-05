package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneSettings;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;

final class SceneEditorGuides {
    private static final int WORK_AREA_COLOR = 0xCCFFFFFF;
    private static final int SPAWN_COLOR = 0xFF5BE37D;
    private static final int PLANE_COLOR = 0xFF4FD8FF;
    private static final int FRAME_COLOR = 0xFFFFA640;
    private static String chartId;
    private static int centerX;
    private static SceneSettings sceneSettings;
    private static double spawnX;
    private static double spawnY;
    private static double spawnZ;
    private static double planeX;
    private static double planeY;
    private static double planeZ;
    private static int laneCount = 1;
    private static int planeHeight = 1;

    private SceneEditorGuides() {}

    static void activate(SceneEditStorage.Scene scene, ChartManifest chart) {
        if (scene == null || chart == null) return;
        chartId = chart.id;
        centerX = scene.x;
        double[] spawn = SceneEditStorage.stageSpawnWorld(scene);
        double[] plane = SceneEditStorage.stageJudgeWorld(scene);
        spawnX = spawn[0]; spawnY = spawn[1]; spawnZ = spawn[2];
        planeX = plane[0]; planeY = plane[1]; planeZ = plane[2];
        laneCount = Math.max(1, chart.laneCount);
        planeHeight = Math.max(1, EditorTrackLayout.of(chart).trackHeight());
    }

    static void activateSceneSettings(int sceneCenterX, SceneSettings settings) {
        chartId = ClientChartAccess.activeChart() == null ? null : ClientChartAccess.activeChart().id;
        centerX = sceneCenterX;
        sceneSettings = settings;
        var stage = settings.stage();
        spawnX = centerX + 0.5 + stage.spawn().x();
        spawnY = 65.0 + stage.spawn().y();
        spawnZ = 0.5 + stage.spawn().z();
        planeX = centerX + 0.5 + stage.judge().x();
        planeY = 65.0 + stage.judge().y();
        planeZ = 0.5 + stage.judge().z();
        ChartManifest chart = ClientChartAccess.activeChart();
        if (chart != null) {
            laneCount = Math.max(1, chart.laneCount);
            planeHeight = Math.max(1, EditorTrackLayout.of(chart).trackHeight());
        }
    }

    static void clearSceneSettings() { sceneSettings = null; }

    static void clear() { chartId = null; clearSceneSettings(); }

    static void render(WorldRenderContext context) {
        if (chartId == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;
        ChartManifest chart = ClientChartAccess.activeChart();
        if (chart == null || !chartId.equals(chart.id)) return;
        if (Math.abs(client.player.getX() - centerX) > 160.0 || Math.abs(client.player.getZ()) > 160.0) return;
        Vec3d camera = client.gameRenderer.getCamera().getCameraPos();
        context.matrices().push();
        context.matrices().translate(-camera.x, -camera.y, -camera.z);
        var consumers = context.consumers();
        var layer = RenderLayers.linesTranslucent();
        VertexRendering.drawOutline(context.matrices(), consumers.getBuffer(layer),
                VoxelShapes.cuboid(centerX - 128.0, -63.0, -128.0, centerX + 128.0, 193.0, 128.0),
                0.0, 0.0, 0.0, WORK_AREA_COLOR, 1.5f);
        VertexRendering.drawOutline(context.matrices(), consumers.getBuffer(layer),
                VoxelShapes.cuboid(spawnX - 0.3, spawnY, spawnZ - 0.3, spawnX + 0.3, spawnY + 1.8, spawnZ + 0.3),
                0.0, 0.0, 0.0, SPAWN_COLOR, 2.0f);
        double halfWidth = Math.max(0.5, laneCount / 2.0);
        int planeColor = sceneSettings == null ? PLANE_COLOR
                : Registries.BLOCK.getOptionalValue(Identifier.of(sceneSettings.colors().border()))
                        .map(value -> 0xFF000000 | value.getDefaultMapColor().color).orElse(FRAME_COLOR);
        VertexRendering.drawOutline(context.matrices(), consumers.getBuffer(layer),
                VoxelShapes.cuboid(planeX - halfWidth, planeY, planeZ - 0.02,
                        planeX + halfWidth, planeY + planeHeight, planeZ + 0.02),
                0.0, 0.0, 0.0, planeColor, 2.0f);
        context.matrices().pop();
    }
}
