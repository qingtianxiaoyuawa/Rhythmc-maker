package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static java.lang.Math.*;
import java.util.*;

/** Musical intervals are half-open. The end of a HOLD is an endpoint, never a truncated pair. */
public final class RegionGenerator {
    private RegionGenerator() {}
    public record Interval(double start, double end) {}
    public static Interval interval(Settings s,Bounds box){
        boolean both=s.a!=null && s.b!=null;
        Point a=both?s.a:s.target, b=both?s.b:a;
        require(a!=null,"请指定起点");
        double start=s.start>=0?s.start:min(box.beat(a.z()),box.beat(b.z()));
        double end=s.end>=0?s.end:both && a.z()!=b.z()?max(box.beat(a.z()),box.beat(b.z())):start+s.length;
        return new Interval(start,end);
    }
    public static List<Note> generate(Settings s, Bounds box, int firstGroup) {
        s.check();
        boolean both=s.a!=null && s.b!=null;
        Point a=both?s.a:s.target, b=both?s.b:a;
        if(s.op==Op.CONFIG)return NotePhrases.place(s,box,firstGroup);
        if(s.op==Op.RANDOM)return RegionRandom.generate(s,box,firstGroup,new Feedback());
        var interval=interval(s,box);
        double start=interval.start(),end=interval.end();
        require(end>start,"结束拍点须晚于起始拍点");
        boolean curve=s.op==Op.CURVE || s.op==Op.REGENERATE && s.curveMode;
        Pattern p=s.pattern;
        double subdivision=curve?s.interval:4.0/s.division;
        double delta=subdivision;
        if(!curve) delta=switch(p) {
            case DOWN, UP -> 1;
            case TRIPLETS -> 1.0/3;
            case GAP -> subdivision*max(2,s.every);
            case HOLD,ALTERNATE,TWIN,HOLD_TAP,HOLD_LOOK,CROSS -> s.hold+delta;
            default -> delta;
        };
        if(!curve && p==Pattern.UP)start+=.5;
        int size=(int)ceil((end-start)/delta-1e-9);
        require(size>0 && size<=4096,"单次生成须为 1–4096 个拍点");
        boolean full=s.range>=2 || !both;
        double l=s.auto?(full?box.min().x():min(a.x(),b.x())):s.low;
        double r=s.auto?(full?box.max().x():max(a.x(),b.x())):s.high;
        if(curve && (both || s.curve.centered())){
            // The endpoints or the curve centre own X. Ignore a previous pattern's manual limits.
            l=both && s.range<2?min(a.x(),b.x()):box.min().x();
            r=both && s.range<2?max(a.x(),b.x()):box.max().x();
        }
        require(l<=r,"X 范围无效");
        double mid=(l+r)/2, top=box.max().y()-66;
        var out=new ArrayList<Note>();
        for(int i=0;i<size;i++){
            int j=s.reverse?size-1-i:i;
            double beat=start+i*delta, t=size==1?0:j/(double)(size-1);
            double x=both?mid:a.x(), y=s.y;
            boolean odd=(j/s.every%2)==1;
            int type=s.type;
            if(curve){
                double f=j*delta/s.period, w=f*2*PI, sn=sin(w), cs=cos(w), amp=s.amplitude;
                double u=ease(t,s.easingX), v=ease(t,s.easingY);
                double x0=both?a.x():l, x1=both?b.x():r;
                double y0=both?a.y()-66:s.y, y1=both?b.y()-66:s.y;
                x=x0+(x1-x0)*u; y=y0+(y1-y0)*v;
                switch(s.curve){
                    case LINE -> {}
                    case STAIRS -> y=y0+(y1-y0)*floor(v*4)/4;
                    case SINE -> y=s.centerY+amp*sn;
                    case COS -> y=s.centerY+amp*cs;
                    case TRI -> y=s.centerY+amp*(1-4*abs(f-floor(f)-.5));
                    case SAW -> y=s.centerY+amp*(2*(f-floor(f))-1);
                    case SQUARE -> y=s.centerY+amp*(cs>=0?1:-1);
                    case TAN -> y=s.centerY+amp*max(-1,min(1,tan(w/2)));
                    case BOUNCE -> y+=amp*abs(sin(w/2));
                    case PARABOLA -> y+=amp*4*v*(1-v);
                    case BEZIER -> { x=x0+(x1-x0)*u*u*(3-2*u); y+=3*amp*v*(1-v)*(1-2*v); }
                    case HEART -> {x=s.centerX+amp*sn*sn*sn;y=s.centerY+amp*(13*cs-5*cos(2*w)-2*cos(3*w)-cos(4*w))/17;}
                    default -> {
                        double d=amp*switch(s.curve){case ROSE->cos(3*w);case SPIRAL->t;default->1;};
                        x=s.centerX+d*cs;
                        y=s.centerY+d*(s.curve==Curve.EIGHT?.5*sin(2*w):s.curve==Curve.ELLIPSE?.5*sn:sn);
                    }
                }
            }else switch(p) {
                case DOUBLE, TRIPLE, CHORD, SPREAD -> {
                    if(p==Pattern.CHORD && odd || p==Pattern.SPREAD && !odd) x=mid;
                    else {
                        add(out,type,l,y,beat);
                        if(p==Pattern.TRIPLE)add(out,type,mid,y,beat);
                        x=r;
                    }
                }
                case LR, LC, CR, PAIRS, TL, TD, END_LOOK, PERIOD_DODGE, DIAGONAL, CENTER -> {
                    if(p==Pattern.PAIRS)odd=j/2%2==1;
                    x=odd?(p==Pattern.LC?mid:r):(p==Pattern.CR?mid:l);
                    if(p==Pattern.CENTER)x=odd?mid:j%4==0?l:r;
                    if(p==Pattern.DIAGONAL)y=odd?top:s.y;
                    if(p==Pattern.TL)type=odd?1:0;
                    if(p==Pattern.TD)type=odd?3:0;
                    if(p==Pattern.END_LOOK)type=j%4==3?1:0;
                    if(p==Pattern.PERIOD_DODGE)type=j%4==3?3:0;
                }
                case VERTICAL -> y=odd?top:s.y;
                case LEFT, RIGHT, RETURN -> {
                    int width=max(1,(int)round(r-l));
                    int k=j%(width+1);
                    if(p==Pattern.RETURN)k=width-abs(j%(2*width)-width);
                    x=p==Pattern.LEFT?r-(r-l)*k/width:l+(r-l)*k/width;
                }
                case HOLD, ALTERNATE, TWIN, HOLD_TAP, HOLD_LOOK, CROSS -> {
                    if(beat+s.hold>end+1e-8)continue;
                    double hx=p==Pattern.HOLD?mid:p==Pattern.ALTERNATE && odd?r:l;
                    pair(out,hx,beat,s.hold,firstGroup++);
                    if(p==Pattern.TWIN)pair(out,r,beat,s.hold,firstGroup++);
                    if(p==Pattern.CROSS && beat+1.5*s.hold<=end)pair(out,r,beat+s.hold*.5,s.hold,firstGroup++);
                    if(p==Pattern.HOLD_TAP || p==Pattern.HOLD_LOOK)
                        for(int k=1;k*subdivision<s.hold-1e-9;k++)
                            add(out,p==Pattern.HOLD_TAP?0:1,r,y,beat+k*subdivision);
                    continue;
                }
                case CUSTOM -> {
                    int row=j%(s.custom.length()/3);
                    for(int k=0;k<3;k++){
                        int code=s.custom.charAt(row*3+k)-'0';
                        if(code>0)add(out,code-1,k==0?l:k==1?mid:r,y,beat);
                    }
                    continue;
                }
                default -> {}
            }
            add(out,type,x,y,beat);
        }
        if(s.alternate)for(Note n:out)n.x=l+r-n.x;
        require(!out.isEmpty(),"当前范围不足以放置完整预设");
        return out;
    }
    private static double ease(double t,int mode){
        return switch(mode){case 1->t*t;case 2->1-(1-t)*(1-t);case 3->t*t*(3-2*t);default->t;};
    }
    private static Note add(List<Note> out,int type,double x,double y,double beat){
        require(out.size()<4096,"单次最多生成 4096 个音符");
        Note n=new Note();n.id=UUID.randomUUID().toString();n.type=type;n.beat=beat;
        n.x=rint(x*20)/20;n.y=type==2?65:66+rint(y*20)/20;
        out.add(n);return n;
    }
    private static void pair(List<Note> out,double x,double beat,double length,int group){
        Note a=add(out,2,x,0,beat), b=add(out,2,x,0,beat+length);
        a.holdGroup=b.holdGroup=group;a.holdRole=HoldRole.HEAD;b.holdRole=HoldRole.TAIL;
    }
}
