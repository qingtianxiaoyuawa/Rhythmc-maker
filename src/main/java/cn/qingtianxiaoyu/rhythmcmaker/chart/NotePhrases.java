package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static java.lang.Math.*;

/** A phrase owns its full time window, including leading and trailing rests. */
public final class NotePhrases {
    private NotePhrases(){}
    static Tone snapshot(Note n,double start){
        return new Tone(n.x,n.y-66,n.beat-start,n.type,n.holdGroup,n.holdRole,
                n.scaleX,n.scaleY,n.scaleZ,n.rotationX,n.rotationY,n.rotationZ,n.animationDisabled,n.animationDelayBeats);
    }
    public static Phrase validate(Phrase p){
        require(p!=null && p.version()==1 && p.name()!=null && !p.name().isBlank() && p.name().length()<=64,"音符配置格式或名称无效");
        require(p.duration()>=0 && p.duration()<=1000000 && p.interval()>=1.0/4096 && p.interval()<=100000,"配置拍长或间隔无效");
        var groups=new HashMap<Integer,List<Tone>>();
        for(var t:p.notes()){
            require(t.beat()>=-1e-8 && t.beat()<=p.duration()+1e-8 && abs(t.x())<=1000 && t.type()>=0 && t.type()<=3
                    && (t.type()==2?t.y()==-1:t.y()>=0 && t.y()<1000),"请框选完整音符及 HOLD 首尾");
            require(t.sx()>=.1 && t.sx()<=3 && t.sy()>=.1 && t.sy()<=3 && t.sz()>=.1 && t.sz()<=3
                    && abs(t.rx())<=180 && abs(t.ry())<=180 && abs(t.rz())<=180 && t.delay()>=0 && t.delay()<=1000000,"配置属性无效");
            require(t.role()!=null && (t.group()==-1?t.role()==HoldRole.SINGLE:t.group()>=0 && t.type()==2 && t.role()!=HoldRole.SINGLE),"HOLD 分组无效");
            if(t.group()>=0)groups.computeIfAbsent(t.group(),k->new ArrayList<>()).add(t);
        }
        for(var group:groups.values()){
            group.sort(Comparator.comparingDouble(Tone::beat));
            require(group.getFirst().role()==HoldRole.HEAD && group.getLast().role()==HoldRole.TAIL
                    && group.getFirst().beat()<group.getLast().beat()
                    && group.subList(1,group.size()-1).stream().allMatch(t->t.role()==HoldRole.MEMBER),"HOLD 首尾不完整");
        }
        return p;
    }
    static double start(Settings s,Bounds box){
        require(box.valid(s.a) && box.valid(s.b),"请在可编辑范围内设置 A、B 点");
        return min(box.beat(s.a.z()),box.beat(s.b.z()));
    }
    static double end(Settings s,Bounds box){return max(box.beat(s.a.z()),box.beat(s.b.z()));}
    static Phrase capture(List<Note> notes,Settings s,Bounds box){
        double first=start(s,box);
        require(!notes.isEmpty(),"选区内没有匹配的音符");
        var tones=notes.stream().map(n->snapshot(n,first)).sorted(Comparator.comparingDouble(Tone::beat)).toList();
        double gap=Double.POSITIVE_INFINITY;
        for(int i=1;i<tones.size();i++){
            double d=tones.get(i).beat()-tones.get(i-1).beat();
            if(d>1e-8)gap=min(gap,d);
        }
        return validate(new Phrase(1,"自定义",end(s,box)-first,Double.isFinite(gap)?gap:1.0/box.divisions(),tones));
    }
    public static boolean fits(Phrase p,Bounds box,boolean mirror){
        return box!=null && p.notes().stream().allMatch(t->box.inside(mirror?-t.x():t.x(),66+t.y(),-3));
    }
    static List<Note> place(Settings s,Bounds box,int firstGroup){
        var p=validate(s.phrase);
        boolean point=s.b==null;
        if(point)require(box.valid(s.a),"请在轨道内点击设置起点");
        double first=point?box.beat(s.a.z()):start(s,box),ratio=s.interval/p.interval(),duration=p.duration()*ratio;
        if(!point && !s.skip)
            require(first+duration<=end(s,box)+1e-8,String.format(Locale.ROOT,"需 %.3f Beat，选区仅 %.3f Beat，无法整段放置",duration,end(s,box)-first));
        var groups=new HashMap<Integer,Integer>();
        var out=new ArrayList<Note>();
        for(var t:p.notes()){
            Note n=new Note();n.id=UUID.randomUUID().toString();n.x=s.alternate?-t.x():t.x();n.y=66+t.y();
            n.beat=first+max(0,t.beat())*ratio;n.type=t.type();
            if(t.group()>=0)n.holdGroup=groups.computeIfAbsent(t.group(),k->firstGroup+groups.size());
            n.holdRole=t.role();n.scaleX=t.sx();n.scaleY=t.sy();n.scaleZ=t.sz();
            n.rotationX=t.rx();n.rotationY=t.ry();n.rotationZ=t.rz();
            n.animationDisabled=t.disabled();n.animationDelayBeats=t.delay();
            out.add(n);
        }
        return out;
    }

