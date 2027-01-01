package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure;
import cn.qingtianxiaoyu.rhythmcmaker.scene.BuildingThumbnail;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.Building;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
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
import org.lwjgl.opengl.GL11;

import java.util.BitSet;
import java.util.List;

final class SceneThumbRenderer {
    private static final int BACKGROUND = 0xFF0F1420;

    private SceneThumbRenderer() {}

    private static void drawModel(BlockRenderManager blocks,BlockModelRenderer models,VertexConsumerProvider.Immediate consumers,
                                  StructureView world,MatrixStack matrices,BlockPos pos,BlockState state){
        List<BlockModelPart> parts=blocks.getModel(state).getParts(Random.create(state.getRenderingSeed(pos)));
        matrices.push();
        try {
            matrices.translate(pos.getX(),pos.getY(),pos.getZ());
            models.render(world,parts,state,pos,matrices,consumers.getBuffer(BlockRenderLayers.getMovingBlockLayer(state)),
                    true,OverlayTexture.DEFAULT_UV);
        } finally { matrices.pop(); }
    }

    /** Resolve the registered states incrementally on the client, once per palette entry. */
    static final class Palette {
        private final StructureView world;
        private final boolean[] opaque;
        private int cursor;
        Palette(SceneStructure scene) {
            world = new StructureView(scene);
            opaque = new boolean[world.states.length];
        }
        boolean resolve() {
            int stop = Math.min(opaque.length, cursor + 128);
            while (cursor < stop) {
                BlockState state = world.parse(cursor);
                world.states[cursor] = state;
                opaque[cursor++] = state.isOpaqueFullCube();
            }
            return cursor == opaque.length;
        }
        BitSet exposed() { return world.structure.exposedBlocks(opaque); }
    }

    /** Render a bounded number of real baked block models per frame. Depth survives between batches. */
    static final class GalleryRender {
        private final StructureView world;
        private final int[] positions;
        private final BitSet occupied;
        private final SceneThumbView view;
        private final SimpleFramebuffer target;
        private int cursor;
        GalleryRender(Building b,BuildingThumbnail.Geometry geometry){
            world=new StructureView(b,geometry);
            positions=geometry.positions();
            occupied=null;
            int w=ScenePreviewTextures.CARD_WIDTH,h=ScenePreviewTextures.CARD_HEIGHT;
            view=SceneThumbView.gallery(b.width(),b.height(),b.depth(),positions,w,h);
            target=new SimpleFramebuffer("Maker building thumbnail",w,h,true);
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    target.getColorAttachment(),0xff1a2532,target.getDepthAttachment(),1);
        }
        GalleryRender(Palette palette, BitSet occupied) {
            world = palette.world;
            positions = null;
            this.occupied = occupied;
            cursor = occupied.nextSetBit(0);
            view = SceneThumbView.of(world.width, world.height, world.length);
            target = new SimpleFramebuffer("Maker scene thumbnail", SceneThumbView.WIDTH, SceneThumbView.HEIGHT, true);
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    target.getColorAttachment(), BACKGROUND, target.getDepthAttachment(), 1);
        }
        boolean draw(){
            var client=MinecraftClient.getInstance();
            var previousColor=RenderSystem.outputColorTextureOverride;
            var previousDepth=RenderSystem.outputDepthTextureOverride;
            var mv=RenderSystem.getModelViewStack();
            RenderSystem.backupProjectionMatrix();
            mv.pushMatrix();
            try(var projection=new RawProjectionMatrix("Maker gallery")){
                RenderSystem.setProjectionMatrix(projection.set(new Matrix4f().setOrtho(
                        (float)view.left(),(float)view.right(),(float)view.bottom(),(float)view.top(),
                        (float)view.near(),(float)view.far())),ProjectionType.ORTHOGRAPHIC);
                mv.identity();
                RenderSystem.outputColorTextureOverride=target.getColorAttachmentView();
                RenderSystem.outputDepthTextureOverride=target.getDepthAttachmentView();
                var matrices=new MatrixStack();
                var e=view.eye();var c=view.center();
                matrices.peek().getPositionMatrix().lookAt((float)e[0],(float)e[1],(float)e[2],(float)c[0],(float)c[1],(float)c[2],0,1,0);
                var renderer=client.getBlockRenderManager();
                var buffers=client.getBufferBuilders().getEntityVertexConsumers();
                var p=new BlockPos.Mutable();
                int scanned = 0, drawn = 0;
                long until = System.nanoTime() + 3_000_000L;
                while (positions != null ? cursor < positions.length : cursor >= 0) {
                    if (drawn >= 3072 || scanned >= 65536
                            || (scanned & 127) == 0 && scanned > 0 && System.nanoTime() >= until) break;
                    scanned++;
                    if (positions != null) {
                        int k = positions[cursor++];
                        p.set(k % world.width, k / world.width % world.height, k / world.width / world.height);
                    } else {
                        int k = cursor;
                        cursor = occupied.nextSetBit(k + 1);
                        int x = k % world.width, z = k / world.width % world.length, y = k / world.width / world.length;
                        p.set(x, y, z);
                    }
                    var state = world.getBlockState(p);
                    if (state.getRenderType() != BlockRenderType.MODEL) continue;
                    drawModel(renderer, renderer.getModelRenderer(), buffers, world, matrices, p, state);
                    drawn++;
                }
                if (drawn > 0) buffers.draw();
                return positions != null ? cursor == positions.length : cursor < 0;
            }finally{
                RenderSystem.outputColorTextureOverride=previousColor;
                RenderSystem.outputDepthTextureOverride=previousDepth;
                mv.popMatrix();RenderSystem.restoreProjectionMatrix();
            }
        }
        void dispose(){target.delete();}
        void finish(java.util.function.Consumer<int[]> callback){
            // GlCommandEncoder sets PACK_ROW_LENGTH to the offscreen width and leaves it
            // there. Restore it immediately after the read command, not in the later fence.
            int rowLength = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
            try {
                ScreenshotRecorder.takeScreenshot(target, image -> {
                    try (image) { callback.accept(image.copyPixelsArgb()); }
                    finally { dispose(); }
                });
            } finally { GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, rowLength); }
        }
    }

    private static final class StructureView implements BlockRenderView {
        private final int width;
        private final int height;
        private final int length;
        private final List<String> palette;
        private final SceneStructure structure;
        private final BlockState[] states;

        private it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap sparse;
        StructureView(Building card, BuildingThumbnail.Geometry data) {
            width=card.width();height=card.height();length=card.depth();
            palette=data.palette();
            structure=null;
            states=new BlockState[palette.size()];
            sparse=new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap(data.positions(),data.materials());
            sparse.defaultReturnValue(-1);
        }
        StructureView(SceneStructure structure) {
            width = structure.size().width();
            height = structure.size().height();
            length = structure.size().length();
            palette = structure.palette();
            this.structure = structure;
            states = new BlockState[palette.size()];
        }

        private BlockState stateAt(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= width || y >= height || z >= length) return Blocks.AIR.getDefaultState();
            int id = sparse==null?structure.paletteIndex((y * length + z) * width + x):sparse.get((z * height + y) * width + x);
            if(id<0)return Blocks.AIR.getDefaultState();
            BlockState state = states[id];
            if (state == null) states[id] = state = parse(id);
            return state;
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
