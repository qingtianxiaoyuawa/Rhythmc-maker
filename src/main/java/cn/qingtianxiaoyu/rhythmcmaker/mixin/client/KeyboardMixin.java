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
        if (cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient.active()){
            var client=net.minecraft.client.MinecraftClient.getInstance();
            var options=client.options;
            if(client.currentScreen==null && action!=0 && (options.dropKey.matchesKey(input)
                    || options.swapHandsKey.matchesKey(input) || options.inventoryKey.matchesKey(input)
                    || options.pickItemKey.matchesKey(input)))callback.cancel();
            return;
        }
        if (cn.qingtianxiaoyu.rhythmcmaker.client.QuickTools.key(action,input)
                || cn.qingtianxiaoyu.rhythmcmaker.client.TrackGuideRenderer.key(action,input)
                || cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.key(action,input)
                || cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.key(window, action, input) || RhythmcMakerClient.handleFlightSpeedKey(window, action, input)) callback.cancel();
    }
}
