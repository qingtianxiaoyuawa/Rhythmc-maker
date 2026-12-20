package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class InGameHudMixin {
    @org.spongepowered.asm.mixin.Shadow private int titleRemainTicks;
    @org.spongepowered.asm.mixin.Shadow private void renderChat(DrawContext context, RenderTickCounter counter) { throw new AssertionError(); }
    @org.spongepowered.asm.mixin.Shadow private void renderMiscOverlays(DrawContext context, RenderTickCounter counter) { throw new AssertionError(); }
    @org.spongepowered.asm.mixin.Shadow private void renderStatusEffectOverlay(DrawContext context, RenderTickCounter counter) { throw new AssertionError(); }
    @org.spongepowered.asm.mixin.Shadow
    private void renderTitleAndSubtitle(DrawContext context, RenderTickCounter tickCounter) { throw new AssertionError(); }

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void rhythmcMaker$holdPreviewTitle(CallbackInfo ci) {
        if (RhythmcMakerClient.isEditorStageView() && !RhythmcMakerClient.isEffectEditorPlaybackRequested()
                && titleRemainTicks > 0 && titleRemainTicks < Integer.MAX_VALUE) ++titleRemainTicks; // vanilla decrements it once
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$hideEditorHud(DrawContext context, RenderTickCounter tickCounter, CallbackInfo callback) {
        cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.hud(context);
        var screen = MinecraftClient.getInstance().currentScreen;
        if (RhythmcMakerClient.shouldHideEditorHud(screen)) {
            if (RhythmcMakerClient.isEditorStageView()) {
                renderMiscOverlays(context, tickCounter);
                renderStatusEffectOverlay(context, tickCounter);
                renderTitleAndSubtitle(context, tickCounter);
                renderChat(context, tickCounter); // MESSAGE effects use vanilla chat, not a Maker toast.
                // The central viewport crops the framebuffer symmetrically; use the vanilla sprite and blend pipeline.
                if (cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight.captured())
                    context.drawGuiTexture(net.minecraft.client.gl.RenderPipelines.CROSSHAIR,
                            net.minecraft.util.Identifier.ofVanilla("hud/crosshair"),
                            (context.getScaledWindowWidth()-15)/2,(context.getScaledWindowHeight()-15)/2,15,15);
            }
            callback.cancel();
        }
    }
}
