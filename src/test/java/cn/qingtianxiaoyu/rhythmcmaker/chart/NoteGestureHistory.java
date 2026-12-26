package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import java.util.*;

/** History stores only the touched notes, not an entire track. Both sides agree on gesture IDs. */
public final class NoteGestureHistory {
    private record Step(UUID id, NoteWorkspace.Plan plan) {}
    private final ArrayDeque<Step> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    public NoteGestureHistory fork() { var h=new NoteGestureHistory();h.undo.addAll(undo);h.redo.addAll(redo);return h; }
    public UUID top(boolean back){var s=(back?undo:redo).peek();return s==null?null:s.id;}
    public void add(UUID id,NoteWorkspace.Plan plan){
        redo.clear();undo.push(new Step(id,detached(plan)));int count=0,steps=0;
        for(var it=undo.iterator();it.hasNext();){var s=it.next();count+=s.plan.before().size()+s.plan.after().size();if(++steps>1&&count>100000)it.remove();}
        while(undo.size()>32)undo.removeLast();
    }
    public void advance(boolean back){(back?redo:undo).push((back?undo:redo).pop());}
    public NoteWorkspace.Plan recall(boolean back,UUID expected,Collection<Note> notes,int track){
        var step=(back?undo:redo).peek();if(step==null||!step.id.equals(expected))throw new IllegalArgumentException("撤销历史已变化");
        var p=back?NoteWorkspace.reverse(step.plan):step.plan;
        if(!matches(p,notes,track))throw new IllegalArgumentException("所选音符已被其他操作修改，不能覆盖它");
        return detached(p);
    }
    public static boolean matches(NoteWorkspace.Plan p,Collection<Note> notes,int track){
        Set<Integer> groups=new HashSet<>(); for(var map:List.of(p.before(),p.after())) for(var n:map.values())if(n.holdGroup>=0)groups.add(n.holdGroup);
        int found=0;for(var n:notes)if(n!=null && n.trackId==track && (p.before().containsKey(n.id)||p.after().containsKey(n.id)||groups.contains(n.holdGroup))){
            if(!NoteWorkspace.same(n,p.before().get(n.id)))return false;found++;
        }return found==p.before().size();
    }
    private static Map<String,Note> copies(Map<String,Note> m){var out=new LinkedHashMap<String,Note>();m.forEach((id,n)->out.put(id,NoteWorkspace.copy(n)));return out;}
    private static NoteWorkspace.Plan detached(NoteWorkspace.Plan p){return new NoteWorkspace.Plan(copies(p.before()),copies(p.after()));}
}
