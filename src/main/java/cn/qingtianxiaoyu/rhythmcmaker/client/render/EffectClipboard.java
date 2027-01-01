package cn.qingtianxiaoyu.rhythmcmaker.client.render;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout;
import com.google.gson.JsonObject;
import java.util.*;

/** One session clipboard per editor version. Never retain a chart, live selection or screen. */
final class EffectClipboard {
    static final EffectClipboard CLASSIC = new EffectClipboard(false), STUDIO = new EffectClipboard(true);
    private final boolean second;
    private record Entry(JsonObject data, int row, int denominator, int source) {}
    record Paste(EffectEditorLayout layout, List<JsonObject> events, List<EffectEditorLayout.KeyframePosition> keys) {}
    private final List<Entry> entries = new ArrayList<>();
    private final List<EffectEditorLayout.KeyframePosition> keys = new ArrayList<>();
    private final List<JsonObject> frames = new ArrayList<>();
    private String frameType, sourceChart;
    private boolean preset;
    private boolean frameLast;
    private Set<String> sceneChoices;
    void sceneChoices(Set<String> choices){sceneChoices=Set.copyOf(choices);}
    boolean prefersFrame(JsonObject target, double beat) {
        if (target == null) return false;
        double at = beat - EffectClips.number(target,"beat",0);
        return !available() || frameLast && EffectClips.type(target).equals(frameType)
                && at > 0 && at < EffectClips.span(target);
    }
    private double start;
    EffectClipboard(boolean second) { this.second = second; }
    void external(){preset=true;sourceChart="preset:"+UUID.randomUUID();}
    boolean available() { return !entries.isEmpty(); }
    boolean hasFrame() { return !frames.isEmpty(); }
    boolean matchesProperty(String field) {
        return hasFrame() && (field==null||frames.stream().allMatch(k->field.equals(k.get("channel").getAsString())));
    }

    void copyFrame(JsonObject d, double at) {
        frames.clear(); frameLast = true;
        frameType = EffectClips.type(d);
        for (var v : d.getAsJsonArray("frames"))
            if (ClipInspector.same(EffectClips.number(v.getAsJsonObject(),"at",-1), at))
                frames.add(v.getAsJsonObject().deepCopy());
    }

    void copyKeys(JsonObject d,Set<JsonObject> keys){
        frames.clear(); frameLast=true; frameType=EffectClips.type(d);
        for(var key:keys)frames.add(key.deepCopy());
        frames.sort(Comparator.comparingDouble(k->EffectClips.number(k,"at",0)));
    }

    List<JsonObject> pasteFrame(ChartManifest chart, JsonObject d, double beat, Runnable before) {
        if (!hasFrame() || !EffectClips.type(d).equals(frameType)) throw new IllegalArgumentException("需要相同类型的关键帧");
        double at = beat - EffectClips.number(d,"beat",0);
        double first=EffectClips.number(frames.getFirst(),"at",0);
        var copies = new ArrayList<JsonObject>();
        for (var key : frames) {
            validateKey(chart,key);
            double offset=EffectClips.number(key,"at",0)-first;
            if (!ClipInspector.accepts(d, key.get("channel").getAsString(), beat+offset, null))
                throw new IllegalArgumentException("关键帧须位于兼容长条内部");
            var k = key.deepCopy();
            k.addProperty("at", at+offset);
            copies.add(k);
        }
        before.run();
        copies.forEach(d.getAsJsonArray("frames")::add);
        d.getAsJsonArray("frames").asList().sort(Comparator.comparingDouble(k->EffectClips.number(k.getAsJsonObject(),"at",0)));
        return copies;
    }

    void copy(ChartManifest chart, List<JsonObject> data, EffectTrackLayoutModel model, Set<Integer> selection,
              List<EffectEditorLayout.KeyframePosition> positions) {
        if (selection.isEmpty()) return;
        sourceChart = chart.id; frameLast = false; preset=false;
        entries.clear(); keys.clear(); start = Double.POSITIVE_INFINITY;
        Map<String,Integer> rows = new HashMap<>(), counts = new HashMap<>();
        for (var t : model.tracks()) rows.put(t.id, counts.merge(second && t.drawing() ? "MAKER_PICTURE" : t.type,1,Integer::sum)-1);
        for (int index : selection) {
            var p = model.position(index);
            entries.add(new Entry(data.get(index).deepCopy(), rows.get(p.trackId), p.denominator, index));
            start = Math.min(start, p.beat);
        }
        for (var k : positions) if (selection.contains(k.eventIndex))
            keys.add(new EffectEditorLayout.KeyframePosition(k.eventIndex,k.channelIndex,k.keyframeIndex,k.beat,k.denominator));
    }

