package cn.qingtianxiaoyu.rhythmcmaker.common.scene;

/**
 * Converts between Maker's editor-relative stage frame and the official RMA
 * frame. Public RMA data remains relative to the anchor block's bottom center.
 */
public final class SceneStageCoordinates {
    public static final double MAKER_OFFSET_X = 0.0;
    public static final double MAKER_OFFSET_Y = 1.0;
    public static final double MAKER_OFFSET_Z = 1.0;

    private SceneStageCoordinates() {}

    public static SceneManifest.Stage makerDefaults() {
        return new SceneManifest.Stage(
                new SceneManifest.Spawn(MAKER_OFFSET_X, MAKER_OFFSET_Y, MAKER_OFFSET_Z, 180.0),
                new SceneManifest.Point(MAKER_OFFSET_X, MAKER_OFFSET_Y, MAKER_OFFSET_Z - 3.0));
    }

    public static SceneManifest.Stage legacyMakerDefaults() {
        return new SceneManifest.Stage(
                new SceneManifest.Spawn(0.0, -1.0, 1.0, 180.0),
                new SceneManifest.Point(0.0, -1.0, -2.0));
    }

    public static SceneManifest.Stage toMaker(SceneManifest.Stage official) {
        if (official == null) return makerDefaults();
        return translate(official, MAKER_OFFSET_X, MAKER_OFFSET_Y, MAKER_OFFSET_Z);
    }

    public static SceneManifest.Stage toOfficial(SceneManifest.Stage maker) {
        SceneManifest.Stage value = maker == null ? makerDefaults() : maker;
        return translate(value, -MAKER_OFFSET_X, -MAKER_OFFSET_Y, -MAKER_OFFSET_Z);
    }

    public static SceneManifest.Stage normalizeStored(SceneManifest.Stage stored) {
        if (stored == null) return SceneManifest.Stage.defaults();
        return stored;
    }

    private static SceneManifest.Stage translate(SceneManifest.Stage stage, double dx, double dy, double dz) {
        SceneManifest.Spawn spawn = stage.spawn();
        SceneManifest.Point judge = stage.judge();
        return new SceneManifest.Stage(
                new SceneManifest.Spawn(spawn.x() + dx, spawn.y() + dy, spawn.z() + dz, spawn.yaw()),
                new SceneManifest.Point(judge.x() + dx, judge.y() + dy, judge.z() + dz));
    }
}
