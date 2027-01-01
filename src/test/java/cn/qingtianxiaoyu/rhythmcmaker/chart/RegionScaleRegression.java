package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole;
import java.lang.management.ManagementFactory;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;

/** Sparse selections on a large chart, HOLD intervals and atomic over-budget rejection. */
public final class RegionScaleRegression {
    private static final Bounds BOX = new Bounds(new Point(-4,65,-800003),new Point(4,70,-3),8,100000,0,"track");
    private static void check(boolean accepted, String reason) {
        if (!accepted) throw new AssertionError(reason);
    }
    private static ChartManifest.Note note(ChartManifest c, double beat, int group, HoldRole role) {
        var n = new ChartManifest.Note();
        n.id = "n"+c.notes.size(); n.type = group == -2 ? 1 : 2; n.holdGroup = Math.max(-1, group);
        n.holdRole = role; n.y = n.type == 2 ? 65 : 67; n.beat = beat; n.z = -3-8*beat; n.time = beat/2;
        c.notes.add(n);
        return n;
    }
    private static ChartManifest chart() {
        var c = new ChartManifest(); c.bpm = 120; c.divisionsPerBeat = 8; return c;
    }
    private static Settings area(Op op, int start, int end) {
        var s = new Settings(); s.op = op; s.range = 3;
        s.a = new Point(0,65,-3-start*8); s.b = new Point(0,68,-3-end*8); return s;
    }
    private static void sparse() {
        var c = chart();
        for (int i=0; i<100000; i++) note(c,i/8d,-2,HoldRole.SINGLE);
        var s = area(Op.SELECT,6248,6252);
        for (int i=0; i<6; i++) check(RegionNotes.countSelected(c,BOX,s)==33,"warmup");
        var bean = ManagementFactory.getThreadMXBean();
        var memory = bean instanceof com.sun.management.ThreadMXBean m && m.isThreadAllocatedMemoryEnabled() ? m : null;
        long bytes = memory==null ? 0 : memory.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        int total=0;
        for (int i=0; i<400; i++) {
            s.a = new Point(0,65,-3-(6248+i%4)*8);
            total += RegionNotes.countSelected(c,BOX,s);
        }
        long duration=System.nanoTime()-start;
        if (memory!=null) {
            bytes = memory.getCurrentThreadAllocatedBytes()-bytes;
            check(bytes<4_000_000,"per-note allocation on a sparse selection: "+bytes);
        }
        check(total==8400,"changing selection");
        System.out.printf(Locale.ROOT,"400 selections × 100000 notes: %.1f ms, heap allocated %d bytes%n",duration/1e6,bytes);
        s = area(Op.ATTR,6248,6252); s.attributes=64; s.disable=true;
        var edits=new RegionNotes();
        var f=new Feedback();
        var p=edits.plan(c,BOX,s,f,0,false,Map.of());
        check(f.selected==33 && f.disabled==0 && f.changed==33,"attribute count");
        p.apply(c); edits.accepted(s,p,1);
        check(c.notes.stream().filter(n->n.animationDisabled).count()==33,"attribute isolation");
        s.op=Op.DUPLICATE; s.dx=1;
        p=edits.plan(c,BOX,s,new Feedback(),1,false,Map.of());
        p.apply(c); edits.accepted(s,p,2);
        check(c.notes.size()==100033 && c.notes.getLast().x==1,"copy");
        f=new Feedback(); s.op=Op.SELECT; edits.plan(c,BOX,s,f,2,true,Map.of());
        check(f.selected==66 && f.disabled==66,"selection after copy");
        s.op=Op.DELETE; p=edits.plan(c,BOX,s,new Feedback(),2,false,Map.of());
        p.apply(c); edits.accepted(s,p,3);
        check(c.notes.size()==99967 && RegionNotes.countSelected(c,BOX,s)==0,"delete");
        s.op=Op.UNDO;
        for(int i=0;i<3;i++){
            p=edits.plan(c,BOX,s,new Feedback(),3+i,false,Map.of());
            p.apply(c); edits.accepted(s,p,4+i);
        }
        check(c.notes.size()==100000 && c.notes.stream().noneMatch(n->n.animationDisabled),"undo");
        check(c.notes.stream().map(n->n.id).distinct().count()==100000,"unique ids");
    }
    private static void intervals() {
        var c=chart();
        note(c,0,4,HoldRole.HEAD);
        note(c,10,4,HoldRole.TAIL);
        var s=area(Op.SELECT,0,2);
        HoldGroupModel.getInstance().reconcile(c);
        check(c.notes.size()==81 && RegionNotes.countSelected(c,BOX,s)==0,"partial hold");
        s.expand=true;
        check(RegionNotes.countSelected(c,BOX,s)==2,"fill blocks were counted");
        var e=new RegionNotes();
        s.op=Op.DELETE;
        var p=e.plan(c,BOX,s,new Feedback(),0,false,Map.of());
        check(p.before().size()==81,"orphan fills");
        var source=chart();
        // A short pre-existing interval entirely inside a longer one must not mask the longer span.
        note(source,0,4,HoldRole.HEAD); note(source,10,4,HoldRole.TAIL);
        note(source,1,5,HoldRole.HEAD); note(source,2,5,HoldRole.TAIL);
        note(source,3,-1,HoldRole.SINGLE);
        s=area(Op.CURVE,5,6); s.type=2; s.interval=.25;
        var f=new Feedback();
        check(e.plan(source,BOX,s,f,0,true,Map.of())==null && f.clash==4,"nested HOLD interval");
        s=area(Op.CURVE,11,12); s.type=2; s.interval=.25;
        check(e.plan(source,BOX,s,new Feedback(),0,false,Map.of()).after().size()==4,"outside HOLD");
    }
    private static void oversized() {
        var c=chart(); var s=area(Op.GENERATE,0,60000);
        s.pattern=Pattern.HOLD; s.hold=32;
        try {
            new RegionNotes().plan(c,BOX,s,new Feedback(),0,false,Map.of());
            throw new AssertionError("over-budget HOLD accepted");
        } catch(IllegalArgumentException ex) {
            check(ex.getMessage().contains("HOLD 组过长") && c.notes.isEmpty(),"failed plan modified chart: "+ex);
        }
    }
    public static void main(String[] args) {
        sparse(); intervals(); oversized();
        System.out.println("RegionScaleRegression OK");
    }
}
