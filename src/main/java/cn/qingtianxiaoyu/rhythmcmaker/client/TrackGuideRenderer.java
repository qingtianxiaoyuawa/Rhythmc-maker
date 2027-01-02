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
    public static boolean key(int action, KeyInput input) {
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
        if (mc.player == null || PlayTestClient.active() || !RhythmcMakerClient.isEditorDimension(mc)) return;
        var frame = TrackGuides.frame(mc.player.getUuid());
        if (frame == null) return;
        float t = frame.nanos() == 0 ? 0 : (float)Math.clamp((System.nanoTime()-frame.nanos()) / 50_000_000d,0,1);
        try (var ignored = mc.worldRenderer.startDrawingGizmos()) {
            var labels = new java.util.ArrayList<Label>();
            for (var guide : frame.guides()) draw(frame,guide,t,labels);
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
