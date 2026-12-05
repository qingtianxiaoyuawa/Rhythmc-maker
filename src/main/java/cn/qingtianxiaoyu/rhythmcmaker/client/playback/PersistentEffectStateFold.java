package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public final class PersistentEffectStateFold {
    public enum SeekDisposition {
        FOLD_ONLY,
        SKIP_HISTORY,
        APPLY_REMAINING,
        LATEST_STATE,
        NORMAL
    }

    private enum Kind {
        TIME, WEATHER, ARENA, GLOW_COLOR, JUDGE_FRAME_COLOR, HIDE_NOTES;

        private static Kind from(String effectType) {
            return switch (effectType) {
                case "TIME" -> TIME;
                case "WEATHER" -> WEATHER;
                case "ARENA", "CHANGE_ARENA" -> ARENA;
                case "GLOW_COLOR" -> GLOW_COLOR;
                case "JUDGE_FRAME_COLOR" -> JUDGE_FRAME_COLOR;
                case "HIDE_NOTES" -> HIDE_NOTES;
                default -> null;
            };
        }
    }

    private PersistentEffectStateFold() {}

    public static boolean isArenaType(String effectType) {
        return Kind.from(effectType) == Kind.ARENA;
    }

    public static boolean isPotionStateType(String effectType) {
        return "EFFECT".equals(effectType) || "CLEAR_EFFECT".equals(effectType);
    }

    public static boolean isTextStateType(String effectType) {
        return "TEXT_DISPLAY".equals(effectType)
                || "TEXT_DISPLAY_EFFECT".equals(effectType)
                || "TEXT_DISPLAY_SYNC_TRACK".equals(effectType)
                || "TEXT_DISPLAY_DESYNC_TRACK".equals(effectType)
                || "TEXT_DISPLAY_REMOVE".equals(effectType)
                || "HOLOGRAM".equals(effectType)
                || "REMOVE_HOLOGRAM".equals(effectType);
    }

    public static SeekDisposition seekDisposition(String effectType) {
        if (isPotionStateType(effectType) || isTextStateType(effectType)) return SeekDisposition.FOLD_ONLY;
        if ("MESSAGE".equals(effectType) || "FIREWORK".equals(effectType)) return SeekDisposition.SKIP_HISTORY;
        if ("TITLE".equals(effectType)) return SeekDisposition.APPLY_REMAINING;
        if (Kind.from(effectType) != null) return SeekDisposition.LATEST_STATE;
        return SeekDisposition.NORMAL;
    }

    public static List<Integer> latestEventIndexes(List<String> effectTypes, List<Double> effectTimes, double targetSongTime) {
        if (effectTypes.size() != effectTimes.size()) throw new IllegalArgumentException("Effect types and times must align");
        EnumMap<Kind, Integer> latestIndexes = new EnumMap<>(Kind.class);
        for (int index = 0; index < effectTypes.size(); index++) {
            double effectTime = effectTimes.get(index);
            if (!Double.isFinite(effectTime) || effectTime > targetSongTime) continue;
            Kind kind = Kind.from(effectTypes.get(index));
            if (kind != null) latestIndexes.put(kind, index);
        }
        List<Integer> result = new ArrayList<>(latestIndexes.values());
        result.sort(Integer::compareTo);
        return result;
    }
}
