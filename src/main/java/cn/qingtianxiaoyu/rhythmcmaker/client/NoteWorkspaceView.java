package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel;
import java.util.*;

/** Client-owned notes. Gesture planning only touches the selection and its Hold members. */
final class NoteWorkspaceView {
    final Map<String,Note> notes=new LinkedHashMap<>();
    final Map<Integer,Set<String>> groups=new HashMap<>(), chunks=new HashMap<>(), rawChunks=new HashMap<>();
    private ChartManifest meta;
    int track; long generation;
    void load(ChartManifest chart,int track,List<Note> real){
        this.meta=chart;this.track=track;notes.clear();groups.clear();chunks.clear();rawChunks.clear();
        var builds=new HashMap<Integer,ChartManifest>();
        for(var n:real){put(n);if(n.holdGroup>=0)builds.computeIfAbsent(n.holdGroup,k->subset()).notes.add(n);}
        builds.forEach((g,c)->{HoldGroupModel.getInstance().reconcileGroup(c,track,g);for(var n:c.notes)if(n.visualOnly)put(n);}); generation++;
    }
    private ChartManifest subset(){var c=new ChartManifest();c.bpm=meta.bpm;c.bpms=meta.bpms;c.laneCount=meta.laneCount;c.trackHeight=meta.trackHeight;c.divisionsPerBeat=meta.divisionsPerBeat;return c;}
    int divisions(){return meta.divisionsPerBeat;}
    static double visualZ(Note n){return n.z+.5-(n.sourceZ==null?0:n.sourceZ);}
    static int rawCell(Note n){return (int)Math.floor((n.z+.5)/16);}
    static int cell(Note n){return (int)Math.floor(visualZ(n)/16);}
    private void put(Note n){notes.put(n.id,n);rawChunks.computeIfAbsent(rawCell(n),k->new HashSet<>()).add(n.id);chunks.computeIfAbsent(cell(n),k->new HashSet<>()).add(n.id);if(n.holdGroup>=0)groups.computeIfAbsent(n.holdGroup,k->new HashSet<>()).add(n.id);}
    private static void remove(Map<Integer,Set<String>> map,int k,String id){var set=map.get(k);if(set!=null){set.remove(id);if(set.isEmpty())map.remove(k);}}
    void patch(Plan p){for(String id:p.before().keySet()){var n=notes.remove(id);if(n!=null){remove(chunks,cell(n),id);remove(rawChunks,rawCell(n),id);if(n.holdGroup>=0)remove(groups,n.holdGroup,id);}}p.after().values().forEach(this::put);generation++;}
    Set<String> expand(Collection<String> ids){var out=new HashSet<String>();var gs=new HashSet<Integer>();for(String id:ids){var n=notes.get(id);if(n!=null&&n.holdGroup>=0){if(gs.add(n.holdGroup))out.addAll(groups.get(n.holdGroup));}else out.add(id);}return out;}
    Plan plan(Action action,Edit e){var c=subset();for(String id:expand(e.ids())){var n=notes.get(id);if(n!=null)c.notes.add(n);}return NoteWorkspace.plan(c,track,action,e);}
    List<Item> items(){return NoteWorkspace.items(notes.values(),track);}
}
