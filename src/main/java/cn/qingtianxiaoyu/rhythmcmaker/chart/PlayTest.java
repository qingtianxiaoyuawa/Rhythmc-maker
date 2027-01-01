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
    public record Setup(boolean auto,int origin,int beat,double rate,boolean basic,float speed,boolean glass) {}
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
                         org.joml.Quaternionf rotation,Vector3f scale) {
        public Vector3d intersection(View view){
            double d=view.aim.dot(axis);
            if(Math.abs(d)<1e-7)return null;
            double t=new Vector3d(point).sub(view.eye).dot(axis)/d;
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
        Vector3d safePoint(Vector3d eye,Vector3d preferred){
            var q=intersection(new View(eye,eye,preferred));
            if(q==null)return new Vector3d(point);
            q.sub(point);
            return new Vector3d(point).fma(Math.clamp(q.dot(right),-.65*w,.65*w),right)
                    .fma(Math.clamp(q.dot(up),-.65*h,.65*h),up);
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
                && Double.isFinite(n.beat) && (link.setup.origin==0 || score.secondsAt(n.beat)>=link.start-1e-6))
                .sorted(Comparator.comparingDouble(n->n.beat)).toList();
        times=notes.stream().mapToDouble(n->score.secondsAt(n.beat)).toArray();
        end=Math.max(chart.durationSeconds,notes.isEmpty()?0:times[times.length-1]+.221);
    }
    private static Vector3d world(Point c,Vector3f offset,double dy){
        return new Vector3d(c.x()+offset.x,c.y()+offset.y+dy,c.z()-offset.z);
    }
    public Target target(Note n,double seconds){
        double beat=score.beatAt(seconds);
        var track=score.track(n.trackId).poseAt(beat);
        var pose=NotePlaybackPose.sample(n,track,score.entrance(n,beat),score.travel(n.trackId,beat,n.beat));
        var center=world(link.center,pose.offset(),n.type==2?-.5:.5);
        var normal=new Vector3d(track.rotation().transform(new Vector3f(0,0,1))).normalize();
        var u=new Vector3d(normal).cross(Math.abs(normal.y)>.99?new Vector3d(1,0,0):new Vector3d(0,1,0)).normalize();
        var v=new Vector3d(u).cross(normal).normalize();
        var plane=world(link.center,track.noteOffset(0,0,0,0),.5);
        if(n.type<2)center.fma(new Vector3d(plane).sub(center).dot(normal),normal);
        double w=.15,h=.15;
        for(int i=0;i<3;i++){
            var a=new Vector3f();a.setComponent(i,1);
            var dir=new Vector3d(pose.rotation().transform(a));
            double half=.5*Math.max(1,Math.abs(pose.scale().get(i)));
            w+=half*Math.abs(dir.dot(u));h+=half*Math.abs(dir.dot(v));
        }
        return new Target(center,normal,u,v,w,h,pose.rotation(),pose.scale());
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
        for(int i=first;i<notes.size() && times[i]<=now+1e-8;){
            int stop=i+1;
            while(stop<notes.size() && Math.abs(notes.get(stop).beat-notes.get(i).beat)<1e-6)stop++;
            boolean look=false,hold=false;
            for(int k=i;k<stop;k++){
                var n=notes.get(k);
                if(link.judged.contains(n.id))continue;
                if(n.type==1 && !look)look=target(n,now).contains(view);
                if(n.type==2 && !hold)hold=Math.abs(target(n,now).point.x-view.eye.x)<=.65;
            }
            for(int k=i;k<stop;k++){
                var n=notes.get(k);
                if(link.judged.contains(n.id))continue;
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
            if(target(n,now).contains(view)){
                hit(i,tapGrade(Math.round((now-times[i])*1000)),now,"");
                count++;
            }
        }
        return count;
    }
    public boolean dueTap(double now){
        for(int i=first;i<notes.size() && times[i]<=now+1e-8;i++)
            if(notes.get(i).type==0 && !link.judged.contains(notes.get(i).id))return true;
        return false;
    }
    public int total(){return notes.size();}
    public static double acc(int p,int g,int total){
        return total==0?0:Math.ceil((p+.5*g)*100000.0/total-1e-12)/1000;
    }
    public double acc(){return acc(perfect,great,total());}
    public double possible(){return acc(total()-great-miss,great,total());}
    public static String clear(int p,int m,int total,double acc){
        return total==0?"—":p==total?"ALL PERFECT":m==0?"FULL COMBO":acc>70?"CLEAR":"FAILED";
    }
    public static String rank(double acc){
        double[] limit={100,99.5,99,98,97,95,93,90,85,80,70,60};
        String[] name={"ACE","λ++","λ+","λ","S+","S","A+","A","B+","B","C+","C","D"};
        for(int i=0;i<limit.length;i++)if(acc>=limit[i])return name[i];
        return "D";
    }

    // Replan against the next two seconds. Equal-beat LOOKs offer alternative paths.
    private record Choice(int index,Target box,Vector3d ray) {}
    private record Group(double time,List<Choice> choices) {}
    private int focusTrack,goal=-2;
    private double depart,arrive;
    private Vector3d from,velocity=new Vector3d(),tangent=new Vector3d();
    private double previousTime=-100, lastAim=-100;
    public Vector3d steer(View view,double now){
        if(now<=previousTime)return new Vector3d(view.aim);
        var groups=new ArrayList<Group>();
        for(int i=first;i<notes.size() && times[i]<=now+2*link.setup.rate && groups.size()<24;i++){
            var n=notes.get(i);
            if(n.type>1 || link.judged.contains(n.id) || times[i]<now-WINDOW)continue;
            var box=target(n,Math.max(times[i],now));
            var dir=new Vector3d(box.point).sub(view.eye);
            if(dir.lengthSquared()<1e-10)continue;
            var choice=new Choice(i,box,dir.normalize());
            // LOOK is resolved on the beat. TAP has a late window, so serve it next.
            if(n.type==1){
                int at=groups.size();
                while(at>0 && Math.abs(groups.get(at-1).time-times[i])<1e-7)at--;
                if(at<groups.size() && notes.get(groups.get(at).choices.getFirst().index).type==1)
                    groups.get(at).choices.add(choice);
                else groups.add(at,new Group(times[i],new ArrayList<>(List.of(choice))));
            }else groups.add(new Group(times[i],new ArrayList<>(List.of(choice))));
        }
        double dt=Math.clamp(now-previousTime,0,.05*link.setup.rate);
        previousTime=now;
        Vector3d desired=null;
        int next=-1;
        double due=now+.5*link.setup.rate;
        if(!groups.isEmpty() && groups.getFirst().time-now<=.55*link.setup.rate){
            double[] cost=null;Choice best=null;
            Vector3d[] exits=new Vector3d[groups.getFirst().choices.size()];
            for(int g=groups.size()-1;g>=0;g--){
                var list=groups.get(g).choices;
                double[] layer=new double[list.size()];
                for(int k=0;k<list.size();k++){
                    var a=list.get(k);
                    double min=0;
                    if(cost!=null){
                        min=Double.POSITIVE_INFINITY;
                        var following=groups.get(g+1).choices;
                        for(int j=0;j<cost.length;j++){
                            var ray=following.get(j).ray;
                            double path=cost[j]+a.ray.angle(ray);
                            if(path<min){
                                min=path;
                                if(g==0)exits[k]=ray;
                            }
                        }
                    }
                    layer[k]=min-.015*Math.min(2,a.box.w*a.box.h)+(g==0?a.ray.angle(view.aim):0);
                }
                cost=layer;
                if(g==0){
                    int pick=0;
                    for(int k=1;k<cost.length;k++)if(cost[k]<cost[pick])pick=k;
                    // Keep a chosen simultaneous LOOK stable as the view moves.
                    for(int k=0;k<list.size();k++)if(list.get(k).index==goal){pick=k;break;}
                    best=list.get(pick);
                    desired=exits[pick];
                }
            }
            next=best.index;lastAim=now;focusTrack=notes.get(next).trackId;
            due=times[next];
            var preferred=desired==null?best.ray:desired;
            desired=best.box.safePoint(view.eye,preferred).sub(view.eye);
            if(desired.lengthSquared()<1e-10)return new Vector3d(view.aim);
            desired.normalize();
        }else{
            if(now-lastAim<.35*link.setup.rate && goal>=0){
                velocity.zero();
                return new Vector3d(view.aim);
            }
            var track=score.track(focusTrack).poseAt(score.beatAt(now));
            desired=world(link.center,track.noteOffset(0,0,0,0),.5).sub(view.eye);
            if(desired.lengthSquared()<1e-9)return new Vector3d(view.aim);
            desired.normalize();
        }
        if(goal!=next){
            goal=next;depart=now;arrive=Math.max(now,due);
            from=new Vector3d(view.aim);
            tangent=new Vector3d(velocity).mul(Math.min(arrive-depart,.08));
        }
        double t=arrive<=depart?1:Math.clamp((now-depart)/(arrive-depart),0,1);
        var ray=new Vector3d(from).lerp(desired,t*t*(3-2*t)).fma(t*(1-t)*(1-t),tangent);
        if(ray.lengthSquared()<1e-9)return new Vector3d(view.aim);
        ray.normalize();
        if(dt>1e-5){
            // Limit simultaneous or overdue targets to a continuous turn, even after a frame drop.
            double limit=dt*12/link.setup.rate;
            double angle=view.aim.angle(ray);
            if(angle>limit){
                var axis=new Vector3d(view.aim).cross(ray);
                if(axis.lengthSquared()<1e-12)axis.set(0,1,0);
                axis.normalize();
                ray.set(view.aim).rotateAxis(limit,axis.x,axis.y,axis.z);
            }
            velocity.set(ray).sub(view.aim).div(dt);
            if(velocity.length()>5)velocity.normalize(5);
        }
        return ray;
    }
}
