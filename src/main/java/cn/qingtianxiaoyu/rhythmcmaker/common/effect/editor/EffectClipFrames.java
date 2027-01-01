package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TimeFade;

import com.google.gson.*;

import java.util.*;

/**
 * Relative-beat keys. No animation/authoring fields are written into the official event properties.
 */
public final class EffectClipFrames {
    private EffectClipFrames() {}

    public static List<String> channels(String type) {
        return switch (type) {
            case "TEXT_DISPLAY" ->
                    List.of(
                            "text",
                            "shadowed",
                            "targetOpacity",
                            "color",
                            "glowing",
                            "position",
                            "rotation",
                            "scale",
                            "track");
            case "TIME" -> List.of("time");
            case "TITLE" -> List.of("title", "subtitle");
            case "HOLOGRAM" -> List.of("contents", "location");
            case "EFFECT" -> List.of("amplifier");
            default -> List.of();
        };
    }

    private static final Set<String> VECTORS=Set.of("position","rotation","scale");
    public static boolean vector(String channel){return VECTORS.contains(channel);}
    public static int axis(String channel){
        int dot=channel.indexOf('.');
        return dot>0&&dot+2==channel.length()&&vector(channel.substring(0,dot))?"XYZ".indexOf(channel.charAt(dot+1)):-1;
    }
    public static String base(String channel){
        return axis(channel)<0?channel:channel.substring(0,channel.indexOf('.'));
    }
    public static boolean valid(String type,String channel){
        return channels(type).contains(base(channel));
    }
    public static boolean componentMode(JsonObject d,String field){
        if(!vector(field)||!type(d).equals("TEXT_DISPLAY"))return false;
        for(String list:List.of("frames","trimKeys"))if(d.has(list))
            for(var v:d.getAsJsonArray(list))if(field.equals(v.getAsJsonObject().get("channel").getAsString()))return false;
        return true;
    }
    public static List<String> editable(JsonObject d){
        List<String> fields=new ArrayList<>();
        for(var field:channels(type(d))){
            if(!TextCompound.allowed(d,field))continue;
            if(componentMode(d,field))for(char a:new char[]{'X','Y','Z'})fields.add(field+"."+a);
            else fields.add(field);
        }
        return fields;
    }
    public static void assign(JsonObject properties,String ch,JsonElement value){
        int i=axis(ch);
        boolean rotation=base(ch).equals("rotation");
        if(i<0){
            var copy=value.deepCopy();
            if(rotation)for(int j=0;j<3;j++)copy.getAsJsonArray().set(j,new JsonPrimitive(Math.toDegrees(copy.getAsJsonArray().get(j).getAsDouble())));
            properties.add(ch,copy);
        }else properties.getAsJsonArray(base(ch)).set(i,rotation?new JsonPrimitive(Math.toDegrees(value.getAsDouble())):value.deepCopy());
    }

    /** Independent scalar channels are editor-only. Legacy vectors are not rewritten just by opening a chart. */
    public static void separate(JsonObject d,String field){
        if(!vector(field)||!"TEXT_DISPLAY".equals(type(d)))throw new IllegalArgumentException("无法拆分此属性");
        for(String list:List.of("frames","trimKeys"))if(d.has(list)){
            var result=new JsonArray();
            for(var v:d.getAsJsonArray(list)){
                var k=v.getAsJsonObject();
                if(!field.equals(k.get("channel").getAsString())){result.add(k);continue;}
                var curves=axes(k.get("curve").getAsString());
                for(int i=0;i<3;i++){
                    var part=k.deepCopy();
                    part.addProperty("channel",field+"."+"XYZ".charAt(i));
                    part.addProperty("curve",curves[i]);
                    part.add("value",k.getAsJsonArray("value").get(i).deepCopy());
                    result.add(part);
                }
            }
            d.add(list,result);
        }
        if(d.has("trimBase")&&d.getAsJsonObject("trimBase").has(field)){
            var bases=d.getAsJsonObject("trimBase");var xyz=bases.remove(field).getAsJsonArray();
            for(int i=0;i<3;i++)bases.add(field+"."+"XYZ".charAt(i),xyz.get(i));
        }
    }

