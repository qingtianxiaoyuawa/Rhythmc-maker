package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.entity.state.TextDisplayEntityRenderState;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import java.util.HashMap;
import java.util.Map;

/** Client render thread only. References live from world extraction through the same frame's UI. */
public final class StageFrame {
    private StageFrame() {}
    private static final Map<String,TextDisplayEntityRenderState> captions=new HashMap<>();
    private static Matrix4d clip;
    private static Vector3d eye;

    public static void clear(){
        clip=null;
        captions.clear();
    }
    public static void camera(Camera camera,Matrix4f view,Matrix4f projection){
        eye=SpatialProjection.vec(camera.getCameraPos());
        clip=new Matrix4d(projection).mul(new Matrix4d(view));
    }
    public static void caption(int entityId,TextDisplayEntityRenderState state){
        String id=RhythmcMaker.stageCaptionId(entityId);
        if(id!=null)captions.put(id,state);
    }
    static TextDisplayEntityRenderState caption(String id){return captions.get(id);}
    static SpatialProjection projection(double cx,double cy,double halfW,double halfH){
        return clip==null?null:projection(clip,eye,cx,cy,halfW,halfH);
    }
    static SpatialProjection projection(Matrix4d m,Vector3d camera,double cx,double cy,double halfW,double halfH){
        // Rows X, Y and W of the homogeneous projection. Account for camera bob translation as well.
        var right=new Vector3d(m.m00(),m.m10(),m.m20());
        var up=new Vector3d(m.m01(),m.m11(),m.m21());
        var forward=new Vector3d(m.m03(),m.m13(),m.m23());
        double x=right.length(),y=up.length(),z=forward.length();
        var basis=new org.joml.Matrix3d(right,up,forward).transpose();
        if(Math.abs(basis.determinant())<1e-10)return null;
        var offset=basis.invert().transform(new Vector3d(-m.m30(),-m.m31(),-m.m33()));
        return new SpatialProjection(offset.add(camera),right.div(x),up.div(y),forward.div(z),
                cx,cy,halfW*x/z,halfH*y/z);
    }
}
