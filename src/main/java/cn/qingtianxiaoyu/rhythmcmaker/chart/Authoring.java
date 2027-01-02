package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import java.util.*;

/** Non-gameplay data stored in chart.rmcd only. Beats in this file start at zero. */
public final class Authoring {
    public Double in, out;
    public double lead, gap;
    public List<Mark> marks = new ArrayList<>();
    public Set<String> ignored = new LinkedHashSet<>();

    public record Mark(String id, String name, String memo, int kind, int color, boolean clock, double at, double until) {
        public Mark {
            if(id==null || id.isBlank()) id=UUID.randomUUID().toString();
            name=clean(name,64); memo=clean(memo,400); kind=Math.clamp(kind,0,5);
            if(name.isBlank())name="书签";
            if(!Double.isFinite(at)||at<0)at=0;
            if(!Double.isFinite(until)||until<at)until=at;
        }
        public double start(ChartManifest c){return clock?fromTime(c,at):at;}
        public double end(ChartManifest c){return clock?fromTime(c,until):until;}
        public Mark move(double beat,ChartManifest c){
            double v=clock?time(c,beat):beat;
            return new Mark(id,name,memo,kind,color,clock,v,v+until-at);
        }
        private static String clean(String text,int n){
            if(text==null)return "";
            return text.substring(0,text.offsetByCodePoints(0,Math.min(n,text.codePointCount(0,text.length()))));
        }
    }

    public static double time(ChartManifest c,double beat) {
        return Math.clamp(PlaybackCoordinates.songTimeAtBeat(c,ChartTiming.prepare(c),beat),0,Math.max(0,c.durationSeconds));
    }
    public static double fromTime(ChartManifest c,double seconds) {
        return Math.max(0,PlaybackCoordinates.beatAtSongTime(c,ChartTiming.prepare(c),seconds));
    }
    public static double last(ChartManifest c) {
        return Math.max(.001,c.durationSeconds>0?fromTime(c,c.durationSeconds):c.totalBeats);
    }
    public static double finite(double x,double max) {
        return Double.isFinite(x)? Math.clamp(x,0,Math.max(0,max)):0;
    }
    public static Authoring copy(Authoring value) {
        var a=new Authoring();
        if(value==null)return a;
        if(value.in!=null&&Double.isFinite(value.in))a.in=Math.max(0,value.in);
        if(value.out!=null&&Double.isFinite(value.out))a.out=Math.max(0,value.out);
        a.lead=finite(value.lead,128);a.gap=finite(value.gap,60);
        if(value.marks!=null)for(var mark:value.marks)if(mark!=null)a.marks.add(mark);
        if(value.ignored!=null)a.ignored.addAll(value.ignored);
        return a;
    }
    public double start(ChartManifest c){
        return finite(in==null?c.playbackStart(c.selectedStartBeat):in,last(c));
    }
    public double end(ChartManifest c){return out==null?last(c):finite(out,last(c));}
    public boolean valid(ChartManifest c){return end(c)>start(c)&&time(c,end(c))-time(c,start(c))>=.025;}
    public void range(ChartManifest c,double x,double y){
        double max=last(c);
        in=finite(Math.min(x,y),max);out=finite(Math.max(x,y),max);
    }
}
