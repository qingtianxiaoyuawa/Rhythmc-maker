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
