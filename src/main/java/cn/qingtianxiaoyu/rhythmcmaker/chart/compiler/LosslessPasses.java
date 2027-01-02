// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/LosslessPasses.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.*;

/**
 * 所有档位都做的无损整理（设计 §5.2 K1/K2、§5.3 N1–N3、§5.4）。
 * 每个方法返回改动数，统计进报告。
 */
public final class LosslessPasses {
    static final double EPS = 1e-9;
    /** 最后一个使用者之后再留这么多拍的事件余量。 */
    static final double TAIL_MARGIN_BEATS = 4;

    private LosslessPasses() {
    }

    // ---------------------------------------------------------------- K1 事件规范化

    /** 规范化全部 Track 的全部通道；返回删掉 / 合并掉的事件数。 */
    public static int canonicalizeEvents(ExportIr ir) {
        Map<Integer, Double> lastUse = lastUseBeats(ir);
        int removed = 0;
        for (ExportIr.IrTrack t : ir.tracks) {
            double tail = lastUse.getOrDefault(t.id, Double.NEGATIVE_INFINITY);
            for (int c = 0; c < ExportIr.CHANNELS; c++) {
                List<NumEvent> before = t.channel(c);
                List<NumEvent> after = c == ExportIr.SPEED ? canonicalSpeed(before) : canonicalTransform(before, ExportIr.neutral(c));
                if (Double.isFinite(tail)) after = trimAfter(after, tail + TAIL_MARGIN_BEATS);
                removed += before.size() - after.size();
                before.clear();
                before.addAll(after);
            }
        }
        return removed;
    }

    /**
     * 平移 / 旋转 / 缩放通道：值在第一个事件前取默认值、空档保持上一个终值，
     * 所以「与当前保持值相同的常量事件」可以去掉；首尾相接、斜率相同的线性段合并。
     */
    static List<NumEvent> canonicalTransform(List<NumEvent> events, double neutral) {
        List<NumEvent> sorted = sortedFinite(events);
        List<NumEvent> out = new ArrayList<>();
        double held = neutral;
        for (NumEvent e : sorted) {
            NumEvent ev = normalizeConstant(e);
            if (isConstant(ev) && ev.startValue() == held) continue;
            if (!out.isEmpty()) {
                NumEvent merged = tryMerge(out.getLast(), ev);
                if (merged != null) {
                    out.set(out.size() - 1, merged);
                    held = merged.endValue();
                    continue;
                }
            }
            out.add(ev);
            held = ev.endValue();
        }
        return out;
    }

    /**
     * 速度通道：空档速度为 0、首事件之前按首值外推，所以常量事件不能删；
     * 只合并首尾相接的同值常量段 / 共线线性段，并删掉非首个的零长度事件（面积为 0）。
     */
    static List<NumEvent> canonicalSpeed(List<NumEvent> events) {
        List<NumEvent> sorted = sortedFinite(events);
        List<NumEvent> out = new ArrayList<>();
        for (NumEvent e : sorted) {
            NumEvent ev = normalizeConstant(e);
            if (!out.isEmpty() && ev.endBeat() - ev.startBeat() <= EPS) continue;
            if (!out.isEmpty()) {
                NumEvent merged = tryMerge(out.getLast(), ev);
                if (merged != null) {
                    out.set(out.size() - 1, merged);
                    continue;
                }
            }
            out.add(ev);
        }
        // 首个是零长度、后面紧接着同值事件时也可去掉（外推值不变）
        if (out.size() >= 2 && out.get(0).endBeat() - out.get(0).startBeat() <= EPS
                && out.get(0).startValue() == out.get(1).startValue()
                && Math.abs(out.get(1).startBeat() - out.get(0).startBeat()) <= EPS) {
            out.removeFirst();
        }
        return out;
    }

    /** 截掉起点在 {@code limit} 之后的事件（之前的值保持，没有人再读）。 */
    static List<NumEvent> trimAfter(List<NumEvent> events, double limit) {
        List<NumEvent> out = new ArrayList<>(events.size());
        for (NumEvent e : events) if (e.startBeat() <= limit || out.isEmpty()) out.add(e);
        return out;
    }

