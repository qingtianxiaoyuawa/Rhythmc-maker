package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import com.google.gson.*;
import org.joml.Matrix4d;
import org.joml.Vector3d;

import java.util.*;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames.*;

/** The editable channels and their visible coordinates in the current compound hierarchy. */
final class SpatialTarget {
    enum Tool {
        MOVE("移动"), ROTATE("旋转"), SCALE("缩放");
        final String label;
        Tool(String label) { this.label = label; }
    }

    private static final EffectParameterCodec CODEC = EffectParameterCodec.getInstance();
    final JsonObject event;
    final String field;
    final double at;
    final boolean keyed, focused;
    final List<Vector3d> points = new ArrayList<>();
    final Matrix4d parent = new Matrix4d();
    final Vector3d angles;
    final Vector3d size;
    private final List<JsonObject> selection;
    private final Map<String,Double> insertedAxes = new HashMap<>();
    final boolean multipleTimes;
    boolean following;

    static SpatialTarget read(JsonObject d, double beat, List<JsonObject> parents, ClipInspector inspector) {
        if (d == null) return null;
        String field = switch (CODEC.type(d)) {
            case "FIREWORK" -> "locations";
            case "HOLOGRAM" -> "location";
            case "TEXT_DISPLAY" -> "position";
            case "TEXT_DISPLAY_EFFECT" -> new JsonPrimitive("LINEAR_TRANSFORMATION").equals(CODEC.read(d,"type"))
                    ? "position" : null;
            default -> null;
        };
        if (field == null || CODEC.read(d,field) == null) return null;
        var target = new SpatialTarget(d,field,beat,parents,inspector);
        return target.points.isEmpty() ? null : target;
    }

    private SpatialTarget(JsonObject d, String field, double beat, List<JsonObject> parents, ClipInspector inspector) {
        this.field = field;
        event = d;
        focused = inspector!=null && inspector.focused(d);
        selection = focused ? List.copyOf(inspector.selection()) : List.of();
        multipleTimes = selection.stream().anyMatch(k -> !ClipInspector.same(inspector.at(),k.get("at").getAsDouble()));
        keyed = d.has("frames") && d.has("span") && !field.equals("locations");
        double start = StudioEdit.start(d);
        at = localTime(inspector,beat);
        if (field.equals("locations")) {
            for (var p : CODEC.read(d,field).getAsJsonArray()) points.add(vec(p));
        } else {
            var p = visible(d,field,at);
            if (TextCompound.is(d)) p.add(pivot(d));
            points.add(p);
        }
        angles = field.equals("position") ? visible(d,"rotation",at) : new Vector3d();
        size = field.equals("position") ? visible(d,"scale",at) : new Vector3d(1);
        if (TextCompound.is(d)) following = EffectClips.number(TextCompound.info(d),"follow",-1)>=0;
        else if (keyed && field.equals("position")) following = sample(d,"track",at,0).getAsInt()>=0;
        double cursor = start + at;
        for (var layer : parents) {
            cursor += TextCompound.origin(layer);
            double t = Math.clamp(cursor-EffectClips.number(layer,"beat",0),0,EffectClips.span(layer));
            var pivot = pivot(layer);
            var r = visible(layer,"rotation",t);
            var matrix = new Matrix4d().translation(visible(layer,"position",t).add(pivot))
                    .rotateXYZ(r.x,r.y,r.z).scale(visible(layer,"scale",t)).translate(pivot.negate());
            parent.mulLocal(matrix);
            if (TextCompound.info(layer).has("follow"))
                following = TextCompound.info(layer).get("follow").getAsInt() >= 0;
        }
    }

