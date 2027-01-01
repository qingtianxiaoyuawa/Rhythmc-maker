package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight;
import com.google.gson.JsonObject;
import imgui.ImDrawList;
import imgui.ImGui;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector2d;
import org.joml.Vector3d;
import java.util.Locale;
import java.util.function.Consumer;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.SpatialTarget.Tool.*;

/** Only painted over the cropped B preview. No entities, world writes or extra render passes. */
final class SpatialGizmo {
    private static final int[] RGB = {0xff6767ff,0xff7ce377,0xffffac59};
    private static final int INK=0xee251d17, WHITE=0xfffafafa, GOLD=0xff66d7ff;
    private JsonObject owner;
    private int index;
    private SpatialTarget.Tool tool = MOVE;
    private Drag drag;
    private Vector3d reading;
    private boolean consumeRight;

    // Runs after GLFW input, before ImGui routes clicks and wheel to the dock under the cursor.
    void routeInput() {
        var io=ImGui.getIO();
        consumeRight=io.getMouseDown(1) && (consumeRight || active());
        if (consumeRight) io.setMouseDown(1,false);
        if (active()) {
            io.setMouseWheel(0);
            io.setMouseWheelH(0);
        }
    }

    interface History {
        void begin();
        void changed();
        void finish(boolean cancel);
    }
    boolean active() { return drag!=null; }
    void restored(JsonObject event) { owner=event; }
    void finish(History history, boolean cancel) {
        if (drag==null) return;
        drag=null;
        history.finish(cancel);
    }

    /** Project the cursor ray back onto the selected rotation plane. Near edge-on, use the tangent. */
    private static final class Ring {
        private final Vector3d u, v, normal, relative;
        private final SpatialProjection cam;
        private double previous, total;
        private boolean circular;
        Ring(Vector3d u, Vector3d v, Vector3d world, SpatialProjection cam, Vector2d start) {
            this.u=u;
            normal=u.cross(v,new Vector3d()).normalize();
            this.v=normal.cross(u,new Vector3d()).normalize();
            this.cam=cam;
            relative=new Vector3d(world).sub(cam.eye());
            previous=angle(start);
            circular=Math.abs(normal.dot(relative))>.18*relative.length() && Double.isFinite(previous);
        }
        private double angle(Vector2d mouse) {
            var ray=cam.plane(mouse.x-cam.cx(),mouse.y-cam.cy(),1).add(cam.forward());
            double dot=ray.dot(normal);
            if (Math.abs(dot)<1e-7) return Double.NaN;
            double depth=relative.dot(normal)/dot;
            var radial=ray.mul(depth).sub(relative);
            if (depth<=0 || radial.length()*cam.fy()/depth<4) return Double.NaN;
            return Math.atan2(radial.dot(v),radial.dot(u));
        }
        double degrees(Vector2d mouse,boolean fine,double fallback) {
            if (!circular) return fallback;
            double now=angle(mouse);
            if (Double.isFinite(now)) {
                total+=Math.toDegrees(Math.IEEEremainder(now-previous,2*Math.PI))*(fine?.1:1);
                previous=now;
            }
            return total;
        }
    }
    private record Handle(int axis, Vector2d direction, Vector3d worldAxis, double distance, Ring ring) {}
    private record Drag(SpatialTarget target, int index, SpatialTarget.Tool tool, Handle handle,
                        SpatialProjection camera, Vector3d origin, Vector3d center, Vector2d previous,
                        Vector2d delta, Vector3d initial, float width, float height) {
        Vector3d value(Vector2d mouse,boolean fine,boolean snap) {
            // Shift changes sensitivity only for the distance travelled while held.
            delta.fma(fine?.1:1,new Vector2d(mouse).sub(previous));
            previous.set(mouse);
            var next = new Vector3d(initial);
            int axis = handle.axis;
            double amount = delta.dot(handle.direction);
            if (tool==MOVE) {
                if (axis==3) {
                    var motion = camera.plane(delta.x,delta.y,camera.depth(center));
                    target.parent.invert(new org.joml.Matrix4d()).transformDirection(motion);
                    for (int i=0;i<3;i++) if (target.allows(tool,i)) next.setComponent(i,initial.get(i)+motion.get(i));
                } else next.setComponent(axis,initial.get(axis)+camera.axisDelta(center,handle.worldAxis,delta));
            } else if (tool==ROTATE) {
                next.setComponent(axis,initial.get(axis)+handle.ring.degrees(mouse,fine,amount));
            } else if (axis==3) {
                double factor = Math.max(.001,1+amount/90);
                if (snap) factor=Math.max(.1,Math.rint(factor*10)/10);
                next.mul(factor);
            } else next.setComponent(axis,Math.max(0,initial.get(axis)+amount/75));
            for (int i=0;i<3;i++) {
                if ((axis!=3 && i!=axis) || !target.allows(tool,i) || tool==SCALE && axis==3) continue;
                double unit = tool==ROTATE ? snap?15:1 : snap ? tool==MOVE?.25:.1 : .001;
                if (Math.abs(next.get(i)-initial.get(i))<1e-9) next.setComponent(i,initial.get(i));
                else next.setComponent(i,Math.rint(next.get(i)/unit)*unit);
            }
            return next;
        }
    }

