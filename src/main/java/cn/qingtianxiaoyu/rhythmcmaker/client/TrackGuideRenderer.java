package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackGuides;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.GizmoDrawing;
import net.minecraft.world.debug.gizmo.TextGizmo;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Stage-only, depth-tested guides. No world entities or persistent chart changes. */
public final class TrackGuideRenderer {
    private static final int[] COLORS = {0x59DBFF,0xFFB858,0xB69AFF,0x63EDAC,0xFF83AC,0xFFE16C,0x739EFF,0xFF937A};
    private static final int MODS = GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER;
    private static final int[] NEXT = {1,3,0,2};
    private TrackGuideRenderer() {}

    static boolean shortcut(KeyInput input) {
        return input.key() == GLFW.GLFW_KEY_X && (input.modifiers() & MODS) == 0;
    }
    static boolean pathShortcut(KeyInput input){
        return input.key()==GLFW.GLFW_KEY_X&&(input.modifiers()&MODS)==GLFW.GLFW_MOD_ALT;
    }
    static boolean togglePath(boolean editor){
        var player=MinecraftClient.getInstance().player;
        if(player==null||!TrackGuides.togglePath(player.getUuid(),editor))return false;
        boolean on=TrackGuides.requestedPath(player.getUuid())!=null;
        Workstation.toast(on?"判定路径已显示":"判定路径已隐藏",on?
                "预览 "+ClientChartAccess.config().pathBeats+" Beat · Alt + X 隐藏":"按 Alt + X 重新显示");
        return true;
    }
    public static boolean key(int action, KeyInput input) {
        if(action==GLFW.GLFW_PRESS&&pathShortcut(input)&&MinecraftClient.getInstance().currentScreen==null)return togglePath(false);
        if (action != GLFW.GLFW_PRESS || !shortcut(input)) return false;
        var mc = MinecraftClient.getInstance();
        return mc.currentScreen == null && toggle(false);
    }
    static boolean toggle(boolean editor) {
        var player = MinecraftClient.getInstance().player;
        if (player == null || !TrackGuides.toggle(player.getUuid(),editor)) return false;
        cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay.getInstance()
                .guideChanged(TrackGuides.requested(player.getUuid()) != null,editor);
        return true;
    }

    static void render(WorldRenderContext context) {
        var mc = MinecraftClient.getInstance();
        if(mc.player==null||!RhythmcMakerClient.isEditorDimension(mc))return;
        RhythmcMakerClient.profileFrame(mc.player.getUuid());
        if(PlayTestClient.active())return;
        if(RhythmcMakerClient.chartEditing(mc))editorLines(mc);
        var contacts=TrackGuides.path(mc.player.getUuid());
        if(!contacts.isEmpty())try(var ignored=mc.worldRenderer.startDrawingGizmos()){
            Vec3d previous=null;double last=-1;
            for(var p:contacts){
                Vec3d center=position(p.at());
                int rgb=switch(p.type()){case 0->0xffc568;case 1->0x78ddff;case 2->0x6bffad;default->0xff6173;};
                int color=(p.alternative()?0x62000000:0xee000000)|rgb;
                double radius=p.alternative()?.084:p.type()<2?.155:.34;
                var u=position(p.right()).multiply(radius);var v=position(p.up()).multiply(radius);
                if(p.type()<=1){
                    if(!p.alternative()){
                        if(previous!=null&&p.beat()-last>1e-6&&center.squaredDistanceTo(previous)<1024)
                            GizmoDrawing.line(previous,center,0xa7c3eaff,1.6f);
                        previous=center;last=p.beat();
                    }
                    GizmoDrawing.line(center.add(u),center.add(v),color,1.7f);
                    GizmoDrawing.line(center.add(v),center.subtract(u),color,1.7f);
                    GizmoDrawing.line(center.subtract(u),center.subtract(v),color,1.7f);
                    GizmoDrawing.line(center.subtract(v),center.add(u),color,1.7f);
                }else if(p.type()==2){
                    GizmoDrawing.quad(center.subtract(u).subtract(v),center.add(u).subtract(v),center.add(u).add(v),center.subtract(u).add(v),
                            DrawStyle.filledAndStroked(color,1.6f,0x296bffad));
                }else{
                    GizmoDrawing.line(center.subtract(u).subtract(v),center.add(u).add(v),color,2);
                    GizmoDrawing.line(center.add(u).subtract(v),center.subtract(u).add(v),color,2);
                }
            }
        }
        var frame = TrackGuides.frame(mc.player.getUuid());
        if (frame == null) return;
        float t = frame.nanos() == 0 ? 0 : (float)Math.clamp((System.nanoTime()-frame.nanos()) / 50_000_000d,0,1);
        try (var ignored = mc.worldRenderer.startDrawingGizmos()) {
            var labels = new java.util.ArrayList<Label>();
            for (var guide : frame.guides()) draw(frame,guide,t,labels);
        }
    }

