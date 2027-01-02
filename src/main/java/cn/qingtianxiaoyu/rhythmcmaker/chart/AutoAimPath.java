package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest.Target;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest.View;
import org.joml.Vector3d;

import java.util.*;

/**
 * A local camera path through judgement centres. All times are song seconds.
 * A waypoint keeps its chord membership while approaching it. Only the ray from
 * the moving camera and the on-beat contact geometry need updating every frame.
 */
final class AutoAimPath {
    private static final double EPS=1e-8;
    private static final double LINK_SECONDS=1.05, APPROACH_SECONDS=.58;
    private final PlayTest game;
    private final double[] times;
    private final double rate;
    private final int[] nextAimed;
    // Adjacent segments share most of their lookahead. A fixed ring reuses
    // the camera-independent geometry only at the exact judgement time.
    private final Target[] upcoming = new Target[512];
    private final int[] upcomingIndices = new int[upcoming.length];
    private cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point origin;
    private Target targetAt(int index, double now) {
        double due = times[index];
        if (now > due + EPS) return game.contactTarget(index, now);
        int slot = index & (upcoming.length - 1);
        if (upcoming[slot] == null || upcomingIndices[slot] != index) {
            upcoming[slot] = game.target(game.notes.get(index), due);
            upcomingIndices[slot] = index;
        }
        return upcoming[slot];
    }
    private record Box(int index, Target target, boolean look) {}
    private record Shape(Vector3d center, Vector3d axis, double width, double height, boolean look) {}
    private static final int MAX_ALTERNATIVES=64;
    private record Shot(double time, int[] members, Vector3d point, int looks, int taps) {}
    private record Plan(Shot shot, Shot exit) {}
    private Plan plan;
    private Vector3d previousPoint, startRay, output, incoming=new Vector3d(), outgoing=new Vector3d();
    private double depart, arrive, last=Double.NaN;
    private int track, passed;
    private boolean idle,atCentre;
    private double frameStep;
    // Schedule the second contact of a separated chord between two frames,
    // reserving the same amount of time for the return to the next LOOK.
    double splitTime(int end,double due){
        int next=nextAimed[end];
        return due+(next==times.length?.066*rate:Math.clamp((times[next]-due)*.5,.012*rate,.066*rate));
    }
    boolean readyToClick(double now,double due) {
        // During a split TAP jump keep aiming through the centre. If the next rendered
        // frame could already fall outside CRIT, take the last available legal click.
        if(plan==null || now-due+frameStep>=.108 || plan.shot.time>due+EPS)return true;
        return atCentre;
    }

    AutoAimPath(PlayTest game, double[] times) {
        this.game=game;
        this.times=times;
        rate=game.link.setup.rate();
        // A long chain of HOLD/DODGE notes does not call for any camera
        // planning. Skip such runs in O(1); the separate track cursor still
        // processes every note in time order for the idle heading.
        nextAimed=new int[times.length+1];
        nextAimed[times.length]=times.length;
        for(int i=times.length-1;i>=0;i--)nextAimed[i]=game.notes.get(i).type<2 ? i : nextAimed[i+1];
    }

    private static Vector3d ray(Vector3d eye, Vector3d position, Vector3d fallback){
        var v=new Vector3d(position).sub(eye);
        return v.lengthSquared()>1e-12 && v.isFinite()?v.normalize():new Vector3d(fallback);
    }