    // Resolve the previous gesture before taking the pose used to draw this frame.
    void advance(EffectPreviewViewport view, SpatialProjection camera, Vector3d origin, JsonObject event,
                 ClipInspector inspector, double beat, boolean blocked, History history) {
        if (drag==null) return;
        view.claimPointer();
        if (blocked || owner!=event || consumeRight || ImGui.isMouseClicked(1) || !origin.equals(drag.origin,1e-6)
                || drag.width!=view.width() || drag.height!=view.height()
                || camera.cx()!=drag.camera.cx() || camera.cy()!=drag.camera.cy()
                || !drag.target.matches(inspector,beat)) {
            finish(history,true);
            return;
        }
        var mouse=new Vector2d(ImGui.getMousePosX(),ImGui.getMousePosY());
        if (!mouse.isFinite() || mouse.x<=-1e6 || mouse.y<=-1e6) {
            finish(history,true);
            return;
        }
        var io=ImGui.getIO();
        if (drag.delta.lengthSquared()==0 && mouse.distanceSquared(drag.previous)<=1) {
            if (!ImGui.isMouseDown(0)) finish(history,true);
            return;
        }
        var next=drag.value(mouse,io.getKeyShift(),io.getKeyCtrl());
        if (!next.equals(reading,1e-9)) {
            reading=next;
            history.changed();
            drag.target.write(drag.tool,drag.index,next);
        }
        if (!ImGui.isMouseDown(0)) finish(history,drag.initial.equals(reading,1e-9));
    }