    private static boolean windowed(JsonObject d,String ch){
        return type(d).equals("TEXT_DISPLAY")&&studioCurve(type(d),ch)&&
                (d.has("trimKeys")||d.has("trimOrigin"));
    }
    private static JsonElement sourceValue(JsonObject d,String ch,JsonElement fallback){
        return d.has("trimBase")&&d.getAsJsonObject("trimBase").has(ch)&&number(d,"trimOrigin",0)<0
                ?d.getAsJsonObject("trimBase").get(ch):fallback;
    }
    public static String label(String key) {
        if(axis(key)>=0)return label(base(key))+" "+"XYZ".charAt(axis(key));
        return switch (key) {
            case "text", "contents" -> "文字内容";
            case "title" -> "主标题";
            case "subtitle" -> "副标题";
            case "location", "position" -> "位置";
            case "rotation" -> "旋转（弧度）";
            case "scale" -> "缩放";
            case "targetOpacity" -> "不透明度";
            case "color" -> "背景颜色 RGBA";
            case "glowing" -> "发光";
            case "shadowed" -> "阴影";
            case "track" -> "跟随轨道";
            case "amplifier" -> "药水等级（0 为一级）";
            default -> "世界时间";
        };
    }

    /** Legacy amplifier keys are decoded for playback only. */
    public static boolean canAuthorKeys(String type) {
        return !"EFFECT".equals(type) && !channels(type).isEmpty();
    }

    public static boolean studioCurve(String type, String channel) {
        return "TEXT_DISPLAY".equals(type)
                && Set.of("position", "rotation", "scale", "targetOpacity").contains(base(channel));
    }

    public static double officialEase(int id, double fraction) {
        if (id < 0 || id > 33) throw new IllegalArgumentException("未知官方曲线");
        if (fraction >= 1) return 1;
        return cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.easingProgress(fraction, id);
    }

    public static boolean numeric(String k) {
        return Set.of("time", "position", "rotation", "scale", "targetOpacity", "color")
                .contains(base(k));
    }

    public static JsonElement initial(JsonObject p, String k) {
        if(axis(k)>=0)return initial(p,base(k)).getAsJsonArray().get(axis(k));
        if (k.equals("rotation")) {
            JsonArray r = p.getAsJsonArray(k).deepCopy();
            for (int i = 0; i < 3; i++)
                r.set(i, new JsonPrimitive(Math.toRadians(r.get(i).getAsDouble())));
            return r;
        }
        if (p.has(k)) return p.get(k).deepCopy();
        return switch (k) {
            case "glowing", "shadowed" -> new JsonPrimitive(false);
            case "targetOpacity" -> new JsonPrimitive(255);
            case "color" -> JsonParser.parseString("[0,0,0,0]");
            case "track" -> new JsonPrimitive(-1);
            default -> throw new IllegalArgumentException("缺少初始属性：" + label(k));
        };
    }

    /** New keys take their value from the incoming segment, not always the clip's first value. */
    public static JsonElement sample(JsonObject d, String channel, double at, long timeOrigin) {
        if(componentMode(d,channel)){
            var vector=new JsonArray();
            for(char a:new char[]{'X','Y','Z'})vector.add(sample(d,channel+"."+a,at,timeOrigin));
            return vector;
        }
        var properties = d.getAsJsonObject("properties");
        boolean clock = channel.equals("time");
        JsonElement from = clock ? new JsonPrimitive((long)number(d,"startTime",timeOrigin)) : initial(properties,channel);
        JsonElement to = clock ? properties.get("time") : null;
        double start = 0, end = span(d);
        String curve = clock ? "linear" : "step";
        boolean window=windowed(d,channel);
        if(window){
            start=Math.min(0,number(d,"trimOrigin",0));end=Double.POSITIVE_INFINITY;
            from=sourceValue(d,channel,from);
        }
        for(String list:window?List.of("frames","trimKeys"):List.of("frames"))if(d.has(list))for (var element : d.getAsJsonArray(list)) {
            var key = element.getAsJsonObject();
            if (!channel.equals(key.get("channel").getAsString())) continue;
            double t = number(key,"at",0);
            if (t <= at && t >= start) { start = t; from = key.get("value"); }
            else if (t > at && t <= end) { end = t; to = key.get("value"); curve = key.get("curve").getAsString(); }
        }
        if (to == null || "step".equals(curve) || end <= start || !numeric(channel)) return from.deepCopy();
        double f = eased(Math.clamp((at-start)/(end-start),0,1),curve);
        if (clock) return new JsonPrimitive(TimeFade.at(from.getAsLong(),to.getAsLong(),
                TimeFade.Direction.parse(properties.has("direction") ? properties.get("direction").getAsString() : "CLOCKWISE"),f));
        var value = curve.startsWith("axes:")?axisMix(from,to,(at-start)/(end-start),curve)
                :mix(from,to,f,channel.equals("color") || channel.equals("targetOpacity"));
        if (channel.equals("targetOpacity")) return new JsonPrimitive(Math.clamp(value.getAsInt(),0,255));
        if(channel.startsWith("scale."))return new JsonPrimitive(Math.max(0,value.getAsDouble()));
        if (channel.equals("scale")) {
            var axes = value.getAsJsonArray();
            for (int i=0;i<axes.size();i++) axes.set(i,new JsonPrimitive(Math.max(0,axes.get(i).getAsDouble())));
        }
        return value;
    }

