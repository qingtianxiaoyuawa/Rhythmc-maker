package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import java.util.concurrent.atomic.AtomicLong;

public final class TrackHudFeedbackRegression {
    private static final String KEY = "track-switch";
    static void packet(HudEventQueue q, boolean hidden, boolean previousBusy, boolean busy, int percent, String text) {
        TrackHudFeedback.apply(q, KEY, hidden, previousBusy, "正在重算全谱 BPM", busy, percent, text);
    }
    static void check(boolean ok, String m) { if (!ok) throw new AssertionError(m); }
    public static void main(String[] args) {
        AtomicLong clock = new AtomicLong(); var q = new HudEventQueue(clock::get);
        packet(q,false,false,true,0,"正在重算全谱 BPM");
        packet(q,false,true,true,100,""); // a FETCH snapshot while the operation is still busy
        check(q.snapshot().getFirst().progress() == 0,"busy status-only fetch prematurely completed task");
        packet(q,false,true,true,100,"全谱 BPM 已保存"); // persistence confirmed, geometry still rebuilding
        check(q.snapshot().getFirst().progress() == 100, "saved BPM remained at " + q.snapshot().getFirst().progress());
        packet(q,false,true,false,100,"");
        clock.addAndGet(600_000_000L); check(q.snapshot().getFirst().exiting(),"completed card did not exit");
        clock.addAndGet(300_000_000L); check(q.snapshot().stream().noneMatch(e->e.progress()>=0),"BPM bar survived idle sync");
        q.clear(); packet(q,false,false,true,0,"正在切换轨道"); packet(q,false,true,false,100,"");
        check(q.snapshot().getFirst().progress()==100,"blank idle completion lost");
        q.clear(); packet(q,false,false,true,0,"正在重算全谱 BPM"); packet(q,false,true,true,-1,"保存失败");
        check(q.snapshot().size()==1 && q.snapshot().getFirst().progress()<0,"failure left active indicator");
        q.clear(); packet(q,false,false,true,0,"正在重算全谱 BPM");packet(q,true,true,true,100,"全谱 BPM 已保存"); packet(q,false,true,false,100,"");
        check(q.snapshot().isEmpty(),"hidden editor feedback resurfaced");
        packet(q,false,false,true,0,"正在切换轨道"); packet(q,false,true,true,-1,"");
        check(q.snapshot().isEmpty(),"blank rejection left a card");
        q.progress("export","导出","写盘",70);packet(q,false,false,true,100,"");
        check(q.snapshot().size()==1 && q.snapshot().getFirst().progress()==70,"unrelated active work lost or idle fetch opened a card");
        System.out.println("BPM save/rebuild/idle, hidden-editor completion, failure and unrelated progress passed");
    }
}
