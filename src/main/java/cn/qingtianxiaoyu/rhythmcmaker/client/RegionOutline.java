package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.Point;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

/** Short-lived world gizmos. Only the six outer faces carry a grid. */
final class RegionOutline {
    private RegionOutline() {}
    static final int A = 0xff63efad, B = 0xff77afff, TARGET = 0xff86f5ff, INVALID = 0xffff735e;
    private static final int MAX_DIVISIONS = 16;

    static void selection(double x,double y,double z,double X,double Y,double Z,boolean locked,boolean scene,int divisions){
        int tint=scene?0xa183ff:0x3fdffd;
        int grid=0x49000000|tint;
        int frame=(locked?0xcf000000:0x85000000)|tint;
        double e=.012;
        // Each ring contributes four lines. Align long track selections with the beat grid.
        int sx=step(X-x), sy=step(Y-y), sz=step(Z-z);
        if(divisions>0 && Z-z>MAX_DIVISIONS)sz=Math.ceilDiv(sz,divisions)*divisions;
        for(double u=x+sx;u<X;u+=sx)ring(0,u,y-e,z-e,Y+e,Z+e,grid);
        for(double v=y+sy;v<Y;v+=sy)ring(1,v,z-e,x-e,Z+e,X+e,grid);
        double first=divisions>0 && sz>1?z+1+Math.floorMod(-4-(int)z,sz):z+sz;
        for(double w=first;w<Z;w+=sz)ring(2,w,x-e,y-e,X+e,Y+e,grid);
        frame(x-e,y-e,z-e,X+e,Y+e,Z+e,frame,locked?1.8f:1.3f,.28,locked?0xffeefaff:0xffb6eafa);
    }

    static void destination(double x,double y,double z,double X,double Y,double Z,RegionPlacement move,Point axis,boolean invalid){
        int color=invalid?INVALID:0xffffbd48;
        double u=x+move.x(),v=y+move.y(),w=z+move.z(),U=X+move.x(),V=Y+move.y(),W=Z+move.z();
        frame(u-.035,v-.035,w-.035,U+.035,V+.035,W+.035,color,2.3f,.34,invalid?INVALID:0xfffff0af);
        double a=axis.x()==0?(u+U)/2:axis.x()>0?U:u;
        double b=axis.y()==0?(v+V)/2:axis.y()>0?V:v;
        double c=axis.z()==0?(w+W)/2:axis.z()>0?W:w;
        double i=a+axis.x(),j=b+axis.y(),k=c+axis.z();
        line(a,b,c,i,j,k,color,3);
        for(double sign:new double[]{-.21,.21}){
            line(i,j,k,i-.32*axis.x()+sign*axis.z(),j-.32*axis.y()+sign*axis.x(),k-.32*axis.z()+sign*axis.y(),color,3);
        }
    }

    private static int step(double size){
        return Math.max(1,(int)Math.ceil(size/MAX_DIVISIONS));
    }

    static void marker(Point p,int color,boolean cursor){
        if(p==null)return;
        double e=cursor?.046:.026;
        frame(p.x()-e,p.y()-e,p.z()-e,p.x()+1+e,p.y()+1+e,p.z()+1+e,
                (color & 0xffffff) | (cursor?0xb5000000:0xe0000000),2.0f,cursor?.21:.31,color);
    }

    private static void frame(double x,double y,double z,double X,double Y,double Z,int color,float width,double cap,int tip){
        for(int i=0;i<8;i++){
            boolean left=(i&1)==0, bottom=(i&2)==0, near=(i&4)==0;
            double u=left?x:X, v=bottom?y:Y, w=near?z:Z;
            if(left)line(u,v,w,X,v,w,color,width);
            if(bottom)line(u,v,w,u,Y,w,color,width);
            if(near)line(u,v,w,u,v,Z,color,width);
            line(u,v,w,u+(left?cap:-cap),v,w,tip,3.5f);
            line(u,v,w,u,v+(bottom?cap:-cap),w,tip,3.5f);
            line(u,v,w,u,v,w+(near?cap:-cap),tip,3.5f);
        }
    }

    private static void ring(int axis,double at,double u,double v,double U,double V,int color){
        if(axis==0){
            line(at,u,v,at,U,v,color,1);line(at,u,V,at,U,V,color,1);
            line(at,u,v,at,u,V,color,1);line(at,U,v,at,U,V,color,1);
        }else if(axis==1){
            line(v,at,u,V,at,u,color,1);line(v,at,U,V,at,U,color,1);
            line(v,at,u,v,at,U,color,1);line(V,at,u,V,at,U,color,1);
        }else{
            line(u,v,at,U,v,at,color,1);line(u,V,at,U,V,at,color,1);
            line(u,v,at,u,V,at,color,1);line(U,v,at,U,V,at,color,1);
        }
    }

    private static void line(double x,double y,double z,double X,double Y,double Z,int color,float width){
        var start=new Vec3d(x,y,z);
        var end=new Vec3d(X,Y,Z);
        if(width>1 && width<2)GizmoDrawing.line(start,end,0x33091726,width+1).ignoreOcclusion();
        GizmoDrawing.line(start,end,color,width).ignoreOcclusion();
    }
}
