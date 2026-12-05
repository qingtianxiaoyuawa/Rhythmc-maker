package cn.qingtianxiaoyu.rhythmcmaker.chart.editing;

public final class EditorTrackBuildPolicy {
    private EditorTrackBuildPolicy() {
    }

    public static int columnsPerTick(int totalColumns) {
        if (totalColumns >= 100_000) return 512;
        if (totalColumns >= 30_000) return 256;
        if (totalColumns >= 8_000) return 128;
        return 64;
    }

    public static double estimatedSeconds(int totalColumns, double ticksPerSecond) {
        int rate = columnsPerTick(totalColumns);
        int ticks = (Math.max(0, totalColumns) + rate - 1) / rate;
        return ticks / Math.max(1.0, ticksPerSecond);
    }
}
