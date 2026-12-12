package cn.qingtianxiaoyu.rhythmcmaker.client.render;

/** A save can finish before the world rebuild unlocks the editor. Busy is not its progress. */
final class TrackHudFeedback {
    private TrackHudFeedback() {}
    static void apply(HudEventQueue queue, String key, boolean hidden, boolean wasBusy, String previousMessage,
                      boolean busy, int percent, String message) {
        if (hidden) { queue.cancelProgress(key); return; }
        if (percent < 0 && message.isBlank()) { queue.cancelProgress(key); return; }
        if (message.isBlank()) {
            // FETCH can report 100 while still busy. A later idle sync closes an existing card only.
            if (!busy) queue.completeProgress(key);
            return;
        }
        boolean bpm = message.contains("BPM") || wasBusy && previousMessage.contains("BPM");
        if (percent < 0) {
            queue.cancelProgress(key);
            queue.toast(wasBusy ? (bpm ? "BPM 未更新" : "轨道切换失败") : "轨道操作未完成", message);
        } else if (percent >= 100) {
            if (wasBusy || busy) queue.completeProgress(key, bpm ? "BPM 已更新" : "轨道切换完成", message);
            else queue.toast("轨道编辑器", message);
        } else if (busy) {
            queue.progress(key, message.contains("BPM") ? "全谱 BPM" : "切换轨道", message, percent);
        } else {
            queue.completeProgress(key);
            queue.toast("轨道编辑器", message);
        }
    }
}
