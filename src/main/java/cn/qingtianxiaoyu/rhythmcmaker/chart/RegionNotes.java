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
    private record Batch(Map<String,Tone> values,Map<Integer,Integer> sizes) {
        static Batch of(Collection<Note> notes){
            var values=new HashMap<String,Tone>();var sizes=new HashMap<Integer,Integer>();
            for(var note:notes)if(!note.visualOnly){
                values.put(note.id,NotePhrases.snapshot(note,0));
                if(note.holdGroup>=0)sizes.merge(note.holdGroup,1,Integer::sum);
            }
            return new Batch(values,sizes);
        }
        boolean untouched(Note note){
            var stored=values.get(note.id);
            return stored!=null && stored.equals(NotePhrases.snapshot(note,0));
        }
        boolean untouched(List<Note> group){
            int id=group.getFirst().holdGroup;
            return (id<0 || sizes.getOrDefault(id,0)==group.size())
                    && group.stream().allMatch(this::untouched);
        }
    }
    private record Entry(Plan plan,Batch prior,Batch latest,String label,long date){
        int weight(){return plan.before().size()+plan.after().size();}
    }
    public record Row(String label,long date,int count,boolean undone){}
    public List<Row> rows(){
        var result=new ArrayList<Row>();
        for(var i=undo.descendingIterator();i.hasNext();){var e=i.next();result.add(new Row(e.label,e.date,max(e.plan.before().size(),e.plan.after().size()),false));}
        for(var e:redo)result.add(new Row(e.label,e.date,max(e.plan.before().size(),e.plan.after().size()),true));
        return List.copyOf(result);
    }
    private static Map<String,Note> frozen(Collection<Note> notes){
        Map<String,Note> map=new LinkedHashMap<>();
        for(var n:notes)if(n!=null&&n.id!=null)map.put(n.id,NoteChanges.copy(n));
        return map;
    }
    public void record(String label,Collection<Note> before,Collection<Note> after,long rev){
        if(before.isEmpty()&&after.isEmpty())return;
        var plan = new Plan(frozen(before), frozen(after));
        if (!unchanged(plan)) remember(label,plan,last,last);
        revision=rev;
    }
    private static boolean unchanged(Plan plan){
        return plan.before().size() == plan.after().size()
                && plan.before().values().stream().allMatch(n -> sameNote(n, plan.after().get(n.id)));
    }
    private void remember(String label,Plan plan,Batch prior,Batch result){
        redo.clear();undo.push(new Entry(plan,prior,result,label,System.currentTimeMillis()));
        long notes=0;
        for(Entry entry:undo)notes+=entry.weight();
        while(undo.size()>1&&(undo.size()>200||notes>300_000))notes-=undo.removeLast().weight();
    }
    private static final String SNAP="全谱吸附";
    /** One atomic operation across all tracks. The world projection only updates the visible track. */
    public void recordSnap(List<Note> before,List<Note> after,long rev){
        // Preserve visual HOLD fillers and their IDs along with the real endpoints.
        if(before.stream().anyMatch(n->n==null||n.id==null)||after.stream().anyMatch(n->n==null||n.id==null)
                ||before.stream().map(n->n.id).distinct().count()!=before.size()
                ||after.stream().map(n->n.id).distinct().count()!=after.size()){
            reset();return;
        }
        record(SNAP,before,after,rev);
    }
    public void snappedBack(long rev){
        if(!undo.isEmpty()&&undo.peek().label.equals(SNAP)){
            var entry=undo.pop();redo.push(entry);last=entry.prior;revision=rev;
        }else reset();
    }
    private static boolean sameNote(Note expected, Note actual) {
        return actual != null && expected.trackId == actual.trackId && expected.visualOnly == actual.visualOnly
                && Math.abs(expected.z - actual.z) < 1e-6
                && Objects.equals(expected.sourceX,actual.sourceX) && Objects.equals(expected.sourceY,actual.sourceY)
                && Objects.equals(expected.sourceZ,actual.sourceZ) && Objects.equals(expected.editorBeat,actual.editorBeat)
                && NotePhrases.snapshot(expected,0).equals(NotePhrases.snapshot(actual,0));
    }
    private static void checkCurrent(ChartManifest c,Plan p){
        int verified=0;
        var occupied=new HashSet<String>();
        for(var n:c.notes){
            if(n==null||n.id==null)continue;
            var expected=p.before().get(n.id);
            if(expected==null){
                require(!p.after().containsKey(n.id),"音符编号已被使用，历史记录失效");
                continue;
            }
            require(sameNote(expected,n)&&occupied.add(n.id),
                    "该音符已被其他操作改变，历史记录失效");
            verified++;
        }
        require(verified==p.before().size(),"所需音符已被移除，历史记录失效");
    }
    public void reset(){revision=-1;clipboard=null;last=Batch.of(List.of());undo.clear();redo.clear();}
    private Batch last=Batch.of(List.of());
    private final Deque<Entry> undo=new ArrayDeque<>(), redo=new ArrayDeque<>();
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
        return n.trackId==box.track() && validPosition(box,n);
    }
    private static boolean validPosition(Bounds box,Note n){
        return n.type>=0 && n.type<=3 && (n.type==2?n.y==65:n.y>=66)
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
        if(s.op==Op.CONFIG && s.b==null && box.valid(s.a) && s.phrase!=null){
            double start=box.beat(s.a.z());
            return n.beat>=start-1e-8 && n.beat<=start+s.phrase.duration()*s.interval/s.phrase.interval()+1e-8;
        }
        if(s.a==null || s.b==null)return false;
        double from=min(box.beat(s.a.z()),box.beat(s.b.z()));
        double to=max(box.beat(s.a.z()),box.beat(s.b.z()));
        return n.beat>=from-1e-8 && n.beat<=to+1e-8
            && (s.range>=2 || n.x>=min(s.a.x(),s.b.x()) && n.x<=max(s.a.x(),s.b.x()))
            && (s.range%2==1 || n.y>=min(s.a.y(),s.b.y()) && n.y<=max(s.a.y(),s.b.y()));
    }
    private static boolean hit(List<Note> real,Settings s,Bounds box){
        if(real.isEmpty())return false;
        for(var note:real)if(matches(note,s,box)==s.expand)return s.expand;
        return !s.expand;
    }
    private static Map<Integer,List<Note>> holdGroups(ChartManifest chart, Bounds box) {
        var result=new HashMap<Integer,List<Note>>();
        for(var n:chart.notes)if(n!=null && n.trackId==box.track() && n.holdGroup>=0)
            result.computeIfAbsent(n.holdGroup,k->new ArrayList<>()).add(n);
        return result;
    }
    public static int countSelected(ChartManifest chart,Bounds box,Settings s){
        if(s.a==null || s.b==null)return 0;
        int count=0;
        Map<Integer,List<Note>> holds=null;
        for(var n:chart.notes){
            if(n==null || n.visualOnly || n.trackId!=box.track())continue;
            if(n.holdGroup<0){
                if(matches(n,s,box)) count++;
            }else{
                if(holds==null)holds=new HashMap<>();
                holds.computeIfAbsent(n.holdGroup,k->new ArrayList<>()).add(n);
            }
        }
        if(holds!=null)for(var group:holds.values())if(hit(group,s,box))count+=group.size();
        return count;
    }
    // Iterate in source order so a grouped HOLD is emitted at its first member.
    // Ordinary notes do not need a temporary string key, group, stream or list.
    private void select(ChartManifest chart, Bounds box, Settings s, boolean replacing,
                        List<Note> chosen, Map<String,Note> before) {
        Map<Integer,List<Note>> holds=null;
        for(var n:chart.notes){
            if(n==null || n.trackId!=box.track())continue;
            if(n.holdGroup<0){
                if(n.visualOnly || !matches(n,s,box) || replacing && !last.untouched(n))continue;
                require(chosen.size()<4096,"选集超过 4096 个音符");
                chosen.add(n);
                if(s.op!=Op.DUPLICATE)before.put(n.id,n);
            } else {
                if(holds==null)holds=holdGroups(chart,box);
                var group=holds.remove(n.holdGroup);
                if(group==null)continue;
                var real=group.stream().filter(member->!member.visualOnly).toList();
                if(!hit(real,s,box) || replacing && (!last.untouched(real)
                        || s.expand && !real.stream().allMatch(member->matches(member,s,box))))continue;
                require(chosen.size()+real.size()<=4096,"选集超过 4096 个音符");
                chosen.addAll(real);
                if(s.op!=Op.DUPLICATE)for(var member:group)before.put(member.id,member);
            }
        }
    }
    // Continuous HOLDs can intersect even when none of the sampled visual entities coincide.
    private static final class Holds {
        private final Map<Long,NavigableMap<Double,Double>> columns=new HashMap<>();
        boolean overlaps(List<Note> notes,boolean add){
            if(notes.getFirst().type!=2)return false;
            double first=Double.POSITIVE_INFINITY,end=-1;
            long x=round(notes.getFirst().x*1e6);
            for(var note:notes){
                if(round(note.x*1e6)!=x)return false;
                first=min(first,note.beat);end=max(end,note.beat);
            }
            var column=columns.computeIfAbsent(x,k->new TreeMap<>());
            var prev=column.floorEntry(end+1e-8);
            boolean collision=prev!=null && prev.getValue()>=first-1e-8;
            if(add){
                // Keep the union disjoint. A nested short HOLD must not mask a longer one.
                while(prev!=null && prev.getValue()>=first-1e-8){
                    first=min(first,prev.getKey());end=max(end,prev.getValue());
                    column.remove(prev.getKey());
                    prev=column.floorEntry(end+1e-8);
                }
                column.put(first,end);
            }
            return collision;
        }
    }
    /** Only the owner of a live, per-track session can carry a log across
     * revisions. A plain plan call must reject an unobserved external revision. */
    public void advanceUnchanged(long expected,long next){
        if(revision==expected && next>=expected)revision=next;
    }
    public Plan plan(ChartManifest chart,Bounds box,Settings s,Feedback f,long rev,boolean preview,Map<String,Clip> presets){
        s.check();
        if(rev!=revision){undo.clear();redo.clear();revision=rev;}
        if(s.op==Op.UNDO || s.op==Op.REDO){
            var entry=s.op==Op.UNDO?undo.peek():redo.peek();require(entry!=null,"没有可撤销或恢复的操作");
            var p=s.op==Op.UNDO?NoteChanges.reverse(entry.plan):entry.plan;
            boolean whole=entry.label.equals(SNAP);
            if(whole)require(chart.notes.size()==p.before().size(),"其他轨道已编辑，请先撤销对应操作");
            for(var map:List.of(p.before(),p.after()))for(var n:map.values()){
                require(whole?validPosition(box,n):valid(box,n),"历史记录已超出当前边界");
            }
            checkCurrent(chart,p);
            f.changed=max(p.before().size(),p.after().size());return new Plan(frozen(p.before().values()),frozen(p.after().values()));
        }
        var chosen=new ArrayList<Note>();
        var before=new LinkedHashMap<String,Note>();
        boolean generate=generation(s.op) || s.op==Op.GENERATE || s.op==Op.REGENERATE;
        boolean replacing=generate && (s.replace || s.op==Op.REGENERATE);
        boolean paste=s.op==Op.PASTE || s.op==Op.LOAD;
        if(!paste && (!generate || replacing)) select(chart,box,s,replacing,chosen,before);
        f.selected=chosen.size();
        if(s.op==Op.SELECT || s.op==Op.ATTR)
            f.disabled=(int)chosen.stream().filter(n->n.animationDisabled).count();
        if(s.op==Op.CAPTURE){f.phrase=NotePhrases.capture(chosen,s,box);return null;}
        if(replacing)f.replaced=chosen.size();
        if(generate)f.selected=countSelected(chart,box,s);
        if(generation(s.op) && s.replace && s.a!=null && s.b!=null)
            require(box.valid(s.a) && box.valid(s.b),"替换前请将选区移入可编辑范围");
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
            for(var n:chosen)f.mark(n.x,n.y,n.z,n.animationDisabled?6:5);
            return new Plan(before,before);
        }
        for(var n:before.values())require(valid(box,n),"原音符超出当前边界");
        if(s.op==Op.DELETE){
            f.changed=chosen.size();for(var n:chosen)f.mark(n.x,n.y,n.z,4);return new Plan(before,Map.of());
        }
        int next=HoldGroupRules.nextGroupId(chart);
        List<Note> candidate;
        if(s.op==Op.RANDOM)candidate=RegionRandom.generate(s,box,next,f);
        else if(generate)candidate=RegionGenerator.generate(s,box,next);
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
        var holds=new Holds();
        var timing=ChartTiming.prepare(chart);
        var work=new ChartManifest();work.bpm=chart.bpm;work.bpms=chart.bpms;work.divisionsPerBeat=chart.divisionsPerBeat;
        long minBeat=Long.MAX_VALUE,maxBeat=Long.MIN_VALUE;
        boolean needsHoldIntervals=false;
        for(var n:candidate){
            // Attribute edits leave imported positions and timing intact.
            if (s.op != Op.ATTR) {
                n.trackId=box.track();n.z=-3-n.beat*box.divisions();n.sourceX=n.x;n.sourceY=n.y-(n.type==2?65:66);
                n.time=timing.beatToSeconds(n.beat);
            }
            if(n.editorBeat!=null && !n.editorBeat.represents(n.beat))n.editorBeat=null;
            long at=round(n.beat*1e7);
            minBeat=min(minBeat,at);maxBeat=max(maxBeat,at);
            if(n.type==2 && generate)needsHoldIntervals=true;
        }
        // Only cells in the destination time span can collide. HOLD endpoints
        // outside it are still needed when the interval crosses that span.
        var occupied=new HashSet<Cell>();
        Map<Integer,List<Note>> grouped=new HashMap<>();
        for(var n:chart.notes){
            if(n==null || n.trackId!=box.track() || before.containsKey(n.id))continue;
            long at=round(n.beat*1e7);
            if(at>=minBeat && at<=maxBeat)occupied.add(new Cell(n));
            if(!needsHoldIntervals || n.type!=2 || n.visualOnly)continue;
            if(n.holdGroup>=0)grouped.computeIfAbsent(n.holdGroup,k->new ArrayList<>()).add(n);
            else if(at>=minBeat-1 && at<=maxBeat+1)holds.overlaps(List.of(n),true);
        }
        for(var g:grouped.values())holds.overlaps(g,true);
        for(var list:groups(candidate).values()){
            boolean outside=list.stream().anyMatch(n->!valid(box,n));
            checkGroup(list);
            var keys=new HashSet<Cell>();
            boolean clash=false;
            for(var n:list){
                var key=new Cell(n);
                if(!keys.add(key)||occupied.contains(key)){clash=true;break;}
            }
            if(generate && holds.overlaps(list,false))clash=true;
            if(outside || clash){
                if(generate && s.skip)f.skipped+=list.size();
                if(outside)f.out+=list.size();else f.clash+=list.size();
                for(var n:list)f.mark(n.x,n.y,n.z,-1);
                continue;
            }
            if(generate)holds.overlaps(list,true);
            occupied.addAll(keys);work.notes.addAll(list);
            for(var n:list)f.mark(n.x,n.y,n.z,s.op==Op.ATTR?(before.get(n.id).animationDisabled?6:5):n.type);
        }
        f.changed=work.notes.size();
        if((f.out+f.clash)>0 && (!s.skip || !generate && !before.isEmpty())) {
            if(preview)return null;
            throw new IllegalArgumentException("越界 "+f.out+" · 撞位 "+f.clash+"，未执行修改");
        }
        if(f.changed==0 && preview)return null;
        require(f.changed>0,"没有可放置的音符，原音符已保留");
        require(HoldGroupModel.getInstance().reconcileBounded(work,16384),"HOLD 组过长，请缩小范围");
        var after=new LinkedHashMap<String,Note>();
        for(var n:work.notes){require(valid(box,n),"HOLD 组越界");after.put(n.id,n);}
        return new Plan(before,after);
    }
    public void accepted(Settings s,Plan p,long rev){
        revision=rev;
        if(s.op==Op.UNDO){var entry=undo.pop();redo.push(entry);last=entry.prior;return;}
        if(s.op==Op.REDO){var entry=redo.pop();undo.push(entry);last=entry.latest;return;}
        boolean generated=generation(s.op)||s.op==Op.GENERATE||s.op==Op.REGENERATE;
        if(!generated && unchanged(p))return;
        var prior=last;
        if(generated)last=Batch.of(p.after().values());
        remember(s.op.label,new Plan(frozen(p.before().values()),frozen(p.after().values())),prior,last);
        // Give a single-point generation a concrete range, including its final subdivision.
        if(generated && !last.values.isEmpty() && s.a==null && s.b==null){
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
