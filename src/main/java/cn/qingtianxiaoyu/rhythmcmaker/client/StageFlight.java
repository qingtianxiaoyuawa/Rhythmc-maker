package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectPreviewViewport;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.flag.ImGuiConfigFlags;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.type.ImInt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Purely visual offsets from the player's stage spawn; does not send movement packets. */
public final class StageFlight {
    private static final Vector3f offset = new Vector3f();
    private static final double[] mx = new double[1], my = new double[1];
    private static double startX, startY, lastX, lastY;
    private static long window, speedUntil, revision;
    private static int oldCursor, follow, speed;
    private static boolean translate = true, rotate = true, restoreCursorBackend;
    private static float yaw, pitch;
    private static ChartManifest.Track cached;
    private static TrackPlayback.Prepared path;
    private StageFlight() {}

    public static void resetToggle(){EditorStageCamera.release(GLFW.GLFW_KEY_B);}
    public static boolean captured() { return window != 0; }

    private static void reset() { offset.zero(); yaw = pitch = 0; cached = null; path = null; }
    static void close() {
        release(); reset(); cameraBase = null;
        follow = speed = 0; translate = rotate = true; speedUntil = 0;
    }

    private static void release() {
        if (!captured()) return;
        long handle = window; window = 0;
        if (restoreCursorBackend && ImGuiRuntime.isInitialized())
            ImGui.getIO().removeConfigFlags(ImGuiConfigFlags.NoMouseCursorChange);
        restoreCursorBackend = false;
        GLFW.glfwSetInputMode(handle,GLFW.GLFW_CURSOR,oldCursor);
        GLFW.glfwSetCursorPos(handle,startX,startY);
    }

    static boolean key(KeyInput input) {
        if (!EditorStageCamera.active()) return false;
        int key = input.key();
        if (key == GLFW.GLFW_KEY_B) return false;
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4
                && (input.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0 && !ImGui.getIO().getWantTextInput()) {
            speed(key - GLFW.GLFW_KEY_1);
            return true;
        }
        if (!captured()) return false;
        if (input.isEscape()) release();
        return true;
    }

    private static void speed(int n) {
        speed = Math.clamp(n,0,3);
        speedUntil = System.nanoTime()+900_000_000L;
    }
    private static int down(int key) { return GLFW.glfwGetKey(window,key) == GLFW.GLFW_PRESS ? 1 : 0; }

    /** Consume virtual-cursor wheel before ImGui scrolls the dock beneath it. */
    public static void routeWheel() {
        if (!captured()) return;
        var io = ImGui.getIO();
        float wheel = io.getMouseWheel();
        if (wheel != 0) speed(speed + (wheel>0?1:-1));
        io.setMouseWheel(0);
        io.setMousePos(-Float.MAX_VALUE,-Float.MAX_VALUE);
    }

