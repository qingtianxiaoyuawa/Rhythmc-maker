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
    @Inject(method = "renderBlur", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$disableEditorBlur(CallbackInfo callback) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }

    @Inject(method = "renderHand(FZLorg/joml/Matrix4f;)V", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$hidePreviewHand(float tickDelta, boolean render, Matrix4f matrix, CallbackInfo callback) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }
}
