package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps vanilla screen effects and the held item out of the editor preview. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    // After the client tick and mouse update, before this frame's camera is computed.
    @Inject(method="render",at=@At("HEAD"))
    private void rhythmcMaker$trialFrame(net.minecraft.client.render.RenderTickCounter counter, boolean tick, CallbackInfo ci) {
        cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient.frame(counter.getTickProgress(false));
    }

    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void rhythmcMaker$beginStageFrame(net.minecraft.client.render.RenderTickCounter counter, CallbackInfo ci) {
        cn.qingtianxiaoyu.rhythmcmaker.client.render.StageFrame.clear();
    }

    // Read the actual scene matrices, including the interpolated FOV and view effects, before GUI extraction.
    @org.spongepowered.asm.mixin.injection.ModifyArgs(method = "renderWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/WorldRenderer;render(Lnet/minecraft/client/util/memory/ObjectAllocator;Lnet/minecraft/client/render/RenderTickCounter;ZLnet/minecraft/client/render/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V"))
    private void rhythmcMaker$stageProjection(org.spongepowered.asm.mixin.injection.invoke.arg.Args args) {
        if (RhythmcMakerClient.isStudioStageView())
            cn.qingtianxiaoyu.rhythmcmaker.client.render.StageFrame.camera(args.get(3), args.get(4), args.get(5));
    }

    @Inject(method = "renderBlur", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$disableEditorBlur(CallbackInfo callback) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }

    @Inject(method = "renderHand(FZLorg/joml/Matrix4f;)V", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$hidePreviewHand(float tickDelta, boolean render, Matrix4f matrix, CallbackInfo callback) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }
}