    static void frame(EffectPreviewViewport view, boolean locked, long change) {
        var mc = MinecraftClient.getInstance();
        var io = ImGui.getIO();
        long handle = mc.getWindow().getHandle();
        if (locked || !mc.isWindowFocused() || view.width() < 50 || view.height() < 30 || mc.player == null) {
            release(); return;
        }
        if (captured() && GLFW.glfwGetMouseButton(window,0) != GLFW.GLFW_PRESS) release();
        if (!captured()) {
            boolean over = view.contains(ImGui.getMousePosX(),ImGui.getMousePosY());
            boolean toolbar = toolbar(view);
            if (!view.pointerClaimed() && !toolbar && over && !io.getWantCaptureMouse() && !io.getWantTextInput()
                    && ImGui.isMouseClicked(0) && !ImGui.isAnyItemActive()) {
                window = handle;
                restoreCursorBackend = !io.hasConfigFlags(ImGuiConfigFlags.NoMouseCursorChange);
                io.addConfigFlags(ImGuiConfigFlags.NoMouseCursorChange);
                GLFW.glfwGetCursorPos(window,mx,my); startX = mx[0]; startY = my[0];
                oldCursor = GLFW.glfwGetInputMode(window,GLFW.GLFW_CURSOR);
                GLFW.glfwSetInputMode(window,GLFW.GLFW_CURSOR,GLFW.GLFW_CURSOR_DISABLED);
                GLFW.glfwGetCursorPos(window,mx,my); lastX = mx[0]; lastY = my[0];
            }
        }
        if (captured()) {
            GLFW.glfwGetCursorPos(window,mx,my);
            yaw += (float)((mx[0]-lastX)*.15); pitch = Math.clamp(pitch+(float)((my[0]-lastY)*.15),-90,90);
            lastX = mx[0]; lastY = my[0];
            float forward = down(GLFW.GLFW_KEY_W)-down(GLFW.GLFW_KEY_S);
            float side = down(GLFW.GLFW_KEY_D)-down(GLFW.GLFW_KEY_A);
            float up = down(GLFW.GLFW_KEY_SPACE)-Math.max(down(GLFW.GLFW_KEY_LEFT_SHIFT),down(GLFW.GLFW_KEY_RIGHT_SHIFT));
            double a = Math.toRadians(mc.player.getYaw()+yaw), b = Math.toRadians(pitch);
            var v = new Vector3f((float)(-Math.sin(a)*Math.cos(b)*forward-Math.cos(a)*side),
                    (float)(up-Math.sin(b)*forward),(float)(Math.cos(a)*Math.cos(b)*forward-Math.sin(a)*side));
            if (v.lengthSquared()>0) {
                float step = Math.min(.05f,io.getDeltaTime()) * 6 * (1<<speed) * (io.getKeyCtrl()?2:1);
                offset.add(v.normalize(step));
                if (offset.lengthSquared()>64*64) offset.normalize(64);
            }
        }
        if (System.nanoTime() < speedUntil) {
            float x = view.right()-view.width()/2, y = view.top()+view.height()*.76f;
            var draw = ImGui.getForegroundDrawList();
            draw.addRectFilled(x-48,y-4,x+48,y+22,0xdd352618,6);
            draw.addText(x-36,y,0xffffffff,"速度  " + (1<<speed) + "×");
        }
        updateTrack(mc,change);
    }

    private static void updateTrack(MinecraftClient mc, long change) {
        int id = follow == -2 && TrackEditorClient.state != null ? TrackEditorClient.state.active() : follow;
        ChartManifest.Track track = null;
        if (id >= 0) {
            if (mc.currentScreen instanceof TrackEditorScreen screen) track = screen.cameraTrack(id);
            if (track == null) for (var t : TrackEditorClient.tracks) if (t.id == id) { track = t; break; }
        }
        if (cached != track || revision != change && mc.currentScreen instanceof TrackEditorScreen) {
            cached = track; revision = change;
            path = track == null ? null : TrackPlayback.prepare(track,java.util.List.of());
        }
    }

    private static String label(int id) { return id == -2 ? "当前轨道" : id < 0 ? "不跟随" : "Track " + id; }

