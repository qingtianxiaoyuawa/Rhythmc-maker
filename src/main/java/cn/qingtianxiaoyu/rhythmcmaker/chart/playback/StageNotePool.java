package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import java.util.ArrayDeque;
import java.util.function.Supplier;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;

/** Idle, already-spawned stage entities. The owning server thread performs all world changes. */
public final class StageNotePool {
    private static final int WARM_BATCH = 8, MAX_WARM = 64, MAX_IDLE = 256;
    private final int target;
    private final ArrayDeque<BlockDisplayEntity> idle = new ArrayDeque<>();
    private boolean closed;

    public StageNotePool(int peakNotes) { target = peakNotes <= 0 ? 0 : Math.clamp(peakNotes, WARM_BATCH, MAX_WARM); }
    public int target() { return target; }
    public int size() { return idle.size(); }
    public boolean warmStep(Supplier<BlockDisplayEntity> spawn) {
        if (closed) throw new IllegalStateException("音符预加载已取消");
        int count = Math.min(WARM_BATCH, target - idle.size());
        for (int i = 0; i < count; i++) {
            var display = spawn.get();
            if (display == null || display.isRemoved()) throw new IllegalStateException("音符实体预加载失败");
            idle.addLast(display);
        }
        return idle.size() >= target;
    }
    public BlockDisplayEntity take() {
        BlockDisplayEntity d;
        do { d = idle.pollFirst(); } while (d != null && d.isRemoved());
        return d;
    }
    public void release(BlockDisplayEntity d) {
        if (d.isRemoved()) return;
        if (closed || idle.size() >= MAX_IDLE) d.discard(); else idle.addLast(d);
    }
    public void trim() { while (idle.size() > target) idle.removeLast().discard(); }
    public void close() { closed = true; while (!idle.isEmpty()) idle.removeLast().discard(); }
}
