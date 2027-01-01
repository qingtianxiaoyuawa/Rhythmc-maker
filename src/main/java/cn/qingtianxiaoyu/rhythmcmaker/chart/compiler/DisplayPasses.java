// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/DisplayPasses.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;

/**
 * 文字展示的标准档优化（设计 §5.1）：T4 文字压缩、T5 无效特效 / 看不见的展示、T1 SyncTrack → FRAME、T6 id 缩短。
 */
public final class DisplayPasses {
    /** FRAME 段数达到移动 tick 数的这个比例就不降级（几乎每 tick 一段，不划算）。 */
    static final double FRAME_COST_RATIO = 0.8;

    private DisplayPasses() {
    }

    // ---------------------------------------------------------------- T4

    public static int compactTexts(ExportIr ir) {
        int changed = 0;
        for (ExportIr.IrEffect e : ir.effects) {
            boolean create = e.type == EffectType.TEXT_DISPLAY;
            boolean text = e.type == EffectType.TEXT_DISPLAY_EFFECT && "TEXT".equals(e.subType());
            if (!create && !text) continue;
            String before = e.props.getString("text");
            String after = TextCompaction.compact(before);
            if (before != null && !before.equals(after)) {
                e.props.put("text", after);
                changed += before.length() - after.length();
            }
        }
        return changed;
    }

    // ---------------------------------------------------------------- T5

