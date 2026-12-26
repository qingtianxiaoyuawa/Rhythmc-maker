package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import net.minecraft.client.Keyboard;
import net.minecraft.client.input.KeyInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
abstract class KeyboardMixin {
    @Inject(method = "onKey(JILnet/minecraft/client/input/KeyInput;)V", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker$flightSpeed(long window, int action, KeyInput input, CallbackInfo callback) {
        if (cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.key(action,input)
                || cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.key(window, action, input) || RhythmcMakerClient.handleFlightSpeedKey(window, action, input)) callback.cancel();
    }
}
