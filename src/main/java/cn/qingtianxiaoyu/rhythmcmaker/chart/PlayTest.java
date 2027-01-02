package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Single-player performance. All judgement and camera decisions use the audible source time. */
public final class PlayTest {
    public static final int CRIT=0, FAST=1, LATE=2, MISS=3;
    public static final String[] LABEL={"CRIT","FAST","LATE","NULL"};
    public static final String[] TYPES={"TAP","LOOK","HOLD","DODGE"};
    public static final double WINDOW=.220;
    public record Practice(double from,double until,double lead,double waitSeconds,boolean retryMiss,
                           int attempts,double target,int consecutive,boolean results) {
        public Practice {
            if(!Double.isFinite(from)||!Double.isFinite(until)||from<0||until<=from)throw new IllegalArgumentException("测试区间无效");
            lead=Authoring.finite(lead,128);waitSeconds=Authoring.finite(waitSeconds,60);
            attempts=Math.clamp(attempts,1,1000);target=Authoring.finite(target,100);consecutive=Math.clamp(consecutive,1,1000);
        }
        public boolean includes(double beat){return beat>=from&&beat<until;}
    }
    public record Setup(boolean auto,int origin,int beat,double rate,boolean basic,float speed,boolean glass,Practice practice) {
        public Setup(boolean auto,int origin,int beat,double rate,boolean basic,float speed,boolean glass){
            this(auto,origin,beat,rate,basic,speed,glass,null);
        }
    }
    /** Only immutable values cross threads. The server publishes the current stage center. */
    public static final class Link {
        public final Setup setup;
        public final String chart;
        public final double start;
        public final Set<String> judged=ConcurrentHashMap.newKeySet();
        public final Map<Integer,String> dodgeDisplays=new ConcurrentHashMap<>();
        public volatile Point center;
        public volatile boolean ready,closed,playing;
        public volatile double seconds;
        public volatile String error;
        public Link(Setup setup,String chart,double start){
            this.setup=setup;this.chart=chart;this.start=start;seconds=start;
        }
    }
    public record View(Vector3d eye,Vector3d feet,Vector3d aim) {}
    public record Hit(String id,int type,int track,double beat,double x,double y,int result,long delta,String reason) {
        /** Reborn DustParticleGuidance uses Bukkit RGB constants, independent of the item skin. */
        public int dustColor(){
            if(result==MISS || type==3)return -1;
            if(type==2)return 0x00ffff;
            return switch(result){
                case CRIT -> 0xffa500;
                case FAST -> 0x0000ff;
                case LATE -> 0x008000;
                default -> -1;
            };
        }
        public boolean matches(Note note){
            return note!=null && Objects.equals(id,note.id) && type==note.type && track==note.trackId
                    && Math.abs(beat-note.beat)<1e-6 && x==note.x && y==note.y && !note.visualOnly;
        }
    }
    public record Target(Vector3d point,Vector3d axis,Vector3d right,Vector3d up,double w,double h,
                         org.joml.Quaternionf rotation,Vector3f scale,Vector3d visual) {
        public Target(Vector3d point, Vector3d axis, Vector3d right, Vector3d up, double w, double h,
                      org.joml.Quaternionf rotation,Vector3f scale) {
            this(point,axis,right,up,w,h,rotation,scale,point);
        }
        // A rotated track projects its hit rectangle onto a different plane from
        // the rendered block. Keep the actual centre whenever its ray is legal.
        Vector3d aimPoint(Vector3d eye) {
            if(visual.distanceSquared(point)<1e-12)return point;
            var aim=new Vector3d(visual).sub(eye);
            return contains(new View(eye,eye,aim))?visual:point;
        }
        public Vector3d intersection(View view){
            double d=view.aim.dot(axis);
            if(Math.abs(d)<1e-7)return null;
            double t=((point.x-view.eye.x)*axis.x+(point.y-view.eye.y)*axis.y+(point.z-view.eye.z)*axis.z)/d;
            return t>0?new Vector3d(view.eye).fma(t,view.aim):null;
        }
        public boolean contains(View view){
            var hit=intersection(view);
            if(hit==null)return false;
            hit.sub(point);
            return Math.abs(hit.dot(right))<=w && Math.abs(hit.dot(up))<=h;
        }
        boolean body(Vector3d pos){
            var local=new Vector3f(new Vector3d(pos).sub(point));
            rotation.transformInverse(local);
            return Math.abs(local.x)<=Math.abs(scale.x)*.5+.1 && Math.abs(local.y)<=Math.abs(scale.y)*.5+.1;
        }
    }
    public final Link link;
    public final PlaybackScore score;
    public final List<Note> notes;
    public final List<Hit> hits=new ArrayList<>();
    public final int[][] counts=new int[4][4];
    public int combo,maxCombo,perfect,great,miss,last=-1;
    public double lastTime=-10;
    public final double end;
    private final double[] times;
    private int first;
    private final int[] holds;
    private int holdCursor, holdEnd;
    private double holdFrom,holdTo,holdStart,holdDue,lastMove=Double.NaN;
    private Point holdOrigin;
    private boolean assisting;
    public boolean assistingHold(){return assisting;}
    // Reborn judges HOLD on world X. Sample at contact, including the track
    // rotation and entrance transform, without chasing travel on a turned lane.
    private double holdX(int index){
        var n=notes.get(index);
        var pose=score.track(n.trackId).poseAt(n.beat);
        return link.center.x()+NotePlaybackPose.sample(n,pose,score.entrance(n,n.beat),0).offset().x;
    }
    public double assistedX(double now,double x){
        assisting=false;
        if(holds.length==0||link.center==null||!Double.isFinite(now)||!Double.isFinite(x))return x;
        if(now<lastMove-1e-6||!link.center.equals(holdOrigin)){
            holdCursor=holdEnd=0;holdOrigin=link.center;
        }
        lastMove=now;
        while(holdCursor<holds.length&&link.judged.contains(notes.get(holds[holdCursor]).id))holdCursor++;
        if(holdCursor==holds.length)return x;
        int index=holds[holdCursor];
        double due=times[index],beat=notes.get(index).beat;
        if(due-now>.48*link.setup.rate() || now-due>WINDOW)return x;
        if(beat>=1 && now<score.secondsAt(beat-1))return x;
        if(holdCursor>=holdEnd){
            holdStart=now;holdDue=due;holdFrom=x;holdEnd=holdCursor;
            double best=Double.POSITIVE_INFINITY;
            while(holdEnd<holds.length&&Math.abs(notes.get(holds[holdEnd]).beat-beat)<1e-6){
                double candidate=holdX(holds[holdEnd++]);
                double distance=Math.abs(candidate-x);
                if(distance<best){best=distance;holdTo=candidate;}
            }
            if(!Double.isFinite(best))holdTo=x;
        }
        assisting=true;
        double t=holdDue<=holdStart?1:Math.clamp((now-holdStart)/(holdDue-holdStart),0,1);
        return holdFrom+(holdTo-holdFrom)*t*t*(3-2*t);
    }
    /** Replay missed render samples on the song clock, using the position actually reached after collisions. */
    public void followHolds(double previous,double now,java.util.function.DoubleUnaryOperator move,double x){
        if(!link.setup.auto()||holds.length==0||link.center==null)return;
        for(int step=0;step<64&&holdCursor<holds.length;step++){
            int index=holds[holdCursor];
            double due=times[index];
            if(due>now+1e-8||due<previous-1e-7||link.judged.contains(notes.get(index).id))break;
            double target=assistedX(due,x);
            if(!assisting||holdEnd<=holdCursor)break;
            x=move.applyAsDouble(target);
            boolean reached=Math.abs(holdTo-x)<=.65;
            for(int j=holdCursor;j<holdEnd;j++){
                int k=holds[j];
                if(!link.judged.contains(notes.get(k).id))
                    hit(k,reached?CRIT:MISS,due,reached?"":"横向位置偏离");
            }
            holdCursor=holdEnd;
            assisting=false;
        }
        double target=assistedX(now,x);
        if(assisting)move.applyAsDouble(target);
    }
    public enum Cue { NONE, NOTE, PRESS, RELEASE }
    private record HoldKey(int track,int group) {}
    private final Map<String,Cue> boundaries=new HashMap<>();

