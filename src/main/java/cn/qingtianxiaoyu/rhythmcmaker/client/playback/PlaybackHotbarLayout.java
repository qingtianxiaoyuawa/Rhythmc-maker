package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import java.util.List;

public final class PlaybackHotbarLayout {
    public static final List<Integer> CONTROL_SLOTS = List.of(0, 1, 2, 4);
    public static final int PAUSE_SLOT = 0;
    public static final int FORWARD_SLOT = 1;
    public static final int REWIND_SLOT = 2;
    public static final int PLAY_SLOT = 4;

    private PlaybackHotbarLayout() {}

    public static <T> List<T> snapshot(List<T> hotbar) {
        if (hotbar.size() != 9) throw new IllegalArgumentException("Hotbar must contain 9 slots");
        return List.copyOf(hotbar);
    }

}