    /** 删除看不见的展示（文字空白且始终无背景）、零长度存活、与当前值相同的设置；返回删掉的特效数。 */
    public static int removeDeadDisplayEffects(ExportIr ir) {
        int before = ir.effects.size();
        Map<String, List<ExportIr.IrEffect>> byId = DisplaySim.byId(ir.effects);
        Set<ExportIr.IrEffect> drop = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Map.Entry<String, List<ExportIr.IrEffect>> entry : byId.entrySet()) {
            // Paper creates a display with the game's default background.
            // Preserve even an explicit fully transparent first-frame colour.
            if (CanvasPicture.part(entry.getKey())) continue;
            List<ExportIr.IrEffect> fx = entry.getValue();
            if (invisible(fx)) {
                drop.addAll(fx);
                continue;
            }
            // 零长度存活：同拍创建又移除（创建前必须没有存活的同 id 展示，否则这个移除结束的是前一段）
            for (int i = 0; i + 1 < fx.size(); i++) {
                ExportIr.IrEffect a = fx.get(i), b = fx.get(i + 1);
                boolean fresh = i == 0 || fx.get(i - 1).type == EffectType.TEXT_DISPLAY_REMOVE;
                if (fresh && a.type == EffectType.TEXT_DISPLAY && b.type == EffectType.TEXT_DISPLAY_REMOVE && b.beat - a.beat < 1e-9) {
                    drop.add(a);
                    drop.add(b);
                }
            }
            // 与当前值相同的设置
            Integer opacity = null, background = null;
            Boolean shadow = null;
            String text = null;
            for (ExportIr.IrEffect e : fx) {
                if (drop.contains(e)) continue;
                if (e.type == EffectType.TEXT_DISPLAY) {
                    // 创建效果自带的静态外观：后面的同类子效果与它相同才删
                    opacity = e.props.containsKey("opacity") ? e.props.getIntValue("opacity") : 255;
                    background = e.props.containsKey("background") ? e.props.getIntValue("background") : 0;
                    shadow = e.props.getBooleanValue("shadowed");
                    text = e.props.getString("text");
                } else if (e.type == EffectType.TEXT_DISPLAY_REMOVE) {
                    opacity = background = null;
                    shadow = null;
                    text = null;
                } else if (e.type == EffectType.TEXT_DISPLAY_EFFECT) {
                    String type = e.subType();
                    if ("OPACITY".equals(type)) {
                        int v = ((int) e.props.getFloatValue("targetOpacity")) & 0xff;
                        if (opacity != null && opacity == v) drop.add(e);
                        opacity = v;
                    } else if ("BACKGROUND_COLOR".equals(type)) {
                        JSONArray c = e.props.getJSONArray("color");
                        int v = c == null ? 0 : (c.getIntValue(3) & 0xff) << 24 | (c.getIntValue(0) & 0xff) << 16
                                | (c.getIntValue(1) & 0xff) << 8 | (c.getIntValue(2) & 0xff);
                        if (background != null && background == v) drop.add(e);
                        background = v;
                    } else if ("SHADOW".equals(type)) {
                        boolean v = e.props.getBooleanValue("shadowed");
                        if (shadow != null && shadow == v) drop.add(e);
                        shadow = v;
                    } else if ("TEXT".equals(type)) {
                        String v = e.props.getString("text");
                        if (text != null && text.equals(v)) drop.add(e);
                        text = v;
                    } else if ("FRAME".equals(type)) {
                        opacity = background = null;
                    }
                }
            }
        }
        ir.effects.removeIf(drop::contains);
        return before - ir.effects.size();
    }

    private static boolean invisible(List<ExportIr.IrEffect> fx) {
        for (ExportIr.IrEffect e : fx) {
            JSONObject p = e.props;
            if (e.type == EffectType.TEXT_DISPLAY || (e.type == EffectType.TEXT_DISPLAY_EFFECT && "TEXT".equals(e.subType()))) {
                String t = p.getString("text");
                if (t != null && !blank(t)) return false;
                if (e.type == EffectType.TEXT_DISPLAY && (p.getIntValue("background") >>> 24) != 0) return false;
            }
            if (e.type == EffectType.TEXT_DISPLAY_EFFECT && "BACKGROUND_COLOR".equals(e.subType())) {
                JSONArray c = p.getJSONArray("color");
                if (c != null && c.size() >= 4 && c.getIntValue(3) != 0) return false;
            }
            if (e.type == EffectType.TEXT_DISPLAY_EFFECT && "FRAME".equals(e.subType())) {
                if (alpha(p.getJSONObject("from")) || alpha(p.getJSONObject("to"))) return false;
            }
        }
        return true;
    }

    private static boolean alpha(JSONObject state) {
        return state != null && (state.getIntValue("background") >>> 24) != 0;
    }

    static boolean blank(String text) {
        for (int i = 0; i < text.length(); i++) if (!TextCompaction.blank(text.charAt(i))) return false;
        return true;
    }

    // ---------------------------------------------------------------- T1

    /** 每段 SyncTrack 窗口降级成 FRAME 链；返回降级的窗口数。 */
    public static int lowerSyncToFrames(ExportIr ir, ExportOptions options, ChartSim sim, List<Msg> log) {
        Map<Integer, Track> tracks = new HashMap<>();
        for (ExportIr.IrTrack t : ir.tracks) tracks.put(t.id, t.toTrack());
        FrameFitter.Tolerance tol = FrameFitter.Tolerance.of(options);
        int lowered = 0, kept = 0, frames = 0;
        List<ExportIr.IrEffect> syncs = new ArrayList<>();
        for (ExportIr.IrEffect e : ir.effects) if (e.type == EffectType.TEXT_DISPLAY_SYNC_TRACK) syncs.add(e);
        // 同 id 列表只建一次、就地更新；全局列表在最后一次性重建
        Map<String, List<ExportIr.IrEffect>> byId = DisplaySim.byId(ir.effects);
        Set<ExportIr.IrEffect> drop = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<ExportIr.IrEffect, List<ExportIr.IrEffect>> chains = new IdentityHashMap<>();
        for (ExportIr.IrEffect sync : syncs) {
            String id = sync.id();
            List<ExportIr.IrEffect> fx = byId.get(id);
            if (fx == null) continue;
            double a = sync.beat;
            double b = windowEnd(fx, sync, ir.endBeat);
            if (!(b > a)) continue;
            int ticks = sim.ticksBetween(a, b);
            List<FrameFitter.Sample> samples = new ArrayList<>(ticks + 1);
            double msA = sim.ms(a);
            for (int k = 0; k <= ticks; k++) {
                double beat = k == ticks ? b - 1e-9 : sim.beat(msA + k * ChartSim.TICK_MS);
                DisplaySim.State s = DisplaySim.at(fx, beat, tracks::get, sim);
                if (!s.alive()) break;
                samples.add(new FrameFitter.Sample(k == ticks ? b : beat, s.matrix(), s.opacity(), s.background()));
            }
            if (samples.size() < 2) continue;
            List<FrameFitter.Segment> segments = FrameFitter.fit(samples, tol);
            if (segments.size() > 10 && segments.size() >= FRAME_COST_RATIO * samples.size()) {
                kept++;
                continue;
            }
            // 删掉 SyncTrack 和窗口内的透明度 / 背景（并进 FRAME），在 SyncTrack 原位置插入 FRAME 链
            fx.removeIf(e -> {
                boolean folded = e != sync && e.type == EffectType.TEXT_DISPLAY_EFFECT
                        && ("OPACITY".equals(e.subType()) || "BACKGROUND_COLOR".equals(e.subType()))
                        && e.beat >= a - 1e-9 && e.beat < b - 1e-9;
                if (folded) drop.add(e);
                return folded;
            });
            int index = fx.indexOf(sync);
            fx.remove(index);
            List<ExportIr.IrEffect> chain = new ArrayList<>();
            JSONObject lastStatic = null;
            for (int i = 0; i < segments.size(); i++) {
                FrameFitter.Segment seg = segments.get(i);
                FrameFitter.Sample sa = samples.get(seg.from()), sb = samples.get(seg.to());
                boolean still = DisplaySim.deviation(sa.matrix(), sb.matrix()) <= 1e-6 && sa.opacity() == sb.opacity()
                        && sa.background() == sb.background();
                double span = Math.max(1e-6, sb.beat() - sa.beat());
                if (still && lastStatic != null && samePose(lastStatic.getJSONObject("from"), sa)) {
                    lastStatic.put("spanBeats", round(lastStatic.getDoubleValue("spanBeats") + span));
                    continue;
                }
                JSONObject p = new JSONObject();
                p.put("id", id);
                p.put("type", "FRAME");
                p.put("spanBeats", round(span));
                p.put("snap", i == 0);
                p.put("from", FrameFitter.state(sa.matrix(), sa.opacity(), sa.background()));
                if (!still) p.put("to", FrameFitter.state(sb.matrix(), sb.opacity(), sb.background()));
                chain.add(new ExportIr.IrEffect(EffectType.TEXT_DISPLAY_EFFECT, sa.beat(), p, sync.origin));
                lastStatic = still ? p : null;
            }
            fx.addAll(index, chain);
            chains.put(sync, chain);
            frames += chain.size();
            lowered++;
        }
        if (!chains.isEmpty()) {
            List<ExportIr.IrEffect> rebuilt = new ArrayList<>(ir.effects.size() + frames);
            for (ExportIr.IrEffect e : ir.effects) {
                List<ExportIr.IrEffect> chain = chains.get(e);
                if (chain != null) rebuilt.addAll(chain);
                else if (!drop.contains(e)) rebuilt.add(e);
            }
            ir.effects.clear();
            ir.effects.addAll(rebuilt);
        }
        ir.effects.sort(Comparator.comparingDouble(e -> e.beat));
        if (lowered + kept > 0) {
            log.add(kept > 0
                    ? Msg.of("charter.export.pass.display.loweredKept", lowered, frames, kept)
                    : Msg.of("charter.export.pass.display.lowered", lowered, frames));
        }
        return lowered;
    }

    private static boolean samePose(JSONObject from, FrameFitter.Sample s) {
        JSONObject other = FrameFitter.state(s.matrix(), s.opacity(), s.background());
        return from != null && from.equals(other);
    }

    /** SyncTrack 窗口结束：时长 / 同 id 的移除或解除同步 / 下一次 SyncTrack，取最早的。 */
    static double windowEnd(List<ExportIr.IrEffect> fx, ExportIr.IrEffect sync, double chartEnd) {
        double end = sync.props.containsKey("durationBeats") ? sync.beat + sync.props.getDoubleValue("durationBeats")
                : Double.POSITIVE_INFINITY;
        boolean after = false;
        for (ExportIr.IrEffect e : fx) {
            if (e == sync) {
                after = true;
                continue;
            }
            if (!after) continue;
            if (e.type == EffectType.TEXT_DISPLAY_REMOVE || e.type == EffectType.TEXT_DISPLAY_DESYNC_TRACK
                    || e.type == EffectType.TEXT_DISPLAY_SYNC_TRACK || e.type == EffectType.TEXT_DISPLAY
                    || (e.type == EffectType.TEXT_DISPLAY_EFFECT && ("FRAME".equals(e.subType())
                    || "LINEAR_TRANSFORMATION".equals(e.subType())))) {
                end = Math.min(end, e.beat);
                break;
            }
        }
        return Math.min(end, Math.max(chartEnd, sync.beat));
    }

    static double round(double v) {
        return Math.round(v * 1e6) / 1e6;
    }

    // ---------------------------------------------------------------- T6

    /** 文字展示 / 全息 id 改成短码；返回改名个数。 */
    public static int shortenIds(ExportIr ir) {
        Map<String, String> displays = new LinkedHashMap<>(), holograms = new LinkedHashMap<>();
        for (ExportIr.IrEffect e : ir.effects) {
            String id = e.id();
            if (id == null) continue;
            if (DisplaySim.isDisplayFamily(e.type) && !CanvasPicture.part(id))
                displays.computeIfAbsent(id, k -> "t" + Integer.toString(displays.size(), 36));
            else if (e.type == EffectType.HOLOGRAM || e.type == EffectType.REMOVE_HOLOGRAM) {
                holograms.computeIfAbsent(id, k -> "h" + Integer.toString(holograms.size(), 36));
            }
        }
        for (ExportIr.IrEffect e : ir.effects) {
            String id = e.id();
            if (id == null) continue;
            if (DisplaySim.isDisplayFamily(e.type)) e.props.put("id", displays.getOrDefault(id, id));
            else if (e.type == EffectType.HOLOGRAM || e.type == EffectType.REMOVE_HOLOGRAM) e.props.put("id", holograms.get(id));
        }
        // 原始 id → 新 id（已有的合并映射也要改到新名字上）
        Map<String, ExportIr.DisplayAlias> next = new LinkedHashMap<>();
        for (Map.Entry<String, ExportIr.DisplayAlias> a : ir.displayAliases.entrySet()) {
            next.put(a.getKey(), new ExportIr.DisplayAlias(displays.getOrDefault(a.getValue().id(), a.getValue().id()), a.getValue().cell()));
        }
        Set<String> targets = new HashSet<>();
        for (ExportIr.DisplayAlias a : ir.displayAliases.values()) targets.add(a.id());
        for (Map.Entry<String, String> d : displays.entrySet()) {
            // 合并出来的新展示不是原始 id，不给它登记自映射
            if (!targets.contains(d.getKey()) && !next.containsKey(d.getKey())) {
                next.put(d.getKey(), new ExportIr.DisplayAlias(d.getValue(), null));
            }
        }
        ir.displayAliases.clear();
        ir.displayAliases.putAll(next);
        return displays.size() + holograms.size();
    }
}
