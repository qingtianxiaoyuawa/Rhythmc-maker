package cn.qingtianxiaoyu.rhythmcmaker.common.effect;

import java.util.Set;

public final class HiddenNoteFilter {
    private HiddenNoteFilter() {}

    public static boolean matches(Set<Integer> types, Set<Integer> tracks, int type, int track) {
        return (!types.isEmpty() || !tracks.isEmpty())
                && (types.isEmpty() || types.contains(type))
                && (tracks.isEmpty() || tracks.contains(track));
    }
}
