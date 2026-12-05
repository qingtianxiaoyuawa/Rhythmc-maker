package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;

import java.util.Collection;

final class NoteTargetResolver {
    private static final String NOTE_TAG_PREFIX = "rhythmc_note:";

    private static final Box MODEL_BOUNDS = new Box(0, 0, 0, 1, 1, 1);

    private NoteTargetResolver() {
    }

    static Reference resolve(MinecraftClient client, ChartManifest chart) {
        if (client.player == null || chart == null) return null;
        String chartId = chart.id;
        HitResult target = client.crosshairTarget;
        if (target instanceof EntityHitResult entityHit && !(entityHit.getEntity() instanceof DisplayEntity)) {
            String noteId = resolveNoteId(entityHit.getEntity(), chartId);
            if (noteId != null) return new Reference(chartId, noteId, 0, 0, 0, entityHit.getEntity(), target);
        }
        Reference displayTarget = resolveDisplayTarget(client, chart, target);
        if (displayTarget != null) return displayTarget;
        if (target instanceof BlockHitResult blockHit) {
            BlockPos hitPosition = blockHit.getBlockPos();
            return new Reference(chartId, null, hitPosition.getX(), hitPosition.getY(), hitPosition.getZ(), null, target);
        }
        return null;
    }

    private static Reference resolveDisplayTarget(MinecraftClient client, ChartManifest chart, HitResult target) {
        if (client.world == null || client.player == null) return null;
        float tickProgress = client.getRenderTickCounter().getTickProgress(false);
        Vec3d origin = client.gameRenderer.getCamera().getCameraPos();
        Vec3d direction = client.player.getRotationVec(tickProgress);
        double reach = client.player.getBlockInteractionRange();
        var displays = client.world.getEntitiesByClass(DisplayEntity.BlockDisplayEntity.class,
                new Box(origin, origin).expand(reach + 6.0), entity -> hasNoteBinding(entity, chart.id));
        double nearest = target instanceof BlockHitResult blockHit && target.getType() == HitResult.Type.BLOCK
                ? Math.min(reach, origin.distanceTo(blockHit.getPos())) : reach;
        Vec3d end = origin.add(direction.multiply(nearest));
        Reference result = null;
        for (var display : displays) {
            String noteId = resolveNoteId(display, chart.id);
            var state = display.getRenderState();
            if (noteId == null || state == null) continue;
            var transform = state.transformation().interpolate(display.getLerpProgress(tickProgress));
            // Editor note displays are fixed, so use the same entity rotation as their renderer.
            Matrix4f model = new Matrix4f().rotationYXZ((float) Math.toRadians(-display.getLerpedYaw(tickProgress)),
                    (float) Math.toRadians(display.getLerpedPitch(tickProgress)), 0).mul(transform.getMatrix());
            double distance = modelHitDistance(display.getLerpedPos(tickProgress), model, origin, end);
            if (distance <= nearest && (result == null || distance < nearest)) {
                nearest = distance;
                result = new Reference(chart.id, noteId, 0, 0, 0, display, target);
            }
        }
        return result;
    }

    static double modelHitDistance(Vec3d anchor, Matrix4fc model, Vec3d origin, Vec3d end) {
        // Test in model space: a rotated thin note does not fill its world-space bounding box.
        Matrix4f inverse = model.invertAffine(new Matrix4f());
        Vector3f from = inverse.transformPosition(origin.subtract(anchor).toVector3f());
        Vector3f to = inverse.transformPosition(end.subtract(anchor).toVector3f());
        if (!from.isFinite() || !to.isFinite()) return Double.POSITIVE_INFINITY;
        Vec3d localOrigin = new Vec3d(from.x, from.y, from.z);
        Vec3d localEnd = new Vec3d(to.x, to.y, to.z);
        if (MODEL_BOUNDS.contains(localOrigin)) return 0;
        var hit = MODEL_BOUNDS.raycast(localOrigin, localEnd);
        // An affine transform preserves the ray parameter even under nonuniform scale.
        return hit.isEmpty() ? Double.POSITIVE_INFINITY : origin.distanceTo(end)
                * (localOrigin.distanceTo(hit.get()) / localOrigin.distanceTo(localEnd));
    }

    record Reference(String chartId, String noteId, int x, int y, int z, Entity entity, HitResult hitResult) {}

    static String resolveNoteId(Entity entity, String chartId) {
        return resolveNoteId(entity.getCommandTags(), entity.getCustomName() == null ? null : entity.getCustomName().getString(), chartId);
    }

    static String resolveNoteId(Collection<String> commandTags, String customName, String chartId) {
        String noteId = commandTags.stream()
                .filter(tag -> tag.startsWith(NOTE_TAG_PREFIX + chartId + ":"))
                .map(tag -> tag.substring((NOTE_TAG_PREFIX + chartId + ":").length()))
                .findFirst().orElse(null);
        if (noteId == null && customName != null) {
            String prefix = "rhythmc_note_ref:" + chartId + ":";
            if (customName.startsWith(prefix)) noteId = customName.substring(prefix.length());
        }
        return noteId == null || noteId.isBlank() ? null : noteId;
    }

    private static boolean hasNoteBinding(Entity entity, String chartId) {
        String prefix = NOTE_TAG_PREFIX + chartId + ":";
        if (entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix))) return true;
        return entity.getCustomName() != null
                && entity.getCustomName().getString().startsWith("rhythmc_note_ref:" + chartId + ":");
    }

}
