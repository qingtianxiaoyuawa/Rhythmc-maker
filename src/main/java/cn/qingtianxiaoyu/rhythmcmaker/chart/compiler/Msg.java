package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.*;

record Msg(String key, List<Object> args) {
    static Msg of(String key, Object... args) {
        return new Msg(key, Arrays.asList(args));
    }
}
