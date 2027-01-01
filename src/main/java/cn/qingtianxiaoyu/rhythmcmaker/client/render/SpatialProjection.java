package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImGui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector2d;
import org.joml.Vector3d;

/** A frozen camera for a gesture. All pixel measurements are in ImGui coordinates. */
record SpatialProjection(Vector3d eye, Vector3d right, Vector3d up, Vector3d forward,
                         double cx, double cy, double fx, double fy) {
    static Vector3d vec(Vec3d v) { return new Vector3d(v.x,v.y,v.z); }
    static SpatialProjection capture(MinecraftClient client, EffectPreviewViewport view) {
        var camera = client.gameRenderer.getCamera();
        var q = new org.joml.Quaterniond(camera.getRotation());
        var p = camera.getCameraPos();
        var x = q.transform(new Vector3d(1,0,0));
        var y = q.transform(new Vector3d(0,1,0));
        var z = q.transform(new Vector3d(0,0,-1));
        // Sample the game's own projection once, not once per edge or firework.
        var ndc = client.gameRenderer.project(p.add(x.x+y.x+z.x,x.y+y.y+z.y,x.z+y.z+z.z));
        var screen = ImGui.getMainViewport();
        var io = ImGui.getIO();
        float sx=io.getDisplayFramebufferScaleX(), sy=io.getDisplayFramebufferScaleY();
        var crop = PreviewCrop.cover(view.width()*sx,view.height()*sy,
                Math.round(screen.getSizeX()*sx),Math.round(screen.getSizeY()*sy));
        return new SpatialProjection(vec(p),x,y,z,view.right()-view.width()/2,view.top()+view.height()/2,
                .5*view.width()*ndc.x/(1-2*crop.minU()),.5*view.height()*ndc.y/(1-2*crop.minV()));
    }

    double depth(Vector3d world) { return new Vector3d(world).sub(eye).dot(forward); }
    Vector2d project(Vector3d world) {
        var delta = new Vector3d(world).sub(eye);
        double z = delta.dot(forward);
        if (z < .05) return null;
        var p = new Vector2d(cx + fx*delta.dot(right)/z, cy - fy*delta.dot(up)/z);
        return p.isFinite() ? p : null;
    }

    Vector3d plane(double dx,double dy,double depth) {
        return new Vector3d(right).mul(dx*depth/fx).fma(-dy*depth/fy,up);
    }
    // The displayed arrow and its inverse must switch to the depth handle together.
    private Vector2d slope(Vector3d p,Vector3d axis) {
        var screen = project(p);
        double dz = axis.dot(forward);
        var slope = new Vector2d(fx*axis.dot(right)-(screen.x-cx)*dz,
                -fy*axis.dot(up)-(screen.y-cy)*dz);
        return slope.length()<fy*axis.length()*.14 ? null : slope;
    }
    Vector2d axisDirection(Vector3d p,Vector3d axis) {
        var slope = slope(p,axis);
        return slope!=null ? slope.normalize() : new Vector2d(1,-1).normalize().mul(axis.dot(forward)<0?-1:1);
    }

    /** Invert perspective along one straight axis, including foreshortening off centre. */
    double axisDelta(Vector3d p,Vector3d axis,Vector2d pixels) {
        double z = depth(p), dz = axis.dot(forward);
        var slope = slope(p,axis);
        if (slope==null)
            return pixels.dot(axisDirection(p,axis))*z/(fy*axis.length());
        double k = slope.dot(pixels)/slope.lengthSquared();
        return z*k/Math.max(.15,1-dz*k);
    }
}