    void draw(EffectPreviewViewport view, SpatialProjection camera, Vector3d origin, SpatialTarget t,
              String blocked, History history, Consumer<String> notice) {
        if (owner!=t.event) {
            if (active()) { finish(history,true); return; }
            owner=t.event; index=0; tool=MOVE;
        }
        index = Math.min(index,t.points.size()-1);
        if (!t.allows(tool)) for (var candidate : SpatialTarget.Tool.values())
            if (t.allows(candidate)) { tool=candidate; break; }
        if (blocked.isEmpty() && t.multipleTimes) blocked="请只选择同一拍的关键帧";
        if (blocked.isEmpty() && !t.allows(tool)) blocked="请选中位置、旋转或缩放关键帧";
        if (blocked.isEmpty() && Math.abs(t.parent.determinant())<1e-10) blocked="上级缩放为零";
        if (blocked.isEmpty() && t.following) blocked="轨道正在控制变换";
        var io=ImGui.getIO();
        var mouse=new Vector2d(ImGui.getMousePosX(),ImGui.getMousePosY());
        boolean over=view.contains((float)mouse.x,(float)mouse.y) && !io.getWantCaptureMouse()
                && !io.getWantTextInput() && !ImGui.isAnyItemActive() && !StageFlight.captured();
        var draw=ImGui.getBackgroundDrawList();
        float left=view.right()-view.width(), bottom=view.top()+view.height();
        draw.pushClipRect(left,view.top(),view.right(),bottom,true);
        try {
            var world=t.world(origin,index);
            var center=camera.project(world);
            boolean visible=center!=null && view.contains((float)center.x,(float)center.y);
            boolean click=over && !consumeRight && ImGui.isMouseClicked(0) && drag==null;
            int hit=-1;
            double nearest=Double.MAX_VALUE;
            var positions=t.points.size()>1 ? new java.util.HashSet<Vector3d>() : null;
            for (int j=0;j<t.points.size();j++) {
                // Paint the selected point first so coincident emitters cannot steal its handle.
                int n=(index+j)%t.points.size();
                var p=n==index ? world : t.world(origin,n);
                if (positions!=null && !positions.add(p)) continue;
                var screen=n==index ? center : camera.project(p);
                if (screen==null || !view.contains((float)screen.x,(float)screen.y)) continue;
                if (t.field.equals("locations") || t.field.equals("location"))
                    cube(draw,camera,p,n==index?GOLD:0xccfff3cb);
                if (t.points.size()>1) {
                    int col=n==index?GOLD:WHITE;
                    float x=(float)screen.x,y=(float)screen.y;
                    if (n!=index || !blocked.isEmpty() || StageFlight.captured()) {
                        draw.addCircleFilled(x,y,5,INK);
                        draw.addCircleFilled(x,y,3,col);
                    }
                    if (n==index || !visible || screen.distanceSquared(center)>28*28)
                        badge(draw,x+9,y+9,"#"+(n+1),col);
                    double distance=screen.distance(mouse);
                    if (distance<11 && distance<nearest) { nearest=distance; hit=n; }
                }
            }
            Handle handle=null;
            if (visible && blocked.isEmpty() && !StageFlight.captured()) {
                double radius=Math.clamp(Math.min(view.width(),view.height())*.21,26,65);
                handle=handles(draw,camera,t,world,center,mouse,radius,over);
            }
            if (StageFlight.captured()) return;
            float x=left+8, y=bottom-36;
            // Bottom strip avoids the stage camera controls in the top right.
            float w=Math.min(51,(view.width()-24)/4);
            for (var candidate : SpatialTarget.Tool.values()) {
                if (!t.allows(candidate)) continue;
                if (button(draw,mouse,x,y,w,candidate.label,candidate==tool,over)) {
                    if (click) {
                        view.claimPointer();
                        tool=candidate;
                    }
                }
                x+=w+2;
            }
            if (button(draw,mouse,x,y,w,"对准",false,over)) {
                if (click) view.claimPointer();
                if (click && !StageFlight.framePoint(new Vec3d(world.x,world.y,world.z)))
                    notice.accept("目标超出预览相机范围，请在参数面板调整位置");
                if (drag==null) ImGui.setTooltip("以选中点为中心取景，并停止相机跟随");
            }
            if (t.points.size()>1) {
                float px=left+8,py=view.top()+(view.width()<300?48:8);
                boolean prev=button(draw,mouse,px,py,26,"<",false,over);
                boolean next=button(draw,mouse,px+98,py,26,">",false,over);
                badge(draw,px+32,py+4,(index+1)+" / "+t.points.size(),WHITE);
                if (click && (prev||next)) {
                    view.claimPointer();
                    index=Math.floorMod(index+(next?1:-1),t.points.size());
                }
            }
            if (drag!=null) {
                var n=reading;
                badge(draw,left+8,y-26,String.format(Locale.ROOT,tool==ROTATE?
                        "X %.0f°   Y %.0f°   Z %.0f°":"X %.3f   Y %.3f   Z %.3f",n.x,n.y,n.z),WHITE);
            } else if (!blocked.isEmpty() || !visible || t.keyed) {
                badge(draw,left+8,y-26,!blocked.isEmpty()?blocked:!visible?"画面外 · 点击对准":t.label(tool),GOLD);
            }
            if (!over || view.pointerClaimed()) return;
            if (hit>=0 && hit!=index && (handle==null || handle.axis!=3)) {
                if (click) { view.claimPointer(); index=hit; }
                ImGui.setTooltip("选择发射点 #"+(hit+1));
            } else if (handle!=null) {
                ImGui.setMouseCursor(imgui.flag.ImGuiMouseCursor.Hand);
                if (click) {
                    view.claimPointer();
                    history.begin();
                    reading=t.value(tool,index);
                    drag=new Drag(t,index,tool,handle,camera,new Vector3d(origin),world,mouse,
                            new Vector2d(),reading,view.width(),view.height());
                } else ImGui.setTooltip((handle.axis==3 ? tool==MOVE?"平面移动":"等比缩放"
                        : tool.label+" · "+"XYZ".charAt(handle.axis))+"    Shift 精调   Ctrl 吸附");
            }
        } finally { draw.popClipRect(); }
    }