    public Cue cue(Hit hit){
        if(hit.result==MISS || hit.type==3)return Cue.NONE;
        return hit.type==2?boundaries.getOrDefault(hit.id,Cue.NONE):Cue.NOTE;
    }
    // Classify the complete chart before trimming practice starts to avoid a false head.
    private void prepareHolds(ChartManifest chart){
        var groups=new HashMap<HoldKey,List<Note>>();
        for(var n:chart.notes){
            if(n==null || n.type!=2 || n.visualOnly || n.id==null || !Double.isFinite(n.beat))continue;
            // Maker also allows standalone HOLDs without a group ID. Each is its own SOLO.
            if(n.holdGroup<0){
                boundaries.put(n.id,Cue.PRESS);
                continue;
            }
            groups.computeIfAbsent(new HoldKey(n.trackId,n.holdGroup),k->new ArrayList<>()).add(n);
        }
        for(var group:groups.values()){
            group.sort(Comparator.comparingDouble(n->n.beat));
            boundaries.put(group.getFirst().id,Cue.PRESS);
            if(group.size()>=3)boundaries.put(group.getLast().id,Cue.RELEASE);
        }
    }
    public Vector3d particlePoint(Note n,double seconds){
        double beat=score.beatAt(seconds);
        var pose=NotePlaybackPose.sample(n,score.track(n.trackId).poseAt(beat),score.entrance(n,beat),
                score.travel(n.trackId,beat,n.beat));
        return world(link.center,pose.offset(),.5);
    }
    public PlayTest(ChartManifest chart,Link link){
        this.link=link;
        prepareHolds(chart);
        score=new PlaybackScore(chart,link.setup.speed);
        notes=chart.notes.stream().filter(n->n!=null && !n.visualOnly && n.type>=0 && n.type<4 && n.id!=null
                && Double.isFinite(n.beat) && (link.setup.practice!=null?link.setup.practice.includes(n.beat):
                link.setup.origin==0 || score.secondsAt(n.beat)>=link.start-1e-6))
                .sorted(Comparator.comparingDouble(n->n.beat)).toList();
        times=notes.stream().mapToDouble(n->score.secondsAt(n.beat)).toArray();
        holds=link.setup.auto()?java.util.stream.IntStream.range(0,notes.size())
                .filter(i->notes.get(i).type==2).toArray():new int[0];
        double tail=notes.isEmpty()?0:times[times.length-1]+WINDOW+.001;
        end=Math.max(link.setup.practice==null?chart.durationSeconds:Authoring.time(chart,link.setup.practice.until()),tail);
    }
    private static Vector3d world(Point c,Vector3f offset,double dy){
        return new Vector3d(c.x()+offset.x,c.y()+offset.y+dy,c.z()-offset.z);
    }
    // Aimed contacts are queried by the camera, click and judgement in the same frame.
    // Keep the cache private to this trial and invalidate on time or scene changes.
    private final Target[] contacts=new Target[32];
    private final int[] contactIndices=new int[32];
    private double contactTime=Double.NaN;
    private Point contactOrigin;
    Target contactTarget(int index,double now){
        if(now!=contactTime || !Objects.equals(contactOrigin,link.center)){
            Arrays.fill(contacts,null);
            contactTime=now;contactOrigin=link.center;
        }
        int slot=index & (contacts.length-1);
        if(contacts[slot]==null || contactIndices[slot]!=index){
            contacts[slot]=target(notes.get(index),now);
            contactIndices[slot]=index;
        }
        return contacts[slot];
    }
    public Target target(Note n,double seconds){
        return atBeat(n,score.beatAt(seconds),score,link.center);
    }
    public static Target atBeat(Note n,double beat,PlaybackScore score,Point origin){
        var track=score.track(n.trackId).poseAt(beat);
        var pose=NotePlaybackPose.sample(n,track,score.entrance(n,beat),score.travel(n.trackId,beat,n.beat));
        var visual=world(origin,pose.offset(),n.type==2?-.5:.5);
        var center=n.type<2?new Vector3d(visual):visual;
        var normal=new Vector3d(track.rotation().transform(new Vector3f(0,0,1))).normalize();
        var u=new Vector3d(normal).cross(Math.abs(normal.y)>.99?new Vector3d(1,0,0):new Vector3d(0,1,0)).normalize();
        var v=new Vector3d(u).cross(normal).normalize();
        var plane=world(origin,track.noteOffset(0,0,0,0),.5);
        if(n.type<2)center.fma(new Vector3d(plane).sub(center).dot(normal),normal);
        double w=.15,h=.15;
        for(int i=0;i<3;i++){
            var a=new Vector3f();a.setComponent(i,1);
            var dir=new Vector3d(pose.rotation().transform(a));
            double half=.5*Math.max(1,Math.abs(pose.scale().get(i)));
            w+=half*Math.abs(dir.dot(u));h+=half*Math.abs(dir.dot(v));
        }
        return new Target(center,normal,u,v,w,h,pose.rotation(),pose.scale(),visual);
    }
    public static int tapGrade(long delay){
        if(Math.abs(delay)>220)return MISS;
        return delay<=-110?FAST:delay>=110?LATE:CRIT;
    }
    private void hit(int i,int grade,double now,String reason){
        var n=notes.get(i);
        if(!link.judged.add(n.id))return;
        hits.add(new Hit(n.id,n.type,n.trackId,n.beat,n.x,n.y,grade,Math.round((now-times[i])*1000),reason));
        counts[n.type][grade]++;
        if(grade==MISS){miss++;combo=0;}
        else{maxCombo=Math.max(maxCombo,++combo);if(grade==CRIT)perfect++;else great++;}
        if(Math.floor(now*20)!=Math.floor(lastTime*20) || grade>last)last=grade;
        lastTime=now;
    }
    public Note click(View view,double now){
        if(link.setup.practice!=null&&now<score.secondsAt(link.setup.practice.from))return null;
        for(int i=first;i<notes.size() && times[i]<=now+WINDOW+1e-8;i++){
            var n=notes.get(i);
            if(n.type!=0 || link.judged.contains(n.id) || now-times[i]>WINDOW+1e-8)continue;
            if(target(n,now).contains(view)){
                hit(i,tapGrade(Math.round((now-times[i])*1000)),now,"");
                return n;
            }
        }
        return null;
    }
    public void update(View view,double now){
        update(view,now,view);
    }
    /** Only aimed judgements use the interpolated camera. Foot/body checks stay physical. */
    public void update(View view,double now,View camera){
        update(view,now,camera,false);
    }
    private void update(View view,double now,View camera,boolean aimOnly){
        for(int i=first;i<notes.size() && times[i]<=now+1e-8;){
            int stop=i+1;
            while(stop<notes.size() && Math.abs(notes.get(stop).beat-notes.get(i).beat)<1e-6)stop++;
            boolean look=false,hold=false;
            for(int k=i;k<stop;k++){
                var n=notes.get(k);
                if((aimOnly&&n.type>=2)||link.judged.contains(n.id))continue;
                if(n.type==1 && !look)look=contactTarget(k,now).contains(camera);
                if(n.type==2 && !hold){
                    double center=link.setup.auto()?holdX(k):target(n,now).point.x;
                    hold=Math.abs(center-view.eye.x)<=.65;
                }
            }
            for(int k=i;k<stop;k++){
                var n=notes.get(k);
                if((aimOnly&&n.type>=2)||link.judged.contains(n.id))continue;
                double late=now-times[k];
                if(late>WINDOW+1e-8){
                    hit(k,MISS,now,switch(n.type){
                        case 3->"未避开碰撞范围";case 0->link.setup.auto?"瞄准或点击未完成":"未在时窗内瞄准并点击";
                        default->"超过判定时窗";});
                }else if(n.type==3){
                    var t=target(n,now);
                    if(!t.body(view.eye)&&!t.body(view.feet))hit(k,CRIT,now,"");
                }else if(n.type==1||n.type==2){
                    boolean success=n.type==1?look:hold;
                    hit(k,success?(Math.round(late*1000)>=110?LATE:CRIT):MISS,now,
                            success?"":n.type==1?"视线未命中":"横向位置偏离");
                }
            }
            i=stop;
        }
        while(first<notes.size() && link.judged.contains(notes.get(first).id))first++;
    }
    public Vector3d pointer(View view,double now){
        for(int i=first;i<notes.size() && times[i]<=now+3;i++){
            var n=notes.get(i);
            if(n.type<2 && !link.judged.contains(n.id))return target(n,now).intersection(view);
        }
        return null;
    }
    public int autoClicks(View view,double now){
        if(!link.setup.auto)return 0;
        int count=0;
        for(int i=first;i<notes.size() && times[i]<=now+1e-8 && count<16;i++){
            var n=notes.get(i);
            if(n.type!=0 || link.judged.contains(n.id) || now-times[i]>WINDOW+1e-8)continue;
            if(cameraPath!=null && !cameraPath.readyToClick(now,times[i]))continue;
            if(contactTarget(i,now).contains(view)){
                hit(i,tapGrade(Math.round((now-times[i])*1000)),now,"");
                count++;
            }
        }
        return count;
    }
    // Limit late frames by actual work, including disjoint chord contacts. A
    // long audio advance over a rest is inexpensive and must not discard the
    // first notes after the rest. Manual movement is evaluated on live frames.
    private static final int MAX_AIM_STEPS=64;
    public int advanceAim(View body,Vector3d priorEye,Vector3d eye,double previous,double now){
        if(!link.setup.auto||priorEye==null||now<=previous||!Double.isFinite(now-previous)||!priorEye.isFinite()||!eye.isFinite())return 0;
        int clicks=0,steps=0;
        double sampled=previous;
        for(int i=first;i<times.length && times[i]<now-1.e-7 && steps<MAX_AIM_STEPS;){
            int start=i;
            double at=times[i];
            boolean aimed=false,tap=false;
            do{
                var note=notes.get(i++);
                if(note.type<2&&!link.judged.contains(note.id)){
                    aimed=true;
                    tap|=note.type==0;
                }
            }while(i<times.length&&Math.abs(at-times[i])<1e-8);
            if(!aimed)continue;
            if(at>sampled+1e-8){
                clicks+=sampleContact(body,priorEye,eye,previous,now,at);
                sampled=at;steps++;
            }
            if(!tap||cameraPath==null||steps>=MAX_AIM_STEPS)continue;
            double split=cameraPath.splitTime(i,at);
            if(split<=sampled+1e-8||split>=now-1e-7||i<times.length&&split>=times[i])continue;
            for(int k=start;k<i;k++){
                var note=notes.get(k);
                if(note.type==0&&!link.judged.contains(note.id)){
                    clicks+=sampleContact(body,priorEye,eye,previous,now,split);
                    sampled=split;steps++;
                    break;
                }
            }
        }
        return clicks;
    }
    private int sampleContact(View body,Vector3d priorEye,Vector3d eye,double previous,double now,double at){
        var pos=priorEye.lerp(eye,(at-previous)/(now-previous),new Vector3d());
        var view=new View(pos,body.feet,body.aim);
        var camera=new View(pos,body.feet,steer(view,at));
        int clicks=autoClicks(camera,at);
        update(body,at,camera,true);
        return clicks;
    }
    public boolean dueTap(double now){
        for(int i=first;i<notes.size() && times[i]<=now+1e-8;i++)
            if(notes.get(i).type==0 && !link.judged.contains(notes.get(i).id))return true;
        return false;
    }
    public int total(){return notes.size();}
    public static double acc(int p,int g,int total){
        return total==0 || (p==0 && g==0)?0:Math.ceil((p+.5*g)*100000.0/total-1e-12)/1000;
    }
    public double acc(){return acc(perfect,great,total());}
    public double possible(){return acc(total()-great-miss,great,total());}
    public static String clear(int p,int m,int total,double acc){
        return total==0?"—":p==total?"ALL PERFECT":m==0?"FULL COMBO":acc>70?"CLEAR":"FAILED";
    }
    private static final double[] RANK_LIMIT={100,99.5,99,98,97,95,93,90,85,80,70,60};
    private static final String[] RANK_NAME={"ACE","λ++","λ+","λ","S+","S","A+","A","B+","B","C+","C","D"};
    public static String rank(double acc){
        for(int i=0;i<RANK_LIMIT.length;i++)if(acc>=RANK_LIMIT[i])return RANK_NAME[i];
        return "D";
    }

    private AutoAimPath cameraPath;
    public Vector3d steer(View view,double now){
        if(cameraPath==null)cameraPath=new AutoAimPath(this,times);
        return cameraPath.steer(view,now,first);
    }
}