    private static List<NumEvent> sortedFinite(List<NumEvent> events) {
        List<NumEvent> list = new ArrayList<>();
        for (NumEvent e : events) {
            if (Double.isFinite(e.startBeat()) && Double.isFinite(e.endBeat())
                    && Double.isFinite(e.startValue()) && Double.isFinite(e.endValue())) list.add(e);
        }
        list.sort(Comparator.comparingDouble(NumEvent::startBeat));
        return list;
    }

    static boolean isConstant(NumEvent e) {
        return e.startValue() == e.endValue();
    }

    /** 常量事件的缓动无意义，统一成 LINEAR 方便比较与合并。 */
    private static NumEvent normalizeConstant(NumEvent e) {
        Easings easing = e.easing() == null ? Easings.LINEAR : e.easing();
        if (isConstant(e) && easing != Easings.LINEAR) {
            return new NumEvent(e.startBeat(), e.endBeat(), e.startValue(), e.endValue(), Easings.LINEAR);
        }
        return easing == e.easing() ? e : new NumEvent(e.startBeat(), e.endBeat(), e.startValue(), e.endValue(), easing);
    }

    /** 首尾相接、值连续、同为线性且斜率相同 ⇒ 合成一段；否则 null。 */
    static NumEvent tryMerge(NumEvent a, NumEvent b) {
        if (Math.abs(a.endBeat() - b.startBeat()) > EPS) return null;
        if (a.endValue() != b.startValue()) return null;
        if (a.easing() != Easings.LINEAR || b.easing() != Easings.LINEAR) return null;
        double la = a.endBeat() - a.startBeat(), lb = b.endBeat() - b.startBeat();
        if (la <= EPS || lb <= EPS) {
            // 零长度段只在两边都是同一个常量时才吞掉
            if (isConstant(a) && isConstant(b) && a.startValue() == b.startValue()) {
                return new NumEvent(a.startBeat(), Math.max(a.endBeat(), b.endBeat()), a.startValue(), b.endValue(), Easings.LINEAR);
            }
            return null;
        }
        double sa = (a.endValue() - a.startValue()) / la, sb = (b.endValue() - b.startValue()) / lb;
        double scale = Math.max(1e-12, Math.max(Math.abs(sa), Math.abs(sb)));
        if (Math.abs(sa - sb) > 1e-9 * scale) return null;
        return new NumEvent(a.startBeat(), b.endBeat(), a.startValue(), b.endValue(), Easings.LINEAR);
    }

    /** 每个 Track 最后一次被用到的拍：最后一个音符、最后一段 SyncTrack 的结束。 */
    static Map<Integer, Double> lastUseBeats(ExportIr ir) {
        Map<Integer, Double> last = new HashMap<>();
        for (ExportIr.IrTrack t : ir.tracks) {
            double m = Double.NEGATIVE_INFINITY;
            for (ExportIr.IrNote n : t.notes) m = Math.max(m, n.note().beat());
            if (Double.isFinite(m)) last.put(t.id, m);
        }
        for (ExportIr.IrEffect e : ir.effects) {
            if (e.type != EffectType.TEXT_DISPLAY_SYNC_TRACK || !e.props.containsKey("track")) continue;
            int id = e.props.getIntValue("track");
            double end = e.props.containsKey("durationBeats") ? e.beat + e.props.getDoubleValue("durationBeats")
                    : syncEnd(ir, e);
            last.merge(id, end, Math::max);
        }
        return last;
    }

    /** 没写时长的 SyncTrack：持续到同 id 的移除 / 解除同步，找不到就到曲尾。 */
    private static double syncEnd(ExportIr ir, ExportIr.IrEffect sync) {
        String id = sync.id();
        boolean after = false;
        for (ExportIr.IrEffect e : ir.effects) {
            if (e == sync) {
                after = true;
                continue;
            }
            if (after && Objects.equals(e.id(), id) && (e.type == EffectType.TEXT_DISPLAY_REMOVE
                    || e.type == EffectType.TEXT_DISPLAY_DESYNC_TRACK)) return e.beat;
        }
        return Math.max(ir.endBeat, sync.beat);
    }

    // ---------------------------------------------------------------- K2 删除无引用 Track