    public static final List<Phrase> BUILTINS=List.of("立体阶梯","高低交错","环形巡回","中心扩散","交叉交替","折返穿梭","对角跳跃","回旋上升",
            "双押展开","双押收束","对角双押","三押轮换","HOLD 穿插","双 HOLD 交接","注视交错","闪避节奏")
            .stream().map(NotePhrases::build).toList();
    public static final List<Phrase> PRESETS=java.util.stream.Stream.concat(
            BUILTINS.stream(),java.util.stream.Stream.of(build("大B圈"))).toList();
    private static Phrase build(String name){
        var notes=new ArrayList<Tone>();
        for(int i=0;i<8;i++){
            int side=i%2==0?-1:1,k=i%4;
            double a=i*PI/4,x=side,y=0;int type=0;
            switch(name){
                case "立体阶梯" -> {x=i%3-1;y=(i/2)%3;}
                case "高低交错" -> y=1+side;
                case "大B圈","环形巡回" -> {
                    x=round(cos(a));y=1+round(sin(a));
                    if(name.equals("大B圈"))type=1;
                }
                case "中心扩散" -> {x=k==0?0:side*k*.5;y=k%3;}
                case "交叉交替" -> {x=side*(k<2?1:-1);y=k%3;}
                case "折返穿梭" -> {x=1-abs(2-k);y=i/4;}
                case "对角跳跃" -> {x=side*2;y=side+1;}
                case "回旋上升" -> {x=round(cos(a)*2);y=i/2;}
                case "双押展开","双押收束","对角双押","三押轮换" -> {
                    x=switch(name){case "双押展开" -> .5+k*.5;case "双押收束" -> 2-k*.5;default -> 1;};
                    y=name.equals("对角双押")?1+side:k%3;
                    notes.add(tone(-x,2-y,i,0,-1,HoldRole.SINGLE));
                    if(name.equals("三押轮换"))notes.add(tone(0,(k+1)%3,i,0,-1,HoldRole.SINGLE));
                }
                case "HOLD 穿插","双 HOLD 交接" -> {
                    x=i<4?-1:1;
                    if(k==0){
                        notes.add(tone(x,-1,i,2,i,HoldRole.HEAD));notes.add(tone(x,-1,i+3,2,i,HoldRole.TAIL));
                    }
                    if(name.equals("双 HOLD 交接") || k==0)continue;
                    x=-x;y=k%3;
                }
                case "注视交错" -> {type=i%2;y=k%3;}
                case "闪避节奏" -> {type=k==3?3:0;y=k%2;}
            }
            notes.add(tone(x,y,i,type,-1,HoldRole.SINGLE));
        }
        return validate(new Phrase(1,name,2,.25,notes));
    }
    private static Tone tone(double x,double y,int i,int type,int group,HoldRole role){
        return new Tone(x,y,i*.25,type,group,role,1,1,1,0,0,type==1?15:0,false,0);
    }
}
