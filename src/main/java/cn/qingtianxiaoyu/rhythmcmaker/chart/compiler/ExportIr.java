// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/ExportIr.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.*;

/**
 * 导出的可变工作模型（IR）。拍、数值都是 double；每个元素带来源（{@code origin}），报告与等价验证靠它定位。
 * 事件通道按下标存：0 = 速度，1..3 = 平移 xyz，4..6 = 旋转 xyz，7..9 = 缩放 xyz。
 */
public final class ExportIr {
    public static final int CHANNELS = 10;
    public static final int SPEED = 0;
    public static final String[] CHANNEL_KEYS = {"speedEvents",
            "xTransformEvents", "yTransformEvents", "zTransformEvents",
            "xRotateEvents", "yRotateEvents", "zRotateEvents",
            "xScaleEvents", "yScaleEvents", "zScaleEvents"};
    /** 通道的显示名（翻译键，顺序同 {@link #CHANNEL_KEYS}）。 */
    public static final Msg[] CHANNEL_NAMES = {
            Msg.of("charter.export.ir.channel.speed"),
            Msg.of("charter.export.ir.channel.posX"), Msg.of("charter.export.ir.channel.posY"),
            Msg.of("charter.export.ir.channel.posZ"),
            Msg.of("charter.export.ir.channel.rotX"), Msg.of("charter.export.ir.channel.rotY"),
            Msg.of("charter.export.ir.channel.rotZ"),
            Msg.of("charter.export.ir.channel.scaleX"), Msg.of("charter.export.ir.channel.scaleY"),
            Msg.of("charter.export.ir.channel.scaleZ")};

    /** 通道在第一个事件之前的取值（缩放 1，其余 0；速度没有这个概念，只在比较时用 0）。 */
    public static double neutral(int channel) {
        return channel >= 7 ? 1d : 0d;
    }

    public JSONObject meta;
    public String audio = "";
    public long offsetMs;
    public long lengthMs;
    public List<BPM> bpms = List.of();
    /** 曲尾拍（同 {@code RmcdData.endBeat}）。 */
    public double endBeat;
    /** 按曲长换算的拍（曲长未知时为 +∞）。 */
    public double songEndBeat = Double.POSITIVE_INFINITY;
    public final List<IrTrack> tracks = new ArrayList<>();
    public final List<IrEffect> effects = new ArrayList<>();
    public final Map<String, NoteAnimation> noteAnimations = new LinkedHashMap<>();
    /**
     * 文字展示的去向：原始 id → 现在由哪个展示画出来（改名 / 合并）。{@code cell} 是原展示相对新展示的矩阵
     * （列主序 16 个数；null = 单位矩阵，只是改名）。等价验证靠它把原展示映射到新展示上比对。
     */
    public final Map<String, DisplayAlias> displayAliases = new LinkedHashMap<>();

    public record DisplayAlias(String id, float[] cell) {
    }

    /** 按选项删掉的重复音符的来源；等价验证只对这些「缺失」放行。 */
    public final Set<Msg> removedNoteOrigins = new HashSet<>();

    /** 原始 id 现在对应的展示 id（没有登记就是自己）。 */
    public String displayIdOf(String original) {
        DisplayAlias a = displayAliases.get(original);
        return a == null ? original : a.id();
    }

    public IrTrack track(int id) {
        for (IrTrack t : tracks) if (t.id == id) return t;
        return null;
    }

    public int noteCount() {
        int n = 0;
        for (IrTrack t : tracks) n += t.notes.size();
        return n;
    }

    /** 深拷贝（等价验证拿优化前的样子当参考）。 */
    public ExportIr copy() {
        ExportIr c = new ExportIr();
        c.meta = meta;
        c.audio = audio;
        c.offsetMs = offsetMs;
        c.lengthMs = lengthMs;
        c.bpms = List.copyOf(bpms);
        c.endBeat = endBeat;
        c.songEndBeat = songEndBeat;
        for (IrTrack t : tracks) c.tracks.add(t.copy());
        for (IrEffect e : effects) c.effects.add(e.copy());
        c.noteAnimations.putAll(noteAnimations);
        c.displayAliases.putAll(displayAliases);
        c.removedNoteOrigins.addAll(removedNoteOrigins);
        return c;
    }

    /** 一个 Track（玩家的或动画片段展开出的内部 Track）。 */
    public static final class IrTrack {
        public int id;
        public final String name;
        public final boolean internal;
        public final List<List<NumEvent>> channels = new ArrayList<>(CHANNELS);
        public final List<IrNote> notes = new ArrayList<>();
        public NoteAnimationBinding animation;
        public Msg origin;

        public IrTrack(int id, String name, boolean internal, Msg origin) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.internal = internal;
            this.origin = origin;
            for (int i = 0; i < CHANNELS; i++) channels.add(new ArrayList<>());
        }

        public static IrTrack of(Track track, String name, boolean internal, Msg origin) {
            IrTrack t = new IrTrack(track.id(), name, internal, origin);
            List<List<NumEvent>> src = List.of(track.speedEvents(),
                    track.xTransformEvents(), track.yTransformEvents(), track.zTransformEvents(),
                    track.xRotateEvents(), track.yRotateEvents(), track.zRotateEvents(),
                    track.xScaleEvents(), track.yScaleEvents(), track.zScaleEvents());
            for (int i = 0; i < CHANNELS; i++) t.channels.get(i).addAll(src.get(i));
            t.animation = track.noteAnimation();
            return t;
        }

        public List<NumEvent> channel(int index) {
            return channels.get(index);
        }

        public IrTrack copy() {
            IrTrack c = new IrTrack(id, name, internal, origin);
            for (int i = 0; i < CHANNELS; i++) c.channels.get(i).addAll(channels.get(i));
            c.notes.addAll(notes);
            c.animation = animation;
            return c;
        }

        public Track toTrack() {
            List<Note> list = new ArrayList<>(notes.size());
            for (IrNote n : notes) list.add(n.note());
            return new Track(id, List.copyOf(channels.get(0)),
                    List.copyOf(channels.get(1)), List.copyOf(channels.get(2)), List.copyOf(channels.get(3)),
                    List.copyOf(channels.get(4)), List.copyOf(channels.get(5)), List.copyOf(channels.get(6)),
                    List.copyOf(channels.get(7)), List.copyOf(channels.get(8)), List.copyOf(channels.get(9)),
                    list, animation);
        }

        /** 10 个通道逐条相等、入场动画绑定相同。 */
        public boolean sameMotion(IrTrack other) {
            return channels.equals(other.channels) && Objects.equals(animation, other.animation);
        }
    }

    /**
     * 一个音符。
     *
     * @param sourceId RMCD 音符 id（-1 = 不是从音符来的）
     * @param origin   RMCD 位置
     */
    public record IrNote(Note note, int sourceId, Msg origin) {
        public IrNote withNote(Note replacement) {
            return new IrNote(replacement, sourceId, origin);
        }
    }

    /** 一条特效；{@code props} 可变。 */
    public static final class IrEffect {
        public EffectType type;
        public double beat;
        public JSONObject props;
        public Msg origin;

        public IrEffect(EffectType type, double beat, JSONObject props, Msg origin) {
            this.type = type;
            this.beat = beat;
            this.props = props == null ? new JSONObject() : props;
            this.origin = origin;
        }

        public String id() {
            return props.getString("id");
        }

        public String subType() {
            return props.getString("type");
        }

        public IrEffect copy() {
            return new IrEffect(type, beat, JsonValues.deepCopy(props), origin);
        }
    }
}
