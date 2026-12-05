package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.NoteEditScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.DisplayEntityRenderer;
import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.entity.decoration.DisplayEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisplayEntityRenderer.class)
abstract class NoteDisplayRendererMixin {
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/decoration/DisplayEntity;Lnet/minecraft/client/render/entity/state/DisplayEntityRenderState;F)V", at = @At("TAIL"))
    private void rhythmcMaker$previewDrag(DisplayEntity entity, DisplayEntityRenderState state, float tickProgress, CallbackInfo callback) {
        if (cn.qingtianxiaoyu.rhythmcmaker.client.EditorNotePreview.replaces(entity)) state.displayRenderState = null;
        else if (MinecraftClient.getInstance().currentScreen instanceof NoteEditScreen screen) screen.applyDragPreview(entity, state);
    }
}