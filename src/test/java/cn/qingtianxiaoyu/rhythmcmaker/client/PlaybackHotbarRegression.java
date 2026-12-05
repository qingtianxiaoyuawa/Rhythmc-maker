package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackHotbarLayout;
import java.util.List;

public final class PlaybackHotbarRegression {
    public static void main(String[] args) {
        require(PlaybackHotbarLayout.PAUSE_SLOT == 0 && PlaybackHotbarLayout.FORWARD_SLOT == 1
                        && PlaybackHotbarLayout.REWIND_SLOT == 2 && PlaybackHotbarLayout.PLAY_SLOT == 4,
                "playback controls must occupy hotbar slots 1, 2, 3 and 5");
        List<String> original = List.of("a", "b", "c", "d", "e", "f", "g", "h", "i");
        require(PlaybackHotbarLayout.snapshot(original).equals(original), "playback must preserve the full original hotbar");
        System.out.println("PlaybackHotbarRegression passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}