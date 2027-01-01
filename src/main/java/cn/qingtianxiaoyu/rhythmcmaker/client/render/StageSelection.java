package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import com.google.gson.*;
import imgui.ImGui;
import net.minecraft.client.MinecraftClient;
import org.joml.Matrix4d;
import org.joml.Vector2d;
import org.joml.Vector3d;
import java.util.*;

/** Stage picking uses the same four projected corners as the selection outline. */
final class StageSelection {
    private static final EffectParameterCodec CODEC=EffectParameterCodec.getInstance();
    record Pick(int index,JsonObject leaf,double local,int point,double depth,boolean locked) {
        boolean text(){return point<0;}
        String channel(){return CODEC.type(leaf).equals("HOLOGRAM")?"contents":"text";}
        boolean canInsertTextKey(){
            return ClipInspector.hasChannel(leaf,"frames",channel())
                    && ClipInspector.accepts(leaf,channel(),StudioEdit.start(leaf)+local,null);
        }
        private JsonObject keyHere(){
            return leaf.has("frames") ? ClipInspector.atBeat(leaf,local,channel()) : null;
        }
        String editLabel(){
            if(keyHere()!=null)return "修改当前文字关键帧";
            return currentKey()==null?"修改图层初始文字":"修改上一文字关键帧";
        }
        private JsonObject currentKey(){
            var here=keyHere();
            if(here!=null)return here;
            JsonObject last=null;
            double latest=Double.NEGATIVE_INFINITY;
            // A trim samples step channels into properties. Hidden keys belong to the cropped material.
            if(leaf.has("frames"))for(var item:leaf.getAsJsonArray("frames")){
                var key=item.getAsJsonObject();
                double at=EffectClips.number(key,"at",0);
                if(channel().equals(key.get("channel").getAsString()) && at<=local && at>latest){
                    latest=at;last=key;
                }
            }
            return last;
        }
        String value(){
            var key=currentKey();
            var source=key==null?CODEC.read(leaf,channel()):key.get("value");
            if(source==null)return "";
            if(!source.isJsonArray())return source.getAsString();
            var lines=new StringJoiner("\n");
            for(var line:source.getAsJsonArray())lines.add(line.getAsString());
            return lines.toString();
        }
        void writeAtPlayhead(String value){
            if(canInsertTextKey()){
                var key=ClipInspector.newKey(leaf,channel(),local,0);
                if(key==null)throw new IllegalArgumentException("此处无法添加文字关键帧");
                leaf.getAsJsonArray("frames").add(key);
            }
            write(value);
        }
        // Segment edits intentionally change the key that supplied the current text.
        void write(String value){
            var normalized=EffectTextFormatter.getInstance().normalize(value);
            JsonElement data=new JsonPrimitive(normalized);
            if(channel().equals("contents")){
                var lines=new JsonArray();
                for(var line:normalized.split("\\R",-1))lines.add(line);
                data=lines;
            }
            var key=currentKey();
            if(key==null)CODEC.write(leaf,channel(),data);
            else key.add("value",data);
        }
    }

    static boolean active(JsonObject d,double beat){
        if(d==null || !Double.isFinite(beat))return false;
        double start=StudioEdit.start(d),span=EffectClips.span(d);
        return span>0 ? beat>=start && beat<start+span : Math.abs(beat-start)<=Math.max(1e-6,Math.ulp((float)start));
    }
    static boolean contains(Vector2d[] polygon,Vector2d mouse){
        boolean positive=false,negative=false;
        double area=0;
        for(int i=0;i<polygon.length;i++){
            var a=polygon[i];var b=polygon[(i+1)%polygon.length];
            double cross=(mouse.y-a.y)*(b.x-a.x)-(mouse.x-a.x)*(b.y-a.y);
            area+=a.x*b.y-a.y*b.x;
            double margin=3*a.distance(b);
            positive|=cross>margin;
            negative|=cross< -margin;
        }
        return Math.abs(area)>1 && !(positive && negative);
    }