    // Clip the seed's rectangle by the four planes from the eye through another
    // rectangle. This works across differently rotated or translated tracks too.
    private static List<Vector3d> clip(List<Vector3d> src, Vector3d eye, Vector3d n){
        var out=new ArrayList<Vector3d>(src.size()+1);
        var a=src.getLast();
        double da=n.dot(a)-n.dot(eye);
        for(var b:src){
            double db=n.dot(b)-n.dot(eye);
            if((da>=0)!=(db>=0))out.add(new Vector3d(a).lerp(b,da/(da-db)));
            if(db>=0)out.add(b);
            a=b;da=db;
        }
        return out;
    }
    private static List<Vector3d> intersect(List<Vector3d> src, Vector3d eye, Target b){
        var offset=new Vector3d(b.point()).sub(eye);
        double distance=offset.dot(b.axis());
        if(Math.abs(distance)<1e-8)return List.of();
        for(int i=0;i<4;i++){
            var axis=i<2?b.right():b.up();
            double side=(i&1)==0?1:-1;
            double half=i<2?b.w():b.h();
            var n=new Vector3d(b.axis()).mul((half+side*offset.dot(axis))*Math.signum(distance))
                    .fma(-side*Math.abs(distance),axis);
            src=clip(src,eye,n);
            if(src.size()<3)return List.of();
        }
        return src;
    }
    private static List<Vector3d> rectangle(Target b){
        var corners=new ArrayList<Vector3d>(4);
        for(int i=0;i<4;i++)corners.add(new Vector3d(b.point())
                .fma(i==0||i==3?-b.w():b.w(),b.right()).fma(i<2?-b.h():b.h(),b.up()));
        return corners;
    }
    private static Vector3d middle(List<Vector3d> polygon){
        if(polygon.size()==4){
            // Fast path for the common rectangle case. Perspective clipping between
            // two rotated planes can yield a trapezoid instead.
            var diagonal=new Vector3d(polygon.get(0)).add(polygon.get(2));
            if(diagonal.distanceSquared(new Vector3d(polygon.get(1)).add(polygon.get(3)))<1e-16)
                return diagonal.mul(.5);
        }
        var p=new Vector3d();
        double total=0;
        var a=polygon.getFirst();
        for(int i=2;i<polygon.size();i++){
            var b=polygon.get(i-1);var c=polygon.get(i);
            double area=new Vector3d(b).sub(a).cross(new Vector3d(c).sub(a)).length();
            p.fma(area,a).fma(area,b).fma(area,c);total+=area;
        }
        return total>1e-12?p.div(total*3):new Vector3d(a);
    }

    private record Option(Box box, Shape area, double cost) {}
    private static final Comparator<Option> RANK=Comparator.<Option>comparingInt(o->o.box.look?0:1)
            .thenComparingDouble(Option::cost).thenComparingInt(o->o.box.index);

    // The first 64 distinct input poses cover all 45 positions on an ordinary
    // track. Only large imported stacks need this extra check before projecting.
    private record PoseKey(int track,int type,double beat,double x,double y,Double depth,
                           double pitch,double yaw,double roll,double sx,double sy,double sz,
                           double delay,boolean disabled) {
        PoseKey(ChartManifest.Note n){
            this(n.trackId,n.type,n.beat,n.x,n.y,n.sourceZ,n.rotationX,n.rotationY,n.rotationZ,
                    n.scaleX,n.scaleY,n.scaleZ,n.animationDelayBeats,n.animationDisabled);
        }
    }

    private List<Box> chord(int start,int end,Vector3d eye,double now){
        var boxes=new ArrayList<Box>(Math.min(MAX_ALTERNATIVES,end-start));
        var retained=new HashSet<Shape>();
        var inputs=end-start>MAX_ALTERNATIVES?new HashSet<PoseKey>():null;
        PriorityQueue<Option> best=null;
        for(int i=nextAimed[start];i<end;i=nextAimed[i+1]){
            if(!available(i,now))continue;
            var n=game.notes.get(i);
            if(inputs!=null){
                var key=new PoseKey(n);
                if(inputs.size()<MAX_ALTERNATIVES?!inputs.add(key):inputs.contains(key))continue;
            }
            var t=targetAt(i,now);
            var key=new Shape(t.point(),t.axis(),t.w(),t.h(),n.type==1);
            if(!retained.add(key))continue;
            var box=new Box(i,t,n.type==1);
            if(best==null && boxes.size()<MAX_ALTERNATIVES){
                boxes.add(box);
                continue;
            }
            // Stream the nearest distinct candidates. An evicted shape can
            // never rank higher if it occurs again later in this same chord.
            if(best==null){
                best=new PriorityQueue<>(MAX_ALTERNATIVES+1,RANK.reversed());
                for(var b:boxes){
                    var v=b.target;
                    best.add(new Option(b,new Shape(v.point(),v.axis(),v.w(),v.h(),b.look),-ray(eye,v.point(),output).dot(output)));
                }
                boxes.clear();
            }
            best.add(new Option(box,key,-ray(eye,t.point(),output).dot(output)));
            retained.remove(best.remove().area);
        }
        if(best!=null)best.stream().sorted(RANK).forEach(o->boxes.add(o.box));
        return boxes;
    }

