package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import java.util.concurrent.atomic.AtomicLong;

public final class HudEventQueueRegression {
    private HudEventQueueRegression() { }

    public static void main(String[] args) {
        AtomicLong now = new AtomicLong();
        HudEventQueue queue = new HudEventQueue(now::get);
        require(queue.snapshot().isEmpty(), "new queue must be empty");

        queue.toast("加载", "等待网页渲染");
        now.addAndGet(3_000_000_000L);
        require(!queue.snapshot(false).getFirst().exiting(), "events must wait for the browser to become ready");
        queue.snapshot(true);
        now.addAndGet(3_000_000_000L);
        require(queue.snapshot().getFirst().exiting(), "toast lifetime must begin after the browser is ready");
        now.addAndGet(300_000_000L);
        queue.snapshot();
        require(queue.snapshot().isEmpty(), "the startup toast must exit");

        queue.toast("播放", "开始播放");
        HudEventQueue.Event first = queue.snapshot().getFirst();
        queue.toast("暂停", "已暂停");
        var stacked = queue.snapshot();
        require(stacked.size() == 2 && stacked.getFirst().id() != first.id(), "new event must stack above the previous event");

        queue.progress("scene", "保存场景", "正在写入", 48);
        var active = queue.snapshot().getFirst();
        now.addAndGet(5_000_000_000L);
        queue.progress("scene", "保存场景", "正在写入", 75);
        require(queue.snapshot().getFirst().id() == active.id(), "progress updates must preserve the card identity");
        queue.progress("failed", "song-load", "decode failed", 70);
        queue.cancelProgress("failed");
        require(queue.snapshot().stream().noneMatch(event -> event.title().equals("song-load")), "failed progress must be removed without success completion");
        queue.completeProgress("scene");
        require(queue.snapshot().getFirst().progress() == 100, "completed progress must reach 100 percent");
        now.addAndGet(600_000_000L);
        require(queue.snapshot().getFirst().exiting(), "completed progress must exit after a short hold");
        now.addAndGet(300_000_000L);
        require(queue.snapshot().stream().noneMatch(event -> event.id() == active.id()), "completed progress must leave the queue");

        now.addAndGet(3_000_000_000L);
        require(queue.snapshot().isEmpty(), "expired toasts must be removed");
        queue.progress("chart-entry", "谱面", "正在加载", 1);
        long entryId = queue.snapshot().getFirst().id();
        queue.progress("chart-entry", "谱面", "正在加载", 68);
        require(queue.snapshot().size() == 1 && queue.snapshot().getFirst().id() == entryId,
                "chart-entry progress updates must keep one persistent card");
        for (int i = 0; i < 10; i++) queue.toast("其它事件" + i, "详情");
        require(queue.snapshot().stream().anyMatch(event -> event.id() == entryId),
                "queue overflow must not evict the active progress card");
        queue.completeProgress("chart-entry", "谱面已就绪", "可以开始编辑");
        require(queue.snapshot().stream().anyMatch(event -> event.id() == entryId && event.progress() == 100),
                "entry progress must reach 100 before success is shown");
        now.addAndGet(600_000_000L);
        require(queue.snapshot().stream().anyMatch(event -> event.id() == entryId && event.exiting()),
                "entry progress must exit before the success toast appears");
        now.addAndGet(300_000_000L);
        require(queue.snapshot().getFirst().title().equals("谱面已就绪")
                        && queue.snapshot().stream().noneMatch(event -> event.id() == entryId),
                "success toast must enter only after the progress card exits");
        now.addAndGet(3_000_000_000L);
        queue.snapshot();
        queue.clear();
        for (int i = 0; i < 10; i++) queue.toast("事件" + i, "详情");
        require(queue.snapshot().size() == 8 && queue.snapshot().getFirst().title().equals("事件9"),
                "the newest four events must be retained in newest-first order");
        System.out.println("HUD event queue regression passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
