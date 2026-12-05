package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.EffectTrackScreen;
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
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$hideEditorHud(DrawContext context, RenderTickCounter tickCounter, CallbackInfo callback) {
        var screen = MinecraftClient.getInstance().currentScreen;
        if (screen instanceof EffectTrackScreen || RhythmcMakerClient.shouldHideStartChartHud(screen)) callback.cancel();
    }
}
