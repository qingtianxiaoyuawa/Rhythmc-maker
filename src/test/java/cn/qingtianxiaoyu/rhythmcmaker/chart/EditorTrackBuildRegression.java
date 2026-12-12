package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackBuildPolicy;

public final class EditorTrackBuildRegression {
    public static void main(String[] args) {
        int largeTrackColumns = 150_000;
        double seconds = EditorTrackBuildPolicy.estimatedSeconds(largeTrackColumns, 20.0);
        require(seconds <= 30.0, "large editor track generation exceeds 30 seconds: " + seconds);
        require(EditorTrackBuildPolicy.columnsPerTick(8_000) <= 128, "small tracks should keep a bounded per-tick budget");
        require(EditorTrackBuildPolicy.rebuildProgress(0, 100) == 0, "track rebuild should start at zero");
        require(EditorTrackBuildPolicy.rebuildProgress(100, 100) == 90, "world column rebuild must use first 90 percent");
        require(EditorTrackBuildPolicy.displayRefreshProgress(0, 100) == 90, "display refresh should follow world rebuild");
        require(EditorTrackBuildPolicy.displayRefreshProgress(100, 100) == 99, "refresh completes at 99 before final task completion");
        System.out.println("EditorTrackBuildRegression passed: " + seconds + " seconds");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
