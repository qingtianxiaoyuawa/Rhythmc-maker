package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
abstract class RegionHandMixin {
    // Vanilla has already pushed the hand pose here and pops it after drawing this stack.
    @Inject(method="renderFirstPersonItem", at=@At(value="INVOKE",
            target="Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V"))
    private void maker$axePose(AbstractClientPlayerEntity player, float delta, float pitch, Hand hand,
                               float swing, ItemStack stack, float equip, MatrixStack matrices,
                               OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
        if(!stack.isOf(RhythmcMaker.REGION_EDITOR_ITEM))return;
        double phase=(player.age%64+delta)*Math.PI/32;
        float idle=(1-swing)*(1-equip);
        matrices.translate(0,.012f*idle*(float)Math.sin(phase),0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(4*idle*(float)Math.cos(phase)));
    }
}