    public static String[] axes(String curve){
        if(!curve.startsWith("axes:"))return new String[]{curve,curve,curve};
        var axes=curve.substring(5).split(";",-1);
        if(axes.length!=3)throw new IllegalArgumentException("需要三条分轴曲线");
        for(String value:axes)if(value.startsWith("axes:"))throw new IllegalArgumentException("曲线不能嵌套");
        return axes;
    }

    private static JsonArray axisMix(JsonElement a,JsonElement b,double fraction,String curve){
        var result=new JsonArray();
        var axes=axes(curve);
        for(int j=0;j<3;j++){
            double f="step".equals(axes[j])&&fraction<1?0:eased(fraction,axes[j]);
            result.add(mix(a.getAsJsonArray().get(j),b.getAsJsonArray().get(j),f,false));
        }
        return result;
    }

    public static double eased(double f, String curve) {
        if(curve.startsWith("axes:"))return eased(f,axes(curve)[0]);
        if(curve.startsWith("cubic:"))return StudioBezier.parse(curve).value(f);
        if (curve.startsWith("studio:"))
            return officialEase(Integer.parseInt(curve.substring(7)), f);
        return switch (curve) {
            case "in" -> f * f;
            case "out" -> 1 - (1 - f) * (1 - f);
            case "smooth" -> f * f * (3 - 2 * f);
            case "linear", "step" -> f;
            default -> throw new IllegalArgumentException("未知曲线");
        };
    }

    private static JsonElement mix(JsonElement a, JsonElement b, double f, boolean integer) {
        if (b.isJsonArray()) {
            JsonArray r = new JsonArray();
            for (int i = 0; i < b.getAsJsonArray().size(); i++)
                r.add(mix(a.getAsJsonArray().get(i), b.getAsJsonArray().get(i), f, integer));
            return r;
        }
        double n = a.getAsDouble() + (b.getAsDouble() - a.getAsDouble()) * f;
        if (!Double.isFinite(n)) throw new IllegalArgumentException("关键帧数值无效");
        return integer ? new JsonPrimitive(Math.round(n)) : new JsonPrimitive(n);
    }

