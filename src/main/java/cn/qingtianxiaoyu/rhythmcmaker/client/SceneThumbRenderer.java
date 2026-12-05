package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.BlockRenderLayers;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.BlockModelRenderer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.BlockModelPart;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class SceneThumbRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("rhythmc_maker");
    private static final int BACKGROUND = 0xFF0F1420;

    private SceneThumbRenderer() {}

    static CompletableFuture<byte[]> renderStructure(byte[] structure) {
        CompletableFuture<byte[]> result = new CompletableFuture<>();
        try {
            SceneStructure parsed = SceneStructure.read(structure);
            MinecraftClient.getInstance().execute(() -> render(parsed).whenComplete((png, error) -> {
                if (error == null) result.complete(png);
                else result.completeExceptionally(error);
            }));
        } catch (Exception exception) {
            result.completeExceptionally(exception);
        }
        return result;
    }

    private static CompletableFuture<byte[]> render(SceneStructure structure) {
        CompletableFuture<byte[]> result = new CompletableFuture<>();
        RenderSystem.assertOnRenderThread();
        MinecraftClient client = MinecraftClient.getInstance();
        int width = SceneThumbView.WIDTH;
        int height = SceneThumbView.HEIGHT;
        SimpleFramebuffer framebuffer = new SimpleFramebuffer("rhythmc scene thumbnail", width, height, true);
        RawProjectionMatrix projection = new RawProjectionMatrix("rhythmc scene thumbnail");
        GpuTextureView previousColor = RenderSystem.outputColorTextureOverride;
        GpuTextureView previousDepth = RenderSystem.outputDepthTextureOverride;
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        boolean pushed = false;
        try {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    framebuffer.getColorAttachment(), BACKGROUND, framebuffer.getDepthAttachment(), 1.0);
            SceneThumbView view = SceneThumbView.of(structure.size().width(), structure.size().height(),
                    structure.size().length());
            RenderSystem.backupProjectionMatrix();
            RenderSystem.setProjectionMatrix(projection.set(new Matrix4f().setOrtho(
                    (float) view.left(), (float) view.right(), (float) view.bottom(), (float) view.top(),
                    (float) view.near(), (float) view.far())), ProjectionType.ORTHOGRAPHIC);
            modelView.pushMatrix();
            pushed = true;
            modelView.identity();
            RenderSystem.outputColorTextureOverride = framebuffer.getColorAttachmentView();
            RenderSystem.outputDepthTextureOverride = framebuffer.getDepthAttachmentView();
            MatrixStack matrices = new MatrixStack();
            double[] eye = view.eye();
            double[] center = view.center();
            matrices.peek().getPositionMatrix().lookAt((float) eye[0], (float) eye[1], (float) eye[2],
                    (float) center[0], (float) center[1], (float) center[2], 0, 1, 0);
            drawBlocks(client, new StructureView(structure), matrices);
        } catch (Throwable throwable) {
            result.completeExceptionally(throwable);
        } finally {
            RenderSystem.outputColorTextureOverride = previousColor;
            RenderSystem.outputDepthTextureOverride = previousDepth;
            if (pushed) modelView.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            projection.close();
        }
        if (result.isDone()) {
            framebuffer.delete();
            return result;
        }
        ScreenshotRecorder.takeScreenshot(framebuffer, image -> {
            Path temporary = null;
            try (image) {
                temporary = Files.createTempFile("rhythmc-scene-thumb", ".png");
                image.writeTo(temporary);
                result.complete(Files.readAllBytes(temporary));
            } catch (Exception exception) {
                LOGGER.warn("场景缩略图写出失败", exception);
                result.completeExceptionally(exception);
            } finally {
                framebuffer.delete();
                if (temporary != null) {
                    try { Files.deleteIfExists(temporary); }
                    catch (Exception ignored) {}
                }
            }
        });
        return result;
    }

    private static void drawBlocks(MinecraftClient client, StructureView world, MatrixStack matrices) {
        BlockRenderManager blocks = client.getBlockRenderManager();
        BlockModelRenderer models = blocks.getModelRenderer();
        VertexConsumerProvider.Immediate consumers = client.getBufferBuilders().getEntityVertexConsumers();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int y = 0; y < world.height; y++) for (int z = 0; z < world.length; z++) for (int x = 0; x < world.width; x++) {
            pos.set(x, y, z);
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || state.getRenderType() != BlockRenderType.MODEL || world.hidden(x, y, z)) continue;
            List<BlockModelPart> parts = blocks.getModel(state).getParts(Random.create(state.getRenderingSeed(pos)));
            matrices.push();
            matrices.translate(x, y, z);
            models.render(world, parts, state, pos, matrices,
                    consumers.getBuffer(BlockRenderLayers.getMovingBlockLayer(state)),
                    true, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
        consumers.draw();
    }

    private static final class StructureView implements BlockRenderView {
        private final int width;
        private final int height;
        private final int length;
        private final List<String> palette;
        private final int[] blocks;
        private final Map<Integer, BlockState> states = new HashMap<>();

        StructureView(SceneStructure structure) {
            width = structure.size().width();
            height = structure.size().height();
            length = structure.size().length();
            palette = structure.palette();
            blocks = structure.blocks();
        }

        boolean hidden(int x, int y, int z) {
            return opaque(x - 1, y, z) && opaque(x + 1, y, z) && opaque(x, y - 1, z)
                    && opaque(x, y + 1, z) && opaque(x, y, z - 1) && opaque(x, y, z + 1);
        }

        private boolean opaque(int x, int y, int z) {
            return stateAt(x, y, z).isOpaqueFullCube();
        }

        private BlockState stateAt(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= width || y >= height || z >= length) return Blocks.AIR.getDefaultState();
            int id = blocks[(y * length + z) * width + x];
            return states.computeIfAbsent(id, this::parse);
        }

        private BlockState parse(int id) {
            String raw = palette.get(id);
            if (raw == null || raw.equals("minecraft:air") || raw.equals("minecraft:cave_air")
                    || raw.equals("minecraft:void_air")) return Blocks.AIR.getDefaultState();
            try { return BlockArgumentParser.block(Registries.BLOCK, raw, false).blockState(); }
            catch (Exception exception) { return Blocks.AIR.getDefaultState(); }
        }

        @Override public BlockState getBlockState(BlockPos pos) { return stateAt(pos.getX(), pos.getY(), pos.getZ()); }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public float getBrightness(Direction direction, boolean shaded) {
            if (!shaded) return 1.0f;
            return switch (direction) {
                case DOWN -> 0.5f;
                case UP -> 1.0f;
                case NORTH, SOUTH -> 0.8f;
                case WEST, EAST -> 0.6f;
            };
        }
        @Override public LightingProvider getLightingProvider() { return null; }
        @Override public int getLightLevel(LightType type, BlockPos pos) { return type == LightType.SKY ? 15 : 0; }
        @Override public int getBaseLightLevel(BlockPos pos, int ambientDarkness) { return 15; }
        @Override public boolean isSkyVisible(BlockPos pos) { return true; }
        @Override public int getColor(BlockPos pos, ColorResolver resolver) {
            if (resolver == BiomeColors.GRASS_COLOR) return 0x91BD59;
            if (resolver == BiomeColors.FOLIAGE_COLOR) return 0x77AB2F;
            if (resolver == BiomeColors.WATER_COLOR) return 0x3F76E4;
            return 0xFFFFFF;
        }
        @Override public int getHeight() { return Math.max(16, (height + 15) & ~15); }
        @Override public int getBottomY() { return 0; }
    }
}
