package cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter;

/** Stable effect IDs from the chart format, independent of runtime registry order. */
public final class PotionIds {
    private PotionIds(){}
    public static String path(String normalized){
        return switch (normalized) {
            case "1" -> "speed"; case "2" -> "slowness"; case "3" -> "haste"; case "4" -> "mining_fatigue";
            case "5" -> "strength"; case "6" -> "instant_health"; case "7" -> "instant_damage"; case "8" -> "jump_boost";
            case "9" -> "nausea"; case "10" -> "regeneration"; case "11" -> "resistance"; case "12" -> "fire_resistance";
            case "13" -> "water_breathing"; case "14" -> "invisibility"; case "15" -> "blindness"; case "16" -> "night_vision";
            case "17" -> "hunger"; case "18" -> "weakness"; case "19" -> "poison"; case "20" -> "wither";
            case "21" -> "health_boost"; case "22" -> "absorption"; case "23" -> "saturation"; case "24" -> "glowing";
            case "25" -> "levitation"; case "26" -> "luck"; case "27" -> "unluck"; case "28" -> "slow_falling";
            case "29" -> "conduit_power"; case "30" -> "dolphins_grace"; case "31" -> "bad_omen";
            case "32" -> "hero_of_the_village"; case "33" -> "darkness"; default -> normalized;
        };
    }
}
