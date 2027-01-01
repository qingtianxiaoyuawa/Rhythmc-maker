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
        var screen = ImGui.getMainViewport();
        var io = ImGui.getIO();
        float sx=io.getDisplayFramebufferScaleX(), sy=io.getDisplayFramebufferScaleY();
        var crop = PreviewCrop.cover(view.width()*sx,view.height()*sy,
                Math.round(screen.getSizeX()*sx),Math.round(screen.getSizeY()*sy));
        var actual=StageFrame.projection(view.right()-view.width()/2,view.top()+view.height()/2,
                .5*view.width()/(1-2*crop.minU()),.5*view.height()/(1-2*crop.minV()));
        if(actual!=null)return actual;
        var camera = client.gameRenderer.getCamera();
        var q = new org.joml.Quaterniond(camera.getRotation()).normalize();
        var p = camera.getCameraPos();
        var x = q.transform(new Vector3d(1,0,0));
        var y = q.transform(new Vector3d(0,1,0));
        var z = q.transform(new Vector3d(0,0,-1));
        var ndc = client.gameRenderer.project(p.add(x.x+y.x+z.x,x.y+y.y+z.y,x.z+y.z+z.z));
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
    private Vector2d slope(Vector3d p,Vector3d axis) {
        var screen = project(p);
        double dz = axis.dot(forward);
        return new Vector2d(fx*axis.dot(right)-(screen.x-cx)*dz,
                -fy*axis.dot(up)-(screen.y-cy)*dz);
    }
    private double weight(Vector2d slope,Vector3d axis) {
        double t=Math.clamp((slope.length()/Math.max(1e-9,fy*axis.length())-.14)/.22,0,1);
        return t*t*(3-2*t);
    }
    // Shorten the projected arrow through end-on views instead of snapping to a diagonal.
    Vector2d arrow(Vector3d p,Vector3d axis) {
        var projected=slope(p,axis);
        double k=weight(projected,axis);
        var depth=new Vector2d(1,-1).normalize().mul(axis.dot(forward)<0?-1:1);
        if(k==0)return depth;
        return depth.lerp(projected.normalize(),k);
    }
    Vector2d axisDirection(Vector3d p,Vector3d axis) {
        var arrow=arrow(p,axis);
        return arrow.lengthSquared()<1e-10 ? new Vector2d(0,-1) : arrow.normalize();
    }

    /** Invert perspective along one straight axis, including foreshortening off centre. */
    double axisDelta(Vector3d p,Vector3d axis,Vector2d pixels) {
        double z = depth(p), dz = axis.dot(forward);
        var slope = slope(p,axis);
        double blend=weight(slope,axis);
        double along=pixels.dot(axisDirection(p,axis));
        double depth=along*z/(fy*axis.length());
        if(blend==0)return depth;
        double k = along/slope.length();
        return depth*(1-blend)+blend*z*k/Math.max(.15,1-dz*k);
    }
}
