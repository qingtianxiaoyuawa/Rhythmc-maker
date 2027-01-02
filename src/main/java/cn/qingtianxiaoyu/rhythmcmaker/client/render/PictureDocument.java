package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.*;

/** Immutable drawing snapshots. Dragging only records a single undo, even when changing several axes. */
final class PictureDocument {
    private record State(List<Item> items, int selected) {}
    private final Deque<State> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final List<Item> original;
    private State current, before;
    private Plan plan;
    private Bounds selectionBounds;
    PictureDocument(List<Item> items) {
        original = List.copyOf(items);
        restore(new State(original, -1));
    }
    boolean dirty() { return !original.equals(current.items); }
    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }
    List<Item> items() { return current.items; }
    int index() { return current.selected; }
    Item selected() { return index() < 0 ? null : items().get(index()); }
    List<Quad> quads() { return plan == null ? List.of() : plan.quads(); }
    Bounds selectedBounds() {
        if (index() < 0) return null;
        if (selectionBounds == null) selectionBounds = measure(quads(), index());
        return selectionBounds;
    }
    Bounds bounds() { return plan == null ? null : plan.bounds(); }

    /** Local axes follow the object, including text and rotated strokes. */
    record Frame(Point centre, Bounds box, double radians) {
        static Frame of(Item item) {
            var plain=new Item(item.kind(),item.points(),item.rgba(),item.width(),item.fill(),0,item.glyphs(),null,item.aspect());
            return new Frame(item.centre(),plan(List.of(plain)).bounds(),Math.toRadians(item.turn()%360));
        }
        Point world(double x,double y){
            double u=x-centre.x(),v=y-centre.y(),c=Math.cos(radians),s=Math.sin(radians);
            return centre.move(u*c-v*s,u*s+v*c);
        }
        Point handle(int x,int y,double margin){
            double u=(box.left()+box.right())*.5+x*((box.right()-box.left())*.5+margin);
            double v=(box.top()+box.bottom())*.5+y*((box.top()-box.bottom())*.5+margin);
            return world(u,v);
        }
        Item resize(Item item,int x,int y,double dx,double dy,boolean lock,boolean fromCentre) {
            double c=Math.cos(radians),s=Math.sin(radians);
            double w=box.right()-box.left(),h=box.top()-box.bottom();
            double k=fromCentre?2:1;
            double sx=1+k*x*(dx*c+dy*s)/w,sy=1+k*y*(dy*c-dx*s)/h;
            if(lock) sx=sy=x==0?sy:y==0?sx:(sx*w*w+sy*h*h)/(w*w+h*h);
            sx=Math.clamp(sx,.015,100);sy=Math.clamp(sy,.015,100);
            Item next=item.resize(sx,sy);
            if(fromCentre)return next;
            var fixed=handle(-x,-y,0);
            var after=of(next).handle(-x,-y,0);
            return next.move(fixed.x()-after.x(),fixed.y()-after.y());
        }
    }
    private Frame frame;
    private Item framed;
    Frame frame(){
        if(framed!=selected()){
            framed=selected();
            frame=framed==null?null:Frame.of(framed);
        }
        return frame;
    }
    int hit(double x, double y, double margin) {
        var quads = quads();
        for (int i = quads.size() - 1; i >= 0; i--) {
            var q = quads.get(i);
            if (q.contains(x,y,margin)) return q.owner();
        }
        return -1;
    }
    private void restore(State next) {
        var nextPlan = next.items.isEmpty() ? null : plan(next.items);
        selectionBounds = null;
        plan = nextPlan;
        current = next;
    }
    void begin() { if (before == null) before = current; }
    void finish() {
        if (before != null && !before.items.equals(items())) {
            if (undo.size() == 80) undo.removeLast();
            undo.push(before);
            redo.clear();
        }
        before = null;
    }
    void cancel() {
        if (before != null) restore(before);
        before = null;
    }
    void undo() {
        finish();
        if (!undo.isEmpty()) { redo.push(current); restore(undo.pop()); }
    }
    void redo() {
        finish();
        if (!redo.isEmpty()) { undo.push(current); restore(redo.pop()); }
    }
    void select(int index) {
        if (index < -1 || index >= items().size()) return;
        finish();
        if (current.selected != index) {
            current = new State(items(), index);
            selectionBounds = null;
        }
    }
    private void change(List<Item> next, int index) {
        boolean instant = before == null;
        State old = current;
        restore(new State(List.copyOf(next), index));
        if (instant) { before = old; finish(); }
    }
    void add(Item item) {
        var next = new ArrayList<>(items());
        next.add(item);
        change(next, next.size() - 1);
    }
    void update(Item item) {
        if (index() < 0 || selected().equals(item)) return;
        var next = new ArrayList<>(items());
        next.set(index(), item);
        change(next, index());
    }
    void duplicate() {
        if (selected() != null) add(selected().move(.12,-.12));
    }
    void delete() {
        if (index() < 0) return;
        var next = new ArrayList<>(items());
        next.remove(index());
        change(next, -1);
    }
    void order(int shift) {
        int destination = index() + shift;
        if (index() < 0 || destination < 0 || destination >= items().size()) return;
        var next = new ArrayList<>(items());
        next.add(destination, next.remove(index()));
        change(next, destination);
    }
}
