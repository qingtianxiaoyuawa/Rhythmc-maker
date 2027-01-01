// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/RmccReadBack.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.*;

/**
 * 回读自检：按 Reborn 反序列化规则把刚写出的 RMCC 读回运行时形态。
 * 规则来源：Reborn {@code File/Deserializers/*}（必填字段、事件不重叠、BPM 拍不重复、Track id 不重复、入场动画）
 * 与开局时 {@code EffectFactory} 的属性要求（用 {@link EffectRules#validateLegacy} 复核）。
 */
public final class RmccReadBack {
    public record Result(List<Track> tracks, List<Effect> effects, List<BPM> bpms, Map<String, NoteAnimation> animations,
                         List<Msg> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private final List<Msg> errors = new ArrayList<>();

    private RmccReadBack() {
    }

    public static Result read(String json) {
        return new RmccReadBack().parse(json);
    }

    private Result parse(String json) {
        JSONObject root;
        try {
            root = JSONObject.parse(json);
        } catch (RuntimeException e) {
            errors.add(Msg.of("charter.export.readback.badJson", e.getMessage()));
            return new Result(List.of(), List.of(), List.of(), Map.of(), errors);
        }
        return parse(root);
    }

    static Result read(JSONObject root) { return new RmccReadBack().parse(root); }

    private Result parse(JSONObject root) {
        List<BPM> bpms = meta(root.getJSONObject("meta"));
        Map<String, NoteAnimation> animations = animations(root.get("noteAnimations"));
        List<Track> tracks = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        JSONArray trackArray = root.getJSONArray("tracks");
        if (trackArray != null) {
            for (int i = 0; i < trackArray.size(); i++) {
                Track t = track(trackArray.getJSONObject(i), "tracks[" + i + "]", animations);
                if (t != null && !ids.add(t.id())) errors.add(Msg.of("charter.export.readback.trackIdDup", i, t.id()));
                if (t != null) tracks.add(t);
            }
        }
        List<Effect> effects = new ArrayList<>();
        JSONArray effectArray = root.getJSONArray("effects");
        if (effectArray != null) {
            for (int i = 0; i < effectArray.size(); i++) {
                Effect e = effect(effectArray.getJSONObject(i), "effects[" + i + "]", ids);
                if (e != null) effects.add(e);
            }
        }
        return new Result(tracks, effects, bpms, animations, List.copyOf(errors));
    }

    private List<BPM> meta(JSONObject meta) {
        if (meta == null) {
            errors.add(Msg.of("charter.export.readback.noMeta"));
            return List.of();
        }
        Object level = meta.get("level");
        if (!(level instanceof Number n) || !Double.isFinite(n.doubleValue())) errors.add(Msg.of("charter.export.readback.levelNotFinite"));
        Object initial = meta.get(InitialState.KEY);
        if (initial != null) {
            String badKey = initial instanceof JSONObject obj ? InitialState.invalidKey(obj) : InitialState.KEY;
            if (badKey != null) errors.add(Msg.of("charter.export.readback.initialStateInvalid", badKey));
        }
        JSONArray array = meta.getJSONArray("bpms");
        List<BPM> bpms = new ArrayList<>();
        if (array == null || array.isEmpty()) {
            errors.add(Msg.of("charter.export.readback.bpmsEmpty"));
            return bpms;
        }
        Set<Double> beats = new HashSet<>();
        for (int i = 0; i < array.size(); i++) {
            JSONObject b = array.getJSONObject(i);
            double beat = b.getDoubleValue("beat"), bpm = b.getDoubleValue("bpm");
            if (!b.containsKey("beat") || !b.containsKey("bpm") || !(bpm > 0)) errors.add(Msg.of("charter.export.readback.bpmInvalid", i));
            if (!beats.add(beat)) errors.add(Msg.of("charter.export.readback.bpmBeatDup", i));
            bpms.add(new BPM(beat, bpm));
        }
        return bpms;
    }

    private Map<String, NoteAnimation> animations(Object raw) {
        if (raw == null) return Map.of();
        if (!(raw instanceof JSONObject obj)) {
            errors.add(Msg.of("charter.export.readback.animationsNotObject"));
            return Map.of();
        }
        Map<String, NoteAnimation> map = new LinkedHashMap<>();
        for (String name : obj.keySet()) {
            try {
                JSONObject def = obj.getJSONObject(name);
                map.put(name, new NoteAnimation(keys(def.getJSONArray("positionOffset")),
                        keys(def.getJSONArray("rotationOffset")), keys(def.getJSONArray("scaleMultiplier"))));
            } catch (RuntimeException e) {
                errors.add(Msg.of("charter.export.readback.animationInvalid", name, e.getMessage()));
            }
        }
        return map;
    }

    private static List<NoteAnimation.Keyframe> keys(JSONArray array) {
        if (array == null) return null;
        List<NoteAnimation.Keyframe> list = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            JSONObject k = array.getJSONObject(i);
            JSONArray v = k.getJSONArray("value");
            list.add(new NoteAnimation.Keyframe(k.getDoubleValue("at"),
                    new NoteAnimation.Vec3(v.getDoubleValue(0), v.getDoubleValue(1), v.getDoubleValue(2)),
                    Easings.fromInt(k.getIntValue("easingType"))));
        }
        return list;
    }

