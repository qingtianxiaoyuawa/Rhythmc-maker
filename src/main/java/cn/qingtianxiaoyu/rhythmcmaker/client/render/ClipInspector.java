package cn.qingtianxiaoyu.rhythmcmaker.client.render;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.*;

import com.google.gson.*;

import imgui.ImGui;
import imgui.type.*;

import java.util.*;

final class ClipInspector {
    final InspectorPanel panel=new InspectorPanel();
    private final EffectPalette palette=new EffectPalette();
    static String labelForCurve(int id) {
        if (id == 0) return "线性";
        String[] families = {"正弦", "二次", "三次", "四次", "五次", "指数", "圆形", "回退", "弹性", "弹跳", "阶跃"};
        return families[(id - 1) / 3] + " · " + new String[] {"缓入", "缓出", "缓入缓出"}[(id - 1) % 3];
    }

    static JsonObject nextKey(JsonObject d, JsonObject k) {
        double at = k.get("at").getAsDouble();
        String ch = k.get("channel").getAsString();
        JsonObject next = null;
        for (var item : d.getAsJsonArray("frames")) {
            var candidate = item.getAsJsonObject();
            double b = candidate.get("at").getAsDouble();
            if (b > at
                    && ch.equals(candidate.get("channel").getAsString())
                    && (next == null || b < next.get("at").getAsDouble())) next = candidate;
        }
        return next;
    }

    final StudioCurvePanel curves=new StudioCurvePanel();

    private static String storedLabel(String curve) {
        if(curve.startsWith("axes:"))return "分轴曲线";
        if(curve.startsWith("cubic:"))return "自定义贝塞尔";
        return switch (curve) {
            case "linear" -> "线性";
            case "step" -> labelForCurve(31);
            case "in" -> labelForCurve(4);
            case "out" -> labelForCurve(5);
            case "smooth" -> "旧版平滑（保持）";
            default ->
                    curve.startsWith("studio:")
                            ? labelForCurve(Integer.parseInt(curve.substring(7)))
                            : "旧版曲线";
        };
    }

