package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import java.util.ArrayList;
import java.util.List;

public final class EffectEditorLayout {
    public EffectEditorLayout second;
    public List<EffectClips.Group> groups;
    public List<Track> tracks = new ArrayList<>();
    public List<Position> positions = new ArrayList<>();
    public List<KeyframePosition> keyframes = new ArrayList<>();

    /** Isolate authoring and compiled copies so a live edit cannot alter a pending save. */
    public EffectEditorLayout copy() {
        var result = new EffectEditorLayout();
        if (second != null) result.second = second.copy();
        result.tracks = detached(tracks, Track::copy);
        result.positions = detached(positions, p -> new Position(p.trackId, p.beat, p.denominator));
        result.keyframes = detached(keyframes, p -> new KeyframePosition(
                p.eventIndex, p.channelIndex, p.keyframeIndex, p.beat, p.denominator));
        result.groups = detached(groups, g -> new EffectClips.Group(
                g.first(), g.draft() == null ? null : g.draft().deepCopy(),
                detached(g.events(), com.google.gson.JsonObject::deepCopy), g.bundle()));
        return result;
    }

    private static <T> List<T> detached(List<T> source, java.util.function.Function<T, T> copy) {
        if (source == null) return null;
        List<T> result = new ArrayList<>(source.size());
        for (T item : source) result.add(item == null ? null : copy.apply(item));
        return result;
    }

    public static final class KeyframePosition {
        public int eventIndex;
        public int channelIndex;
        public int keyframeIndex;
        public double beat;
        public int denominator;

        public KeyframePosition() {
        }

        public KeyframePosition(int eventIndex, int channelIndex, int keyframeIndex, double beat, int denominator) {
            this.eventIndex = eventIndex;
            this.channelIndex = channelIndex;
            this.keyframeIndex = keyframeIndex;
            this.beat = beat;
            this.denominator = denominator;
        }
    }

    public static final class Track {
        public String id;
        public String type;

        public String alias;
        public boolean locked, expanded;
        public Boolean picture;
        public boolean drawing(){return Boolean.TRUE.equals(picture)&&TextCompound.TEXT.equals(type);}
        public int height;
        public boolean categoryClosed;
        public int foldedVectors;

        public Track copy(){
            var copy=new Track(id,type);
            copy.alias=alias;copy.locked=locked;copy.expanded=expanded;copy.picture=picture;
            copy.height=height;copy.categoryClosed=categoryClosed;copy.foldedVectors=foldedVectors;
            return copy;
        }

        public Track() {
        }

        public Track(String id, String type) {
            this.id = id;
            this.type = type;
        }
    }

    public static final class Position {
        public String trackId;
        public double beat;
        public int denominator;

        public Position() {
        }

        public Position(String trackId, double beat, int denominator) {
            this.trackId = trackId;
            this.beat = beat;
            this.denominator = denominator;
        }

        public String label() {
            int beatIndex = (int) Math.floor(beat);
            int safeDenominator = Math.max(1, Math.min(32, denominator));
            long numerator = Math.round((beat - beatIndex) * safeDenominator);
            if (numerator >= safeDenominator) {
                beatIndex++;
                numerator = 0;
            }
            return "Beat " + (beatIndex + 1) + " + " + numerator + "/" + safeDenominator;
        }
    }
}
