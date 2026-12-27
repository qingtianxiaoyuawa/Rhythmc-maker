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

    @org.spongepowered.asm.mixin.Shadow private net.minecraft.text.Text title, subtitle;
    @org.spongepowered.asm.mixin.Shadow private int titleFadeInTicks, titleStayTicks, titleFadeOutTicks;

    @org.spongepowered.asm.mixin.Unique
    private void rhythmcMaker$renderStageTitle(DrawContext context) {
        var player = MinecraftClient.getInstance().player;
        if (player == null) return;
        var sample = cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.stageTitle(player.getUuid());
        if (sample == null) return;
        double elapsed = 1000 * (RhythmcMakerClient.editorStageSeconds() - sample.start());
        double total = (double) sample.fadeIn() + sample.stay() + sample.fadeOut();
        if (elapsed < 0 || elapsed >= total) return;
        var main = title;
        var sub = subtitle;
        int in = titleFadeInTicks, hold = titleStayTicks, out = titleFadeOutTicks, left = titleRemainTicks;
        try {
            // Vanilla calculates opacity as a ratio. Sample in milliseconds with no world tick delta.
            title = sample.title();
            subtitle = sample.subtitle();
            titleFadeInTicks = sample.fadeIn();
            titleStayTicks = sample.stay();
            titleFadeOutTicks = sample.fadeOut();
            titleRemainTicks = (int) Math.ceil(total - elapsed);
            renderTitleAndSubtitle(context, RenderTickCounter.ZERO);
        } finally {
            title = main;
            subtitle = sub;
            titleFadeInTicks = in;
            titleStayTicks = hold;
            titleFadeOutTicks = out;
            titleRemainTicks = left;
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$hideEditorHud(DrawContext context, RenderTickCounter tickCounter, CallbackInfo callback) {
        var screen = MinecraftClient.getInstance().currentScreen;
        if (RhythmcMakerClient.shouldHideEditorHud(screen)) {
            if (RhythmcMakerClient.isEditorStageView()) {
                renderMiscOverlays(context, tickCounter);
                renderStatusEffectOverlay(context, tickCounter);
                rhythmcMaker$renderStageTitle(context);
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