    static void sketch(String curve) {
        int id =
                switch (curve) {
                    case "linear" -> 0;
                    case "step" -> 31;
                    case "in" -> 4;
                    case "out" -> 5;
                    default ->
                            curve.startsWith("studio:") ? Integer.parseInt(curve.substring(7)) : -1;
                };
        if (id < 0&&!curve.startsWith("axes:")&&!curve.startsWith("cubic:")&&!curve.equals("smooth")) return;
        float x = ImGui.getCursorScreenPosX(),
                y = ImGui.getCursorScreenPosY(),
                w = Math.max(1, ImGui.getContentRegionAvailX()),
                h = 42;
        ImGui.dummy(w, h);
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + w, y + h, 0xff292521, 4);
        if (w <= 12) return;
        float prevX = x + 6, prevY = y + 32;
        draw.addLine(x + 6, prevY, x + w - 6, prevY, 0xff49443c, 1);
        for (int i = 1; i <= 48; i++) {
            double f = i / 48d;
            float px = x + 6 + (w - 12) * (float) f,
                    py = y + 32 - 22 * (float) (id<0?EffectClipFrames.eased(f,curve):EffectClipFrames.officialEase(id, f));
            draw.addLine(prevX, prevY, px, py, 0xffd5cd86, 1.5f);
            prevX = px;
            prevY = py;
        }
    }

    private boolean outgoing(JsonObject d, JsonObject k, Runnable before) {
        String ch = k.get("channel").getAsString();
        var next = nextKey(d, k);
        boolean time = EffectClips.type(d).equals("TIME") && ch.equals("time");
        if (!time && !EffectClipFrames.studioCurve(EffectClips.type(d), ch)) return false;
        if(!time&&ImGui.smallButton("编辑到本帧的曲线"))curves.open(k);
        if (next == null) {
            if(ImGui.isItemHovered())ImGui.setTooltip("没有下一同属性关键帧");
            return false;
        }
        String curve = next.get("curve").getAsString();
        ImGui.textDisabled(
                String.format(
                        Locale.ROOT,
                        "到第 %.3f 拍",
                        1 + EffectClips.number(d, "beat", 0) + next.get("at").getAsDouble()));
        if(!time){
            sketch(curve);
            if(ImGui.smallButton("编辑到下一帧的曲线"))curves.open(next);
        }
        if (!ImGui.beginCombo(
                time ? "过渡方式" : "区间曲线",
                time
                        ? (curve.equals("linear")
                                ? "线性渐变"
                                : curve.equals("step") ? "瞬切" : "旧版曲线（保持）")
                        : storedLabel(curve))) return false;
        boolean changed = false;
        try {
            for (int i = 0; i < (time ? 2 : 34); i++) {
                String value = time ? (i == 0 ? "linear" : "step") : "studio:" + i;
                String label = time ? (i == 0 ? "线性渐变" : "瞬切") : labelForCurve(i);
                if (ImGui.selectable(label, value.equals(curve)) && !value.equals(curve)) {
                    before.run();
                    next.addProperty("curve", value);
                    changed = true;
                }
            }
        } finally {
            ImGui.endCombo();
        }
        return changed;
    }

    private JsonObject owner, selected;
    private java.util.function.ToLongFunction<JsonObject> timeOrigin = d -> 0;

    void timeOrigin(java.util.function.ToLongFunction<JsonObject> origin) { timeOrigin = origin; }

    private final Set<JsonObject> picked = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean individual;
    boolean picked(JsonObject d,JsonObject key){return focused(d)&&picked.contains(key);}
    Set<JsonObject> selection(){return picked;}

    // Frame objects belong to a single draft. History stores offsets into its matching deep copy.
    record Selection(List<Integer> indices, int anchor, boolean individual) {}
    Selection snapshot(JsonObject d){
        if(!focused(d))return null;
        var frames=d.getAsJsonArray("frames");
        var indices=new ArrayList<Integer>();
        int anchor=-1;
        for(int i=0;i<frames.size();i++){
            var item=frames.get(i).getAsJsonObject();
            if(item==selected)anchor=i;
            if(picked.contains(item))indices.add(i);
        }
        return anchor<0?null:new Selection(List.copyOf(indices),anchor,individual);
    }
    void restore(JsonObject d,Selection saved){
        blur();
        if(d==null||saved==null)return;
        var frames=d.getAsJsonArray("frames");
        owner=d;individual=saved.individual();selected=frames.get(saved.anchor()).getAsJsonObject();
        for(int i:saved.indices())picked.add(frames.get(i).getAsJsonObject());
        resetBatch();
    }
    void selectPasted(JsonObject d,List<JsonObject> keys){
        blur();resetBatch();
        owner=d;selected=keys.getFirst();picked.addAll(keys);
        individual=keys.size()==1||keys.stream().anyMatch(k->!same(at(),EffectClips.number(k,"at",0)));
    }

    void pick(JsonObject d,JsonObject k,boolean one,boolean extend){
        resetBatch();
        if(!extend||owner!=d)picked.clear();
        owner=d;selected=k;individual=one;
        double time=at();
        boolean remove=extend&&picked.contains(k);
        for(var v:d.getAsJsonArray("frames")){
            var item=v.getAsJsonObject();
            if(one?item==k:same(time,EffectClips.number(item,"at",0))){
                if(remove)picked.remove(item);else picked.add(item);
            }
        }
        if(picked.isEmpty())blur();
        else if(!picked.contains(k))selected=picked.iterator().next();
    }

    boolean shift(JsonObject d,JsonObject anchor,double beat,Runnable before){
        if(!picked(d,anchor))return move(d,anchor,beat);
        double delta=beat-StudioEdit.start(d)-EffectClips.number(anchor,"at",0);
        if(Math.abs(delta)<1e-9)return false;
        for(var k:picked){
            double time=EffectClips.number(k,"at",0)+delta;
            if(time<=1e-8||time>=EffectClips.span(d)-1e-8)return false;
            var collision=atBeat(d,time,k.get("channel").getAsString());
            if(collision!=null&&!picked.contains(collision))return false;
        }
        before.run();
        for(var k:picked)k.addProperty("at",EffectClips.number(k,"at",0)+delta);
        return true;
    }

    private final ImDouble adjustment=new ImDouble();
    private boolean relativeValues=true;
    private final ImDouble offset=new ImDouble();
    private boolean changeValues;
    private int curveChoice=-1;
    private void resetBatch(){
        batchError="";offset.set(0);adjustment.set(0);changeValues=false;curveChoice=-1;relativeValues=true;
    }
    boolean applyBatch(JsonObject d,double delta,boolean update,double amount,boolean relative,int curve,Runnable before){
        if(!focused(d)||!Double.isFinite(amount)||!Double.isFinite(delta))return false;
        boolean one=picked.stream().allMatch(k->k.get("channel").equals(selected.get("channel")));
        for(var k:picked){
            String ch=k.get("channel").getAsString();
            if(curve>=0&&(!EffectClipFrames.studioCurve(EffectClips.type(d),ch)||curve>33))return false;
            if(update&&(!EffectClipFrames.numeric(ch)||!one&&!relative))return false;
            double dest=EffectClips.number(k,"at",0)+delta;
            var conflict=atBeat(d,dest,ch);
            if(dest<=1e-8||dest>=EffectClips.span(d)-1e-8||conflict!=null&&!picked.contains(conflict))return false;
        }
        if(!update&&delta==0&&curve<0)return false;
        before.run();relativeValues=relative;adjustment.set(amount);
        for(var k:picked){
            k.addProperty("at",EffectClips.number(k,"at",0)+delta);
            if(curve>=0)k.addProperty("curve","studio:"+curve);
            if(!update)continue;
            String ch=EffectClipFrames.base(k.get("channel").getAsString());
            var val=k.get("value");
            if(val.isJsonArray()){
                var a=val.getAsJsonArray();
                for(int i=0;i<a.size();i++)a.set(i,adjusted(ch,a.get(i)));
            }else k.add("value",adjusted(ch,val));
        }
        sort(d);resetBatch();return true;
    }
    private static void sort(JsonObject d){
        d.getAsJsonArray("frames").asList().sort(Comparator.comparingDouble(k->EffectClips.number(k.getAsJsonObject(),"at",0)));
    }
    private String batchError="";
    private boolean multi(JsonObject d,Runnable before){
        ImGui.textDisabled("已选 "+picked.size()+" 个属性关键帧");
        ImGui.inputDouble("时间偏移",offset,0,0,"%.5f");
        boolean one=picked.stream().allMatch(k->k.get("channel").equals(selected.get("channel")));
        boolean numeric=picked.stream().allMatch(k->EffectClipFrames.numeric(k.get("channel").getAsString()));
        boolean curves=picked.stream().allMatch(k->EffectClipFrames.studioCurve(EffectClips.type(d),k.get("channel").getAsString()));
        if(numeric){
            if(!one)relativeValues=true;
            if(ImGui.smallButton(relativeValues?"相对增量":"统一设为")&&one)relativeValues=!relativeValues;
            if(ImGui.inputDouble("调整值",adjustment,0,0,"%.5f"))changeValues=true;
            if(picked.stream().anyMatch(k->EffectClipFrames.base(k.get("channel").getAsString()).equals("rotation")))
                ImGui.textDisabled("旋转按度调整");
        }
        if(curves&&ImGui.beginCombo("到所选帧",curveChoice<0?"保留曲线":labelForCurve(curveChoice))){
            if(ImGui.selectable("保留曲线",curveChoice<0))curveChoice=-1;
            for(int i=0;i<34;i++)if(ImGui.selectable(labelForCurve(i),curveChoice==i))curveChoice=i;
            ImGui.endCombo();
        }
        if(ImGui.button("应用到所选")){
            if(applyBatch(d,offset.get(),numeric&&changeValues,adjustment.get(),relativeValues,curves?curveChoice:-1,before))return true;
            batchError="未修改：请检查边界、同拍冲突和调整值";
        }
        ImGui.sameLine();if(ImGui.button("重置"))resetBatch();
        if(!batchError.isEmpty())ImGui.textWrapped(batchError);
        return ImGui.smallButton("删除所选关键帧")&&removeFrame(d,before);
    }

    boolean fieldControls(JsonObject d,String ch,double beat,Runnable before,Runnable changed){
        if(!EffectClipFrames.vector(ch)||!EffectClips.type(d).equals("TEXT_DISPLAY"))return animatedField(d,ch,beat,before,changed);
        if(!EffectClipFrames.componentMode(d,ch)){
            if(ImGui.smallButton("拆分 XYZ 关键帧")){
                before.run();EffectClipFrames.separate(d,ch);changed.run();return true;
            }
            return animatedField(d,ch,beat,before,changed);
        }
        for(int i=0;i<3;i++){
            String axis=ch+"."+"XYZ".charAt(i);
            ImGui.pushID(axis);
            try{
                if(!animatedField(d,axis,beat,before,changed)){
                    var p=d.getAsJsonObject("properties");
                    var value=edit(axis,EffectClipFrames.initial(p,axis));
                    if(value!=null){before.run();EffectClipFrames.assign(p,axis,value);changed.run();}
                }
            }finally{ImGui.popID();}
        }
        return true;
    }


    private JsonPrimitive adjusted(String ch,JsonElement v){
        double n=(relativeValues?v.getAsDouble():0)+(ch.equals("rotation")?Math.toRadians(adjustment.get()):adjustment.get());
        return switch(ch){
            case "color","targetOpacity"->new JsonPrimitive(Math.clamp(Math.round(n),0,255));
            case "scale"->new JsonPrimitive(Math.max(0,n));
            case "time"->new JsonPrimitive(Math.floorMod(Math.round(n),24000));
            default->new JsonPrimitive(n);
        };
    }

    private void jump(JsonObject d,String ch,double time){
        seek.accept(StudioEdit.start(d)+time);
        var key=atBeat(d,time,ch);
        if(focused(d)&&key!=null)pick(d,key,true,false);
    }
    private boolean heading(String ch,boolean keyed,boolean inside,double prev,double next,JsonObject d){
        String title=EffectClipFrames.label(ch).replace("（弧度）"," (度)").replace("跟随轨道（-1 取消）","跟随轨道");
        float avail=ImGui.getContentRegionAvailX(),size=ImGui.getTextLineHeight()+6;
        float right=ImGui.getCursorPosX()+avail-size*3-8;
        ImGui.textColored(keyed?InspectorPanel.MINT:0xffe2dcd6,title);
        if(ImGui.isItemHovered())ImGui.setTooltip(keyed?"此拍已设置关键帧":inside?"点击空心菱形设置关键帧":"播放头移到片段内部后可添加关键帧");
        var titleSize=new imgui.ImVec2();ImGui.calcTextSize(titleSize,title);
        if(avail>titleSize.x+size*3+12)ImGui.sameLine(right);
        ImGui.beginDisabled(prev<0);
        if(ImGui.button("<",size,size)&&prev>=0)jump(d,ch,prev);
        if(ImGui.isItemHovered())ImGui.setTooltip("上一关键帧");
        ImGui.endDisabled();ImGui.sameLine(0,4);
        ImGui.beginDisabled(!inside);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        boolean clicked=ImGui.button("##key",size,size);
        var draw=ImGui.getWindowDrawList();
        ClipStyle.diamond(draw,x+size/2,y+size/2,size*.33f,keyed?InspectorPanel.MINT:inside?0xffc3bdb4:0xff746c65);
        if(!keyed)ClipStyle.diamond(draw,x+size/2,y+size/2,size*.22f,0xff312922);
        if(ImGui.isItemHovered())ImGui.setTooltip(keyed?"移除此属性关键帧":"在此拍添加属性关键帧");
        ImGui.endDisabled();ImGui.sameLine(0,4);
        ImGui.beginDisabled(!Double.isFinite(next));
        if(ImGui.button(">",size,size)&&Double.isFinite(next))jump(d,ch,next);
        if(ImGui.isItemHovered())ImGui.setTooltip("下一关键帧");
        ImGui.endDisabled();
        return clicked;
    }
    // A field with no animation continues to use the original form and its validation.
    boolean animatedField(JsonObject d,String ch,double beat,Runnable before,Runnable changed){
        if(!EffectClipFrames.canAuthorKeys(EffectClips.type(d))||!EffectClipFrames.valid(EffectClips.type(d),ch))return false;
        double at=beat-StudioEdit.start(d),prev=-1,next=Double.POSITIVE_INFINITY;
        for(var v:d.getAsJsonArray("frames")){
            var key=v.getAsJsonObject();
            if(!key.get("channel").getAsString().equals(ch))continue;
            double t=EffectClips.number(key,"at",0);
            if(t<at-1e-7)prev=Math.max(t,prev);
            if(t>at+1e-7)next=Math.min(t,next);
        }
        var here=atBeat(d,at,ch);
        boolean inside=at>1e-8&&at<EffectClips.span(d)-1e-8;
        boolean animated=here!=null||prev>=0||Double.isFinite(next)||hasTrimCurve(d,ch);
        boolean toggle=heading(ch,here!=null,inside,prev,next,d);
        if(toggle){
            before.run();
            if(here==null){
                if(!insert(d,ch,beat,()->{}))return false;
                blur();
            }else d.getAsJsonArray("frames").remove(here);
            changed.run();return false;
        }
        if(!animated||!inside)return false;
        if(here==null)ImGui.textColored(InspectorPanel.MINT,"修改时自动添加关键帧");
        var value=edit(ch,EffectClipFrames.sample(d,ch,at,ch.equals("time")?timeOrigin.applyAsLong(d):0));
        if(value!=null){
            before.run();
            if(here==null){
                if(!insert(d,ch,beat,()->{}))return true;
                here=selected;blur();
            }
            here.add("value",value);changed.run();
        }
        return true;
    }
    java.util.function.DoubleConsumer seek=ignored->{};
    void focus(JsonObject d, JsonObject k) {pick(d,k,false,false);}

    void blur() {
        curves.close();
        picked.clear();
        owner = null;
        selected = null;
    }

    boolean focused(JsonObject d) {
        return d != null && owner == d && selected != null;
    }

    double at() {
        return selected.get("at").getAsDouble();
    }

    static boolean same(double a, double b) {
        return Math.abs(a - b) < 1e-7;
    }

    static JsonObject atBeat(JsonObject d, double at, String channel) {
        for (var value : d.getAsJsonArray("frames")) {
            var k = value.getAsJsonObject();
            if (same(k.get("at").getAsDouble(), at)
                    && (channel == null || k.get("channel").getAsString().equals(channel)))
                return k;
        }
        return null;
    }

    boolean localTime;
    boolean create(JsonObject d, double beat, Runnable before) {
        if (!EffectClipFrames.canAuthorKeys(EffectClips.type(d))
                || atBeat(d, beat - EffectClips.number(d, "beat", 0), null) != null) return false;
        return insert(d, EffectClipFrames.editable(d).getFirst(), beat, before);
    }

    boolean removeFrame(JsonObject d, Runnable before) {
        if (!focused(d)) return false;
        before.run();
        d.getAsJsonArray("frames").asList().removeIf(picked::contains);
        blur();
        return true;
    }

    static boolean accepts(JsonObject d, String channel, double absolute, JsonObject except) {
        if(!TextCompound.allowed(d,channel))return false;
        double at = absolute - EffectClips.number(d, "beat", 0), len = EffectClips.span(d);
        if (!EffectClipFrames.canAuthorKeys(EffectClips.type(d))
                || !Double.isFinite(at)
                || at <= 1e-8
                || at >= len - 1e-8
                || !EffectClipFrames.valid(EffectClips.type(d),channel)
                || EffectClipFrames.axis(channel)>=0&&!EffectClipFrames.componentMode(d,EffectClipFrames.base(channel))) return false;
        if(EffectClipFrames.vector(channel))for(var v:d.getAsJsonArray("frames"))
            if(v.getAsJsonObject().get("channel").getAsString().startsWith(channel+"."))return false;
        for (var e : d.getAsJsonArray("frames")) {
            var k = e.getAsJsonObject();
            if (k != except
                    && channel.equals(k.get("channel").getAsString())
                    && Math.abs(k.get("at").getAsDouble() - at) < 1e-7) return false;
        }
        return true;
    }

    static boolean hasTrimCurve(JsonObject d,String channel) {
        return "TEXT_DISPLAY".equals(EffectClips.type(d)) && EffectClipFrames.studioCurve("TEXT_DISPLAY",channel)
                && hasChannel(d,"trimKeys",channel);
    }

    static boolean hasChannel(JsonObject d,String list,String channel) {
        if (d.has(list)) for (var item : d.getAsJsonArray(list))
            if (channel.equals(item.getAsJsonObject().get("channel").getAsString())) return true;
        return false;
    }

    // Construct the same sampled key for both controls. Only the inspector changes focus.
    static JsonObject newKey(JsonObject d, String ch, double at, long timeOrigin) {
        if (!accepts(d, ch, StudioEdit.start(d)+at, null)) return null;
        JsonObject k = new JsonObject();
        k.addProperty("at", at);
        k.addProperty("channel", ch);
        k.addProperty(
                "curve",
                ch.equals("time")
                        ? "linear"
                        : EffectClipFrames.studioCurve(EffectClips.type(d), ch)
                                ? "studio:0"
                                : "step");
        k.add("value", EffectClipFrames.sample(d,ch,at,timeOrigin));
        return k;
    }

    boolean insert(JsonObject d, String ch, double absolute, Runnable before) {
        var k = newKey(d,ch,absolute-StudioEdit.start(d),ch.equals("time") ? timeOrigin.applyAsLong(d) : 0);
        if (k==null) return false;
        before.run();
        d.getAsJsonArray("frames").add(k);
        focus(d, k);
        return true;
    }

    static boolean move(JsonObject d, JsonObject k, double absolute) {
        double origin = k.get("at").getAsDouble(),
                dest = absolute - EffectClips.number(d, "beat", 0);
        if (!accepts(d, k.get("channel").getAsString(), absolute, k)) return false;
        if (!same(origin, dest) && atBeat(d, dest, null) != null) return false;
        for (var value : d.getAsJsonArray("frames")) {
            var entry = value.getAsJsonObject();
            if (same(entry.get("at").getAsDouble(), origin)) entry.addProperty("at", dest);
        }
        return true;
    }

    static double minLength(ChartManifest c, JsonObject d) {
        double step = 1d / Math.max(1, c.divisionsPerBeat), min = step;
        for (var e : d.getAsJsonArray("frames")) {
            double at = e.getAsJsonObject().get("at").getAsDouble();
            min =
                    Math.max(
                            min,
                            at >= EffectClips.span(d)
                                    ? at
                                    : (Math.floor(at / step + 1e-8) + 1) * step);
        }
        return min;
    }

    boolean extraFields(JsonObject d,double beat,Runnable before,Runnable changed){
        if(panel.motion())return panel.animations(d,beat,before);
        var props=d.getAsJsonObject("properties");
        for(String ch:List.of("targetOpacity","color","shadowed","glowing","track")){
            if(!panel.show(ch))continue;
            ImGui.separator();
            ImGui.pushID(ch);
            try{
                if(!animatedField(d,ch,beat,before,changed)){
                    var value=edit(ch,EffectClipFrames.initial(props,ch));
                    if(value!=null){before.run();d.addProperty("initialState",true);props.add(ch,value);return true;}
                }
            }finally{ImGui.popID();}
        }
        return false;
    }

    boolean renderBehaviour(JsonObject d, Runnable before) {
        String type = EffectClips.type(d);
        var p = d.getAsJsonObject("properties");
        if (type.equals("TEXT_DISPLAY")) {
            ImGui.spacing();
            if(!panel.show("text"))return false;
            ImGui.textDisabled("文本行宽");
            var width=InspectorPanel.scalar("lineWidth",EffectClips.number(p,"lineWidth",200),1,1024,true);
            if (width!=null) {
                before.run();
                p.addProperty("lineWidth", Math.clamp(width.intValue(), 1, 4096));
                return true;
            }
            return false;
        }
        if (!type.equals("TIME") && !type.equals("EFFECT")) return false;
        ImGui.spacing();
        if (!ImGui.treeNode(type.equals("TIME") ? "时间过渡" : "药水结束方式")) return false;
        try { return behaviourFields(d,before,type,p); }
        finally { ImGui.treePop(); }
    }

    private boolean behaviourFields(JsonObject d,Runnable before,String type,JsonObject p) {
        if (type.equals("EFFECT")) {
            ImInt mode = new ImInt(d.has("clearEnd") && d.get("clearEnd").getAsBoolean() ? 1 : 0);
            ImGui.setNextItemWidth(-1);
            if (ImGui.combo("##结束方式", mode, new String[] {"自然结束", "清除该药水效果"})) {
                before.run();
                d.addProperty("clearEnd", mode.get() == 1);
                return true;
            }
            ImGui.textWrapped(mode.get() == 1 ? "使用默认极大时长，到条尾只清除该种药水。" : "持续时间随长条长度计算，到期自动结束。");
        } else {
            ImInt dir =
                    new ImInt(
                            p.has("direction")
                                            && p.get("direction")
                                                    .getAsString()
                                                    .equals("COUNTERCLOCKWISE")
                                    ? 1
                                    : 0);
            ImGui.textDisabled("方向");
            ImGui.setNextItemWidth(-1);
            if (ImGui.combo("##方向", dir, new String[] {"顺时针", "逆时针"})) {
                before.run();
                p.addProperty("direction", dir.get() == 0 ? "CLOCKWISE" : "COUNTERCLOCKWISE");
                return true;
            }
            var legacyStart = atBeat(d, 0, "time");
            if (legacyStart != null) {
                ImGui.textDisabled("起始时刻");
                var time=InspectorPanel.scalar("startTime",legacyStart.get("value").getAsInt(),0,23999,true);
                if (time!=null) {
                    before.run();
                    legacyStart.addProperty("value",Math.clamp(time.intValue(),0,23999));
                    return true;
                }
                return false;
            }
            ImBoolean fixed = new ImBoolean(d.has("startTime"));
            if (ImGui.checkbox("指定起始时间", fixed)) {
                before.run();
                if (fixed.get()) d.addProperty("startTime", 0);
                else d.remove("startTime");
                return true;
            }
            if (fixed.get()) {
                ImGui.textDisabled("起始时刻");
                var time=InspectorPanel.scalar("startTime",d.get("startTime").getAsInt(),0,23999,true);
                if (time!=null) {
                    before.run();
                    d.addProperty("startTime",Math.clamp(time.intValue(),0,23999));
                    return true;
                }
            }
        }
        return false;
    }

    boolean render(ChartManifest chart, JsonObject d, double playhead, Runnable before) {
        var channels = EffectClipFrames.editable(d);
        if(EffectClips.type(d).equals("TEXT_DISPLAY")){
            var order=List.of("text","position","rotation","scale","targetOpacity","color","shadowed","glowing","track");
            channels.sort(Comparator.comparingInt(ch->order.indexOf(EffectClipFrames.base(ch))));
        }
        if (!EffectClipFrames.canAuthorKeys(EffectClips.type(d))) return false;
        double start = EffectClips.number(d, "beat", 0);
        if (!focused(d)) {
            if(panel.motion())return false;
            boolean interior =
                    playhead > start + 1e-8 && playhead < start + EffectClips.span(d) - 1e-8;
            var target=channels.stream().filter(panel::show).findFirst();
            if(target.isEmpty())return false;
            boolean available=interior&&atBeat(d,playhead-start,null)==null;
            ImGui.beginDisabled(!available);
            boolean clicked =
                    ImGui.button("添加"+EffectClipFrames.label(target.get()).replace("（-1 取消）","")+"关键帧", Math.max(1, ImGui.getContentRegionAvailX()), 0);
            ImGui.endDisabled();
            ImGui.textWrapped(
                    !interior
                            ? "请将播放头移入长条（不含首尾）。"
                            : !available ? "点击实心菱形移除该属性的关键帧。" : "点击属性右侧的空心菱形可单独打帧。");
            if(!clicked)return false;
            return insert(d,target.get(),playhead,before);
        }
        if(picked.size()>1 && (individual||picked.stream().anyMatch(k->!same(at(),EffectClips.number(k,"at",0)))))return multi(d,before);
        double relative = at();
        panel.header(d,selected,channels.stream().map(InspectorPanel::section).toList());
        if(panel.motion())return panel.animations(d,playhead,before);
        int displayOrigin=localTime?0:1;
        var beat=new ImDouble(displayOrigin+start+relative);
        ImGui.setNextItemWidth(Math.max(30,ImGui.getContentRegionAvailX()-65));
        if(ImGui.inputDouble("拍点",beat,0,0,"%.4f")&&Double.isFinite(beat.get())&&shift(d,selected,beat.get()-displayOrigin,before)){sort(d);return true;}
        boolean changed=false;
        for(String ch:channels){
            if(!panel.show(ch))continue;
            ImGui.pushID(ch);
            try{
                ImGui.separator();
                var k=atBeat(d,relative,ch);
                double prev=-1,next=Double.POSITIVE_INFINITY;
                for(var elem:d.getAsJsonArray("frames")){
                    var frame=elem.getAsJsonObject();
                    if(!frame.get("channel").getAsString().equals(ch))continue;
                    double t=EffectClips.number(frame,"at",0);
                    if(t<relative-1e-7)prev=Math.max(prev,t);
                    if(t>relative+1e-7)next=Math.min(next,t);
                }
                if(heading(ch,k!=null,true,prev,next,d)){
                    if(k==null)return insert(d,ch,start+relative,before);
                    before.run();
                    d.getAsJsonArray("frames").remove(k);
                    var remaining=atBeat(d,relative,null);
                    if(remaining==null)blur();else focus(d,remaining);
                    return true;
                }
                ImGui.beginDisabled(k==null);
                JsonElement value;
                try{
                    value=edit(ch,k!=null?k.get("value"):EffectClipFrames.sample(d,ch,relative,ch.equals("time")?timeOrigin.applyAsLong(d):0));
                }finally{ImGui.endDisabled();}
                if(k==null)continue;
                if(value!=null){before.run();k.add("value",value);changed=true;}
                changed|=outgoing(d,k,before);
            }finally{ImGui.popID();}
        }
        ImGui.spacing();
        if (ImGui.smallButton("删除此关键帧")) return removeFrame(d, before);
        return changed;
    }

    private JsonElement edit(String k, JsonElement value) {
        if(k.equals("track"))return panel.follow(value.getAsInt());
        if(EffectClipFrames.axis(k)>=0){
            boolean angle=k.startsWith("rotation.");
            boolean scale=k.startsWith("scale.");
            var field=InspectorPanel.scalar("axis",angle?Math.toDegrees(value.getAsDouble()):value.getAsDouble(),
                    angle?-180:scale?0:-10,angle?180:scale?5:10,angle);
            if(field==null)return null;
            return new JsonPrimitive(angle?Math.toRadians(field):scale?Math.max(0,field):field);
        }
        if (k.equals("contents") || Set.of("text", "title", "subtitle").contains(k)) {
            String str;
            if (k.equals("contents")) {
                List<String> lines = new ArrayList<>();
                value.getAsJsonArray().forEach(x -> lines.add(x.getAsString()));
                str = String.join("\n", lines);
            } else str = value.getAsString();
            ImString input = new ImString(str, Math.max(4096, str.length()*4+512));
            boolean typed=ImGui.inputTextMultiline("##内容",input,Math.max(1,ImGui.getContentRegionAvailX()),Math.max(48,ImGui.getTextLineHeight()*3.5f));
            String gradient=palette.text(str);
            if(!palette.expanded())EffectPalette.preview(str);
            if(!typed&&gradient==null)return null;
            String result=typed?input.get():gradient;
            if(!k.equals("contents"))return new JsonPrimitive(result);
            JsonArray rows=new JsonArray();
            for(String line:result.split("\n",-1))rows.add(line);
            return rows;
        }
        if (value.isJsonArray()) {
            JsonArray a = value.getAsJsonArray().deepCopy();
            if(k.equals("color"))return EffectPalette.color(a);
            return InspectorPanel.vector(k,a,k.equals("rotation"));
        }
        if (value.getAsJsonPrimitive().isBoolean()) {
            ImBoolean n = new ImBoolean(value.getAsBoolean());
            return InspectorPanel.toggle("boolean",n) ? new JsonPrimitive(n.get()) : null;
        }
        ImInt n = new ImInt(value.getAsInt());
        ImGui.setNextItemWidth(-1);
        if(k.equals("targetOpacity")){
            int[] v={n.get()};
            if(!ImGui.sliderInt("##opacity",v,0,255,"%d / 255"))return null;
            n.set(v[0]);
        }else {
            var amount=InspectorPanel.scalar("number",n.get(),0,k.equals("time")?23999:10,true);
            if(amount==null)return null;
            n.set(amount.intValue());
        }
        return new JsonPrimitive(
                Math.max(
                        k.equals("track") ? -1 : 0,
                        Math.min(
                                k.equals("targetOpacity")
                                        ? 255
                                        : k.equals("time") ? 23999 : Integer.MAX_VALUE,
                                n.get())));
    }
}
