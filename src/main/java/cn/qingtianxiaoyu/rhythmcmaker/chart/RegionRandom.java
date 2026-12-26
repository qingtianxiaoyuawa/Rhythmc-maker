package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static java.lang.Math.*;

public final class RegionRandom {
    private RegionRandom(){}
    public record Cell(int x,int y){
        public long bit(){return 1L<<((y-65)*9+x+4);}
        double distance(Cell b){return hypot(x-b.x,y-b.y);}
    }
    public static List<Cell> grid(Settings s,Bounds b){
        var cells=new ArrayList<Cell>();
        if(b==null || !b.valid(s.a) || !b.valid(s.b))return cells;
        for(int y=b.max().y();y>=65;y--){
            if((s.type==2)!=(y==65) || s.range%2==0 && (y<min(s.a.y(),s.b.y()) || y>max(s.a.y(),s.b.y())))continue;
            for(int x=b.min().x();x<=b.max().x();x++)
                if(s.range>=2 || x>=min(s.a.x(),s.b.x()) && x<=max(s.a.x(),s.b.x()))cells.add(new Cell(x,y));
        }
        return cells;
    }
    // One-dimensional gradient noise, with independent gradients for each XY column.
    private static double perlin(long seed,double t){
        int i=(int)floor(t);double x=t-i,w=x*x*x*(x*(x*6-15)+10);
        double a=new SplittableRandom(seed+i).nextDouble(-1,1);
        double b=new SplittableRandom(seed+i+1).nextDouble(-1,1);
        return .5+(1-w)*a*x+w*b*(x-1);
    }
    static List<Note> generate(Settings s,Bounds b,int firstGroup,Feedback f){
        double start=NotePhrases.start(s,b),end=NotePhrases.end(s,b);
        var grid=grid(s,b);grid.removeIf(c->(s.excluded&c.bit())!=0);
        require(!grid.isEmpty(),s.type==2?"请包含 HOLD 层并启用至少一个位置":"请启用至少一个 XY 位置");
        int count=max(1,(int)ceil((end-start)/s.interval-1e-9));
        require(count<=4096,"拍点过多，请增大音符间隔");
        boolean hold=s.type==2;
        if(hold && s.variableHold)require(s.maxHold>=s.hold,"最大拍长不能小于最小拍长");
        var rng=new SplittableRandom(s.seed);
        var out=new ArrayList<Note>();
        var last=new HashMap<Cell,Double>();
        var recent=new ArrayDeque<Cell>();
        for(int i=0;i<count;i++){
            double beat=start+s.interval*i;
            if(rng.nextInt(100)>=s.chance)continue;
            var free=new ArrayList<>(grid);
            if(hold)free.removeIf(c->last.getOrDefault(c,-1.0)>=beat-1e-8);
            int amount=s.multi?min(grid.size(),s.simultaneous):1;
            for(int j=0;j<amount;j++){
                if(free.isEmpty() || hold && beat+s.hold>end+1e-8){f.skipped+=amount-j;break;}
                Cell best=null;double high=-1;
                for(var cell:free){
                    double score=rng.nextDouble(),weight=s.strength*.01;
                    if(s.noise==Noise.PERLIN)score=score*(1-weight)+weight*perlin(s.seed^cell.bit(),i*.17+.37);
                    if(s.noise==Noise.BLUE && !recent.isEmpty()){
                        double distance=4;int age=0;
                        for(var prev:recent)distance=min(distance,cell.distance(prev)+age++*.45);
                        score=score*(1-weight)+weight*distance/4;
                    }
                    if(score>high){high=score;best=cell;}
                }
                free.remove(best);recent.addFirst(best);if(recent.size()>6)recent.removeLast();
                require(out.size()+(hold?2:1)<=4096,"单次最多生成 4096 个音符");
                var n=note(s.type,best,beat);out.add(n);
                if(hold){
                    double length=s.hold;
                    if(s.variableHold){
                        int steps=(int)floor((min(end-beat,s.maxHold)-s.hold)*b.divisions()+1e-7);
                        length+=rng.nextInt(steps+1)/(double)b.divisions();
                    }
                    var tail=note(2,best,min(end,beat+length));out.add(tail);
                    n.holdGroup=tail.holdGroup=firstGroup++;n.holdRole=HoldRole.HEAD;tail.holdRole=HoldRole.TAIL;
                    last.put(best,tail.beat);
                }
            }
        }
        require(!out.isEmpty(),hold?"没有可放置的完整 HOLD，请检查拍长和概率":"本组没有生成音符，请调整概率或换一组");
        return out;
    }
    private static Note note(int type,Cell c,double beat){
        Note n=new Note();n.id=UUID.randomUUID().toString();n.x=c.x;n.y=c.y;n.type=type;n.beat=beat;return n;
    }
}
