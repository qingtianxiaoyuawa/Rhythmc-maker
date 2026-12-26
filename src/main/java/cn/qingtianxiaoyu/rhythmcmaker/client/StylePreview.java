package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.StyleArchive;
import cn.qingtianxiaoyu.rhythmcmaker.TrackStyle;
import imgui.ImGui;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

/** Orthographic voxel view. All drawing uses the current ImGui viewport and child clip. */
final class StylePreview {
    private record Cube(float x,float y,float z,float depth,int color) {}
    private float angle=2.46f;
    private TrackStyle cached;
    private Size size;
    private List<Cube> model;
    private void build(TrackStyle style,Size next) {
        cached=style;size=next;
        model=new ArrayList<>();
        float sin=(float)Math.sin(angle),cos=(float)Math.cos(angle);
        for(int i=-2;i<9;i++) {
            Part part=i==-2?Part.START:i==-1?Part.PLAY:Part.at(i,4);
            Key k=new Key(size,part);
            var blocks=style.get(k).blocks();
            for(int j=0;j<blocks.size();j++) {
                var b=blocks.get(j);
                if(b.isAir()) continue;
                float x=j%k.w()-k.w()/2+(part==Part.PLAY?1:-1)*(k.w()+2)*.5f;
                float y=j/(k.w()*k.d())+(part.platform()?1:0);
                float z=part.platform()?j/k.w()%5+2:1-i;
                int color=StyleArchive.color(b);
                model.add(new Cube(x,y,z,(x*sin+z*cos)*.8f+y*.6f,color==0?0xc1e8ed:color));
            }
        }
        model.sort(Comparator.comparingDouble(Cube::depth));
    }
    private static int shade(int rgb,float n) {
        return ImGui.getColorU32((rgb>>16&255)/255f*n,(rgb>>8&255)/255f*n,(rgb&255)/255f*n,1);
    }
    void draw(TrackStyle style,Size next,float height) {
        float w=Math.max(1,ImGui.getContentRegionAvailX());
        float left=ImGui.getCursorScreenPosX(), top=ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##orbit",w,height);
        if(ImGui.isItemActive() && ImGui.isMouseDragging(0)){
            angle+=ImGui.getMouseDragDeltaX()*.012f;
            ImGui.resetMouseDragDelta();
            cached=null;
        }
        if(cached!=style || !next.equals(size))build(style,next);
        var draw=ImGui.getWindowDrawList();
        draw.addRectFilled(left,top,left+w,top+height,0xff24190e,6);
        float sin=(float)Math.sin(angle),cos=(float)Math.cos(angle);
        float span=2*size.width()+8;
        float unit=Math.min((w-14)/(span*Math.abs(cos)+15*Math.abs(sin)),(height-12)/(8+.6f*(span*Math.abs(sin)+15*Math.abs(cos))));
        if(unit<=0)return;
        float ax=cos*unit,ay=.6f*sin*unit,bx=-sin*unit,by=.6f*cos*unit,h=.8f*unit;
        for(var cube:model) {
            float x=left+w*.5f+cube.x*ax+(cube.z+1.5f)*bx;
            float y=top+height*.5f+cube.x*ay+(cube.z+1.5f)*by-(cube.y-(size.height()+2)*.5f)*h;
            float x0=x-(ax+bx)*.5f,y0=y-(ay+by)*.5f;
            float sx=x0+(sin>0?ax:0),sy=y0+(sin>0?ay:0);
            draw.addQuadFilled(sx,sy,sx+bx,sy+by,sx+bx,sy+by-h,sx,sy-h,shade(cube.color,.65f));
            sx=x0+(cos>0?bx:0);sy=y0+(cos>0?by:0);
            draw.addQuadFilled(sx,sy,sx+ax,sy+ay,sx+ax,sy+ay-h,sx,sy-h,shade(cube.color,.82f));
            draw.addQuadFilled(x0,y0-h,x0+ax,y0+ay-h,x0+ax+bx,y0+ay+by-h,x0+bx,y0+by-h,shade(cube.color,1));
        }
    }
}
