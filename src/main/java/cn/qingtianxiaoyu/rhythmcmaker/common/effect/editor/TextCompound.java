package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import com.google.gson.*;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.*;
import java.util.function.DoubleUnaryOperator;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames.*;

/** Authoring-only TextDisplay tree. Children use beats relative to the untrimmed content origin. */
public final class TextCompound {
    private TextCompound() {}
    public static final int LIMIT=8;
    public static final String TEXT="TEXT_DISPLAY";
    private static final Gson JSON=new Gson();
    private static final Set<String> TRANSFORMS=Set.of("position","rotation","scale","targetOpacity");
    public static boolean is(JsonObject d){return d!=null&&d.has("compound");}
    public static JsonObject info(JsonObject d){return d.getAsJsonObject("compound");}
    public static String name(JsonObject d){return info(d).get("name").getAsString();}
    public static double origin(JsonObject d){return number(d,"beat",0)-number(info(d),"in",0);}
    public static List<JsonObject> children(JsonObject d){
        return info(d).getAsJsonArray("layers").asList().stream().map(JsonElement::getAsJsonObject).toList();
    }
    public static EffectEditorLayout layout(JsonObject d){
        return JSON.fromJson(info(d).get("layout"),EffectEditorLayout.class);
    }
    public static boolean allowed(JsonObject d,String ch){return !is(d)||TRANSFORMS.contains(base(ch));}
    public static void contents(JsonObject d,List<JsonObject> layers,EffectEditorLayout rows){
        if(CanvasPicture.is(d))throw new IllegalArgumentException("请在画布中修改自定义画面");
        var a=new JsonArray();
        for(var child:layers){
            var copy=child.deepCopy();
            copy.remove("_effectEditorSlot");
            a.add(copy);
        }
        info(d).add("layers",a);
        info(d).add("layout",JSON.toJsonTree(rows));
    }
    public static JsonObject create(String title,double start,double length,List<JsonObject> layers,EffectEditorLayout rows){
        var d=shell(title,start,length,layers,rows);
        validate(d,0);
        info(d).add("pivot",center(d,-1));
        freshIds(d);
        return d;
    }
    static JsonObject shell(String title,double start,double length,List<JsonObject> layers,EffectEditorLayout rows){
        var p=EffectParameterCodec.getInstance().createDefaults(TEXT);
        p.addProperty("text",title);p.add("position",array(new Vector3d()));
        p.addProperty("targetOpacity",255);
        var d=event(TEXT,start,p);
        d.addProperty("initialState",true);d.addProperty("degreeTransforms",true);
        d.addProperty("span",length);d.add("frames",new JsonArray());
        var meta=new JsonObject();
        meta.addProperty("name",title);meta.addProperty("in",0);
        d.add("compound",meta);
        contents(d,layers,rows);
        meta.add("pivot",array(new Vector3d()));
        return d;
    }
    public static void freshIds(JsonObject d){
        d.getAsJsonObject("properties").addProperty("id","T"+UUID.randomUUID().toString().replace("-",""));
        if(!is(d))return;
        Map<String,String> groups=new HashMap<>();
        for(var child:children(d)){
            if(child.has("editGroup"))child.addProperty("editGroup",groups.computeIfAbsent(
                    child.get("editGroup").getAsString(),ignored->UUID.randomUUID().toString()));
            // A cloned split must never rejoin using the original entities' identifiers.
            for(String key:List.of("cutId","cutSource","cutLeft","cutRight"))child.remove(key);
            freshIds(child);
        }
    }
    public static void validate(JsonObject d,int ancestors){
        if(!TEXT.equals(type(d)))throw new IllegalArgumentException("复合片段仅支持文本展示实体");
        if(!Double.isFinite(number(d,"beat",-1))||number(d,"beat",-1)<0||!(span(d)>0)||!Double.isFinite(span(d)))
            throw new IllegalArgumentException("文本图层拍点或时长无效");
        if(!d.has("frames")||!d.get("frames").isJsonArray()||!d.has("properties")||!d.get("properties").isJsonObject())
            throw new IllegalArgumentException("缺少文本展示实体参数");
        for(String key:List.of("cutSource","cutLeft","cutRight"))if(d.has(key)){
            var saved=d.getAsJsonObject(key);
            if(saved.has("cutSource")||saved.has("cutLeft")||saved.has("cutRight"))
                throw new IllegalArgumentException("切分关联无效");
            validate(saved,ancestors);
        }
        if(!is(d))return;
        if(ancestors>=LIMIT)throw new IllegalArgumentException("复合片段最多嵌套 8 层");
        if(!Double.isFinite(origin(d))||name(d).isBlank())throw new IllegalArgumentException("复合片段名称或时间无效");
        for(String list:List.of("frames","trimKeys"))if(d.has(list))for(var frame:d.getAsJsonArray(list)){
            if(!allowed(d,frame.getAsJsonObject().get("channel").getAsString()))
                throw new IllegalArgumentException("整体仅支持变换与不透明度关键帧");
        }
        if(d.has("motions"))for(var m:d.getAsJsonArray("motions"))
            if(m.getAsJsonObject().get("preset").getAsString().equals("TYPEWRITER"))
                throw new IllegalArgumentException("打字机动画请在单个文本图层上使用");
        if(!info(d).has("pivot"))throw new IllegalArgumentException("缺少复合片段旋转中心");
        vector(info(d).get("pivot"));
        if(info(d).has("follow")&&number(info(d),"follow",-1)<-1)throw new IllegalArgumentException("整体跟随轨道无效");
        if(CanvasPicture.is(d)){CanvasPicture.validate(d,ancestors);return;}
        var rows=layout(d);
        var layers=children(d);
        if(layers.isEmpty()||rows.positions.size()!=layers.size()||rows.groups!=null||rows.second!=null)
            throw new IllegalArgumentException("复合片段需要有效的文本图层");
        Set<String> ids=new HashSet<>();
        for(var row:rows.tracks)if(!TEXT.equals(row.type)||row.id==null||!ids.add(row.id))
            throw new IllegalArgumentException("复合片段仅允许文本展示实体轨道");
        for(int i=0;i<layers.size();i++){
            var pos=rows.positions.get(i);
            if(!ids.contains(pos.trackId)||!Double.isFinite(pos.beat)||pos.denominator<1||pos.denominator>32
                    ||Math.abs(pos.beat-number(layers.get(i),"beat",-1))>1e-7)
                throw new IllegalArgumentException("文本图层轨道或拍点无效");
            validate(layers.get(i),ancestors+1);
        }
    }
    private static Vector3d vector(JsonElement a){
        var v=a.getAsJsonArray();
        var r=new Vector3d(v.get(0).getAsDouble(),v.get(1).getAsDouble(),v.get(2).getAsDouble());
        if(!r.isFinite())throw new IllegalArgumentException("变换数值无效");
        return r;
    }
    private static JsonArray array(Vector3d v){
        var a=new JsonArray();a.add(v.x);a.add(v.y);a.add(v.z);return a;
    }
    private static Quaterniond rotation(Vector3d v){return new Quaterniond().rotationXYZ(v.x,v.y,v.z);}
    public static JsonArray center(JsonObject d,int index){
        if(CanvasPicture.is(d))return array(new Vector3d());
        Vector3d low=new Vector3d(Double.POSITIVE_INFINITY),high=new Vector3d(Double.NEGATIVE_INFINITY);
        int i=0;
        for(var child:children(d)){
            var pos=vector(child.getAsJsonObject("properties").get("position"));
            if(is(child))pos.add(vector(info(child).get("pivot")));
            if(i++==index)return array(pos);
            low.min(pos);high.max(pos);
        }
        return array(low.add(high).mul(.5));
    }
    public static void pivot(JsonObject d,JsonArray next){
        var p=d.getAsJsonObject("properties");
        var delta=vector(next).sub(vector(info(d).get("pivot")));
        var adjustment=rotation(vector(initial(p,"rotation"))).transform(new Vector3d(delta).mul(vector(p.get("scale")))).sub(delta);
        p.add("position",array(vector(p.get("position")).add(adjustment)));
        for(String list:List.of("frames","trimKeys"))if(d.has(list))for(var item:d.getAsJsonArray(list)){
            var k=item.getAsJsonObject();String ch=k.get("channel").getAsString();
            if(ch.equals("position"))k.add("value",array(vector(k.get("value")).add(adjustment)));
            else if(base(ch).equals("position"))k.addProperty("value",k.get("value").getAsDouble()+adjustment.get(axis(ch)));
        }
        // A left trim samples the original incoming segment from trimBase, before the visible keys.
        if(d.has("trimBase")){
            var source=d.getAsJsonObject("trimBase");
            if(source.has("position"))source.add("position",array(vector(source.get("position")).add(adjustment)));
            for(int i=0;i<3;i++){
                String ch="position."+"XYZ".charAt(i);
                if(source.has(ch))source.addProperty(ch,source.get(ch).getAsDouble()+adjustment.get(i));
            }
        }
        info(d).add("pivot",next.deepCopy());
    }
    public static void reset(JsonObject d){
        var p=d.getAsJsonObject("properties");
        p.add("position",array(new Vector3d()));p.add("rotation",array(new Vector3d()));
        p.add("scale",array(new Vector3d(1)));p.addProperty("targetOpacity",255);
        d.add("frames",new JsonArray());
        for(String field:List.of("trimKeys","trimBase","trimOrigin","motions"))d.remove(field);
        info(d).remove("follow");
    }
    /** The parent is retimed by StudioEdit or EffectClips. Apply the same mapping to the source window. */
    public static void retimeChildren(JsonObject d,DoubleUnaryOperator map){
        if(!is(d))return;
        var meta=info(d);double offset=-number(meta,"in",0),base=map.applyAsDouble(offset);
        meta.addProperty("in",-base);
        var rows=layout(d);
        int i=0;
        for(var child:children(d)){
            double start=offset+number(child,"beat",0),mapped=map.applyAsDouble(start);
            DoubleUnaryOperator relative=t->map.applyAsDouble(start+t)-mapped;
            retimeChildren(child,relative);
            TextMotion.retime(child,relative);
            for(String list:List.of("frames","trimKeys"))if(child.has(list))for(var v:child.getAsJsonArray(list)){
                var k=v.getAsJsonObject();k.addProperty("at",relative.applyAsDouble(number(k,"at",0)));
            }
            if(child.has("trimOrigin"))child.addProperty("trimOrigin",relative.applyAsDouble(number(child,"trimOrigin",0)));
            child.addProperty("beat",mapped-base);child.addProperty("span",relative.applyAsDouble(span(child)));
            rows.positions.get(i++).beat=mapped-base;
        }
        meta.add("layout",JSON.toJsonTree(rows));
    }
    // TextMotion expands a block to many step keys. Index once per node and reuse across
    // every leaf; delegate actual easing, trim handles and independent axes to the editor.
    private static final class Sampler {
        private final JsonObject draft;
        private final Map<String,NavigableMap<Double,JsonElement>> steps=new HashMap<>();
        private final Set<String> continuous=new HashSet<>();
        Sampler(JsonObject d){
            draft=d;
            for(String list:List.of("frames","trimKeys"))if(d.has(list))for(var v:d.getAsJsonArray(list)){
                var k=v.getAsJsonObject();
                String ch=k.get("channel").getAsString();
                if(!list.equals("frames")||axis(ch)>=0||!"step".equals(k.get("curve").getAsString())){
                    continuous.add(base(ch));continue;
                }
                steps.computeIfAbsent(ch,x->new TreeMap<>()).put(number(k,"at",0),k.get("value"));
            }
            if(d.has("trimOrigin"))continuous.addAll(TRANSFORMS);
        }
        JsonElement at(String ch,double time){
            if(continuous.contains(ch))return sample(draft,ch,time,0);
            var lane=steps.get(ch);
            var entry=lane==null?null:lane.floorEntry(time);
            return entry==null?initial(draft.getAsJsonObject("properties"),ch):entry.getValue().deepCopy();
        }
    }
    private record Node(JsonObject draft,double start,Vector3d pivot,Sampler sampler){
        Node(JsonObject d,double start,Vector3d pivot){this(d,start,pivot,new Sampler(d));}
    }
    public static List<JsonObject> flatten(JsonObject d){
        validate(d,0);
        if(CanvasPicture.is(d))return picture(d,null);
        List<JsonObject> leaves=new ArrayList<>();
        double start=number(d,"beat",0);
        visit(d,start,start,start+span(d),new ArrayDeque<>(),leaves);
        if(leaves.isEmpty())throw new IllegalArgumentException("裁剪范围内没有文本图层，请调整片段边缘");
        return leaves;
    }
    // Sample the whole drawing once at each time. Per-leaf sampling of animated curves grows
    // quadratically with long drawings and can otherwise exhaust memory before validation.
    private record Pose(double at, Vector3d offset, Quaterniond rotation, Vector3d scale, double alpha, Matrix4d track) {}
    private static List<JsonObject> picture(JsonObject d, ChartManifest.Track track) {
        var baked=d.has("motions")?TextMotion.bake(d):d;
        var sampler=new Sampler(baked);
        var times=new TreeSet<Double>();times.add(0d);
        ticks(times,baked,0,0,span(d));
        if((long)times.size()*CanvasPicture.count(d)>65536 || times.size()>2600)
            throw new IllegalArgumentException("画面动画采样过多，请减少展示实体或缩短动画");
        var binding=track==null?null:PictureTrack.sample(track,d,times);
        var pivot=vector(info(d).get("pivot"));
        var poses=new ArrayList<Pose>(times.size());
        for(double at:times){
            var scale=vector(sampler.at("scale",at));
            var q=rotation(vector(sampler.at("rotation",at)));
            var shift=vector(sampler.at("position",at)).add(pivot).sub(new Vector3d(pivot).mul(scale).rotate(q));
            Matrix4d parent=binding==null?null:PictureTrack.transform(binding.poseAt(number(d,"beat",0)+at));
            poses.add(new Pose(at,shift,q,scale,Math.clamp(sampler.at("targetOpacity",at).getAsDouble()/255d,0,1),parent));
        }
        var leaves=CanvasPicture.leaves(d);
        for(var leaf:leaves){
            leaf.addProperty("beat",number(d,"beat",0));
            var props=leaf.getAsJsonObject("properties");
            if(binding==null&&number(info(d),"follow",-1)>=0)props.add("track",info(d).get("follow"));
            boolean plane=CanvasPicture.PLANE.equals(props.get("text").getAsString());
            var color=props.getAsJsonArray("color").deepCopy();
            int alpha=plane?color.get(3).getAsInt():props.get("targetOpacity").getAsInt();
            var baseScale=vector(props.get("scale"));
            double angle=vector(initial(props,"rotation")).z;
            double cos=Math.cos(angle),sin=Math.sin(angle);
            // Transform the geometric centre, then reconstruct the renderer's bottom anchor.
            double anchorY=plane?CanvasPicture.PLANE_H*.5:.125;
            var center=vector(props.get("position")).add(new Vector3d(.0125*baseScale.x,anchorY*baseScale.y,0).rotateZ(angle));
            var previous=new JsonObject();
            for(var pose:poses){
                var scale=pose.scale;
                double along=Math.hypot(scale.x*cos,scale.y*sin);
                double across=along<1e-10?Math.hypot(scale.x*sin,scale.y*cos):Math.abs(scale.x*scale.y/along);
                // For anisotropic parent scaling, preserve the stroke centreline and area.
                double z=along<1e-10?angle:Math.atan2(scale.y*sin,scale.x*cos);
                var turn=new Quaterniond(pose.rotation).rotateZ(z);
                var size=new Vector3d(baseScale).mul(along,across,scale.z);
                var position=new Vector3d(center).mul(scale).rotate(pose.rotation).add(pose.offset);
                if(pose.track!=null){
                    pose.track.transformPosition(position);
                    var u=pose.track.transformDirection(new Vector3d(1,0,0).rotate(turn));
                    var v=pose.track.transformDirection(new Vector3d(0,1,0).rotate(turn));
                    double width=u.length();
                    var normal=new Vector3d(u).cross(v);
                    if(width>1e-9 && normal.lengthSquared()>1e-18){
                        u.div(width);
                        double height=normal.length()/width;
                        normal.normalize();
                        turn.setFromNormalized(new Matrix3d(u,new Vector3d(normal).cross(u),normal));
                        size.mul(width,height,1);
                    }else size.zero();
                }
                position.sub(new Vector3d(.0125*size.x,anchorY*size.y,0).rotate(turn));
                var values=new JsonObject();
                values.add("position",array(position));
                values.add("rotation",array(turn.getEulerAnglesXYZ(new Vector3d())));
                values.add("scale",array(size));
                int opacity=(int)Math.round(alpha*pose.alpha);
                if(plane){
                    var rgba=color.deepCopy();rgba.set(3,new JsonPrimitive(opacity));values.add("color",rgba);
                }else values.addProperty("targetOpacity",opacity);
                for(var kv:values.entrySet()){
                    if(pose.at==0)assign(props,kv.getKey(),kv.getValue());
                    else if(!kv.getValue().equals(previous.get(kv.getKey()))){
                        var key=new JsonObject();key.addProperty("channel",kv.getKey());key.addProperty("at",pose.at);
                        key.addProperty("curve","step");key.add("value",kv.getValue());leaf.getAsJsonArray("frames").add(key);
                    }
                }
                previous=values;
            }
        }
        return leaves;
    }
    private static void visit(JsonObject d,double start,double lo,double hi,Deque<Node> parents,List<JsonObject> leaves){
        lo=Math.max(lo,start);hi=Math.min(hi,start+span(d));
        if(hi-lo<1e-8)return;
        if(is(d)){
            parents.push(new Node(d.has("motions")?TextMotion.bake(d):d,start,vector(info(d).get("pivot"))));
            double base=start-number(info(d),"in",0);
            for(var child:children(d))visit(child,base+number(child,"beat",0),lo,hi,parents,leaves);
            parents.pop();return;
        }
        if(lo==start&&hi==start+span(d)&&parents.stream().allMatch(n->identity(n.draft))){
            var result=d.deepCopy();result.addProperty("beat",start);leaves.add(result);return;
        }
        leaves.add(bake(d.has("motions")?TextMotion.bake(d):d,start,lo,hi,parents));
    }
    public static boolean unmodifiedWindow(JsonObject d){
        return identity(d)&&!d.has("motions")&&Math.abs(number(info(d),"in",0))<1e-8
                &&children(d).stream().allMatch(child->number(child,"beat",0)+span(child)<=span(d)+1e-8);
    }
    private static boolean identity(JsonObject d){
        var p=d.getAsJsonObject("properties");
        return !info(d).has("follow")&&!d.has("trimKeys")&&d.getAsJsonArray("frames").isEmpty()
                &&vector(p.get("position")).lengthSquared()==0&&vector(p.get("rotation")).lengthSquared()==0
                &&vector(p.get("scale")).equals(new Vector3d(1))&&number(p,"targetOpacity",255)==255;
    }
    private static void ticks(TreeSet<Double> ticks,JsonObject d,double start,double lo,double hi){
        boolean curve=false;
        for(String list:List.of("frames","trimKeys"))if(d.has(list))for(var item:d.getAsJsonArray(list)){
            var key=item.getAsJsonObject();double at=start+number(key,"at",0);
            if(at>=lo&&at<hi-1e-8)ticks.add(at);
            curve|=!"step".equals(key.get("curve").getAsString());
        }
        if(curve){
            if(hi-lo>512)throw new IllegalArgumentException("复合曲线过长，请分段");
            for(int i=1;i<(hi-lo)*16;i++)ticks.add(lo+i/16d);
        }
    }
    private static JsonObject bake(JsonObject leaf,double start,double lo,double hi,Deque<Node> parents){
        var times=new TreeSet<Double>();times.add(lo);
        ticks(times,leaf,start,lo,hi);
        for(var n:parents)ticks(times,n.draft,n.start,lo,hi);
        var out=event(TEXT,lo,leaf.getAsJsonObject("properties"));
        out.addProperty("initialState",true);out.addProperty("degreeTransforms",true);
        out.addProperty("span",hi-lo);
        var frames=new JsonArray();out.add("frames",frames);
        var previous=new JsonObject();
        var sampler=new Sampler(leaf);
        for(double at:times){
            double local=at-start;
            var values=new JsonObject();
            for(String ch:channels(TEXT))values.add(ch,sampler.at(ch,local));
            Vector3d position=vector(values.get("position")),scale=vector(values.get("scale"));
            Vector3d angles=vector(values.get("rotation"));
            double opacity=1;
            for(var n:parents){
                double t=at-n.start;
                Vector3d factors=vector(n.sampler.at("scale",t));
                var r=vector(n.sampler.at("rotation",t));
                var q=rotation(r);
                position.sub(n.pivot).mul(factors).rotate(q).add(n.pivot).add(vector(n.sampler.at("position",t)));
                // A shear cannot be represented by the single TRS transform of a TextDisplay.
                if(Math.abs(factors.x-factors.y)>1e-8||Math.abs(factors.x-factors.z)>1e-8){
                    var child=rotation(angles);
                    var a=child.transform(new Vector3d(1,0,0)).mul(factors);
                    var b=child.transform(new Vector3d(0,1,0)).mul(factors);
                    var c=child.transform(new Vector3d(0,0,1)).mul(factors);
                    if(Math.max(Math.abs(a.dot(b)),Math.max(Math.abs(a.dot(c)),Math.abs(b.dot(c))))>1e-7)
                        throw new IllegalArgumentException("旋转图层与非等比缩放产生斜切，请使用等比缩放");
                    scale.mul(a.length(),b.length(),c.length());
                }else scale.mul(factors);
                if(r.lengthSquared()!=0){
                    if(angles.lengthSquared()==0)angles=r;
                    else angles=q.mul(rotation(angles)).normalize().getEulerAnglesXYZ(new Vector3d());
                }
                opacity*=n.sampler.at("targetOpacity",t).getAsDouble()/255;
                if(info(n.draft).has("follow"))values.add("track",info(n.draft).get("follow"));
            }
            values.add("position",array(position));values.add("rotation",array(angles));values.add("scale",array(scale));
            values.addProperty("targetOpacity",Math.clamp(Math.round(values.get("targetOpacity").getAsDouble()*opacity),0,255));
            var rgba=values.getAsJsonArray("color");
            rgba.set(3,new JsonPrimitive(Math.clamp(Math.round(rgba.get(3).getAsDouble()*opacity),0,255)));
            for(var kv:values.entrySet()){
                String ch=kv.getKey();var value=kv.getValue();
                if(at==lo)assign(out.getAsJsonObject("properties"),ch,value);
                else if(!value.equals(previous.get(ch))){
                    var key=new JsonObject();key.addProperty("channel",ch);key.addProperty("at",at-lo);
                    key.addProperty("curve","step");key.add("value",value);frames.add(key);
                }
            }
            previous=values;
        }
        return out;
    }
    static List<JsonObject> expand(ChartManifest chart,JsonObject d){
        return expanded(chart,flatten(d));
    }
    static List<JsonObject> onTrack(ChartManifest chart,JsonObject d,ChartManifest.Track track){
        return expanded(chart,picture(d,track));
    }
    private static List<JsonObject> expanded(ChartManifest chart,List<JsonObject> leaves){
        var result=new ArrayList<JsonObject>();
        for(var leaf:leaves){
            var bound=SharedEffectClips.followPlan(chart,leaf);
            result.addAll(bound==null?compile(chart,leaf):bound);
        }
        result.sort(Comparator.comparingDouble(a->number(a,"beat",0)));
        return result;
    }
}