    private Track track(JSONObject t, String path, Map<String, NoteAnimation> animations) {
        if (t == null || !(t.get("id") instanceof Number)) {
            errors.add(Msg.of("charter.export.readback.trackNoId", path));
            return null;
        }
        List<List<NumEvent>> channels = new ArrayList<>();
        for (int c = 0; c < ExportIr.CHANNELS; c++) channels.add(events(t.getJSONArray(ExportIr.CHANNEL_KEYS[c]),
                path + "." + ExportIr.CHANNEL_KEYS[c]));
        List<Note> notes = new ArrayList<>();
        JSONArray noteArray = t.getJSONArray("notes");
        if (noteArray != null) {
            for (int i = 0; i < noteArray.size(); i++) {
                Note n = note(noteArray.getJSONObject(i), path + ".notes[" + i + "]");
                if (n != null) notes.add(n);
            }
        }
        NoteAnimationBinding binding = null;
        JSONObject a = t.getJSONObject("noteAnimation");
        if (a != null) {
            String preset = a.getString("preset");
            Double start = a.containsKey("startOffsetBeats") ? a.getDouble("startOffsetBeats") : null;
            Double duration = a.containsKey("durationBeats") ? a.getDouble("durationBeats") : null;
            double s = start == null ? -4 : start, d = duration == null ? 1 : duration;
            if (preset == null || !animations.containsKey(preset)) errors.add(Msg.of("charter.export.readback.presetMissing", path));
            if (!(d > 0) || s + d > 1e-9) errors.add(Msg.of("charter.export.readback.presetOrder", path));
            binding = new NoteAnimationBinding(preset, start, duration,
                    a.containsKey("hideBeforeStart") ? a.getBoolean("hideBeforeStart") : null);
        }
        return new Track(t.getIntValue("id"), channels.get(0), channels.get(1), channels.get(2), channels.get(3),
                channels.get(4), channels.get(5), channels.get(6), channels.get(7), channels.get(8), channels.get(9),
                notes, binding);
    }