    private static Vec3d position(cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point p){return new Vec3d(p.x(),p.y(),p.z());}
    private static void editorLines(MinecraftClient mc){
        var c=ClientChartAccess.activeChart();
        if(c==null||mc.world==null||Math.abs(mc.player.getX())>32)return;
        var w=ClientChartAccess.config().waveform;
        var wave=cn.qingtianxiaoyu.rhythmcmaker.client.playback.AudioWave.active();
        var d=Workstation.data(c);
        if((wave==null||!w.enabled)&&d.marks.isEmpty())return;
        double z=mc.player.getZ();
        int div=Math.max(1,c.divisionsPerBeat);
        double last=cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.last(c);
        double edge=c.laneCount*.5;
        double centerY=66+Math.max(.82,w.height*.5);
        var eye=mc.gameRenderer.getCamera().getCameraPos();
        try(var ignored=mc.worldRenderer.startDrawingGizmos()){
            if(w.enabled&&wave!=null){
                var timing=cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(c);
                int col=Integer.reverseBytes(w.color)>>>8;
                int alpha=Math.round(w.alpha*(w.color>>>24));
                int[] rgb=w.bands?new int[]{0x68b3ff,0x58ebb8,0xffc56d}:new int[]{col};
                double step=w.distance>80?.5:.25;
                for(double p=Math.floor(z-w.distance);p<=z+w.distance;p+=step){
                    double b=(-2.5-p)/div;
                    if(b<0||b>last)continue;
                    double a=timing.beatToSeconds(b)+c.offsetMillis*.001;
                    double end=timing.beatToSeconds(b+step/div)+c.offsetMillis*.001;
                    int strength=(int)(alpha*Math.clamp((w.distance-Math.abs(z-p))/8,0,1));
                    for(int k=0;k<rgb.length;k++){
                        double h=wave.value(a,end,w.bands?1+k:0)*w.height*.5/rgb.length;
                        if(h<.004||strength<3)continue;
                        double y=centerY+(k-(rgb.length-1)*.5)*w.height/rgb.length;
                        for(int side=0;side<2;side++){
                            if(w.side!=2&&w.side!=side)continue;
                            // The classic side wall is opaque. Use the inside face when
                            // standing on the track and the outside face from overhead.
                            int sign=side==0?-1:1;
                            boolean above=eye.y>66+c.trackHeight;
                            boolean outside=(eye.x-.5)*sign>edge+1 || above;
                            double x=.5+sign*(outside?edge+1.04+w.gap:edge-.055);
                            double lift=above?66+c.trackHeight+.06+w.height*.5-centerY:0;
                            Vec3d low=new Vec3d(x,y+lift-h,p),high=new Vec3d(x,y+lift+h,p);
                            GizmoDrawing.line(low,high,(strength/2)<<24|0x081c29,4.2f);
                            GizmoDrawing.line(low,high,strength<<24|rgb[k],2.35f);
                        }
                    }
                }
            }
            double previous=Double.NEGATIVE_INFINITY;
            for(var m:d.marks){
                double beat=m.start(c),pos=-2.5-beat*div,dist=Math.abs(z-pos);
                if(dist>62||Math.abs(previous-pos)<1.8)continue;
                previous=pos;
                int a=(int)(255*Math.clamp((62-dist)/18,0,1));
                double x=.5-edge+.15,top=66+c.trackHeight;
                GizmoDrawing.line(new Vec3d(x,top-.65,pos),new Vec3d(x,top+.16,pos),a<<24|(Integer.reverseBytes(m.color())>>>8),2f);
                GizmoDrawing.text(m.name()+"  ·  "+Workstation.number(beat+1)+" Beat",new Vec3d(x,top+.35,pos),TextGizmo.Style.left(a<<24|0xffffff).scaled(.64f));
            }
        }
    }

