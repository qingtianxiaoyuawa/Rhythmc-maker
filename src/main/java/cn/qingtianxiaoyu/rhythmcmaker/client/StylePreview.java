package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.client.texture.GlTexture;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import cn.qingtianxiaoyu.rhythmcmaker.TrackStyle;
import imgui.ImGui;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

/** Orthographic voxel view. All drawing uses the current ImGui viewport and child clip. */
final class StylePreview {
    private static final float HOME=2.46f;
    private record Cube(int x,int y,int z,List<BakedQuad> faces) {}
    private record Face(BakedQuad quad,float depth,int shade,float[] xy) {}
    private float angle=HOME, tilt=.53f, zoom=1;
    private TrackStyle cached;
    private Size size;
    private final Map<BlockState,BlockStateModel> models=new IdentityHashMap<>();
    private final List<Cube> cubes=new ArrayList<>();
    private final List<Face> visible=new ArrayList<>();
    private float minX,minY,maxX,maxY;

    private void build(TrackStyle style,Size next) {
        cached=style;size=next;
        cubes.clear();models.clear();
        var renderer=MinecraftClient.getInstance().getBlockRenderManager();
        for(int i=-1;i<9;i++) {
            Part part=i==-1?Part.START:Part.at(i,4);
            Key k=new Key(size,part);
            var blocks=style.get(k).blocks();
            for(int j=0;j<blocks.size();j++) {
                var state=i==0 && k.frameCell(j)?style.get(k).marker(j):blocks.get(j);
                if(state.isAir())continue;
                int x=j%k.w()-k.w()/2;
                int y=j/(k.w()*k.d())+(part.platform()?1:0);
                int z=part.platform()?j/k.w()%5+2:1-i;
                var model=models.computeIfAbsent(state,renderer::getModel);
                var faces=new ArrayList<BakedQuad>();
                var seed=Random.create(state.getRenderingSeed(new BlockPos(x,y,z)));
                for(var piece:model.getParts(seed)) {
                    for(var d:Direction.values())faces.addAll(piece.getQuads(d));
                    faces.addAll(piece.getQuads(null));
                }
                cubes.add(new Cube(x,y,z,faces));
            }
        }
        project();
    }

    // Use the model's per-vertex UVs so end grain, rotated faces and animated sprites follow the live atlas.
    private void project() {
        float sin=(float)Math.sin(angle),cos=(float)Math.cos(angle);
        float up=(float)Math.sin(tilt),flat=(float)Math.cos(tilt);
        minX=minY=Float.POSITIVE_INFINITY;
        maxX=maxY=Float.NEGATIVE_INFINITY;
        visible.clear();
        for(var cube:cubes)for(var q:cube.faces){
            Direction d=q.face();
            if((d.getOffsetX()*sin+d.getOffsetZ()*cos)*flat+d.getOffsetY()*up<=0)continue;
            float[] xy=new float[8];
            float depth=0;
            for(int i=0;i<4;i++){
                var v=q.getPosition(i);
                float x=cube.x+v.x(),y=cube.y+v.y(),z=cube.z+v.z();
                float u=x*cos-z*sin, f=x*sin+z*cos, h=f*up-y*flat;
                xy[i*2]=u;xy[i*2+1]=h;
                minX=Math.min(minX,u);maxX=Math.max(maxX,u);
                minY=Math.min(minY,h);maxY=Math.max(maxY,h);
                depth+=f*flat+y*up;
            }
            float light=switch(d.getAxis()){case X->.76f;case Z->.9f;case Y->1f;};
            visible.add(new Face(q,depth,ImGui.getColorU32(light,light,light,1),xy));
        }
        visible.sort(Comparator.comparingDouble(Face::depth));
    }
    private static float u(BakedQuad q,int i){return Vector2f.getX(q.getTexcoords(i));}
    private static float v(BakedQuad q,int i){return Vector2f.getY(q.getTexcoords(i));}

    private boolean warned;
    void draw(TrackStyle style,Size next,float height) {
        try {
            render(style,next,height);
            warned=false;
        } catch(RuntimeException e) {
            // A broken model must not tear down ImGui's active group or its parent window.
            if(!warned)org.slf4j.LoggerFactory.getLogger("Maker/Preview").warn("Cannot render track sample",e);
            warned=true;
            cached=null;
            ImGui.textDisabled("无法载入样板材质，请检查资源包");
        }
    }
    private void render(TrackStyle style,Size next,float height) {
        var mc=MinecraftClient.getInstance();
        float w=Math.max(1,ImGui.getContentRegionAvailX());
        float left=ImGui.getCursorScreenPosX(), top=ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##orbit",w,height);
        var io=ImGui.getIO();
        if(ImGui.isItemHovered() && Float.isFinite(io.getMouseWheel()) && io.getMouseWheel()!=0){
            zoom=Math.clamp(zoom*(float)Math.pow(1.14,io.getMouseWheel()),.4f,4f);
            io.setMouseWheel(0);
        }
        boolean moved=false;
        if(ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)){
            angle=HOME;tilt=.53f;zoom=1;moved=true;
        } else if(ImGui.isItemActive() && ImGui.isMouseDragging(0)){
            angle+=ImGui.getMouseDragDeltaX()*.012f;
            tilt=Math.clamp(tilt+ImGui.getMouseDragDeltaY()*.008f,-1.52f,1.52f);
            ImGui.resetMouseDragDelta();moved=true;
        }
        if(cached!=style || !next.equals(size) ||
                models.entrySet().stream().anyMatch(e->mc.getBlockRenderManager().getModel(e.getKey())!=e.getValue()))
            build(style,next);
        else if(moved)project();
        var draw=ImGui.getWindowDrawList();
        draw.addRectFilled(left,top,left+w,top+height,0xff251a10,6);
        float unit=zoom*Math.min((w-24)/(maxX-minX),(height-24)/(maxY-minY));
        if(unit<=0 || visible.isEmpty())return;
        float x=left+(w-(maxX+minX)*unit)*.5f,y=top+(height-(maxY+minY)*unit)*.5f;
        draw.pushClipRect(left,top,left+w,top+height,true);
        int bound=-1;
        try {
            for(var face:visible) {
                var q=face.quad;
                var atlas=mc.getTextureManager().getTexture(q.sprite().getAtlasId());
                if(atlas==null || !(atlas.getGlTexture() instanceof GlTexture texture))continue;
                int id=texture.getGlId();
                if(bound!=id){
                    if(bound!=-1)draw.popTextureId();
                    draw.pushTextureId(id);bound=id;
                }
                float[] p=face.xy;
                draw.addImageQuad(id,x+p[0]*unit,y+p[1]*unit,x+p[2]*unit,y+p[3]*unit,
                        x+p[4]*unit,y+p[5]*unit,x+p[6]*unit,y+p[7]*unit,
                        u(q,0),v(q,0),u(q,1),v(q,1),u(q,2),v(q,2),u(q,3),v(q,3),face.shade);
            }
        } finally {
            if(bound!=-1)draw.popTextureId();
            draw.popClipRect();
        }
    }
}
