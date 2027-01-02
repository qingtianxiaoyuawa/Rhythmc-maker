package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import java.util.*;

/** One bounded, in-memory trace for the last stage. The render thread only publishes scalar values. */
public final class PlaybackProfile {
    private static volatile PlaybackProfile current;
    private final String chart;
    private final UUID owner;
    private final Sample[] ring=new Sample[3600];
    private int cursor,size;
    private long last,observed,lastTick;
    private volatile long frameStamp,worst,sequence;
    private volatile double audio=Double.NaN;
    private long frameCount;
    private double maxTick;
    public record Sample(double beat,int notes,int texts,int pool,double fps,double slowestFrame,
                         double tps,double updateMs,double drift,PlaybackDiagnostics.Snapshot diagnostics){}
    public PlaybackProfile(String chart,UUID owner){this.chart=chart;this.owner=owner;}
    public static void clear(){current=null;}
    public static void frame(UUID id,double song){
        PlaybackProfile p=current;if(p==null||!p.owner.equals(id))return;
        long now=System.nanoTime(),delta=now-p.frameStamp;
        if(p.frameStamp!=0&&delta<2_000_000_000L)p.worst=Math.max(p.worst,delta);
        p.frameStamp=now;p.audio=song;p.sequence++;
    }
    public static List<Sample> report(String id){
        var p=current;
        if(p==null||!p.chart.equals(id))return List.of();
        synchronized(p){
            var samples=new ArrayList<Sample>(p.size);
            for(int i=0;i<p.size;i++)samples.add(p.ring[(p.cursor-p.size+i+p.ring.length)%p.ring.length]);
            return samples;
        }
    }
    public void sample(double beat,double seconds,long start,boolean running,int notes,int texts,int pool,PlaybackDiagnostics diagnostics){
        if(current!=this)current=this;
        if(!running||last==0||start-lastTick>2_000_000_000L){
            last=lastTick=start;observed=sequence;frameCount=0;worst=0;maxTick=0;return;
        }
        lastTick=start;frameCount++;
        maxTick=Math.max(maxTick,(System.nanoTime()-start)*1e-6);
        double delay=(start-last)*1e-9;
        if(delay<.245)return;
        long frames=sequence,stamp=frameStamp;
        double drift=stamp>0&&Math.abs(start-stamp)<100_000_000L?1000*(audio-seconds):Double.NaN;
        var sample=new Sample(beat,notes,texts,pool,(frames-observed)/delay,worst*1e-6,
                Math.min(20,frameCount/delay),maxTick,drift,diagnostics.snapshot());
        synchronized(this){
            ring[cursor]=sample;cursor=(cursor+1)%ring.length;size=Math.min(size+1,ring.length);
        }
        last=start;frameCount=0;observed=frames;worst=0;maxTick=0;
    }
}
