package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(KeyBinding.class)
abstract class KeyBindingMixin {
    @Inject(method = "wasPressed", at = @At("RETURN"))
    private void rhythmcMaker$captureUseClick(CallbackInfoReturnable<Boolean> callback) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (callback.getReturnValue() && (Object) this == client.options.useKey) {
            RhythmcMakerClient.captureUseClick();
        }
    }
}
