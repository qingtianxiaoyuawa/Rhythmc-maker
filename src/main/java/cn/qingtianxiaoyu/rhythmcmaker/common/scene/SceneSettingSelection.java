package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

public final class SceneSettingSelection {
    private static final double MAX_JUDGE_OFFSET = 1024.0;

    private SceneSettingSelection() {}

    public static SceneManifest.Stage spawnOnBlock(SceneManifest.Stage current, int blockX, int blockY,
                                                    int blockZ, int centerX, int centerY, int centerZ) {
        double x = blockX - centerX;
        double y = blockY + 1.0 - centerY;
        double z = blockZ - centerZ;
        double distance = current.judgeDistance() > 0.0 ? current.judgeDistance()
                : SceneManifest.Stage.defaults().judgeDistance();
        return new SceneManifest.Stage(new SceneManifest.Spawn(x, y, z, 180.0),
                new SceneManifest.Point(x, y, z - distance));
    }

    public static SceneManifest.Stage judgeAtZ(SceneManifest.Stage current, double hitZ, int centerZ) {
        double snappedWorldZ = Math.round(hitZ * 2.0) / 2.0;
        double relativeZ = snappedWorldZ - centerZ - 0.5;
        return new SceneManifest.Stage(current.spawn(),
                new SceneManifest.Point(current.spawn().x(), current.spawn().y(), relativeZ));
    }

    public static boolean isValidStage(SceneManifest.Stage stage) {
        double distance = stage.judgeDistance();
        return insideWorkArea(stage.spawn().x(), stage.spawn().y(), stage.spawn().z())
                && Math.abs(stage.judge().z()) <= MAX_JUDGE_OFFSET
                && Double.isFinite(distance) && distance >= 0.5 && distance <= 64.0;
    }

    public static boolean insideWorkArea(double x, double y, double z) {
        int half = SceneManifest.MAX_SIZE / 2;
        return x >= -half && x < half && y >= -half && y < half && z >= -half && z < half;
    }
}
