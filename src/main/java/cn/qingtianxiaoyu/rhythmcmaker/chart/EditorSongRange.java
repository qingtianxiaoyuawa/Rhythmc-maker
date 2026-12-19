package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;

/** Three different bounds: audible end, authored extent and scrollable canvas. */
public final class EditorSongRange {
    private EditorSongRange() {}
    public static double audio(ChartManifest chart) {
        if (chart==null || !Double.isFinite(chart.durationSeconds) || chart.durationSeconds<=0) return Double.NaN;
        return Math.clamp(ChartTiming.secondsToBeat(chart,Math.max(0,chart.durationSeconds-chart.offsetMillis*.001)),0,1_000_000);
    }
    public static double limit(ChartManifest chart) {
        double end = audio(chart);
        return Double.isFinite(end) ? end : 1_000_000;
    }
    public static double extent(ChartManifest chart) {
        double end=audio(chart);
        if (Double.isFinite(end)) return end;
        end=0;
        if (chart.notes!=null) for (var n:chart.notes) if(n!=null) end=Math.max(end,n.beat);
        if (chart.bpms!=null) for(var e:chart.bpms) if(e!=null) end=Math.max(end,e.beat);
        if (chart.tracks!=null) for(var t:chart.tracks) if(t!=null) for(var channel:TrackEventChannel.values()){
            var events=channel.events(t);
            if(events!=null) for(var e:events) if(e!=null) end=Math.max(end,e.endBeat);
        }
        if (chart.effects!=null) for(var e:chart.effects) if(e!=null && e.has("beat")){
            double beat=e.get("beat").getAsDouble();
            var p=e.getAsJsonObject("properties");
            if(p!=null && p.has("durationBeats") && p.get("durationBeats").isJsonPrimitive())
                beat+=Math.max(0,p.get("durationBeats").getAsDouble());
            end=Math.max(end,beat);
        }
        return Double.isFinite(end)&&end>0 ? Math.min(1_000_000,end) : 8;
    }
    public static double canvas(ChartManifest chart, double last) {
        double end=audio(chart);
        if (!Double.isFinite(end)) {
            double fallback=chart==null?8:chart.totalBeats>0&&Double.isFinite(chart.totalBeats)?chart.totalBeats:extent(chart);
            return Math.max(1,Math.max(fallback,last));
        }
        return Math.max(1,Math.max(end*1.10,last));
    }
    public static String details(ChartManifest c) {
        if(c==null || c.bpms==null || c.bpms.size()<2) return "";
        double min=Double.MAX_VALUE,max=0,last=-1;
        int changes=-1;
        for(var p:c.bpms) if(p!=null){
            min=Math.min(min,p.bpm);max=Math.max(max,p.bpm);
            if(last!=p.bpm)changes++;
            last=p.bpm;
        }
        return changes<=0 ? "" : "BPM 范围  "+min+" ～ "+max+"   ·   变化 "+changes+" 次";
    }
}