    private static boolean adjacent(Target a, Target b, Vector3d eye) {
        if (a.axis().equals(b.axis())) {
            var d = new Vector3d(a.point()).sub(b.point());
            if (Math.abs(d.dot(a.axis())) < EPS) {
                return Math.abs(d.dot(a.right())) <= a.w() + b.w()
                        && Math.abs(d.dot(a.up())) <= a.h() + b.h();
            }
        }
        var common = intersect(rectangle(a), eye, b);
        if (common.isEmpty()) return false;
        var v = new View(eye, eye, new Vector3d(middle(common)).sub(eye));
        return a.contains(v) && b.contains(v);
    }

    // A LOOK chord only needs one valid ray. A chain of three or more adjacent
    // targets can have a perfectly legal visual centre and no common intersection.
    private static Vector3d lookCenter(List<Target> targets, Vector3d eye) {
        if (targets.size() == 1) return targets.getFirst().aimPoint(eye);
        var visual = new Vector3d();
        for (var t : targets) visual.add(t.visual());
        visual.div(targets.size());
        var center = new View(eye, eye, new Vector3d(visual).sub(eye));
        for (var t : targets) if (t.contains(center)) return visual;

        // Holes and concave arrangements must never send the camera into a gap.
        // Prefer a real centre to the limiting edge of the nearest judgement box.
        Vector3d best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var target : targets) {
            var legal = target.aimPoint(eye);
            double d = legal.distanceSquared(visual);
            if (d < distance) { best = legal; distance = d; }
        }
        return best;
    }

    private List<Shot> lookGroups(List<Box> boxes, Vector3d eye, double time) {
        var result = new ArrayList<Shot>();
        boolean[] seen = new boolean[boxes.size()];
        var indices = new int[boxes.size()];
        boolean grouped = false;
        for (int i=0; i<boxes.size(); i++) {
            if (seen[i] || !boxes.get(i).look) continue;
            indices[0] = i;
            seen[i] = true;
            int count = 1;
            for (int head=0; head<count; head++) {
                var a = boxes.get(indices[head]).target;
                for (int j=i+1; j<boxes.size(); j++) {
                    var b = boxes.get(j);
                    if (!seen[j] && b.look && adjacent(a, b.target, eye)) {
                        indices[count++] = j;
                        seen[j] = true;
                    }
                }
            }
            if (count == 1 && grouped) continue;
            if (count > 1 && !grouped) { result.clear(); grouped = true; }
            var members = new int[count];
            var targets = new ArrayList<Target>(count);
            for (int k=0; k<count; k++) {
                var box = boxes.get(indices[k]);
                members[k] = box.index;
                targets.add(box.target);
            }
            result.add(new Shot(time, members, lookCenter(targets, eye), count, 0));
        }
        return result;
    }

    private List<Shot> choices(List<Box> boxes,Vector3d eye,double time){
        if(boxes.size()==1){
            var b=boxes.getFirst();
            return List.of(new Shot(time,new int[]{b.index},b.target.aimPoint(eye),b.look?1:0,b.look?0:1));
        }
        var result=new ArrayList<Shot>();
        boolean look=boxes.stream().anyMatch(Box::look);
        if (look && boxes.stream().allMatch(Box::look)) return lookGroups(boxes, eye, time);
        int bestTaps=0;
        for(var seed:boxes){
            // All LOOKs of a beat are judged together. A separated TAP can still
            // be clicked on the next frame, whereas a missed LOOK cannot wait.
            if(look&&!seed.look)continue;
            var sorted=new ArrayList<>(boxes);
            sorted.remove(seed);
            sorted.sort(Comparator.comparingDouble(b->b.target.point().distanceSquared(seed.target.point())));
            var area=rectangle(seed.target);
            var group=new ArrayList<Integer>();
            group.add(seed.index);
            int looks=seed.look?1:0;
            for(var other:sorted){
                if(seed.target.axis().equals(other.target.axis())){
                    var d=new Vector3d(other.target.point()).sub(seed.target.point());
                    if(Math.abs(d.dot(seed.target.axis()))<EPS && (
                            Math.abs(d.dot(seed.target.right()))>seed.target.w()+other.target.w()
                                    || Math.abs(d.dot(seed.target.up()))>seed.target.h()+other.target.h()))continue;
                }
                var common=intersect(area,eye,other.target);
                if(common.isEmpty())continue;
                var candidate=middle(common);
                var direction=ray(eye,candidate,new Vector3d(0,0,-1));
                if(!other.target.contains(new View(eye,eye,direction)))continue;
                area=common;
                group.add(other.index);
                if(other.look)looks++;
            }
            var center=group.size()==1?seed.target.aimPoint(eye):middle(area);
            int taps=group.size()-looks;
            if(taps<bestTaps)continue;
            if(taps>bestTaps){result.clear();bestTaps=taps;}
            if(result.stream().noneMatch(s->s.point.distanceSquared(center)<1e-12))
                result.add(new Shot(time,group.stream().mapToInt(Integer::intValue).toArray(),center,looks,taps));
        }
        // If a chord has been split, prefer adjacent pairs/groups over isolated
        // alternatives. Never average across the gap between disjoint hit boxes.
        if (look && bestTaps == 0) return lookGroups(boxes, eye, time);
        if(look&&result.stream().anyMatch(s->s.looks>=2))result.removeIf(s->s.looks<2);
        return result;
    }

    private boolean available(int i,double now){
        var n=game.notes.get(i);
        return n.type<=1 && times[i]>=now-PlayTest.WINDOW && !game.link.judged.contains(n.id);
    }
    private int next(int first,double now){
        int pending=-1;
        for(int i=nextAimed[first];i<times.length && times[i]<=now+LINK_SECONDS*rate;i=nextAimed[i+1]){
            if(!available(i,now))continue;
            if(game.notes.get(i).type==1 && times[i]<=now+EPS)return i;
            if(pending<0)pending=i;
            if(times[i]>now+EPS)break;
        }
        return pending;
    }
    private Plan plan(int first,View view,double now){
        var steps=new ArrayList<List<Shot>>();
        // Replan only at segment boundaries. A bounded lookahead compares
        // alternative chord routes without scanning the rest of the chart.
        int i=first;
        while(i>0 && Math.abs(game.notes.get(first).beat-game.notes.get(i-1).beat)<1e-6)i--;
        for(;i<times.length && times[i]<=now+2.4*rate && steps.size()<16;){
            int start=i;
            do{i++;}while(i<times.length && Math.abs(game.notes.get(start).beat-game.notes.get(i).beat)<1e-6);
            int only=nextAimed[start];
            while(only<i && !available(only,now))only=nextAimed[only+1];
            if(only<i && nextAimed[only+1]>=i){
                boolean look=game.notes.get(only).type==1;
                steps.add(List.of(new Shot(times[only],new int[]{only},targetAt(only,now).aimPoint(view.eye()),look?1:0,look?0:1)));
            }else if(only<i){
                var boxes=chord(start,i,view.eye(),now);
                if(!boxes.isEmpty())steps.add(choices(boxes,view.eye(),times[start]));
            }
            // A forced waypoint separates the route into independent shortest paths.
            // Anything beyond it adds the same cost to every preceding alternative.
            if(steps.size()>=2 && steps.getLast().size()==1)break;
            // Include the full next chord, even if it starts with a body note.
            if(i<times.length && nextAimed[i]>i){
                int at=nextAimed[i];
                if(at<times.length)while(at>i && Math.abs(game.notes.get(at-1).beat-game.notes.get(nextAimed[i]).beat)<1e-6)at--;
                i=at;
            }
        }
        if(steps.getFirst().size()==1 && (steps.size()==1 || steps.get(1).size()==1))
            return new Plan(steps.getFirst().getFirst(),steps.size()==1?null:steps.get(1).getFirst());
        double[] cost=null;
        Vector3d[] rays=null;
        int best=0,exit=0;
        for(int t=steps.size()-1;t>=0;t--){
            var layer=steps.get(t);
            var nextCost=new double[layer.size()];
            var directions=new Vector3d[layer.size()];
            for(int j=0;j<layer.size();j++){
                var s=layer.get(j);
                var dir=ray(view.eye(),s.point,view.aim());
                directions[j]=dir;
                double rest=0;
                int chosen=0;
                if(cost!=null){
                    rest=Double.POSITIVE_INFINITY;
                    for(int k=0;k<cost.length;k++){
                        double distance=dir.angle(rays[k])+cost[k];
                        if(distance<rest){rest=distance;chosen=k;}
                    }
                }
                nextCost[j]=rest+(t==0?dir.angle(output):0);
                if(t==0&&(j==0||nextCost[j]<nextCost[best])){
                    best=j;exit=chosen;
                }
            }
            rays=directions;cost=nextCost;
        }
        return new Plan(steps.getFirst().get(best),steps.size()>1?steps.get(1).get(exit):null);
    }

    private Vector3d forward(double now){
        var pose=game.score.track(track).poseAt(game.score.beatAt(Math.max(0,now)));
        // Use yaw only: pitch and roll on the last track must not tilt idle view.
        double yaw=Math.toRadians(pose.rotationY());
        return new Vector3d(Math.sin(yaw),0,-Math.cos(yaw));
    }
    private static Vector3d blend(Vector3d a,Vector3d b,double t) {
        if(a.dot(b)>-.8)return new Vector3d(a).lerp(b,t);
        var axis=new Vector3d(a).cross(b);
        if(axis.lengthSquared()<1e-12)axis.set(0,1,0).fma(-a.y,a);
        if(axis.lengthSquared()<1e-12)axis.set(1,0,0);
        axis.normalize();
        return new Vector3d(a).rotateAxis(t*a.angle(b),axis.x,axis.y,axis.z);
    }
    private static Vector3d tangent(Vector3d a,Vector3d b,Vector3d c,double before,double after){
        var u=new Vector3d(b).sub(a);
        var v=new Vector3d(c).sub(b);
        double lu=u.length(),lv=v.length();
        if(before<=EPS||after<=EPS||lu<EPS||lv<EPS)return new Vector3d();
        u.div(lu);v.div(lv);
        double cos=u.dot(v);
        if(cos<-.75)return new Vector3d();
        // The harmonic speed cannot overshoot a short segment after a long one.
        double speed=2/(before/lu+after/lv);
        var t=u.add(v).mul(.5*speed*Math.clamp(1+cos,0,1));
        return t.fma(-t.dot(b),b);
    }
    private Vector3d contact(Shot shot,View view,double now){
        if(now<shot.time-EPS)return shot.point;
        var first=targetAt(shot.members[0],now);
        if(shot.members.length==1)return first.aimPoint(view.eye());
        if (shot.taps == 0) {
            var targets = new ArrayList<Target>(shot.members.length);
            targets.add(first);
            for (int k=1; k<shot.members.length; k++) targets.add(targetAt(shot.members[k], now));
            return lookCenter(targets, view.eye());
        }
        var area=rectangle(first);
        for(int k=1;k<shot.members.length;k++){
            var next=intersect(area,view.eye(),targetAt(shot.members[k],now));
            if(next.isEmpty())return first.point();
            area=next;
        }
        return middle(area);
    }

    Vector3d steer(View view,double now,int first){
        if(!Objects.equals(origin,game.link.center)){
            origin=game.link.center;
            Arrays.fill(upcoming,null);
            plan=null;
        }
        if(output==null || now<last-1e-5){
            output=new Vector3d(view.aim()).normalize();
            last=now;passed=track=0;plan=null;idle=false;
            previousPoint=null;incoming.zero();outgoing.zero();
        }
        double elapsed=Math.max(0,now-last);
        last=now;
        frameStep=elapsed;
        atCentre=false;
        while(passed<times.length && times[passed]<=now+EPS)track=game.notes.get(passed++).trackId;
        int next=next(first,now);
        boolean use=next>=0 && (times[next]-now<=APPROACH_SECONDS*rate
                || plan!=null && times[next]-plan.shot.time<=LINK_SECONDS*rate);
        if(!use){
            if(!idle){
                startRay=new Vector3d(output);
                depart=now;idle=true;plan=null;previousPoint=null;
                incoming.zero();outgoing.zero();
            }
            double t=Math.clamp((now-depart)/(.36*rate),0,1);
            return follow(blend(startRay,forward(now),t*t*(3-2*t)),elapsed);
        }
        boolean change=plan==null || Math.abs(times[next]-plan.shot.time)>1e-7
                || !available(plan.shot.members[0],now);
        if(change){
            var prior=plan;
            plan=plan(next,view,now);
            idle=false;
            boolean continuous=prior!=null && plan.shot.time>prior.shot.time+EPS
                    && Math.abs(arrive-now)<.1*rate;
            // At low FPS the last contact was sampled after its nominal beat.
            // Start from that rendered frame instead of replaying the overrun.
            depart=continuous?Math.min(now,Math.max(arrive,now-elapsed)):now;
            arrive=plan.shot.time;
            previousPoint=continuous?prior.shot.point:null;
            startRay=new Vector3d(output);
            if(continuous)incoming.set(outgoing);else incoming.zero();
            if(arrive<=depart && prior!=null && prior.shot.time==plan.shot.time){
                // A split chord starts as soon as the previous click lands. Reserve
                // the return trip to the next LOOK, including the current frame.
                depart=now-Math.min(elapsed,.066*rate);
                double budget=plan.exit==null?.066*rate:Math.clamp((plan.exit.time-depart)*.5,.012*rate,.066*rate);
                arrive=depart+Math.min(budget,Math.max(.012,plan.shot.time+.098-depart));
            }
        }
        var end=ray(view.eye(),contact(plan.shot,view,now),output);
        var start=previousPoint==null?startRay:ray(view.eye(),previousPoint,startRay);
        double duration=arrive-depart;
        double t=duration<=EPS?1:Math.clamp((now-depart)/duration,0,1);
        var exit=plan.exit;
        if(exit!=null && exit.time>arrive+EPS && exit.time-arrive<=LINK_SECONDS*rate)
            outgoing.set(tangent(start,end,ray(view.eye(),exit.point,end),duration,exit.time-arrive));
        else outgoing.zero();
        // Hermite passes through the centres with shared derivatives. Very short
        // jumps retain a linear component to avoid the stop-and-sprint effect.
        // Preserve a shared tangent through dense runs without easing every short reversal to a stop.
        double cubic=Math.clamp((duration/rate-.055)/.12,0,1);
        if(previousPoint!=null && duration>EPS && duration<.175*rate){
            double continuity=Math.min(1,Math.min(incoming.length(),outgoing.length())*duration/
                    Math.max(1e-6,start.distance(end)));
            cubic=Math.max(cubic,.22+.58*continuity);
        }
        if(incoming.dot(outgoing)>EPS && duration>.1*rate) cubic=1;
        double eased=t+cubic*t*(1-t)*(2*t-1);
        var aim=blend(start,end,eased)
                .fma(cubic*duration*t*(1-t)*(1-t),incoming)
                .fma(-cubic*duration*t*t*(1-t),outgoing);
        // A close judge plane produces larger visual angles on the same beat grid.
        // Allow a short, connected jump its measured angular speed. Keep idle
        // turns, teleportation and the initial approach under the usual limit.
        double turn=18;
        if(duration>EPS && duration<.12*rate && (previousPoint!=null || plan.shot.time<=now+EPS)){
            double arc=start.angle(end);
            if(arc<1.8)turn=Math.clamp(1.20*arc*rate/duration,18,76);
        }
        var direction=follow(aim,elapsed,turn);
        atCentre=t>=1-EPS && direction.dot(end)>.99996;
        return direction;
    }
    private Vector3d follow(Vector3d ray,double dt){return follow(ray,dt,18);}
    private Vector3d follow(Vector3d ray,double dt,double turn){
        if(!ray.isFinite()||ray.lengthSquared()<1e-12)return new Vector3d(output);
        ray.normalize();
        double maxTurn=Math.min(1.44,turn*dt/rate);
        if(output.dot(ray)<Math.cos(maxTurn)){
            double angle=output.angle(ray);
            var axis=new Vector3d(output).cross(ray);
            if(axis.lengthSquared()<1e-12){
                if(output.dot(ray)>0)ray.set(output);
                else ray.set(blend(output,ray,maxTurn/angle));
            }else{
                axis.normalize();
                ray.set(output).rotateAxis(maxTurn,axis.x,axis.y,axis.z);
            }
        }
        output.set(ray);
        return ray;
    }
}