    private static void validateTrack(ChartManifest chart, int id) {
        if (id == -1 || chart.tracks.stream().anyMatch(t -> t.id == id)) return;
        throw new IllegalArgumentException("目标谱面缺少 Track " + id);
    }

    private static void validateKey(ChartManifest chart, JsonObject key) {
        if ("track".equals(key.get("channel").getAsString())) validateTrack(chart,key.get("value").getAsInt());
    }

    private void validateBindings(ChartManifest chart, JsonObject event) {
        if(TextCompound.is(event)){
            TextCompound.validate(event,0);
            var meta=TextCompound.info(event);
            if(meta.has("follow"))validateTrack(chart,meta.get("follow").getAsInt());
            for(var layer:TextCompound.children(event))validateBindings(chart,layer);
        }
        var p = event.getAsJsonObject("properties");
        if (p == null) return;
        if (p.has("track")) validateTrack(chart,p.get("track").getAsInt());
        if (p.has("tracks")) for (var id : p.getAsJsonArray("tracks")) validateTrack(chart,id.getAsInt());
        if (event.has("frames")) for (var k : event.getAsJsonArray("frames")) validateKey(chart,k.getAsJsonObject());
        if (Objects.equals(sourceChart,chart.id) || !p.has("arena")) return;
        String name = p.get("arena").getAsString();
        String binding = chart.arenaBindings == null ? name : chart.arenaBindings.getOrDefault(name,name);
        if(sceneChoices!=null){
            if(!sceneChoices.contains(binding))throw new IllegalArgumentException("请指定目标场景："+name);
            return;
        }
        try {
            if (cn.qingtianxiaoyu.rhythmcmaker.client.ClientSceneAccess.savedScenes().stream().filter(s ->
                    s.saved && (binding.equals(s.sceneId) || binding.equals(s.displayName))).count() != 1)
                throw new IllegalArgumentException("目标谱面缺少对应场景或存在重名");
        } catch (java.io.IOException e) { throw new IllegalArgumentException("无法读取目标场景"); }
    }

    private static boolean overlaps(double a, double duration, double b, double span) {
        return Math.abs(a-b) < 1e-9 || a < b + span - 1e-9 && b < a + duration - 1e-9;
    }