    static void expand(ChartManifest c, JsonObject d, JsonObject p, List<JsonObject> out) {
        if (!d.has("frames") || d.getAsJsonArray("frames").isEmpty() && !d.has("startTime")&&!d.has("trimKeys")) return;
        String t = type(d);
        double start = number(d, "beat", 0), len = span(d);
        Map<String, TreeMap<Double, JsonObject>> lanes = new LinkedHashMap<>();
        for (JsonElement item : d.getAsJsonArray("frames")) {
            JsonObject k = item.getAsJsonObject();
            String channel = k.get("channel").getAsString();
            String curve = k.get("curve").getAsString();
            if(curve.startsWith("cubic:")||curve.startsWith("axes:")){
                if(!studioCurve(t,channel)||!vector(channel)&&curve.startsWith("axes:"))
                    throw new IllegalArgumentException("此属性不支持自定义曲线");
                for(String part:axes(curve))eased(.5,part);
            }
            if (curve.startsWith("studio:")) {
                if (!studioCurve(t, channel)) throw new IllegalArgumentException("此属性无官方动画曲线");
                officialEase(Integer.parseInt(curve.substring(7)), 0.5);
            }

            double at = number(k, "at", 0);
            if (!valid(t,channel)
                    || !Double.isFinite(at)
                    || at < 0
                    || at > len
                    || lanes.computeIfAbsent(channel, x -> new TreeMap<>()).put(at, k) != null)
                throw new IllegalArgumentException("关键帧超出长条或在同一属性同拍重复");
        }
        if (t.equals("TIME")) {
            out.clear();
            var keys = lanes.computeIfAbsent("time", ignored -> new TreeMap<>());
            if (d.has("startTime") && !keys.containsKey(0d)) {
                JsonObject k = new JsonObject();
                k.add("value", d.get("startTime"));
                k.addProperty("curve", "step");
                keys.put(0d, k);
            }
            if (!keys.containsKey(len)) {
                JsonObject k = new JsonObject();
                k.add("value", p.get("time"));
                k.addProperty("curve", "linear");
                keys.put(len, k);
            }
            double last = 0;
            Long from = null;
            var dir =
                    TimeFade.Direction.parse(
                            p.has("direction") ? p.get("direction").getAsString() : "CLOCKWISE");
            for (var entry : keys.entrySet()) {
                double at = entry.getKey();
                JsonObject k = entry.getValue();
                long to = k.get("value").getAsLong();
                String curve = k.get("curve").getAsString();
                if (to < 0 || to >= 24000) throw new IllegalArgumentException("世界时间须为 0–23999");
                boolean steps = curve.equals("step") || at == last;
                int count = steps || curve.equals("linear") ? 1 : samples(at - last);
                if (count > 1 && from == null)
                    throw new IllegalArgumentException("第一段使用自定义时间曲线时，请在时间过渡中指定起始时间");
                for (int i = 1; i <= count; i++) {
                    double f = i / (double) count;
                    JsonObject props = p.deepCopy();
                    props.addProperty(
                            "time", i == count ? to : TimeFade.at(from, to, dir, eased(f, curve)));
                    props.addProperty("durationBeats", steps ? 0 : (at - last) / count);
                    out.add(
                            event(
                                    t,
                                    start + (steps ? at : last + (at - last) * (i - 1) / count),
                                    props));
                }
                from = to;
                last = at;
            }
            return;
        }
        // A hidden numeric neighbour still defines the visible part of an interpolation.
        // It never becomes a visible key or an out-of-range official event.
        if(t.equals("TEXT_DISPLAY")&&d.has("trimKeys"))for(var v:d.getAsJsonArray("trimKeys")){
            var key=v.getAsJsonObject();String ch=key.get("channel").getAsString();
            if(!studioCurve(t,ch))continue;
            double pos=number(key,"at",0);
            var lane=lanes.computeIfAbsent(ch,x->new TreeMap<>());
            if(pos<=0){
                var old=lane.floorKey(0d);
                if(old!=null&&old>=pos)continue;
                if(old!=null)lane.remove(old);
            }else if(pos>=len){
                var old=lane.ceilingKey(len);
                if(old!=null&&old<=pos)continue;
                if(old!=null)lane.remove(old);
            }else continue;
            lane.put(pos,key);
        }
        for(String ch:lanes.keySet())if(axis(ch)>=0&&lanes.containsKey(base(ch)))
            throw new IllegalArgumentException("分轴关键帧与原向量冲突，请先拆分 XYZ");
        TreeMap<Double, Map<String, JsonElement>> changes = new TreeMap<>();
        int total = 0;
        for (var lane : lanes.entrySet()) {
            String key = lane.getKey();
            boolean window=windowed(d,key);
            JsonElement prev = window?sourceValue(d,key,initial(p,key)):initial(p,key);
            double last = window?Math.min(0,number(d,"trimOrigin",0)):0;
            JsonElement emitted=initial(p,key);
            for (var entry : lane.getValue().entrySet()) {
                double at = entry.getKey();
                JsonObject k = entry.getValue();
                JsonElement value = k.get("value");
                String curve = k.get("curve").getAsString();
                if(window&&at<=0){prev=value;last=at;continue;}
                if (!numeric(key) && !curve.equals("step"))
                    throw new IllegalArgumentException(label(key) + "仅支持阶梯变化");
                boolean split=curve.startsWith("axes:");
                boolean custom=curve.startsWith("cubic:")||split;
                boolean studio = curve.startsWith("studio:")||custom;
                if (studio && !studioCurve(t, key))
                    throw new IllegalArgumentException("此属性无官方动画曲线");
                int n =
                        curve.equals("step") || curve.equals("studio:31")
                                ? 1
                                : studio ? Math.max(16, samples(at - last)) : samples(at - last);
                List<Double> ticks=null;
                if(custom){
                    var set=new java.util.TreeSet<Double>();
                    for(String part:new java.util.HashSet<>(java.util.Arrays.asList(axes(curve)))){
                        if(part.startsWith("cubic:"))set.addAll(StudioBezier.parse(part).samples(at-last));
                        else for(int i=1;i<=n;i++)set.add(i/(double)n);
                    }
                    ticks=List.copyOf(set);n=ticks.size();
                }
                if(n>8190)throw new IllegalArgumentException(label(key)+" 曲线生成事件过多，请缩短范围");
                for (int i = 1; i <= n; i++) {
                    double u = ticks==null?i/(double)n:ticks.get(i-1);
                    double when = i == n ? at : last + (at - last) * u;
                    if(window&&(when<=0||when>=len))continue;
                    if(++total>8190)throw new IllegalArgumentException(label(key)+" 曲线生成事件过多，请缩短范围");
                    JsonElement v =
                            i == n
                                    ? value
                                    : split?axisMix(prev,value,u,curve):mix(
                                            prev,
                                            value,
                                            eased(u, curve),
                                            key.equals("color") || key.equals("targetOpacity"));
                    if (studio && key.equals("targetOpacity"))
                        v = new JsonPrimitive(Math.clamp(v.getAsInt(), 0, 255));
                    if(studio&&key.startsWith("scale."))v=new JsonPrimitive(Math.max(0,v.getAsDouble()));
                    if (studio && key.equals("scale")) {
                        JsonArray scale = new JsonArray();
                        for (var axis : v.getAsJsonArray())
                            scale.add(Math.max(0, axis.getAsDouble()));
                        v = scale;
                    }
                    if(custom&&emitted.equals(v))continue;
                    emitted=v;
                    changes.computeIfAbsent(when, x -> new LinkedHashMap<>()).put(key, v);
                }
                last = at;
                prev = value;
            }
        }
        JsonObject state = p.deepCopy();
        if (t.equals("TEXT_DISPLAY")) state.add("rotation", initial(p, "rotation"));
        for (var change : changes.entrySet()) {
            double at = start + change.getKey();
            var values = change.getValue();
            if(t.equals("TEXT_DISPLAY")){
                for(String ch:List.copyOf(values.keySet()))if(axis(ch)>=0){
                    var v=values.remove(ch);
                    JsonArray merged=values.computeIfAbsent(base(ch),k->state.getAsJsonArray(k).deepCopy()).getAsJsonArray();
                    merged.set(axis(ch),v);
                }
            }
            values.forEach(state::add);
            if (t.equals("TEXT_DISPLAY")) {
                boolean transform = false;
                for (var kv : values.entrySet()) {
                    String key = kv.getKey();
                    if (Set.of("position", "rotation", "scale").contains(key)) {
                        transform = true;
                        continue;
                    }
                    JsonObject props = withId(p);
                    props.add(key, kv.getValue());
                    if (key.equals("track")) {
                        out.add(
                                event(
                                        kv.getValue().getAsInt() < 0
                                                ? "TEXT_DISPLAY_DESYNC_TRACK"
                                                : "TEXT_DISPLAY_SYNC_TRACK",
                                        at,
                                        props));
                        continue;
                    }
                    props.addProperty(
                            "type",
                            switch (key) {
                                case "text" -> "TEXT";
                                case "glowing" -> "GLOWING";
                                case "shadowed" -> "SHADOW";
                                case "targetOpacity" -> "OPACITY";
                                default -> "BACKGROUND_COLOR";
                            });
                    out.add(event("TEXT_DISPLAY_EFFECT", at, props));
                }
                if (transform) {
                    JsonObject props = withId(p);
                    props.addProperty("type", "LINEAR_TRANSFORMATION");
                    for (String key : List.of("position", "rotation", "scale"))
                        props.add(key, state.get(key));
                    // Authoring curves use radians, the official LINEAR_TRANSFORMATION consumes degrees.
                    if(d.has("degreeTransforms")){
                        var degrees=new JsonArray();
                        for(var axis:state.getAsJsonArray("rotation"))degrees.add(Math.toDegrees(axis.getAsDouble()));
                        props.add("rotation",degrees);
                    }
                    out.add(event("TEXT_DISPLAY_EFFECT", at, props));
                }
            } else if (t.equals("HOLOGRAM")) {
                out.add(event("REMOVE_HOLOGRAM", at, withId(p)));
                out.add(event(t, at, state));
            } else if (t.equals("EFFECT")) {
                state.addProperty("duration", potionDuration(d, millis(c, at, start + len - at)));
                out.add(event(t, at, state));
            } else if (t.equals("TITLE")) {
                state.addProperty("fadeIn", 0);
                long remain = millis(c, at, start + len - at);
                long fade = (long) number(p, "fadeOut", 0);
                if (remain < fade) throw new IllegalArgumentException("标题文字关键帧不能放在淡出段内");
                state.addProperty("stay", remain - fade);
                out.add(event(t, at, state));
            }
        }
    }

    private static int samples(double beats) {
        if (beats > 512) throw new IllegalArgumentException("曲线段过长，请分段");
        return Math.max(1, (int) Math.ceil(beats * 16));
    }
}
