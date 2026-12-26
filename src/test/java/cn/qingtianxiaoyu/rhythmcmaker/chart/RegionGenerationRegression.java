package cn.qingtianxiaoyu.rhythmcmaker.chart;

import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static cn.qingtianxiaoyu.rhythmcmaker.chart.NotePhrases.*;

public final class RegionGenerationRegression {
    private static final Bounds BOX=new Bounds(new Point(-4,65,-600),new Point(4,70,-3),12,48,0,"test");
    private static Settings area(Op op){
        Settings s=new Settings();s.op=op;s.a=new Point(-1,66,-15);s.b=new Point(1,68,-75);
        return s;
    }
    private static void check(boolean pass,String label){if(!pass)throw new AssertionError(label);}
    private static void blocked(Runnable action){
        try{action.run();throw new AssertionError("accepted illegal placement");}
        catch(IllegalArgumentException expected){}
    }
    private static void curves(){
        var s=area(Op.CURVE);s.interval=2.0/3;
        for(var curve:Curve.values()){
            s.curve=curve;
            var notes=RegionGenerator.generate(s,BOX,0);
            check(notes.size()==8 && Math.abs(notes.get(1).beat-1-2.0/3)<1e-9,curve.label);
        }
    }
    private static void phrases(){
        var s=area(Op.CONFIG);
        check(BUILTINS.size()==16,"library");
        for(var p:BUILTINS){
            s.phrase=JSON.fromJson(JSON.toJson(p),Phrase.class);
            s.alternate=true;s.interval=.5;
            var list=RegionGenerator.generate(s,BOX,323);
            check(list.size()==p.notes().size(),"placed once");
            for(int i=0;i<list.size();i++){
                var n=list.get(i);var t=p.notes().get(i);
                check(n.x==-t.x() && n.y==66+t.y() && n.beat==1+t.beat()*2 && n.type==t.type()
                        && n.rotationZ==t.rz() && (n.holdGroup<0 || n.holdGroup>=323),"mirror / retime");
            }
            var f=new Feedback();
            new RegionNotes().plan(chart(),BOX,s,f,0,false,Map.of());
            check(f.changed==p.notes().size(),"valid "+p.name());
        }
        s.interval=1;blocked(()->RegionGenerator.generate(s,BOX,0));
        var input=RegionGenerator.generate(area(Op.CURVE),BOX,0).subList(3,9);
        var first=input.getFirst();first.scaleY=.3;first.rotationX=140;first.animationDisabled=true;first.animationDelayBeats=.5;
        var p=capture(input,s,BOX);check(p.duration()==5 && p.notes().getFirst().beat()==.75,"preserve rests");
        first.scaleY=1;s.phrase=p;s.interval=p.interval();s.a=new Point(0,67,-135);s.b=new Point(0,67,-75);
        var placed=RegionGenerator.generate(s,BOX,0).getFirst();
        check(placed.beat==6.75 && placed.scaleY==.3 && placed.rotationX==140 && placed.animationDisabled
                && placed.animationDelayBeats==.5 && !placed.id.equals(first.id),"frozen attributes");
        s.phrase=new Phrase(1,"too wide",3,.25,List.of(new Tone(5,1,1,0,-1,first.holdRole,1,1,1,0,0,0,false,0)));
        s.skip=true;blocked(()->new RegionNotes().plan(chart(),BOX,s,new Feedback(),0,false,Map.of()));
        var json=JSON.toJson(new Phrase(1,"large",5,.25,Collections.nCopies(4096,p.notes().getFirst())));
        var parts=new ArrayList<String>();Parts.send(json,7900,parts::add);
        var reader=new Parts();String output=null;
        for(var part:parts)output=reader.read(7,part);
        check(parts.size()>10 && json.equals(output),"segmented transfer");
        blocked(()->reader.read(11,parts.getLast()));
    }
    private static void random(){
        var s=area(Op.RANDOM);s.range=0;s.seed=84356;s.multi=true;s.simultaneous=3;s.chance=80;
        s.excluded=new RegionRandom.Cell(0,67).bit();
        for(var noise:Noise.values()){
            s.noise=noise;s.type=1;
            var a=RegionGenerator.generate(s,BOX,0);var b=RegionGenerator.generate(s,BOX,0);
            check(a.size()==b.size() && a.size()%3==0,"chords");
            for(int i=0;i<a.size();i++){
                var n=a.get(i);
                check(n.type==1 && Math.abs(n.x)<=1 && n.y>=66 && n.y<=68 && !(n.x==0 && n.y==67)
                        && snapshot(n,0).equals(snapshot(b.get(i),0)),"mask, seed, type");
            }
        }
        s.type=2;blocked(()->RegionGenerator.generate(s,BOX,0));s.range=1;s.variableHold=true;s.hold=.5;s.maxHold=1;
        var notes=RegionGenerator.generate(s,BOX,20);Map<Double,Double> last=new HashMap<>();
        for(int i=0;i<notes.size();i+=2){
            var h=notes.get(i);var t=notes.get(i+1);
            check(h.y==65 && t.y==65 && h.beat>last.getOrDefault(h.x,0.) && h.holdGroup==t.holdGroup
                    && t.beat<=6 && t.beat-h.beat>=.5 && t.beat-h.beat<=1,"legal hold");
            last.put(h.x,t.beat);
        }
        s.excluded=-1;blocked(()->RegionGenerator.generate(s,BOX,0));
    }
    private static ChartManifest chart(){var c=new ChartManifest();c.divisionsPerBeat=12;c.bpm=120;return c;}
    private static void replacement(){
        var s=area(Op.CURVE);s.replace=true;
        var c=chart();var engine=new RegionNotes();
        var p=engine.plan(c,BOX,s,new Feedback(),0,false,Map.of());p.apply(c);engine.accepted(s,p,1);
        var manual=c.notes.getFirst();manual.rotationX=3;
        blocked(()->engine.plan(c,BOX,s,new Feedback(),2,false,Map.of()));
        check(c.notes.size()==20 && c.notes.contains(manual),"atomic collision");
        s.type=2;
        var f=new Feedback();engine.plan(c,BOX,s,f,2,true,Map.of());check(f.replaced==19,"protect changes across revisions");
        p=engine.plan(c,BOX,s,new Feedback(),2,false,Map.of());p.apply(c);engine.accepted(s,p,3);
        check(c.notes.size()==21 && c.notes.contains(manual),"protected manual");
        s.op=Op.UNDO;p=engine.plan(c,BOX,s,new Feedback(),3,false,Map.of());p.apply(c);engine.accepted(s,p,4);
        check(c.notes.size()==20,"atomic undo");
        s.op=Op.CURVE;f=new Feedback();engine.plan(c,BOX,s,f,4,true,Map.of());check(f.replaced==19,"batch history restored");
    }
    public static void main(String[] args){
        curves();phrases();random();replacement();
        System.out.println("RegionGenerationRegression OK");
    }
}
