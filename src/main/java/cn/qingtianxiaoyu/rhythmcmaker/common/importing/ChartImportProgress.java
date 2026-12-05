package cn.qingtianxiaoyu.rhythmcmaker.common.importing;

import java.util.Objects;

public record ChartImportProgress(String chartId, Stage stage, int completed, int total) {
    public enum Stage {
        PREPARING("准备导入"),
        READING_AUDIO("读取音频"),
        READING_CHART("解析谱面"),
        WRITING_CHART("写入谱面"),
        INITIALIZING_SCENES("初始化场景"),
        IMPORTING_SCENES("导入场景"),
        SAVING_SCENES("保存场景"),
        COMPLETED("导入完成");

        private final String label;

        Stage(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public ChartImportProgress {
        Objects.requireNonNull(stage, "stage");
        total = Math.max(1, total);
        completed = Math.max(0, Math.min(total, completed));
    }

    public static ChartImportProgress percent(String chartId, Stage stage, int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        return new ChartImportProgress(chartId, stage, clamped, 100);
    }

    public int percent() {
        return (int) Math.max(0L, Math.min(100L, (long) completed * 100L / total));
    }
}
