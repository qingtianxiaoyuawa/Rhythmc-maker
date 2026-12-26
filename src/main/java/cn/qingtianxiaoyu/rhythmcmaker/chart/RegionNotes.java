package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteChanges.Plan;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldGroupRules;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static java.lang.Math.*;

/** Per editor session. A plan owns copies, and a history entry is published only after projection. */
public final class RegionNotes {
    public record Clip(List<Note> notes,double x,double y,double beat) {}
    private Clip clipboard;
    public void reset(){revision=-1;clipboard=null;last=Set.of();undo.clear();redo.clear();}
    private Set<String> last=Set.of();
    private final Deque<Plan> undo=new ArrayDeque<>(), redo=new ArrayDeque<>();
    private long revision=-1;
    private record Cell(long x,long y,long beat) {
        Cell(Note n){this(round(n.x*1e6),round(n.y*1e6),round(n.beat*1e7));}
    }
    private static String unit(Note n){return n.holdGroup<0?"n"+n.id:"h"+n.holdGroup;}
    private static Map<String,List<Note>> groups(Collection<Note> source){
        var result=new LinkedHashMap<String,List<Note>>();
        for(var n:source) result.computeIfAbsent(unit(n),k->new ArrayList<>()).add(n);
        return result;
    }
    public static boolean valid(Bounds box,Note n){
        return n.trackId==box.track() && n.type>=0 && n.type<=3 && (n.type==2?n.y==65:n.y>=66)
            && box.inside(n.x,n.y,n.z) && n.beat>=0 && n.beat<=box.limit()
            && abs(n.z+3+n.beat*box.divisions())<1e-5;
    }
    private static void checkGroup(List<Note> group){
        if(group.getFirst().holdGroup<0)return;
        var tmp=new ChartManifest();tmp.notes=group;
        require(HoldGroupRules.isValidGroup(tmp,group.getFirst()),"HOLD 组首尾无效，无法拆分");
    }
    private static boolean matches(Note n,Settings s,Bounds box){
        if((s.mask & 1<<n.type)==0)return false;
        if(s.a==null || s.b==null)return false;
        double from=min(box.beat(s.a.z()),box.beat(s.b.z()));
        double to=max(box.beat(s.a.z()),box.beat(s.b.z()));
        return n.beat>=from-1e-8 && n.beat<=to+1e-8
            && (s.range>=2 || n.x>=min(s.a.x(),s.b.x()) && n.x<=max(s.a.x(),s.b.x()))
            && (s.range%2==1 || n.y>=min(s.a.y(),s.b.y()) && n.y<=max(s.a.y(),s.b.y()));
    }
    private static boolean hit(List<Note> real,Settings s,Bounds box){
        return !real.isEmpty() && (s.expand?real.stream().anyMatch(n->matches(n,s,box)):real.stream().allMatch(n->matches(n,s,box)));
    }
    public static int countSelected(ChartManifest chart,Bounds box,Settings s){
        if(s.a==null || s.b==null)return 0;
        int count=0;
        for(var group:groups(chart.notes.stream().filter(n->n!=null && !n.visualOnly && n.trackId==box.track()).toList()).values())
            if(hit(group,s,box))count+=group.size();
        return count;
    }
    private static Set<String> ids(Collection<Note> notes){
        var out=new HashSet<String>();for(var n:notes)if(!n.visualOnly)out.add(n.id);return out;
    }
    public Plan plan(ChartManifest chart,Bounds box,Settings s,Feedback f,long rev,boolean preview,Map<String,Clip> presets){
        s.check();
        if(rev!=revision){undo.clear();redo.clear();last=Set.of();revision=rev;}
        if(s.op==Op.UNDO || s.op==Op.REDO){
            var p=s.op==Op.UNDO?undo.peek():redo.peek();require(p!=null,"没有可撤销或恢复的操作");
            if(s.op==Op.UNDO)p=NoteChanges.reverse(p);
            for(var map:List.of(p.before(),p.after()))for(var n:map.values())require(valid(box,n),"历史记录已超出当前边界");
            f.changed=max(p.before().size(),p.after().size());return p;
        }
        var all=chart.notes.stream().filter(n->n!=null && n.trackId==box.track()).toList();
        var chosen=new ArrayList<Note>();
        var before=new LinkedHashMap<String,Note>();
        boolean generate=s.op==Op.GENERATE || s.op==Op.CURVE || s.op==Op.REGENERATE;
        boolean paste=s.op==Op.PASTE || s.op==Op.LOAD;
        if(!paste && (!generate || s.op==Op.REGENERATE))for(var g:groups(all).values()){
            var real=g.stream().filter(n->!n.visualOnly).toList();
            if(real.isEmpty())continue;
            if(!hit(real,s,box) || s.op==Op.REGENERATE && !last.contains(real.getFirst().id))continue;
            require(chosen.size()+real.size()<=4096,"选集超过 4096 个音符");
            chosen.addAll(real);
            if(s.op!=Op.DUPLICATE)for(var n:g)before.put(n.id,n);
        }
        f.selected=chosen.size();
        if(s.op==Op.SELECT || s.op==Op.COPY || s.op==Op.STORE){
            for(var n:chosen)f.mark(n.x,n.y,n.z,4);
            if(!preview){
                if(s.op!=Op.SELECT)require(!chosen.isEmpty(),"选集为空");
                if(s.op!=Op.SELECT){
                    Clip clip=new Clip(chosen.stream().map(NoteChanges::copy).toList(),chosen.stream().mapToDouble(n->n.x).min().orElseThrow(),
                        chosen.stream().mapToDouble(n->n.y).min().orElseThrow(),chosen.stream().mapToDouble(n->n.beat).min().orElseThrow());
                    if(s.op==Op.STORE){presets.clear();presets.put(s.name,clip);}
                    else clipboard=clip;
                }
            }
            return null;
        }
        if(!generate && !paste || s.op==Op.REGENERATE)require(!chosen.isEmpty(),"没有匹配音符，请检查选区与 HOLD 组");
        if(s.op==Op.ATTR && s.attributes==0){
            require(preview,"请选择要修改的属性");
            return new Plan(before,before);
        }
        for(var n:before.values())require(valid(box,n),"原音符超出当前边界");
        if(s.op==Op.DELETE){
            f.changed=chosen.size();for(var n:chosen)f.mark(n.x,n.y,n.z,4);return new Plan(before,Map.of());
        }
        int next=HoldGroupRules.nextGroupId(chart);
        List<Note> candidate;
        if(generate)candidate=RegionGenerator.generate(s,box,next);
        else {
            Clip clip=paste?(s.op==Op.LOAD?presets.get(s.name):clipboard):null;
            if(paste)require(clip!=null && s.target!=null,"请先复制或载入预设并指定目标");
            List<Note> base=paste?clip.notes:chosen;
            require(base.size()<=4096,"单次最多编辑 4096 个音符");
            candidate=new ArrayList<>();
            double first=base.stream().mapToDouble(n->n.beat).min().orElseThrow();
            double end=base.stream().mapToDouble(n->n.beat).max().orElseThrow();
            Map<Integer,Integer> remap=new HashMap<>();
            for(var src:base){
                var n=NoteChanges.copy(src);
                if(paste || s.op==Op.DUPLICATE){
                    n.id=UUID.randomUUID().toString();
                    if(n.holdGroup>=0){
                        if(!remap.containsKey(n.holdGroup))remap.put(n.holdGroup,next++);
                        n.holdGroup=remap.get(n.holdGroup);
                    }
                }
                switch(s.op){
                    case PASTE,LOAD -> {
                        n.beat+=box.beat(s.target.z())-clip.beat;
                        if(!s.absolute){n.x+=s.target.x()-clip.x;if(n.type!=2)n.y+=s.target.y()-clip.y;}
                    }
                    // Retired local callers can inspect the source, never create copies.
                    case STACK -> require(preview,"操作已移除");
                    case DUPLICATE,MOVE -> {
                        boolean fixed=s.op==Op.MOVE && s.moveAbsolute;
                        if(s.op==Op.MOVE || !s.absolute){
                            n.x=fixed?s.dx:n.x+s.dx;
                            if(n.type!=2)n.y=fixed?66+s.dy:n.y+s.dy;
                        }
                        n.beat+=s.shift;
                    }
                    case MIRROR -> n.x=-n.x;
                    case FLIP -> {if(n.type!=2)n.y=box.max().y()+66-n.y;}
                    case SWAP -> {
                        if(n.type!=2){
                            double centerY=(box.max().y()+66)*.5, x=n.x;
                            n.x=n.y-centerY;n.y=x+centerY;
                        }
                    }
                    case REVERSE -> {
                        n.beat=first+end-n.beat;
                        if(n.holdRole==HoldRole.HEAD)n.holdRole=HoldRole.TAIL;
                        else if(n.holdRole==HoldRole.TAIL)n.holdRole=HoldRole.HEAD;
                    }
                    case SCALE -> n.beat=first+(n.beat-first)*s.scale;
                    case SNAP -> n.beat=round(n.beat*s.division/4)*4.0/s.division;
                    case TYPE -> {
                        require(n.holdGroup<0||s.type==2,"HOLD 组不能拆分修改类型");
                        if(s.type==2)n.y=65;else if(n.type==2)n.y=66+s.y;
                        n.type=s.type;
                    }
                    case ATTR -> {
                        int mask=s.attributes;
                        if((mask&1)!=0)n.scaleX=s.scales[0];
                        if((mask&2)!=0)n.scaleY=s.scales[1];
                        if((mask&4)!=0)n.scaleZ=s.scales[2];
                        if((mask&8)!=0)n.rotationX=s.rotations[0];
                        if((mask&16)!=0)n.rotationY=s.rotations[1];
                        if((mask&32)!=0)n.rotationZ=s.rotations[2];
                        if((mask&64)!=0)n.animationDisabled=s.disable;
                        if((mask&128)!=0)n.animationDelayBeats=s.delay;
                    }
                    default -> throw new IllegalArgumentException("不支持的音符操作");
                }
                candidate.add(n);
            }
        }
        if(s.op==Op.MOVE && !preview && !s.moveAbsolute && s.dx==0 && s.shift==0)
            require(s.dy!=0 && chosen.stream().anyMatch(note->note.type!=2),"目标与原位相同，HOLD 高度固定");
        var occupied=new HashSet<Cell>();
        for(var n:all)if(!before.containsKey(n.id))occupied.add(new Cell(n));
        var timing=ChartTiming.prepare(chart);
        var work=new ChartManifest();work.bpm=chart.bpm;work.bpms=chart.bpms;work.divisionsPerBeat=chart.divisionsPerBeat;
        for(var n:candidate){
            n.trackId=box.track();n.z=-3-n.beat*box.divisions();n.sourceX=n.x;n.sourceY=n.y-(n.type==2?65:66);
            n.time=timing.beatToSeconds(n.beat);n.editorBeat=null;
        }
        for(var list:groups(candidate).values()){
            boolean outside=list.stream().anyMatch(n->!valid(box,n));
            checkGroup(list);
            var keys=new HashSet<Cell>();
            boolean clash=list.stream().anyMatch(n->!keys.add(new Cell(n)) || occupied.contains(new Cell(n)));
            if(outside || clash){
                if(outside)f.out+=list.size();else f.clash+=list.size();
                for(var n:list)f.mark(n.x,n.y,n.z,-1);
                continue;
            }
            occupied.addAll(keys);work.notes.addAll(list);
            for(var n:list)f.mark(n.x,n.y,n.z,n.type);
        }
        f.changed=work.notes.size();
        if((f.out+f.clash)>0 && (!s.skip || !before.isEmpty())) {
            if(preview)return null;
            throw new IllegalArgumentException("越界 "+f.out+" · 撞位 "+f.clash+"，未执行修改");
        }
        require(f.changed>0,"无可放置音符");
        HoldGroupModel.getInstance().reconcile(work);
        require(work.notes.size()<=16384,"HOLD 组过长，请缩小范围");
        var after=new LinkedHashMap<String,Note>();
        for(var n:work.notes){require(valid(box,n),"HOLD 组越界");after.put(n.id,n);}
        return new Plan(before,after);
    }
    public void accepted(Settings s,Plan p,long rev){
        revision=rev;
        if(s.op==Op.UNDO)redo.push(undo.pop());
        else if(s.op==Op.REDO)undo.push(redo.pop());
        else {redo.clear();undo.push(p);if(undo.size()>20)undo.removeLast();}
        last=s.op==Op.GENERATE||s.op==Op.CURVE||s.op==Op.REGENERATE?ids(p.after().values()):Set.of();
        // Give a single-point generation a concrete range, including its final subdivision.
        if(!last.isEmpty() && s.a==null && s.b==null){
            var notes=p.after().values();
            s.a=new Point((int)floor(notes.stream().mapToDouble(n->n.x).min().orElseThrow()),
                    (int)floor(notes.stream().mapToDouble(n->n.y).min().orElseThrow()),
                    (int)ceil(notes.stream().mapToDouble(n->n.z).max().orElseThrow()));
            s.b=new Point((int)ceil(notes.stream().mapToDouble(n->n.x).max().orElseThrow()),
                    (int)ceil(notes.stream().mapToDouble(n->n.y).max().orElseThrow()),
                    (int)floor(notes.stream().mapToDouble(n->n.z).min().orElseThrow()));
        }
    }
}
