package cn.qingtianxiaoyu.rhythmcmaker.common.importing;

import java.util.Objects;

public record ChartCreationProgress(String chartId, Stage stage, int completed, int total) {
    public enum Stage {
        PREPARING("准备创建"),
        STAGING_AUDIO("复制歌曲"),
        READING_AUDIO("读取音频"),
        WRITING_CHART("写入谱面"),
        INITIALIZING_SCENES("初始化场景"),
        COMPLETED("创建完成");

        private final String label;

        Stage(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public ChartCreationProgress {
        Objects.requireNonNull(stage, "stage");
        total = Math.max(1, total);
        completed = Math.max(0, Math.min(total, completed));
    }

    public static ChartCreationProgress percent(String chartId, Stage stage, int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return new ChartCreationProgress(chartId, stage, clamped, 100);
    }

    public int percent() {
        return (int) Math.max(0L, Math.min(100L, (long) completed * 100L / total));
    }
}