    /** Plan against an isolated layout. Search for a free block, not one gap per item. */
    Paste plan(ChartManifest chart, List<JsonObject> data, EffectTrackLayoutModel original, double target, String row) {
        if (!available()) throw new IllegalArgumentException("未复制事件");
        if(original.locked(row))throw new IllegalArgumentException("轨道已锁定");
        var model = new EffectTrackLayoutModel(null, second);
        model.restore(original.snapshot());
        double delta = target - start;
        var byType = new LinkedHashMap<String,List<Entry>>();
        for (var e : entries) byType.computeIfAbsent(second && CanvasPicture.is(e.data) ? "MAKER_PICTURE" : EffectClips.type(e.data), k -> new ArrayList<>()).add(e);
        var destinations = new HashMap<Integer,String>();
        boolean matched = row == null;
        for (var group : byType.entrySet()) {
            boolean drawing = "MAKER_PICTURE".equals(group.getKey());
            String type = drawing ? TextCompound.TEXT : group.getKey();
            var lanes = new ArrayList<String>();
            for (var t : model.tracks()) if (type.equals(t.type) && (!second || t.drawing()==drawing)) lanes.add(t.id);
            // A preset can span several types. Provision missing singleton lanes only on the plan.
            if(preset&&lanes.isEmpty()&&model.singleton(type))lanes.add(model.addTrack(type).id);
            int first = group.getValue().stream().mapToInt(Entry::row).min().orElseThrow();
            int preferred = lanes.indexOf(row);
            if (preferred >= 0) matched = true;
            else preferred = Math.min(first,lanes.size());
            int base = -1;
            for (int attempt = -1; attempt <= lanes.size(); attempt++) {
                int choice = attempt < 0 ? preferred : attempt;
                if (model.singleton(type) && (choice != 0 || lanes.isEmpty())) break;
                boolean free = true;
                for (var e : group.getValue()) {
                    int line = choice + e.row - first;
                    double beat = EffectClips.number(e.data,"beat",0) + delta;
                    if (line >= lanes.size()) continue;
                    if(model.locked(lanes.get(line))){free=false;break;}
                    for (int j = 0; j < data.size(); j++) {
                        var p = model.position(j);
                        if (lanes.get(line).equals(p.trackId) && overlaps(beat, EffectClips.span(e.data),
                                p.beat, EffectClips.span(data.get(j)))) { free = false; break; }
                    }
                    if (!free) break;
                }
                if (free) { base = choice; break; }
            }
            if (base < 0) throw new IllegalArgumentException("唯一轨道不存在或时间冲突，未粘贴");
            for (var e : group.getValue()) {
                int line = base + e.row - first;
                if (model.singleton(type) && line > 0) throw new IllegalArgumentException("不允许增加唯一轨道");
                while (line >= lanes.size()) lanes.add((drawing ? model.addPictureTrack() : model.addTrack(type)).id);
                destinations.put(e.source, lanes.get(line));
            }
        }
        if (!matched) throw new IllegalArgumentException("请在同类型轨道粘贴");
        var used = new ArrayList<>(data);
        var copies = new ArrayList<JsonObject>();
        var ids = new HashMap<String,String>();
        var groups = new HashMap<String,String>();
        var remap = new HashMap<Integer,Integer>();
        for (var e : entries) {
            validateBindings(chart,e.data);
            var copy = EffectClips.copy(e.data,chart,used);
            EffectClips.detachCopy(copy);
            if(second){
                StudioEdit.detach(copy);
                if(copy.has("editGroup"))copy.addProperty("editGroup",groups.computeIfAbsent(StudioEdit.group(copy),k->UUID.randomUUID().toString()));
            }
            double beat = EffectClips.number(e.data,"beat",0) + delta;
            if(beat+EffectClips.span(copy)>cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart)+1e-7)
                throw new IllegalArgumentException("粘贴超出歌曲末尾");
            if (beat < 0 || !Double.isFinite(beat)) throw new IllegalArgumentException("拍点无效");
            copy.addProperty("beat",beat);
            String type = EffectClips.type(copy);
            if (type.equals("HOLOGRAM") || type.equals("TEXT_DISPLAY")) {
                var p = e.data.getAsJsonObject("properties");
                if (p.has("id")) ids.put(type+":"+p.get("id").getAsString(),copy.getAsJsonObject("properties").get("id").getAsString());
            }
            if (!second && copy.has("animation") && copy.get("animation").isJsonObject()) {
                var channels = copy.getAsJsonObject("animation").getAsJsonArray("channels");
                if (channels != null) for (var ch : channels) {
                    var frames = ch.getAsJsonObject().getAsJsonArray("keyframes");
                    if (frames != null) for (var k : frames) {
                        var key = k.getAsJsonObject();
                        if (key.has("beat")) key.addProperty("beat",key.get("beat").getAsDouble()+delta);
                    }
                }
            }
            if (second) EffectClips.compile(chart,copy);
            remap.put(e.source,used.size());
            model.addEvent(type,beat,e.denominator,destinations.get(e.source));
            used.add(copy); copies.add(copy);
        }
        for (var copy : copies) {
            var p = copy.getAsJsonObject("properties");
            if (p == null || !p.has("id")) continue;
            String type = EffectClips.type(copy);
            String prefix = type.equals("REMOVE_HOLOGRAM") ? "HOLOGRAM:" : type.startsWith("TEXT_DISPLAY_") ? "TEXT_DISPLAY:" : null;
            if (prefix == null) continue;
            String id = ids.get(prefix + p.get("id").getAsString());
            if (id != null) p.addProperty("id",id);
            else if (!Objects.equals(sourceChart,chart.id) && data.stream().noneMatch(d ->
                    prefix.equals(EffectClips.type(d)+":") && p.get("id").equals(d.getAsJsonObject("properties").get("id"))))
                throw new IllegalArgumentException("请同时复制对应的创建事件");
        }
        var positions = new ArrayList<EffectEditorLayout.KeyframePosition>();
        for (var k : keys) positions.add(new EffectEditorLayout.KeyframePosition(remap.get(k.eventIndex),
                k.channelIndex,k.keyframeIndex,k.beat+delta,k.denominator));
        return new Paste(model.snapshot(),copies,positions);
    }
}
