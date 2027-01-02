package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import java.util.*;

/** An integrated-server playback session reads a single, immutable audio sample per tick. */
public record PlaybackRegion(UUID owner,String chart,double from,double until,double gap,boolean loop) {
    public record Sample(PlaybackRegion region,long cycle,double seconds) {}
    private static volatile Sample latest;
    public static void clear(){latest=null;}
    public static Sample sample(UUID owner,String chart){
        var s=latest;
        return s!=null&&s.region.owner.equals(owner)&&s.region.chart.equals(chart)?s:null;
    }
    public void publish(long cycle,double seconds){
        latest=new Sample(this,cycle,Math.clamp(seconds,0,Math.max(0,until-.00001)));
    }
    public PlaybackRegion{
        if(!Double.isFinite(from)||!Double.isFinite(until)||!Double.isFinite(gap)||from<0||until-from<.024||gap<0||gap>60)
            throw new IllegalArgumentException("Invalid playback interval");
    }
}