    private final SpatialProjection camera;
    private final Vector3d origin;
    private final Vector2d mouse;
    private final boolean predicting;
    private Pick nearest;
    StageSelection(SpatialProjection camera,Vector3d origin,Vector2d mouse,boolean predicting){
        this.camera=camera;this.origin=origin;this.mouse=mouse;this.predicting=predicting;
    }
    private java.util.function.IntFunction<cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.Prepared> tracks;
    void tracks(java.util.function.IntFunction<cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.Prepared> tracks){
        this.tracks=tracks;
    }
    void attachPictureTrack(SpatialTarget t,double beat) {
        int id=PictureTrack.binding(t.event);
        if(id>=0 && tracks!=null)t.parent.mulLocal(PictureTrack.transform(tracks.apply(id).poseAt(beat)));
    }
    Pick nearest(){return nearest;}
    private void hit(int i,JsonObject d,double local,int point,double depth,boolean locked){
        if(depth>.05 && (nearest==null || depth<nearest.depth))
            nearest=new Pick(i,d,local,point,depth,locked);
    }
    private static boolean childLocked(JsonObject parent,int index){
        var layout=TextCompound.layout(parent);
        var children=TextCompound.children(parent);
        String group=StudioEdit.group(children.get(index));
        for(int j=0;j<children.size();j++){
            if(index!=j && (group.isEmpty()||!group.equals(StudioEdit.group(children.get(j)))))continue;
            String row=layout.positions.get(j).trackId;
            for(var track:layout.tracks)if(track.locked&&row.equals(track.id))return true;
        }
        return false;
    }
    void visit(int index,JsonObject d,double beat,List<JsonObject> parents,boolean outline,boolean locked){
        if(!active(d,beat))return;
        if(CanvasPicture.is(d)){
            picture(index,d,beat,parents,outline,locked);
            return;
        }
        if(TextCompound.is(d)){
            var chain=new ArrayList<JsonObject>();
            chain.add(d);chain.addAll(parents);
            int j=0;
            for(var child:TextCompound.children(d)){
                var prior=nearest;
                visit(index,child,beat-TextCompound.origin(d),chain,outline,locked);
                if(nearest!=prior && !nearest.locked && childLocked(d,j))
                    nearest=new Pick(index,nearest.leaf,nearest.local,nearest.point,nearest.depth,true);
                j++;
            }
            return;
        }
        var t=SpatialTarget.read(d,beat,parents,null);
        if(t==null)return;
        double local=beat-StudioEdit.start(d);
        if(t.marker()){
            if(mouse!=null)for(int j=0;j<t.points.size();j++){
                var world=t.world(origin,j);
                var p=camera.project(world);
                if(p!=null && p.distance(mouse)<=Math.max(10,.2*camera.fy()/camera.depth(world)))
                    hit(index,d,local,j,camera.depth(world),locked);
            }
            return;
        }
        var state=t.caption();
        Matrix4d transform;
        int width,lines;
        if(state!=null && state.displayRenderState!=null && state.textLines!=null && !predicting){
            transform=new Matrix4d().translation(state.x,state.y,state.z)
                    .mul(new Matrix4d(state.displayRenderState.transformation().interpolate(state.lerpProgress).getMatrix()));
            width=state.textLines.width();
            lines=state.textLines.lines().size();
        }else{
            transform=new Matrix4d().translation(origin).mul(t.parent).translate(t.points.getFirst())
                    .rotateXYZ(t.angles.x,t.angles.y,t.angles.z).scale(t.size);
            var text=new Pick(index,d,local,-1,0,locked).value();
            if(text.isBlank())return;
            int wrap=Math.clamp((int)EffectClips.number(d.getAsJsonObject("properties"),"lineWidth",200),1,4096);
            var mc=MinecraftClient.getInstance();
            if(mc!=null && mc.textRenderer!=null){
                var rows=mc.textRenderer.wrapLines(EffectTextFormatter.getInstance().text(text,0xffffff),wrap);
                lines=rows.size();
                width=rows.stream().mapToInt(mc.textRenderer::getWidth).max().orElse(0);
            }else{
                lines=(int)text.lines().count();
                width=Math.min(wrap,text.lines().mapToInt(String::length).max().orElse(0)*6);
            }
        }
        if(lines==0 || width==0)return;
        var corners=new Vector2d[4];
        double depth=0;
        for(int j=0;j<4;j++){
            var p=transform.transformPosition(new Vector3d((j==0||j==3?-1:1)*(width*.5+2)*.025,
                    (j<2?-2:lines*10+1)*.025,0));
            corners[j]=camera.project(p);
            if(corners[j]==null)return;
            depth+=camera.depth(p)*.25;
        }
        if(mouse!=null && contains(corners,mouse))hit(index,d,local,-1,depth,locked);
        if(outline)outline(corners,0xff66d7ff);
    }

