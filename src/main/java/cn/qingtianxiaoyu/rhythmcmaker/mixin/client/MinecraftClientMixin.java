package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.EffectTrackScreen;
import cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient;
import cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient;
import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Renders the editor after Minecraft presents its main framebuffer. */
@Mixin(MinecraftClient.class)
abstract class MinecraftClientMixin {
    @Inject(method="render(Z)V",at=@At("HEAD"))
    private void rhythmcMaker$trialFrame(boolean tick,CallbackInfo ci){PlayTestClient.frame();}

    @Inject(method="openGameMenu",at=@At("HEAD"),cancellable=true)
    private void rhythmcMaker$trialPause(boolean pauseOnly,CallbackInfo ci){
        if(PlayTestClient.pause())ci.cancel();
    }
    @Inject(method = "handleInputEvents", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$blockEditorGameplayInput(CallbackInfo callback) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$blockEditorAttack(CallbackInfoReturnable<Boolean> callback) {
        if (PlayTestClient.attack() || RegionClient.click(false,true) || RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.setReturnValue(false);
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$blockEditorUse(CallbackInfo callback) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$openNoteEditor(CallbackInfo callback) {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean freshClick = RhythmcMakerClient.consumeUseClick();
        if (PlayTestClient.use(freshClick) || cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.use(freshClick) || RegionClient.click(true,freshClick) || RhythmcMakerClient.handleSceneSettingsUse(client, freshClick)
                || freshClick && RhythmcMakerClient.tryOpenNoteEditor(client)) callback.cancel();
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$blockEditorBreaking(boolean breaking, CallbackInfo callback) {
        if (PlayTestClient.active() || RegionClient.held()) { callback.cancel(); return; }
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) callback.cancel();
    }

    @Inject(
            method = "render(Z)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gl/Framebuffer;blitToScreen()V",
                    shift = At.Shift.AFTER
            )
    )
    private void rhythmcMaker$renderEffectEditor(boolean tick, CallbackInfo callback) {
        if (MinecraftClient.getInstance().currentScreen instanceof EffectTrackScreen editor) {
            editor.presentPreview(MinecraftClient.getInstance());
        }
        RhythmcMakerClient.presentTrackEditorPreview(MinecraftClient.getInstance());
        ImGuiRuntime.renderPendingDrawData();
    }
}
