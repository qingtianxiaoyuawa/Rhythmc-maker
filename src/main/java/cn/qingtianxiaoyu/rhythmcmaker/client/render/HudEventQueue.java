package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

final class HudEventQueue {
    private static final long TOAST_LIFETIME_NANOS = 2_600_000_000L;
    private static final long PROGRESS_LINGER_NANOS = 500_000_000L;
    private static final long EXIT_DURATION_NANOS = 260_000_000L;
    static final int MAX_EVENTS = 8;
    private final LongSupplier nanoTime;
    private final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private long nextId;

    HudEventQueue() {
        this(System::nanoTime);
    }

    HudEventQueue(LongSupplier nanoTime) {
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    synchronized void toast(String title, String detail) {
        entries.addFirst(new Entry(++nextId, null, title, detail, -1));
        trim();
    }

    synchronized void progress(String key, String title, String detail, int percent) {
        for (Entry entry : entries) {
            if (key.equals(entry.key) && !entry.exiting && !entry.completed) {
                entry.title = title;
                entry.detail = detail;
                entry.progress = Math.max(0, Math.min(99, percent));
                return;
            }
        }
        entries.addFirst(new Entry(++nextId, key, title, detail, Math.max(0, Math.min(99, percent))));
        trim();
    }

    synchronized void completeProgress(String key) {
        completeProgress(key, null, null);
    }

    synchronized void completeProgress(String key, String successTitle, String successDetail) {
        for (Entry entry : entries) {
            if (key.equals(entry.key) && !entry.exiting && !entry.completed) {
                entry.progress = 100;
                if (successDetail != null) entry.detail = successDetail;
                entry.completed = true;
                entry.successTitle = successTitle;
                entry.successDetail = successDetail;
                return;
            }
        }
    }

    synchronized void cancelProgress(String key) {
        entries.removeIf(entry -> key.equals(entry.key));
    }

    synchronized List<Event> snapshot() {
        return snapshot(true);
    }

    synchronized List<Event> snapshot(boolean active) {
        long now = nanoTime.getAsLong();
        Iterator<Entry> iterator = entries.iterator();
        List<Entry> successToasts = new java.util.ArrayList<>();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            if (active && entry.key == null && entry.createdAt < 0L) entry.createdAt = now;
            if (active && entry.completed && entry.completedAt < 0L) entry.completedAt = now;
            if (active && !entry.exiting && (entry.key == null && now - entry.createdAt >= TOAST_LIFETIME_NANOS
                    || entry.completed && now - entry.completedAt >= PROGRESS_LINGER_NANOS)) {
                entry.exiting = true;
                entry.exitAt = now;
            } else if (entry.exiting && now - entry.exitAt >= EXIT_DURATION_NANOS) {
                String successTitle = entry.successTitle;
                String successDetail = entry.successDetail;
                iterator.remove();
                if (successTitle != null) successToasts.add(new Entry(++nextId, null, successTitle, successDetail, -1));
            }
        }
        for (int index = successToasts.size() - 1; index >= 0; index--) entries.addFirst(successToasts.get(index));
        trim();
        return entries.stream().limit(MAX_EVENTS)
                .map(entry -> new Event(entry.id, entry.title, entry.detail, entry.progress, entry.exiting))
                .toList();
    }

    synchronized void clear() {
        entries.clear();
    }

    private void trim() {
        while (entries.size() > MAX_EVENTS) {
            Entry removable = null;
            for (Iterator<Entry> iterator = entries.descendingIterator(); iterator.hasNext();) {
                Entry candidate = iterator.next();
                if (candidate.key == null || candidate.completed || candidate.exiting) {
                    removable = candidate;
                    iterator.remove();
                    break;
                }
            }
            if (removable == null) entries.removeLast();
        }
    }

    record Event(long id, String title, String detail, int progress, boolean exiting) { }

    private static final class Entry {
        private final long id;
        private final String key;
        private String title;
        private String detail;
        private int progress;
        private long createdAt = -1L;
        private long completedAt = -1L;
        private long exitAt;
        private boolean completed;
        private boolean exiting;
        private String successTitle;
        private String successDetail;

        private Entry(long id, String key, String title, String detail, int progress) {
            this.id = id;
            this.key = key;
            this.title = title;
            this.detail = detail;
            this.progress = progress;
        }
    }
}