    private static Vector3d pivot(JsonObject d) { return vec(TextCompound.info(d).get("pivot")); }
    private static Vector3d visible(JsonObject d, String ch, double at) {
        if (d.has("frames") && d.has("span")) return vec(TextMotion.pose(d,ch,at));
        var value = vec(CODEC.read(d,ch));
        return ch.equals("rotation") ? value.mul(Math.PI/180) : value;
    }
    private static Vector3d vec(JsonElement value) {
        if (value == null || !value.isJsonArray() || value.getAsJsonArray().size()!=3)
            throw new IllegalArgumentException("请检查三维参数");
        var a = value.getAsJsonArray();
        var v = new Vector3d(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
        if (!v.isFinite()) throw new IllegalArgumentException("三维参数必须是有限数值");
        return v;
    }

    private double localTime(ClipInspector inspector,double beat) {
        if (!keyed) return 0;
        double time=focused ? inspector.at() : beat-StudioEdit.start(event);
        return time>1e-8 && time<EffectClips.span(event)-1e-8 ? time : 0;
    }

    boolean matches(ClipInspector inspector,double beat) {
        return focused==inspector.focused(event) && ClipInspector.same(at,localTime(inspector,beat))
                && (!focused || inspector.selection().size()==selection.size() && inspector.selection().containsAll(selection));
    }

    boolean marker(){return field.equals("locations") || CODEC.type(event).equals("TEXT_DISPLAY_EFFECT");}
    net.minecraft.client.render.entity.state.TextDisplayEntityRenderState caption(){
        if(marker() || TextCompound.is(event))return null;
        var id=CODEC.read(event,"id");
        return id==null?null:StageFrame.caption(id.getAsString());
    }

    Vector3d world(Vector3d origin, int index) {
        return parent.transformPosition(new Vector3d(points.get(index))).add(origin);
    }
    String channel(Tool tool) {
        return switch (tool) { case MOVE -> field; case ROTATE -> "rotation"; case SCALE -> "scale"; };
    }
    boolean allows(Tool tool, int i) {
        if (tool != Tool.MOVE && !field.equals("position")) return false;
        if (!focused) return true;
        if (multipleTimes) return false;
        String ch = channel(tool);
        for (var k : selection) {
            String name = k.get("channel").getAsString();
            if (ClipInspector.same(k.get("at").getAsDouble(),at) && base(name).equals(ch)
                    && (axis(name)<0 || axis(name)==i)) return true;
        }
        return false;
    }
    boolean allows(Tool tool) {
        return allows(tool,0) || allows(tool,1) || allows(tool,2);
    }
    private boolean animated(String ch) {
        return keyed && at!=0 && (ClipInspector.hasChannel(event,"frames",ch)
                || ClipInspector.hasTrimCurve(event,ch));
    }
    private String component(String ch, int i) {
        return keyed && componentMode(event,ch) ? ch+"."+"XYZ".charAt(i) : ch;
    }
    String label(Tool tool) {
        if (focused) return "所选关键帧";
        for (int i=0;i<3;i++) if (animated(component(channel(tool),i))) return "当前拍 · 自动关键帧";
        return TextCompound.is(event) ? "片段整体" : keyed ? "初始值" : "生成位置";
    }
    // Drag and display in degrees. Only authored rotation keys use radians.
    Vector3d value(Tool tool, int index) {
        if (field.equals("locations")) return vec(CODEC.read(event,field).getAsJsonArray().get(index));
        String ch = channel(tool);
        if (!keyed || at==0) return vec(CODEC.read(event,ch));
        var v = vec(sample(event,ch,at,0));
        return tool==Tool.ROTATE ? v.mul(180/Math.PI) : v;
    }

    void write(Tool tool, int index, Vector3d next) {
        if (!next.isFinite()) throw new IllegalArgumentException("三维参数超出范围");
        var old = value(tool,index);
        String fieldName = channel(tool);
        var raw = CODEC.read(event,fieldName).getAsJsonArray().deepCopy();
        var initial = field.equals("locations") ? raw.get(index).getAsJsonArray() : raw;
        boolean changed = false;
        for (int i=0;i<3;i++) {
            if (!allows(tool,i) || Math.abs(old.get(i)-next.get(i))<1e-10) continue;
            String ch = component(fieldName,i);
            if (animated(ch)) {
                var key = ClipInspector.atBeat(event,at,ch);
                if (key==null) {
                    key = focused ? null : ClipInspector.newKey(event,ch,at,0);
                    if (key==null) throw new IllegalArgumentException("此处无法添加关键帧");
                    if (axis(ch)>=0) insertedAxes.put(ch,key.get("value").getAsDouble());
                    event.getAsJsonArray("frames").add(key);
                }
                double n = tool==Tool.ROTATE ? Math.toRadians(next.get(i)) : next.get(i);
                if (axis(ch)<0) key.getAsJsonArray("value").set(i,new JsonPrimitive(n));
                else if (insertedAxes.containsKey(ch) && Math.abs(insertedAxes.get(ch)-n)<1e-9) {
                    // A plane drag may return just one axis to its original curve.
                    event.getAsJsonArray("frames").remove(key);
                    insertedAxes.remove(ch);
                } else key.addProperty("value",n);
            } else if (!focused) {
                initial.set(i,new JsonPrimitive(next.get(i)));
                changed = true;
            }
        }
        if (changed) CODEC.write(event,fieldName,raw);
    }
}