    // Match StageNoteFrame: Y=0 is the lowest editable row, positive local Z points
    // away from the player. Travel is already measured in blocks after speed scaling.
    static Vec3d[] corners(TrackGuides.Frame frame, TrackGuides.Span span, float t) {
        var a = span.from();
        var b = span.to();
        var q = a.rotation();
        if (!a.equals(b)) q.slerp(b.rotation(),t);
        var origin = frame.origin();
        double x = origin.x()+a.x()+(b.x()-a.x())*t;
        double y = origin.y()+.5+a.y()+(b.y()-a.y())*t;
        double z = origin.z()-a.z()-(b.z()-a.z())*t;
        double half = frame.width()*.5*(a.scaleX()+(b.scaleX()-a.scaleX())*t);
        double sy = a.scaleY()+(b.scaleY()-a.scaleY())*t;
        var v = new Vector3f();
        var points = new Vec3d[8];
        for (int i=0;i<8;i++) {
            q.transform(v.set((float)((i&1)==0?-half:half),
                    (float)(((i&2)==0?-.5:frame.height()-.5)*sy),i<4?0:frame.length()));
            points[i] = new Vec3d(x+v.x,y+v.y,z-v.z);
        }
        return points;
    }

    private record Label(float x, float y, float halfWidth) {}

    private static void draw(TrackGuides.Frame frame, TrackGuides.Guide guide, float t, java.util.List<Label> labels) {
        int rgb = COLORS[Math.floorMod(guide.id(),COLORS.length)];
        var p = corners(frame,guide.span(),t);
        for (int i=0;i<4;i++) {
            GizmoDrawing.line(p[i],p[i+4],0xA0000000|rgb,1f);
            GizmoDrawing.line(p[i+4],p[4+NEXT[i]],0x78000000|rgb,1f);
        }
        int fill = Math.max(4, 46 / frame.guides().size());
        GizmoDrawing.quad(p[0],p[1],p[3],p[2],DrawStyle.filledAndStroked(0xFF000000|rgb,1.6f,(fill<<24)|rgb));
        var top = p[2].lerp(p[3],.5);
        var mc = MinecraftClient.getInstance();
        var camera = mc.gameRenderer.getCamera();
        var local = top.subtract(camera.getCameraPos()).toVector3f();
        camera.getRotation().transformInverse(local);
        float depth = -local.z;
        if (depth < .1f || !local.isFinite()) return;
        float scale = Math.min(depth*(EditorStageCamera.active() ? .092f : .060f),1.2f);
        float halfWidth = (mc.textRenderer.getWidth(guide.label())+4)*scale/(32*depth);
        float x = local.x/depth, y = local.y/depth + scale*.79f/depth;
        // Move only overlapping labels, never the actual judgement rectangle.
        for (int row=0;row<6;row++) {
            boolean overlap = false;
            for (var used : labels) {
                if (Math.abs(used.x-x)<used.halfWidth+halfWidth && Math.abs(used.y-y)<.064f) {
                    overlap = true;
                    break;
                }
            }
            if (!overlap) break;
            if (row==5) return;
            y += .066f;
        }
        labels.add(new Label(x,y,halfWidth));
        var lift = camera.getRotation().transform(new Vector3f(0,y*depth-local.y,0));
        var label = top.add(lift.x,lift.y,lift.z);
        // In 1.21.11 an empty adjustLeft makes GizmoDrawerImpl subtract half the glyph width.
        GizmoDrawing.text(guide.label(),label,TextGizmo.Style.left(0xFF000000|rgb).scaled(scale));
    }
}