    private void picture(int index,JsonObject d,double beat,List<JsonObject> parents,boolean selected,boolean locked){
        var t=SpatialTarget.read(d,beat,parents,null);
        if(t==null)return;
        attachPictureTrack(t,beat);
        var pivot=TextCompound.info(d).getAsJsonArray("pivot");
        var transform=new Matrix4d().translation(origin).mul(t.parent).translate(t.points.getFirst())
                .rotateXYZ(t.angles.x,t.angles.y,t.angles.z).scale(t.size)
                .translate(-pivot.get(0).getAsDouble(),-pivot.get(1).getAsDouble(),-pivot.get(2).getAsDouble());
        if(mouse!=null && Math.abs(transform.determinant())>1e-12){
            var inverse=new Matrix4d(transform).invert();
            var eye=inverse.transformPosition(new Vector3d(camera.eye()));
            var ray=inverse.transformDirection(camera.plane(mouse.x-camera.cx(),mouse.y-camera.cy(),1).add(camera.forward()));
            if(Math.abs(ray.z)>1e-9){
                // Only solid parts take the click. Empty space inside the picture stays selectable behind it.
                var quads=CanvasPicture.plan(CanvasPicture.items(d)).quads();
                double nearestDepth=Double.POSITIVE_INFINITY;
                for(var q:quads){
                    double depth=(CanvasPicture.depth(q.owner())-eye.z)/ray.z;
                    if(depth<=.05||depth>=nearestDepth)continue;
                    double tolerance=3*depth/Math.max(1,camera.fy());
                    if(q.contains(eye.x+ray.x*depth,eye.y+ray.y*depth,tolerance))nearestDepth=depth;
                }
                if(Double.isFinite(nearestDepth))hit(index,d,beat-StudioEdit.start(d),-1,nearestDepth,locked);
            }
        }
        if(!selected)return;
        var b=CanvasPicture.bounds(d);
        double midDepth=CanvasPicture.depth((TextCompound.info(d).getAsJsonObject("canvas").getAsJsonArray("items").size()-1)/2);
        var corners=new Vector2d[4];
        for(int i=0;i<4;i++){
            var world=transform.transformPosition(new Vector3d(i==0||i==3?b.left():b.right(),i<2?b.bottom():b.top(),midDepth));
            corners[i]=camera.project(world);
            if(corners[i]==null)return;
        }
        outline(corners,PictureEditor.ACCENT);
    }

    private static void outline(Vector2d[] corners,int color){
            var draw=ImGui.getBackgroundDrawList();
            for(int j=0;j<4;j++){
                var a=corners[j];var b=corners[(j+1)%4];
                draw.addLine((float)a.x,(float)a.y,(float)b.x,(float)b.y,0xb0201712,3.5f);
                draw.addLine((float)a.x,(float)a.y,(float)b.x,(float)b.y,color,1.5f);
            }
    }
}
