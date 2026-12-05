package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

public final class PlaybackSceneSwitchPolicy {
    private PlaybackSceneSwitchPolicy() {}

    public static boolean shouldQueue(String requestedSceneId, String activeSceneId, boolean alreadyPending) {
        return requestedSceneId != null && !requestedSceneId.isBlank()
                && !requestedSceneId.equals(activeSceneId)
                && !alreadyPending;
    }
}
