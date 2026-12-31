package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
abstract class MouseMixin {
    // Consume the vanilla deltas normally, but withhold look input while the camera is driven.
    @org.spongepowered.asm.mixin.injection.ModifyArgs(method="updateMouse",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"))
    private void rhythmcMaker$autoLook(org.spongepowered.asm.mixin.injection.invoke.arg.Args args){
        if(cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient.auto()){args.set(0,0d);args.set(1,0d);}
    }
    @Inject(method = "onMouseScroll(JDD)V", at = @At("HEAD"), cancellable = true)
    private void rhythmcMaker(long window, double horizontal, double vertical, CallbackInfo callback) {
        if (cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient.active())return;
        if (cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.scroll(vertical) || RhythmcMakerClient.consumePlaybackStartScroll(vertical)) callback.cancel();
    }
}
