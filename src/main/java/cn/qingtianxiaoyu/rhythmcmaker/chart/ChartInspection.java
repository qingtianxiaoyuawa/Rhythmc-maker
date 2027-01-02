package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectPayload;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import java.util.*;
import java.nio.file.*;

/** Read-only analysis. An issue never owns a reference to a mutable chart or scene. */
public final class ChartInspection {
    public static final String[] GROUPS={"音符","轨道","特效","场景","游玩","性能","BPM"};
    public record Issue(String token,int severity,int category,String reason,double beat,int track,PlayTest.Hit hit){}
    public record Hot(double beat,int notes,int starts,int captions,int tracks,int weight){}
    public record Report(List<Issue> issues,List<Hot> hot,int[] heat,double end,int notes,int effects,int duplicates,int total,int active){}
    private record Cell(int track,double x,double y,double beat){}
    private record Exact(int track,Object tone,double z,double time,Double x,Double y,Double depth,Object fraction){}
    private record Edge(double beat,int delta){}
    private final ArrayList<Issue> issues=new ArrayList<>();
    private int total;
    private final List<Deque<Integer>> bySeverity=List.of(new ArrayDeque<>(),new ArrayDeque<>(),new ArrayDeque<>());
    private static Exact exact(Note n){return new Exact(n.trackId,NotePhrases.snapshot(n,0),n.z,n.time,n.sourceX,n.sourceY,n.sourceZ,n.editorBeat);}
    private static boolean safe(Note n){
        return n!=null&&!n.visualOnly&&n.type!=2&&n.type>=0&&n.type<4&&n.holdGroup<0&&n.id!=null&&!n.id.isBlank();
    }
    /** Delete only byte-equivalent editable fields except for the unique ID. Never split HOLDs. */
    public static Map<String,Note> duplicates(ChartManifest c,int track){
        var byPosition=new HashMap<Cell,Note>();var ids=new HashSet<String>();
        var redundant=new LinkedHashMap<String,Note>();
        for(var n:c.notes){
            if(n==null||n.id==null||!ids.add(n.id))return Map.of();
            if(!safe(n)||n.trackId!=track)continue;
            var prior=byPosition.putIfAbsent(new Cell(n.trackId,n.x,n.y,n.beat),n);
            if(prior!=null&&exact(prior).equals(exact(n)))redundant.put(n.id,n);
        }
        return redundant;
    }
    private void issue(int level,int group,String text,double beat,int track,Note note){
        total++;
        int slot=issues.size();
        if(slot>=10000){
            // Prefer actionable errors even if thousands of hints arrived first.
            int replace=bySeverity.get(2).isEmpty()?1:2;
            if(replace<=level||bySeverity.get(replace).isEmpty())return;
            slot=bySeverity.get(replace).removeLast();
        }
        var hit=note==null||note.id==null?null:new PlayTest.Hit(note.id,note.type,track,note.beat,note.x,note.y,0,0,"检查");
        String key=group+"|"+text+"|"+beat+"|"+track+"|"+(hit==null?"":hit.id());
        var issue=new Issue(UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString(),level,group,text,
                Double.isFinite(beat)?Math.max(0,beat):0,track,hit);
        bySeverity.get(level).addLast(slot);
        if(slot==issues.size())issues.add(issue);else issues.set(slot,issue);
    }
    private static String type(com.google.gson.JsonObject e){
        return EffectPayload.string(e,"effectType",EffectPayload.string(e,"eventType",EffectPayload.string(e,"type","PARTICLE"))).toUpperCase(Locale.ROOT);
    }
    public static Report inspect(ChartManifest c,Path folder,int active){return new ChartInspection().run(c,folder,active);}
    private Report run(ChartManifest c,Path folder,int active){
        if(c==null||c.partialSnapshot)throw new IllegalArgumentException("谱面未完整加载");
        var layout=EditorTrackLayout.of(c);
        var tracks=new HashSet<Integer>();tracks.add(0);
        var ids=new HashSet<String>();var cells=new HashMap<Cell,Note>();
        var byGroup=new HashMap<Long,List<Note>>();
        var events=new TreeMap<Integer,int[]>();
        var edges=new ArrayList<Edge>();
        if(c.bpm<=0||!Double.isFinite(c.bpm))issue(0,6,"基础 BPM 无效",0,-1,null);
        var at=new HashSet<Double>();
        for(var b:c.bpms)if(b==null||!Double.isFinite(b.bpm)||b.bpm<=0||!Double.isFinite(b.beat)||b.beat<0)
            issue(0,6,"变速点时间或 BPM 无效",b==null?0:b.beat,-1,null);
        else if(!at.add(b.beat))issue(1,6,"同一拍存在多个 BPM",b.beat,-1,null);
        double end=Authoring.last(c);
        if(!Double.isFinite(end)||end<=0)end=Math.max(1,c.totalBeats);
        Set<Integer> named=new HashSet<>();
        for(var t:c.tracks){
            if(t==null||!named.add(t.id)){issue(0,1,"轨道缺失或编号重复",0,t==null?-1:t.id,null);continue;}
            tracks.add(t.id);
            String[] labels={"流速","X 位移","Y 位移","Z 位移","X 旋转","Y 旋转","Z 旋转","X 缩放","Y 缩放","Z 缩放"};
            int k=0;
            for(var list:Arrays.asList(t.speedEvents,t.xTransformEvents,t.yTransformEvents,t.zTransformEvents,t.xRotateEvents,
                    t.yRotateEvents,t.zRotateEvents,t.xScaleEvents,t.yScaleEvents,t.zScaleEvents)){
                String name=labels[k++];
                if(list==null)continue;
                var valid=new ArrayList<ChartManifest.NumEvent>();
                for(var v:list){
                    if(v==null||!Double.isFinite(v.startBeat+v.endBeat+v.startValue+v.endValue)||v.endBeat<v.startBeat){
                        issue(0,1,name+"事件参数无效",v==null?0:v.startBeat,t.id,null);continue;
                    }
                    valid.add(v);bucket(events,v.startBeat)[2]++;
                    if(k>=8&&(v.startValue==0||v.endValue==0))issue(2,1,name+"达到 0，确认是否需要隐藏",v.startBeat,t.id,null);
                }
                valid.sort(Comparator.comparingDouble(v->v.startBeat));
                double max=-Double.MAX_VALUE;
                for(var v:valid){
                    if(v.startBeat<max-1e-7)issue(1,1,name+"事件时间重叠",v.startBeat,t.id,null);
                    max=Math.max(max,v.endBeat);
                }
            }
        }
        var taps=new HashMap<Double,Note>();
        int count=0;
        for(var n:c.notes){
            if(n==null){issue(0,0,"音符为空",0,-1,null);continue;}
            if(n.id==null||!ids.add(n.id))issue(0,0,"音符编号缺失或重复",n.beat,n.trackId,n);
            if(n.visualOnly)continue;
            count++;
            if(!tracks.contains(n.trackId))issue(0,0,"音符引用不存在的轨道",n.beat,n.trackId,n);
            if(!Double.isFinite(n.x+n.y+n.beat+n.z)||n.beat<0||n.type<0||n.type>3||Math.abs(n.x)>layout.halfWidth()+1e-5
                    ||n.y>layout.maximumWorldY()||n.y<(n.type==2?65:66)||n.type==2&&n.y!=65){
                issue(0,0,"类型、位置或拍点超出制谱器轨道范围",n.beat,n.trackId,n);continue;
            }
            if(n.beat>end+1e-5)issue(1,4,"音符在歌曲结束后",n.beat,n.trackId,n);
            if(n.scaleX==0||n.scaleY==0||n.scaleZ==0)issue(1,4,"缩放为 0，可能看不到音符",n.beat,n.trackId,n);
            var prev=cells.putIfAbsent(new Cell(n.trackId,n.x,n.y,n.beat),n);
            if(prev!=null)issue(1,0,safe(n)&&safe(prev)&&exact(n).equals(exact(prev))?"属性完全相同的重复音符":"同一拍、同一位置有多个音符",n.beat,n.trackId,n);
            if(n.type==2&&n.holdGroup>=0)byGroup.computeIfAbsent(((long)n.trackId<<32)|n.holdGroup,x->new ArrayList<>()).add(n);
            if(n.type==0){
                var p=taps.putIfAbsent(n.beat,n);
                if(p!=null&&p.trackId==n.trackId&&Math.hypot(n.x-p.x,n.y-p.y)>1.9)
                    issue(2,4,"同拍 TAP 间距较大，建议实机检查",n.beat,n.trackId,n);
            }
            bucket(events,n.beat)[0]++;
        }
        for(var members:byGroup.values()){
            var n=members.getFirst();var temp=new ChartManifest();temp.notes=members;
            if(!cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldGroupRules.isValidGroup(temp,n))
                issue(0,0,"HOLD 组首尾或顺序异常",n.beat,n.trackId,n);
        }
        var scenes=new HashSet<String>();
        if(folder!=null){
            if(c.audioFile==null||!c.audioFile.matches("[a-zA-Z0-9_-]+[.][a-zA-Z0-9]+")||!Files.isRegularFile(folder.resolve("audio").resolve(c.audioFile),LinkOption.NOFOLLOW_LINKS))
                issue(0,4,"歌曲文件缺失",0,-1,null);
            var dir=folder.resolve("arenas");
            if(Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))try(var paths=Files.list(dir)){
                for(var p:paths.filter(f->f.getFileName().toString().endsWith(".rma")&&Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)).toList()){
                    try{var info=ScenePackageStorage.overview(p).manifest();scenes.add(info.id());scenes.add(info.name());}
                    catch(Exception unreadable){issue(0,3,"场景文件无法读取 · "+p.getFileName(),0,-1,null);}
                }
            }catch(Exception ex){issue(1,3,"未能读取场景目录",0,-1,null);}
            if(c.arenaBindings!=null)c.arenaBindings.forEach((k,v)->{if(scenes.contains(v))scenes.add(k);});
            if(c.initialArena!=null&&!c.initialArena.isBlank()&&!scenes.contains(c.initialArena))
                issue(0,3,"找不到初始场景 · "+c.initialArena,0,-1,null);
        }
        var timing=ChartTiming.prepare(c);
        for(var e:c.effects){
            if(e==null){issue(0,2,"空特效事件",0,-1,null);continue;}
            double beat=EffectPayload.doubleValue(e,"beat",Double.NaN);
            var kind=type(e);
            if(!Double.isFinite(beat)||beat<0){issue(0,2,kind+" 起始拍点无效",beat,-1,null);continue;}
            if(beat>end+1e-5)issue(1,2,kind+" 在歌曲结束后",beat,-1,null);
            int track=EffectPayload.integer(e,"trackId",-1);
            if(track>=0&&!tracks.contains(track))issue(1,2,kind+" 引用未知轨道",beat,track,null);
            double length=EffectPayload.doubleValue(e,"durationBeats",0),ms=EffectPayload.doubleValue(e,"duration",0);
            if(length<0||ms<0)issue(1,2,kind+" 持续时间为负",beat,track,null);
            if(folder!=null&&(kind.equals("ARENA")||kind.equals("CHANGE_ARENA"))){
                String arena=EffectPayload.string(e,"arena","");
                if(!scenes.contains(arena))issue(0,3,"找不到切换场景 · "+arena,beat,-1,null);
            }
            bucket(events,beat)[1]++;
            if(kind.contains("TEXT_DISPLAY")||kind.contains("TEXTDISPLAY")||kind.contains("PICTURE")){
                double until=length>0?beat+length:ms>0?timing.secondsToBeat(timing.beatToSeconds(beat)+ms*.001):beat+.125;
                edges.add(new Edge(beat,1));edges.add(new Edge(Math.max(beat+.001,until),-1));
            }
        }
        edges.sort(Comparator.comparingDouble(Edge::beat));
        int[] heat=new int[256];int live=0,i=0;
        var hot=new ArrayList<Hot>();
        for(var v:events.entrySet()){
            int[] row=v.getValue();int peak=0;double beat=v.getKey();
            while(i<edges.size()&&edges.get(i).beat<beat+1){
                var edge=edges.get(i++);
                live+=edge.delta;peak=Math.max(peak,live);
            }
            peak=Math.max(peak,live);
            int weight=row[0]+row[1]*2+peak+row[2];
            int index=Math.clamp((int)(beat/end*heat.length),0,heat.length-1);
            heat[index]=Math.max(weight,heat[index]);
            if(weight>=120)issue(2,5,"事件密集 · "+row[0]+" 音符 / "+row[1]+" 特效起点 / 约 "+peak+" 文本",beat,-1,null);
            hot.add(new Hot(beat,row[0],row[1],peak,row[2],weight));
        }
        hot.sort(Comparator.comparingInt(Hot::weight).reversed());
        issues.sort(Comparator.comparingInt(Issue::severity).thenComparingDouble(Issue::beat));
        return new Report(List.copyOf(issues),hot.stream().limit(48).toList(),heat,end,count,c.effects.size(),duplicates(c,active).size(),total,active);
    }
    private static int[] bucket(TreeMap<Integer,int[]> rows,double b){return rows.computeIfAbsent((int)Math.floor(b),i->new int[3]);}
}