    private static float textWidth(String text) {
        var measure = new imgui.ImVec2();
        ImGui.calcTextSize(measure,text);
        return measure.x;
    }
    private static boolean button(ImDrawList d,Vector2d m,float x,float y,float w,String label,boolean selected,boolean over) {
        boolean hot=over && m.x>=x && m.x<x+w && m.y>=y && m.y<y+28;
        d.addRectFilled(x,y,x+w,y+28,selected?0xf5936340:hot?0xee684b38:INK,5);
        d.addText(x+(w-textWidth(label))/2,y+14-ImGui.getTextLineHeight()/2,WHITE,label);
        return hot;
    }
    private static void badge(ImDrawList d,float x,float y,String text,int col) {
        d.addRectFilled(x,y,x+textWidth(text)+10,y+ImGui.getTextLineHeight()+4,INK,4);
        d.addText(x+5,y+2,col,text);
    }
    private static void cube(ImDrawList d,SpatialProjection camera,Vector3d p,int color) {
        var v=new Vector2d[8];
        for (int i=0;i<8;i++) {
            v[i]=camera.project(new Vector3d(p).add((i&1)==0?-.5:.5,(i&2)==0?-.5:.5,(i&4)==0?-.5:.5));
            for (int bit=1;bit<=4;bit*=2) if ((i&bit)!=0 && v[i]!=null && v[i-bit]!=null)
                line(d,v[i],v[i-bit],color,1.6f);
        }
    }
    private static void line(ImDrawList d,Vector2d a,Vector2d b,int col,float width) {
        d.addLine((float)a.x,(float)a.y,(float)b.x,(float)b.y,0xb0201712,width+2);
        d.addLine((float)a.x,(float)a.y,(float)b.x,(float)b.y,col,width);
    }
    private static double distance(Vector2d p,Vector2d a,Vector2d b) {
        var delta=new Vector2d(b).sub(a);
        double u=new Vector2d(p).sub(a).dot(delta)/Math.max(1e-9,delta.lengthSquared());
        return new Vector2d(a).fma(Math.clamp(u,0,1),delta).distance(p);
    }
    private Handle handles(ImDrawList d,SpatialProjection cam,SpatialTarget t,Vector3d world,
                           Vector2d center,Vector2d mouse,double radius,boolean over) {
        Handle nearest=null;
        for (int i=0;i<3;i++) {
            if (!t.allows(tool,i)) continue;
            var basis=new org.joml.Matrix4d(t.parent);
            // Euler XYZ uses the preceding axes as the rotation frame. Scale uses all three.
            if (tool!=MOVE) {
                if (tool==SCALE || i>0) basis.rotateX(t.angles.x);
                if (tool==SCALE || i>1) basis.rotateY(t.angles.y);
                if (tool==SCALE) basis.rotateZ(t.angles.z);
            }
            var axis=basis.transformDirection(new Vector3d().setComponent(i,1));
            if (tool==ROTATE) {
                var u=basis.transformDirection(new Vector3d().setComponent((i+1)%3,1)).normalize();
                var v=basis.transformDirection(new Vector3d().setComponent((i+2)%3,1)).normalize();
                double length=radius*cam.depth(world)/cam.fy();
                Vector2d prev=null;
                for (int j=0;j<=64;j++) {
                    double angle=j*Math.PI/32;
                    var p=cam.project(new Vector3d(world).fma(length*Math.cos(angle),u).fma(length*Math.sin(angle),v));
                    if (prev!=null && p!=null && p.distanceSquared(prev)>.001) {
                        double dist=distance(mouse,prev,p);
                        if (dist<6 && (nearest==null || dist<nearest.distance))
                            nearest=new Handle(i,new Vector2d(p).sub(prev).normalize(),axis,dist,new Ring(u,v,world,cam,mouse));
                        line(d,prev,p,drag!=null && drag.handle.axis==i || over && dist<6 ? GOLD:RGB[i],2);
                    }
                    prev=p;
                }
                continue;
            }
            var dir=cam.axisDirection(world,axis);
            var end=new Vector2d(center).fma(radius,dir);
            double dist=distance(mouse,center,end);
            if (dist<8 && (nearest==null || dist<nearest.distance)) nearest=new Handle(i,dir,axis,dist,null);
            int col=(drag!=null?drag.handle.axis==i:over&&dist<8)?GOLD:RGB[i];
            line(d,center,end,col,3);
            float x=(float)end.x,y=(float)end.y,dx=(float)dir.x,dy=(float)dir.y;
            if (tool==MOVE) d.addTriangleFilled(x+dx*6,y+dy*6,x-dx*6-dy*5,y-dy*6+dx*5,x-dx*6+dy*5,y-dy*6-dx*5,col);
            else d.addRectFilled(x-5,y-5,x+5,y+5,col,1);
            d.addText(x+dx*15-5,y+dy*15-8,col,"XYZ".substring(i,i+1));
        }
        if (tool!=ROTATE && t.allows(tool,0) && t.allows(tool,1) && t.allows(tool,2)) {
            boolean hot=center.distance(mouse)<=9;
            d.addCircleFilled((float)center.x,(float)center.y,8,INK);
            d.addCircleFilled((float)center.x,(float)center.y,5,hot && over?GOLD:WHITE);
            if (hot) nearest=new Handle(3,new Vector2d(.707,-.707),null,0,null);
        }
        return nearest;
    }
}
