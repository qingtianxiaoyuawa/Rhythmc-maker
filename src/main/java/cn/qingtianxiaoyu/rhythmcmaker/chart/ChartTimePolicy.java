package cn.qingtianxiaoyu.rhythmcmaker.chart;

public final class ChartTimePolicy {
    private ChartTimePolicy() {
    }

    public static boolean advancesNaturally(boolean chartWorld) {
        return !chartWorld;
    }
}
