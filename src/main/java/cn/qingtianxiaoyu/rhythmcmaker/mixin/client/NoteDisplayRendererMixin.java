package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.CaptionFrames;
import cn.qingtianxiaoyu.rhythmcmaker.client.NoteEditScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.DisplayEntityRenderer;
import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.client.render.entity.state.TextDisplayEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.decoration.DisplayEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisplayEntityRenderer.class)
abstract class NoteDisplayRendererMixin {
    // The integrated server can release a caption after extraction but before
    // vanilla submits the glyphs and background to the render command queue.
    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/DisplayEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$checkCaption(DisplayEntityRenderState state, MatrixStack matrices,
                                            OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo callback) {
        if (state.displayRenderState != null && state instanceof TextDisplayEntityRenderState caption
                && caption.data != null && !CaptionFrames.current(caption.data.text())) callback.cancel();
    }

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/decoration/DisplayEntity;Lnet/minecraft/client/render/entity/state/DisplayEntityRenderState;F)V", at = @At("TAIL"))
    private void rhythmcMaker$previewDrag(DisplayEntity entity, DisplayEntityRenderState state, float tickProgress, CallbackInfo callback) {
        if (entity instanceof DisplayEntity.TextDisplayEntity text
                && state instanceof TextDisplayEntityRenderState caption) {
            // Vanilla copies getData() after this super call. The tracked text may
            // already be new while getData() and splitLines() still hold the old one.
            var cached = text.getData();
            if (cached != null && !CaptionFrames.current(entity.getId(), cached.text())) {
                state.displayRenderState = null;
                return;
            }
            if (cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient.isStudioStageView())
                cn.qingtianxiaoyu.rhythmcmaker.client.render.StageFrame.caption(entity.getId(),caption);
        }
        if (entity instanceof DisplayEntity.BlockDisplayEntity)
            cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient.renderDodge(entity.getId(),state);
        if (MinecraftClient.getInstance().currentScreen instanceof NoteEditScreen screen) screen.applyDragPreview(entity, state);
    }
}
