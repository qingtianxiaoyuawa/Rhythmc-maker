package cn.qingtianxiaoyu.rhythmcmaker.client;

import imgui.ImGui;
import imgui.ImDrawList;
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
    private static final int[][] FACES={{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};
    private void cube(ImDrawList d,Dot item){
        Tone t=item.note;
        double a=toRadians(t.rx()),b=toRadians(t.ry()),c=toRadians(t.rz());
        P[] points=new P[8];
        for(int i=0;i<8;i++){
            double x=(i%2==0?-.23:.23)*t.sx(),y=((i&2)==0?-.23:.23)*t.sy(),z=(i<4?-.23:.23)*t.sz();
            double v=y*cos(a)-z*sin(a),w=z*cos(a)+y*sin(a),u=x*cos(b)+w*sin(b);
            points[i]=point(item.x+u*cos(c)-v*sin(c),item.y+u*sin(c)+v*cos(c),item.z+w*cos(b)-x*sin(b));
        }
        for(int i=0;i<6;i++){
            int[] face=FACES[i];
            P p=points[face[0]],q=points[face[1]],r=points[face[2]],s=points[face[3]];
            if((q.x-p.x)*(r.y-p.y)-(q.y-p.y)*(r.x-p.x)<=0)continue;
            d.addQuadFilled(p.x,p.y,q.x,q.y,r.x,r.y,s.x,s.y,item.color);
            int shade=i<2?0x28000000:i<4?0x38ffffff:0x60000000;
            d.addQuadFilled(p.x,p.y,q.x,q.y,r.x,r.y,s.x,s.y,shade);
        }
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
            zoom=clamp(zoom*pow(1.12,io.getMouseWheel()),.5,4);
            if(ImGui.isMouseDoubleClicked(0)){yaw=.78;pitch=.5;zoom=1;}
        }
        var d=ImGui.getWindowDrawList();
        d.pushClipRect(left,top,left+width,top+height,true);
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
        for(P tip:List.of(point(rx,-1-half,-3),point(-rx,high-half,-3),point(-rx,-1-half,3))){
            int color=COLORS[j];line(d,origin,tip,color,1.5f);
            d.addText(tip.x+3,tip.y-8,color,new String[]{"X","Y","Z 拍点"}[j++]);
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
            if(dots.size()<600)cube(d,dot);
            else d.addCircleFilled(pos.x,pos.y,2.5f,dot.color);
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
                    +"\n旋转 "+beats(t.rx())+" / "+beats(t.ry())+" / "+beats(t.rz())+(t.disabled()?"\n禁用入场":"\n入场延迟 "+beats(t.delay())+" Beat"));
        }
    }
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
            d.addRectFilled(u-3,v-3,u+3,v+3,color,1);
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
