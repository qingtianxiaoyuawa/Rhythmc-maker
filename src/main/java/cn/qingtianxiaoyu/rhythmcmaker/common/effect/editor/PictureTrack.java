package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import com.google.gson.JsonObject;
import org.joml.Matrix4d;

import java.util.*;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

/**
 * Reborn's ordinary SYNC_TRACK assigns an absolute pose, which would collapse every
 * primitive onto a single point. Keep the binding reversible in RMCD. Only the runtime
 * and RMCC snapshots get the composed animation, evaluated against the latest tracks.
 */
public final class PictureTrack {
    private PictureTrack() {}

    public static int binding(JsonObject draft) {
        return CanvasPicture.is(draft) ? (int)number(TextCompound.info(draft),"follow",-1) : -1;
    }

    public static Matrix4d transform(TrackPlayback.Pose p) {
        return new Matrix4d().translation(p.x(),p.y(),p.z())
                .rotateXYZ(Math.toRadians(p.rotationX()),Math.toRadians(p.rotationY()),Math.toRadians(p.rotationZ()))
                .scale(p.scaleX(),p.scaleY(),p.scaleZ());
    }

    public static boolean hasBindings(ChartManifest chart) {
        var layout=chart.effectEditorLayout;
        if(layout==null || layout.groups==null)return false;
        for(var group:layout.groups) {
            if(group==null)continue;
            try { if(binding(group.draft())>=0)return true; }
            catch(RuntimeException ignored) { /* Ungrouped official events remain authoritative. */ }
        }
        return false;
    }

    public static List<JsonObject> runtime(ChartManifest chart) {
        if(!hasBindings(chart))return chart.effects;
        int cursor=0;
        var out=new ArrayList<JsonObject>(chart.effects.size());
        // Never overwrite a manually edited official event using a stale sidecar.
        for(var g:EffectClips.groups(chart)){
            int id=binding(g.draft());
            if(id<0)continue;
            var track=ChartTrackRules.find(chart,id);
            if(track==null)track=new ChartManifest.Track(id);
            out.addAll(chart.effects.subList(cursor,g.first()));
            out.addAll(TextCompound.onTrack(chart,g.draft(),track));
            cursor=g.first()+g.events().size();
        }
        out.addAll(chart.effects.subList(cursor,chart.effects.size()));
        return out;
    }

    static TrackPlayback.Prepared sample(ChartManifest.Track track, JsonObject draft, TreeSet<Double> times) {
        double start=number(draft,"beat",0), end=start+span(draft);
        int capacity=Math.min(2600,65536/CanvasPicture.count(draft));
        // Never iterate an unbounded beat span. Retain exact jump times and the
        // picture's own keys, then sample only the moving parts of the track.
        var axes=List.of(track.xTransformEvents,track.yTransformEvents,track.zTransformEvents,
                track.xRotateEvents,track.yRotateEvents,track.zRotateEvents,
                track.xScaleEvents,track.yScaleEvents,track.zScaleEvents);
        int remaining=capacity-times.size();
        if (remaining<=0) return TrackPlayback.prepare(track,List.of());
        // Keep ordinary charts exact. When a later track edit adds thousands
        // of keys, use the remaining samples across the whole clip instead of
        // failing playback or allocating one animation per key per primitive.
        var boundaries=new TreeSet<Double>();
        double[] representative=new double[remaining];
        Arrays.fill(representative,Double.NaN);
        boolean[] jumps=new boolean[remaining];
        double active=0;
        double length=end-start;
        for(var axis:axes) for(var k:axis){
            if(k==null || k.endBeat<start || k.startBeat>=end)continue;
            if(k.startBeat>start)
                candidate(k.startBeat-start,length,k.endBeat<=k.startBeat,times,boundaries,representative,jumps);
            if(k.endBeat>start && k.endBeat<end)
                candidate(k.endBeat-start,length,k.endBeat<=k.startBeat,times,boundaries,representative,jumps);
            if(k.startValue!=k.endValue && k.endBeat>k.startBeat)
                active+=Math.min(end,k.endBeat)-Math.max(start,k.startBeat);
        }
        if(boundaries.size()>remaining){
            for(double at:representative)if(Double.isFinite(at))times.add(at);
        } else times.addAll(boundaries);
        int extra=capacity-times.size();
        if(extra>0 && active>0){
            double step=Math.max(1d/16, active/extra);
            for(var axis:axes) for(var k:axis){
                if(k==null || k.startValue==k.endValue || k.endBeat<=k.startBeat
                        || k.endBeat<start || k.startBeat>=end)continue;
                double a=Math.max(start,k.startBeat),b=Math.min(end,k.endBeat);
                for(int i=1;i<=extra && times.size()<capacity && i*step<b-a;i++)times.add(a+i*step-start);
            }
        }
        return TrackPlayback.prepare(track,List.of());
    }

    private static void candidate(double at, double length, boolean jump, Set<Double> keys,
                                  Set<Double> exact, double[] choices, boolean[] jumps) {
        if (!Double.isFinite(at) || keys.contains(at)) return;
        if (exact.size()<=choices.length) exact.add(at);
        int slot = Math.clamp((int)(at/length*choices.length),0,choices.length-1);
        double middle = (slot+.5)*length/choices.length;
        if (Double.isNaN(choices[slot]) || jump && !jumps[slot]
                || jump==jumps[slot] && Math.abs(at-middle)<Math.abs(choices[slot]-middle)) {
            choices[slot]=at;
            jumps[slot]=jump;
        }
    }
}