    private static boolean toolbar(EffectPreviewViewport view) {
        if (view.width()<158) return false;
        float x = view.right()-153, y = view.top()+8;
        ImGui.setNextWindowPos(x,y); ImGui.setNextWindowSize(145,36);
        boolean inside = ImGui.getMousePosX()>=x && ImGui.getMousePosY()>=y &&
                ImGui.getMousePosX()<x+145 && ImGui.getMousePosY()<y+36;
        if (ImGui.begin("##stage-tools",ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoMove |
                ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoFocusOnAppearing)) {
            var d = ImGui.getWindowDrawList();
            d.addCircle(x+15,y+18,6,0xfff6b564,20,1.5f);
            d.addCircleFilled(x+15,y+18,2.5f,0xfff6b564);
            d.addText(x+27,y+18-ImGui.getTextLineHeight()/2,0xfff6efe5,label(follow));
            for (int i=0;i<2;i++) {
                float cx=x+101+i*28, cy=y+18;
                ImGui.setCursorScreenPos(cx-12,cy-12);
                boolean click=ImGui.invisibleButton(i==0?"##reset":"##settings",24,24);
                if(ImGui.isItemHovered()) {
                    d.addRectFilled(cx-12,cy-12,cx+12,cy+12,0xff69472f,5);
                    ImGui.setTooltip(i==0?"重置视角":"摄像机设置");
                }
                int col=0xffe9ddcf;
                if (i==0) {
                    d.addCircle(cx,cy,6,col,18,1.6f);
                    d.addTriangleFilled(cx-9,cy-6,cx-2,cy-4,cx-7,cy,col);
                    if(click)reset();
                } else {
                    for (int n=-1;n<=1;n++) {
                        d.addLine(cx-7,cy+n*5,cx+7,cy+n*5,col,1.5f);
                        d.addCircleFilled(cx+(n==0?3:-3),cy+n*5,2.2f,col);
                    }
                    if(click)ImGui.openPopup("##stage-options");
                }
            }
            if(ImGui.beginPopup("##stage-options")) {
                inside=true;
                ImGui.text("摄像机设置"); ImGui.separator();
                ImGui.setNextItemWidth(170);
                if (ImGui.beginCombo("##follow",label(follow))) {
                    if (ImGui.selectable("不跟随",follow==-1)) {follow=-1; reset();}
                    if (MinecraftClient.getInstance().currentScreen instanceof TrackEditorScreen &&
                            ImGui.selectable("当前编辑轨道",follow==-2)) { follow=-2; reset(); }
                    for(var t:TrackEditorClient.tracks) if(ImGui.selectable(label(t.id),follow==t.id)){ follow=t.id; reset(); }
                    ImGui.endCombo();
                }
                if(ImGui.checkbox("跟随位移",translate))translate=!translate;
                if(ImGui.checkbox("跟随旋转",rotate))rotate=!rotate;
                ImGui.text("移动速度"); ImGui.setNextItemWidth(170);
                var n=new ImInt(speed);
                if(ImGui.sliderInt("##speed",n.getData(),0,3,(1<<speed)+"×"))speed(n.get());
                if(ImGui.button("重置视角",-1,0))reset();
                ImGui.endPopup();
            }
        }
        ImGui.end();
        return inside;
    }

    private static Vec3d cameraBase;
    private static float baseYaw, basePitch;
    public static Vec3d stageOrigin() { return EditorStageCamera.active() ? EditorStageCamera.origin : null; }

    /** Frame the selection using only the preview camera. The player's position is unchanged. */
    public static boolean framePoint(Vec3d target) {
        if (cameraBase == null || stageOrigin() == null || captured()) return false;
        var delta = target.add(3, 2, 6).subtract(cameraBase);
        if (delta.lengthSquared() > 64*64) return false;
        var world = MinecraftClient.getInstance().world;
        var pos = cameraBase.add(delta);
        if (world == null || !world.getChunkManager().isChunkLoaded(
                Math.floorDiv((int)Math.floor(pos.x),16),Math.floorDiv((int)Math.floor(pos.z),16))) return false;
        follow = -1;
        reset();
        offset.set((float)delta.x, (float)delta.y, (float)delta.z);
        yaw = (float)Math.toDegrees(Math.atan2(3, -6)) - baseYaw;
        pitch = (float)Math.toDegrees(Math.atan2(2, Math.hypot(3,6))) - basePitch;
        return true;
    }

    public record Pose(Vec3d position, float yaw, float pitch, Quaternionf rotation) {}
    public static Pose pose(Vec3d origin,float heading,float tilt) {
        cameraBase = origin; baseYaw = heading; basePitch = tilt;
        var p = path == null ? null : path.poseAt(RhythmcMakerClient.editorPreviewFrameBeat());
        var q = new Quaternionf();
        if (p != null && rotate) {
            q.set(p.rotation());
            // StageNoteFrame maps local +Z into world -Z. Conjugate the rotation by that reflection.
            q.x = -q.x; q.y = -q.y;
        }
        var move = q.transform(new Vector3f(offset));
        if (p != null && translate) move.add((float)p.x(),(float)p.y(),(float)-p.z());
        var position = origin.add(move.x,move.y,move.z);
        var world = MinecraftClient.getInstance().world;
        if (world == null || !world.getChunkManager().isChunkLoaded(
                Math.floorDiv((int)Math.floor(position.x),16),Math.floorDiv((int)Math.floor(position.z),16))) position=origin;
        return new Pose(position,heading+yaw,Math.clamp(tilt+pitch,-90,90),q);
    }
}
