package cn.qingtianxiaoyu.rhythmcmaker.client;

import imgui.ImGui;
import imgui.ImDrawList;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.client.texture.GlTexture;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.util.math.Direction;
import java.util.*;
import static java.lang.Math.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionComposer.beats;

/** Orthographic chart view. Depth is musical time, not the player's view distance. */
final class PhraseView {
    private static final int[] COLORS={0xffffc472,0xffdf95f6,0xff83eeb3,0xff7384ff};
    private static final String[] TYPES={"TAP","LOOK","HOLD","DODGE"};
    private static final int GRID=0xff493625,INK=0xffdac3aa;
    private double yaw=.78,pitch=.5,zoom=1,scale;
    private float cx,cy;
    private record P(float x,float y,double z){}
    private record Dot(Tone note,P point,double x,double y,double z,int color){}
    private P point(double x,double y,double z){
        double depth=z*cos(yaw)-x*sin(yaw);
        return new P(cx+(float)(scale*(x*cos(yaw)+z*sin(yaw))),
                cy-(float)(scale*(y*cos(pitch)+depth*sin(pitch))),depth*cos(pitch)-y*sin(pitch));
    }
    private static void line(ImDrawList d,P a,P b,int color,float weight){d.addLine(a.x,a.y,b.x,b.y,color,weight);}
    private record Mesh(BlockStateModel model,List<BakedQuad> faces){}
    private static final Mesh[] models=new Mesh[4];
    private static Mesh mesh(int type){
        var state=switch(type){
            case 1 -> Blocks.OBSERVER;
            case 2 -> Blocks.DIAMOND_BLOCK;
            case 3 -> Blocks.REDSTONE_BLOCK;
            default -> Blocks.TNT;
        };
        var model=MinecraftClient.getInstance().getBlockRenderManager().getModel(state.getDefaultState());
        if(models[type]==null || models[type].model()!=model){
            var faces=new ArrayList<BakedQuad>();
            for(var part:model.getParts(net.minecraft.util.math.random.Random.create(0))){
                for(var dir:Direction.values())faces.addAll(part.getQuads(dir));
                faces.addAll(part.getQuads(null));
            }
            models[type]=new Mesh(model,faces);
        }
        return models[type];
    }
    private static float u(BakedQuad q,int i){return Vector2f.getX(q.getTexcoords(i));}
    private static float v(BakedQuad q,int i){return Vector2f.getY(q.getTexcoords(i));}
    private void model(ImDrawList d,Dot item){
        Tone t=item.note;
        double a=toRadians(t.rx()),b=toRadians(t.ry()),c=toRadians(t.rz());
        double sa=sin(a),ca=cos(a),sb=sin(b),cb=cos(b),sc=sin(c),cc=cos(c);
        var textures=MinecraftClient.getInstance().getTextureManager();
        var pts=new P[4];
        for(var quad:mesh(t.type()).faces){
            for(int i=0;i<4;i++){
                var vertex=quad.getPosition(i);
                double x=(vertex.x()-.5)*.8*t.sx(),y=(vertex.y()-.5)*.8*t.sy(),z=(vertex.z()-.5)*.8*t.sz();
                double v=y*ca-z*sa,w=z*ca+y*sa,u=x*cb+w*sb;
                pts[i]=point(item.x+u*cc-v*sc,item.y+u*sc+v*cc,item.z-w*cb+x*sb);
            }
            P p=pts[0],q=pts[1],r=pts[2],s=pts[3];
            if((q.x-p.x)*(r.y-p.y)-(q.y-p.y)*(r.x-p.x)>=0)continue;
            var atlas=textures.getTexture(quad.sprite().getAtlasId());
            if(atlas==null || !(atlas.getGlTexture() instanceof GlTexture texture))continue;
            int shade=switch(quad.face().getAxis()){case X->0xffbfbfbf;case Y->0xffffffff;case Z->0xffe3e3e3;};
            d.addImageQuad(texture.getGlId(),p.x,p.y,q.x,q.y,r.x,r.y,s.x,s.y,
                    u(quad,0),v(quad,0),u(quad,1),v(quad,1),u(quad,2),v(quad,2),u(quad,3),v(quad,3),shade);
        }
        if(item.color==0xff3838ff)d.addCircle(item.point.x,item.point.y,(float)scale*.58f,item.color,18,2);
    }
    private float leftEdge,rightEdge,topEdge,bottomEdge;
    private boolean visible;
    void routeWheel(){
        var io=ImGui.getIO();
        float x=io.getMousePosX(),y=io.getMousePosY(),wheel=io.getMouseWheel();
        if(visible && x>=leftEdge && x<rightEdge && y>=topEdge && y<bottomEdge && Float.isFinite(wheel) && wheel!=0){
            zoom=clamp(zoom*pow(1.12,wheel),.5,4);
            io.setMouseWheel(0);
        }
        visible=false;
    }
    void show(Phrase phrase,float height,boolean mirror,double ratio){
        show(phrase,height,mirror,ratio,false);
    }
    void show(Phrase phrase,float height,boolean mirror,double ratio,boolean breakdown){
        float left=ImGui.getCursorScreenPosX(),top=ImGui.getCursorScreenPosY(),width=max(1,ImGui.getContentRegionAvailX());
        ImGui.invisibleButton("##phrase-view",width,height);
        if(!ImGui.isItemVisible())return;
        var io=ImGui.getIO();boolean hover=ImGui.isItemHovered();
        if(ImGui.isItemActive() && ImGui.isMouseDragging(0)){
            yaw+=io.getMouseDeltaX()*.013;pitch=clamp(pitch+io.getMouseDeltaY()*.012,-1.45,1.45);
        }
        if(hover){
            if(ImGui.isMouseDoubleClicked(0)){yaw=.78;pitch=.5;zoom=1;}
        }
        var d=ImGui.getWindowDrawList();
        d.pushClipRect(left,top,left+width,top+height,true);
        leftEdge=d.getClipRectMinX();topEdge=d.getClipRectMinY();
        rightEdge=d.getClipRectMaxX();bottomEdge=d.getClipRectMaxY();
        visible=!ImGui.isPopupOpen("",imgui.flag.ImGuiPopupFlags.AnyPopup);
        d.addRectFilled(left,top,left+width,top+height,0xff21160f,6);

        var bounds=RegionClient.bounds;
        double rx=1,high=2;
        for(var t:phrase.notes()){rx=max(rx,abs(t.x()));high=max(high,t.y());}
        double half=(high-1)*.5;
        cx=left+width/2;cy=top+height/2+4;
        cy-=12;
        scale=zoom*min((width-50)/(2*rx+7.5),(height-34)/(high+4.6));
        for(int i=0;i<=6;i++)line(d,point(-rx,-1-half,i-3),point(rx,-1-half,i-3),GRID,1);
        for(int i=(int)-rx;i<=rx;i++)line(d,point(i,-1-half,-3),point(i,-1-half,3),GRID,1);
        var origin=point(-rx,-1-half,-3);
        int j=0;
        for(P tip:List.of(point(rx,-1-half,-3),point(-rx,high-half,-3),point(-rx,-1-half,3.9))){
            int color=COLORS[j];line(d,origin,tip,color,1.5f);
            String label=new String[]{"X","Y","Z 拍点"}[j++];
            var extent=new imgui.ImVec2();ImGui.calcTextSize(extent,label);
            float labelX=tip.x+(tip.x<cx?-extent.x-5:6);
            d.addText(labelX,tip.y-8,color,label);
        }
        var dots=new ArrayList<Dot>();var holds=new HashMap<Integer,P>();
        for(var t:phrase.notes()){
            double x=mirror?-t.x():t.x(),y=t.y()-half,z=phrase.duration()==0?0:6*t.beat()/phrase.duration()-3;
            P pos=point(x,y,z);
            int color=bounds!=null && !bounds.inside(x,t.y()+66,-3)?0xff3838ff:COLORS[t.type()];
            dots.add(new Dot(t,pos,x,y,z,color));
            if(t.group()>=0){
                var prev=holds.put(t.group(),pos);
                if(prev!=null)line(d,prev,pos,color,(float)max(2,scale*.18));
            }
        }
        dots.sort(Comparator.comparingDouble(dot->-dot.point.z));
        Dot focus=null;
        for(var dot:dots){
            var pos=dot.point;
            if(pos.x>=left-3*scale && pos.x<=left+width+3*scale && pos.y>=top-3*scale && pos.y<=top+height+3*scale)
                model(d,dot);
            if(hover && hypot(ImGui.getMousePosX()-pos.x,ImGui.getMousePosY()-pos.y)<max(5,scale*.32))focus=dot;
        }
        String caption=phrase.notes().size()+" 个音符";
        if(breakdown){
            int[] counts=new int[4];for(var t:phrase.notes())counts[t.type()]++;
            var types=new StringJoiner("    ");
            for(int i=0;i<counts.length;i++)if(counts[i]>0)types.add(TYPES[i]+" "+counts[i]);
            caption=types.toString();
        }
        String duration=beats(phrase.duration()*ratio)+" Beat";
        var size=new imgui.ImVec2();ImGui.calcTextSize(size,duration);
        var label=new imgui.ImVec2();ImGui.calcTextSize(label,caption);
        d.addText(left+9,top+height-22,INK,caption);
        d.addText(left+width-size.x-10,top+(label.x+size.x+28>width?31:height-22),INK,duration);
        d.popClipRect();
        float helpX=left+width-17,helpY=top+16;
        boolean help=hover && hypot(ImGui.getMousePosX()-helpX,ImGui.getMousePosY()-helpY)<12;
        d.addCircleFilled(helpX,helpY,10,help?0xff78572c:0xff392d23);
        d.addText(helpX-4,helpY-8,INK,"?");
        if(help){ImGui.setTooltip("拖动旋转 · 滚轮缩放 · 双击复位");return;}
        if(focus!=null){
            var t=focus.note;
            ImGui.setTooltip(TYPES[t.type()]+"   "+beats(t.beat()*ratio)+" Beat\nX "+beats(focus.x)+"   Y "+(t.type()==2?"HOLD":beats(t.y()))
                    +"\n缩放 "+beats(t.sx())+" / "+beats(t.sy())+" / "+beats(t.sz())
                    +"\n旋转 "+beats(t.rx())+" / "+beats(t.ry())+" / "+beats(t.rz())+(t.disabled()?"\n出入场已禁用":"\n跟随轨道 · 入场延迟 "+beats(t.delay())+" Beat"));
        }
    }
    private static final PhraseView thumbnail=new PhraseView();
    static boolean card(Phrase phrase,boolean selected,float width,boolean fits){
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        var d=ImGui.getWindowDrawList();
        boolean clicked=ImGui.invisibleButton("##tile",width,70);
        if(!ImGui.isItemVisible())return false;
        boolean hover=ImGui.isItemHovered();
        d.addRectFilled(x,y,x+width,y+70,selected?0xff63411c:hover?0xff463325:0xff312418,5);
        if(selected)d.addRect(x,y,x+width,y+70,0xffefcd64,5);
        var holds=new HashMap<Integer,Float>();
        for(var t:phrase.notes()){
            float u=x+width*(.19f+.69f*(float)(t.beat()/phrase.duration()))+(float)t.x()*6;
            float v=y+29-(float)t.y()*5-(float)t.x()*2.5f-(u-x)*.05f;
            int color=fits?COLORS[t.type()]:0xff776758;
            if(t.group()>=0){
                Float head=holds.put(t.group(),u);
                if(head!=null)d.addLine(head,v+(u-head)*.05f,u,v,color,2);
            }
            thumbnail.cx=u;thumbnail.cy=v;thumbnail.scale=9;
            thumbnail.model(d,new Dot(t,new P(u,v,0),0,0,0,color));
        }
        var label=new imgui.ImVec2();ImGui.calcTextSize(label,phrase.name());
        d.addText(x+max(3,(width-label.x)*.5f),y+43,fits?0xfff8ede2:0xffa89a88,phrase.name());
        if(!fits && hover){
            int widthNeeded=1,heightNeeded=1;
            for(var t:phrase.notes()){
                widthNeeded=max(widthNeeded,1+2*(int)ceil(abs(t.x())));
                heightNeeded=max(heightNeeded,1+(int)ceil(t.y()));
            }
            ImGui.setTooltip("轨道至少需要 "+widthNeeded+" × "+heightNeeded);
        }
        return clicked && fits;
    }
}
