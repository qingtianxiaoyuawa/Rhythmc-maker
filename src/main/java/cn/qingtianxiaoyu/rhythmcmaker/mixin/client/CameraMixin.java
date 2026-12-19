package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies the editor preview camera without moving the player entity. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    protected abstract void setPos(Vec3d pos);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow @org.spongepowered.asm.mixin.Final private org.joml.Quaternionf rotation;
    @Shadow @org.spongepowered.asm.mixin.Final private org.joml.Vector3f horizontalPlane;
    @Shadow @org.spongepowered.asm.mixin.Final private org.joml.Vector3f verticalPlane;
    @Shadow @org.spongepowered.asm.mixin.Final private org.joml.Vector3f diagonalPlane;

    @Inject(method = "update", at = @At("TAIL"))
    private void rhythmcMaker$bindEffectPreviewCamera(World world, Entity focusedEntity, boolean thirdPerson,
                                                       boolean inverseView, float tickDelta, CallbackInfo callback) {
        if (RhythmcMakerClient.isEditorStageView()) {
            Camera camera = (Camera)(Object)this;
            var pose = cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight.pose(camera.getCameraPos(),camera.getYaw(),camera.getPitch());
            setPos(pose.position());
            setRotation(pose.yaw(),pose.pitch());
            rotation.premul(pose.rotation());
            pose.rotation().transform(horizontalPlane);
            pose.rotation().transform(verticalPlane);
            pose.rotation().transform(diagonalPlane);
            return;
        }
        if (!RhythmcMakerClient.isEffectEditorCameraLocked() && !RhythmcMakerClient.isTrackEditorCameraLocked()) return;
        setPos(RhythmcMakerClient.editorCameraPosition());
        setRotation(90.0f, 90.0f);
    }
}
