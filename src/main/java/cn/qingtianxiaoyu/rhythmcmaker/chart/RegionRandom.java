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
    /** One column per beat subdivision. Positive scores are ranked, flags distinguish actual hits. */
    public record NoiseMap(double start,List<Cell> rows,float[][] scores,byte[][] flags){}
    public static NoiseMap preview(Settings s,Bounds b){
        s.check();
        return compose(s,b,0,new Feedback(),null);
    }
    static List<Note> generate(Settings s,Bounds b,int firstGroup,Feedback f){
        var out=new ArrayList<Note>();
        compose(s,b,firstGroup,f,out);
        require(!out.isEmpty(),s.type==2?"没有可放置的完整 HOLD，请检查拍长和概率":"本组没有生成音符，请调整概率或换一组");
        return out;
    }
    private static NoiseMap compose(Settings s,Bounds b,int firstGroup,Feedback f,List<Note> out){
        double start=NotePhrases.start(s,b),end=NotePhrases.end(s,b);
        var grid=grid(s,b);grid.removeIf(c->(s.excluded&c.bit())!=0);
        require(!grid.isEmpty(),s.type==2?"请包含 HOLD 层并启用至少一个位置":"请启用至少一个 XY 位置");
        int count=max(1,(int)ceil((end-start)/s.interval-1e-9));
        require(count<=4096,"拍点过多，请增大音符间隔");
        boolean hold=s.type==2;
        if(hold && s.variableHold)require(s.maxHold>=s.hold,"最大拍长不能小于最小拍长");
        var rng=new SplittableRandom(s.seed);
        var chance=new SplittableRandom(s.seed^0x632be59bd9b4e019L);
        var chords=new SplittableRandom(s.seed^0x243f6a8885a308d3L);
        var lengths=new SplittableRandom(s.seed^0x13198a2e03707344L);
        if(out==null)count=min(count,48);
        var map=out==null?new NoiseMap(start,grid,new float[count][grid.size()],new byte[count][grid.size()]):null;
        var last=new HashMap<Cell,Double>();
        var recent=new ArrayDeque<Cell>();
        for(int i=0;i<count;i++){
            double beat=start+s.interval*i;
            if(s.multi && chance.nextInt(100)>=s.chance)continue;
            int amount=min(grid.size(),s.simultaneous==-1?chords.nextInt(s.minCount,s.maxCount+1):s.simultaneous);
            // Rank each XY once, independently of probability. Never refill a missed position.
            var ranking=new ArrayList<Integer>(grid.size());
            double[] scores=new double[grid.size()];
            for(int row=0;row<grid.size();row++){
                Cell cell=grid.get(row);
                double score=rng.nextDouble(),weight=s.strength*.01;
                if(s.noise==Noise.PERLIN)score=score*(1-weight)+weight*perlin(s.seed^cell.bit(),i*.17+.37);
                if(s.noise==Noise.BLUE && !recent.isEmpty()){
                    double distance=4;int age=0;
                    for(var prev:recent)distance=min(distance,cell.distance(prev)+age++*.45);
                    score=score*(1-weight)+weight*distance/4;
                }
                scores[row]=score;
                if(map!=null)map.scores[i][row]=(float)score;
                if(!hold || (beat+s.hold<=end+1e-8 && last.getOrDefault(cell,-1.0)<beat-1e-8))ranking.add(row);
            }
            ranking.sort((a,z)->Double.compare(scores[z],scores[a]));
            f.skipped+=max(0,amount-ranking.size());
            for(int j=0;j<min(amount,ranking.size());j++){
                int row=ranking.get(j);
                var best=grid.get(row);
                recent.addFirst(best);if(recent.size()>6)recent.removeLast();
                boolean hit=s.multi || chance.nextInt(100)<s.chance;
                if(map!=null)map.flags[i][row]=(byte)(hit?2:1);
                if(!hit)continue;
                if(out!=null)require(out.size()+(hold?2:1)<=4096,"单次最多生成 4096 个音符");
                var n=out==null?null:note(s.type,best,beat);
                if(out!=null)out.add(n);
                if(hold){
                    double length=s.hold;
                    if(s.variableHold){
                        int steps=(int)floor((min(end-beat,s.maxHold)-s.hold)*b.divisions()+1e-7);
                        length+=lengths.nextInt(steps+1)/(double)b.divisions();
                    }
                    double finish=min(end,beat+length);
                    if(out!=null){
                        var tail=note(2,best,finish);out.add(tail);
                        n.holdGroup=tail.holdGroup=firstGroup++;n.holdRole=HoldRole.HEAD;tail.holdRole=HoldRole.TAIL;
                    }
                    last.put(best,finish);
                }
            }
        }
        return map;
    }
    private static Note note(int type,Cell c,double beat){
        Note n=new Note();n.id=UUID.randomUUID().toString();n.x=c.x;n.y=c.y;n.type=type;n.beat=beat;return n;
    }
}