    private List<NumEvent> events(JSONArray array, String path) {
        List<NumEvent> list = new ArrayList<>();
        if (array == null) return list;
        for (int i = 0; i < array.size(); i++) {
            JSONObject e = array.getJSONObject(i);
            for (String key : List.of("startBeat", "endBeat", "startValue", "endValue")) {
                if (!(e.get(key) instanceof Number n) || !Double.isFinite(n.doubleValue())) {
                    errors.add(Msg.of("charter.export.readback.eventNotFinite", path, i, key));
                }
            }
            NumEvent ev = new NumEvent(e.getDoubleValue("startBeat"), e.getDoubleValue("endBeat"),
                    e.getDoubleValue("startValue"), e.getDoubleValue("endValue"), Easings.fromInt(e.getIntValue("easingType")));
            if (ev.endBeat() < ev.startBeat()) errors.add(Msg.of("charter.export.readback.eventEndBeforeStart", path, i));
            list.add(ev);
        }
        List<NumEvent> sorted = new ArrayList<>(list);
        sorted.sort(Comparator.comparingDouble(NumEvent::startBeat));
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i - 1).endBeat() > sorted.get(i).startBeat()) {
                errors.add(Msg.of("charter.export.readback.eventOverlap", path, Numbers.format(sorted.get(i).startBeat())));
                break;
            }
        }
        return sorted;
    }

    private Note note(JSONObject n, String path) {
        if (n == null || !(n.get("noteType") instanceof Number) || !(n.get("beat") instanceof Number)) {
            errors.add(Msg.of("charter.export.readback.noteMissingFields", path));
            return null;
        }
        int type = n.getIntValue("noteType");
        if (type < 0 || type > 3) errors.add(Msg.of("charter.export.readback.noteTypeRange", path));
        double[][] v = new double[3][];
        String[] keys = {"pos", "scale", "rotation"};
        for (int i = 0; i < 3; i++) {
            JSONArray a = n.getJSONArray(keys[i]);
            if (a == null || a.size() < 3) {
                errors.add(Msg.of("charter.export.readback.noteVec3", path, keys[i]));
                return null;
            }
            v[i] = new double[]{a.getDoubleValue(0), a.getDoubleValue(1), a.getDoubleValue(2)};
        }
        NoteAnimationOverride override = null;
        JSONObject a = n.getJSONObject("animation");
        if (a != null) override = new NoteAnimationOverride(a.getDoubleValue("delayBeats"), a.getBooleanValue("disabled"));
        return new Note(NoteType.fromType(type), n.getDoubleValue("beat"), v[0][0], v[0][1], v[0][2],
                (float) v[1][0], (float) v[1][1], (float) v[1][2], (float) v[2][0], (float) v[2][1], (float) v[2][2],
                n.containsKey("holdGroup") ? n.getIntValue("holdGroup") : -1, override);
    }

    private Effect effect(JSONObject e, String path, Set<Integer> trackIds) {
        if (e == null) {
            errors.add(Msg.of("charter.export.readback.effectNotObject", path));
            return null;
        }
        EffectType type;
        try {
            type = EffectType.valueOf(e.getString("effectType"));
        } catch (RuntimeException ex) {
            errors.add(Msg.of("charter.export.readback.effectTypeInvalid", path));
            return null;
        }
        JSONObject p = e.getJSONObject("properties") == null ? new JSONObject() : e.getJSONObject("properties");
        Msg error = rebornPropertyError(type, p, trackIds);
        if (error != null) errors.add(Msg.of("charter.export.readback.effectProp", path, type.name(), error));
        return new Effect(type, e.getDoubleValue("beat"), p);
    }

    /** Reborn 开局时 EffectFactory 会因为这些属性崩；SyncTrack 的 Track 范围按实际存在的 Track 判断。 */
    static Msg rebornPropertyError(EffectType type, JSONObject p, Set<Integer> trackIds) {
        if (type == EffectType.TEXT_DISPLAY_SYNC_TRACK) {
            Msg timing = EffectTiming.validate(type, p);
            if (timing != null) return timing;
            if (p.getString("id") == null || p.getString("id").isBlank()) return Msg.of("charter.export.readback.syncIdInvalid");
            if (!(p.get("track") instanceof Number n) || !trackIds.contains(n.intValue())) return Msg.of("charter.export.readback.syncTrackMissing");
            return null;
        }
        Msg legacy = EffectRules.validateLegacy(type, p);
        return legacy;
    }
}
