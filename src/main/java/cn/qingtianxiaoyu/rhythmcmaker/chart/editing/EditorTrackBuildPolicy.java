package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

public final class EditorTrackBuildPolicy {
    private EditorTrackBuildPolicy() {
    }

    public static int columnsPerTick(int totalColumns) {
        return Math.clamp(Math.ceilDiv(totalColumns, 64), 128, 1024);
    }

    // Fast columns can consume the quota; expensive chunk loads should yield much earlier.
    public static final long COLUMN_SLICE_NANOS = 6_000_000L;
    public static final long NOTE_SLICE_NANOS = 4_000_000L;
    public static final int NOTES_PER_TICK = 512;

    public static int rebuildProgress(int completed, int total) {
        return (int) (90L * Math.clamp(completed, 0, Math.max(1, total)) / Math.max(1, total));
    }

    public static int displayRefreshProgress(int completed, int total) {
        return 90 + (int) (9L * Math.clamp(completed, 0, Math.max(1, total)) / Math.max(1, total));
    }

    public static double estimatedSeconds(int totalColumns, double ticksPerSecond) {
        int rate = columnsPerTick(totalColumns);
        int ticks = (Math.max(0, totalColumns) + rate - 1) / rate;
        return ticks / Math.max(1.0, ticksPerSecond);
    }
}