    /** 没有音符、也没有 SyncTrack 引用的 Track 删除，HIDE_NOTES 里同步去掉；返回删掉的 Track 数。 */
    public static int pruneTracks(ExportIr ir) {
        Set<Integer> synced = new HashSet<>();
        for (ExportIr.IrEffect e : ir.effects) {
            if (e.type == EffectType.TEXT_DISPLAY_SYNC_TRACK && e.props.containsKey("track")) {
                synced.add(e.props.getIntValue("track"));
            }
        }
        Set<Integer> removed = new HashSet<>();
        ir.tracks.removeIf(t -> {
            boolean dead = t.notes.isEmpty() && !synced.contains(t.id);
            if (dead) removed.add(t.id);
            return dead;
        });
        if (!removed.isEmpty()) {
            for (ExportIr.IrEffect e : ir.effects) {
                if (e.type != EffectType.HIDE_NOTES) continue;
                JSONArray ids = e.props.getJSONArray("tracks");
                if (ids == null) continue;
                if (ids.isEmpty()) continue;
                ids.removeIf(v -> v instanceof Number n && removed.contains(n.intValue()));
                // 交集门（见 HideNotesRule）：Track 列表被清空、类型列表还在时，这条效果会从
                // 「只藏这些轨道上的某些类型」放大成「所有轨道上的这些类型都藏」。被删的 Track 本来
                // 就没有音符，原状态什么都不藏，所以落回复位（两空 = 重新显示全部）才是同义改写。
                JSONArray types = e.props.getJSONArray("noteTypes");
                if (ids.isEmpty() && types != null && !types.isEmpty()) {
                    e.props.put("noteTypes", new JSONArray());
                }
            }
        }
        return removed.size();
    }

    // ---------------------------------------------------------------- §5.4 特效

    /** 剥 `_` 键、删曲终之后的特效、折叠重复状态、按拍稳定排序；返回删掉的特效数。 */
    public static int cleanEffects(ExportIr ir, Diagnostic.Sink sink) {
        int before = ir.effects.size();
        for (ExportIr.IrEffect e : ir.effects) {
            e.props.keySet().removeIf(k -> k.startsWith(EffectRules.EDITOR_KEY_PREFIX));
        }
        ir.effects.removeIf(e -> {
            boolean late = e.beat > ir.songEndBeat + EPS;
            if (late && e.type != EffectType.TEXT_DISPLAY_REMOVE && e.type != EffectType.REMOVE_HOLOGRAM) {
                sink.warn("EFFECT_AFTER_END", e.origin, e.beat, Msg.of("charter.export.pass.lossless.effectAfterEnd"));
            }
            return late;
        });
        ir.effects.sort(Comparator.comparingDouble(e -> e.beat));
        for (ExportIr.IrEffect e : ir.effects) {
            // 原版把 0..3 的文字透明度当成不透明：作者要的是「透明」，改成最低可见值 4
            if (e.type == EffectType.TEXT_DISPLAY_EFFECT && "OPACITY".equals(e.subType())
                    && e.props.getFloatValue("targetOpacity") >= 0 && e.props.getFloatValue("targetOpacity") < 4) {
                e.props.put("targetOpacity", 4);
            }
        }
        // The opening state is still separate from the event stream at this pass.
        InitialState opening = ir.meta == null ? InitialState.NONE
                : InitialState.fromJson(ir.meta.getJSONObject(InitialState.KEY));
        String glow = Objects.requireNonNullElse(opening.glowColor(), "WHITE");
        String hide = "[]|[]";
        List<ExportIr.IrEffect> kept = new ArrayList<>(ir.effects.size());
        for (ExportIr.IrEffect e : ir.effects) {
            if (e.type == EffectType.GLOW_COLOR) {
                String color = e.props.getString("color");
                if (Objects.equals(color, glow)) continue;
                glow = color;
            } else if (e.type == EffectType.HIDE_NOTES) {
                String state = sortedKey(e.props.getJSONArray("noteTypes")) + "|" + sortedKey(e.props.getJSONArray("tracks"));
                if (state.equals(hide)) continue;
                hide = state;
            }
            kept.add(e);
        }
        ir.effects.clear();
        ir.effects.addAll(kept);
        return before - ir.effects.size();
    }

    private static String sortedKey(JSONArray array) {
        if (array == null) return "[]";
        List<String> items = new ArrayList<>();
        for (Object o : array) items.add(String.valueOf(o));
        Collections.sort(items);
        return items.toString();
    }

    // ---------------------------------------------------------------- §5.3 音符

