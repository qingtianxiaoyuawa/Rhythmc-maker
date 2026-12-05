package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackBuildPolicy;

public final class EditorTrackBuildRegression {
    public static void main(String[] args) {
        int largeTrackColumns = 150_000;
        double seconds = EditorTrackBuildPolicy.estimatedSeconds(largeTrackColumns, 20.0);
        require(seconds <= 30.0, "large editor track generation exceeds 30 seconds: " + seconds);
        require(EditorTrackBuildPolicy.columnsPerTick(8_000) <= 128, "small tracks should keep a bounded per-tick budget");
        System.out.println("EditorTrackBuildRegression passed: " + seconds + " seconds");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