    /** holdGroup 紧凑重编号、入场动画清理、（可选）删除完全重复的音符；返回改动数。 */
    public static int cleanNotes(ExportIr ir, boolean removeDuplicates, Diagnostic.Sink sink) {
        int changes = 0;
        for (ExportIr.IrTrack t : ir.tracks) {
            Map<Integer, Integer> groups = new HashMap<>();
            Set<Note> seen = new HashSet<>();
            List<ExportIr.IrNote> out = new ArrayList<>(t.notes.size());
            for (ExportIr.IrNote irNote : t.notes) {
                Note n = irNote.note();
                // Include HOLD identity and per-note entrance settings in exact equality.
                if (!seen.add(n)) {
                    sink.warn("DUPLICATE_NOTE", irNote.origin(), n.beat(),
                            removeDuplicates ? Msg.of("charter.export.pass.lossless.duplicateRemoved")
                                    : Msg.of("charter.export.pass.lossless.duplicateKept"));
                    if (removeDuplicates) {
                        ir.removedNoteOrigins.add(irNote.origin());
                        changes++;
                        continue;
                    }
                }
                int group = n.holdGroup() < 0 ? -1 : groups.computeIfAbsent(n.holdGroup(), g -> groups.size());
                NoteAnimationOverride animation = cleanOverride(t.animation, n.animation());
                if (group != n.holdGroup() || !Objects.equals(animation, n.animation())) {
                    changes++;
                    n = new Note(n.noteType(), n.beat(), n.posX(), n.posY(), n.posZ(),
                            n.scaleX(), n.scaleY(), n.scaleZ(), n.rotationX(), n.rotationY(), n.rotationZ(),
                            group, animation);
                }
                out.add(irNote.withNote(n));
            }
            t.notes.clear();
            t.notes.addAll(out);
        }
        changes += cleanAnimationDefinitions(ir);
        return changes;
    }

    /** 没有绑定的 Track 上覆盖无效；延迟预先截断到上限；默认值省略。 */
    static NoteAnimationOverride cleanOverride(NoteAnimationBinding binding, NoteAnimationOverride override) {
        if (override == null || binding == null) return null;
        if (override.disabled()) return new NoteAnimationOverride(0, true);
        double start = binding.startOffsetBeats() == null ? -4 : binding.startOffsetBeats();
        double duration = binding.durationBeats() == null ? 1 : binding.durationBeats();
        double limit = Math.max(0, -(start + duration));
        double delay = Math.min(Math.max(0, override.delayBeats()), limit);
        return delay <= 0 ? null : new NoteAnimationOverride(delay, false);
    }

    /** 删除没人用的定义，合并内容完全相同的定义；返回改动数。 */
    static int cleanAnimationDefinitions(ExportIr ir) {
        Map<NoteAnimation, String> canonical = new HashMap<>();
        Map<String, String> rename = new HashMap<>();
        for (Map.Entry<String, NoteAnimation> e : ir.noteAnimations.entrySet()) {
            String first = canonical.putIfAbsent(e.getValue(), e.getKey());
            rename.put(e.getKey(), first == null ? e.getKey() : first);
        }
        Set<String> used = new HashSet<>();
        int changes = 0;
        for (ExportIr.IrTrack t : ir.tracks) {
            if (t.animation == null) continue;
            String target = rename.getOrDefault(t.animation.preset(), t.animation.preset());
            if (!target.equals(t.animation.preset())) {
                t.animation = new NoteAnimationBinding(target, t.animation.startOffsetBeats(),
                        t.animation.durationBeats(), t.animation.hideBeforeStart());
                changes++;
            }
            used.add(target);
        }
        int before = ir.noteAnimations.size();
        ir.noteAnimations.keySet().retainAll(used);
        return changes + before - ir.noteAnimations.size();
    }

    /** 测试 / 报告用：深拷贝一个 JSONObject 列表的 id 集合。 */
    static Set<String> ids(List<ExportIr.IrEffect> effects, EffectType type) {
        Set<String> set = new LinkedHashSet<>();
        for (ExportIr.IrEffect e : effects) if (e.type == type && e.id() != null) set.add(e.id());
        return set;
    }

    static JSONObject copy(JSONObject o) {
        return JsonValues.deepCopy(o);
    }
}
