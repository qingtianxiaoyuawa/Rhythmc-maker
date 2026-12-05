package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Action;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImFloat;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

final class TrackEditorScreen extends Screen {
    private static final TrackEventChannel[] ROWS = {
            TrackEventChannel.X_TRANSFORM, TrackEventChannel.Y_TRANSFORM, TrackEventChannel.Z_TRANSFORM,
            TrackEventChannel.X_ROTATE, TrackEventChannel.Y_ROTATE, TrackEventChannel.Z_ROTATE,
            TrackEventChannel.X_SCALE, TrackEventChannel.Y_SCALE, TrackEventChannel.Z_SCALE, TrackEventChannel.SPEED
    };
    private static final String[] CHANNEL_LABELS = java.util.Arrays.stream(ROWS).map(TrackEventChannel::label).toArray(String[]::new);
    private static final String[] ENTRANCES = {"无", "升入", "缩放入场"};
    private static final String[] EASINGS = easingNames();
    private static final String DELETE_TRACK = "删除轨道？##track-delete";
    private static final String DISCARD = "放弃未应用的改动？##track-discard";
    private final Set<NumEvent> selected = new LinkedHashSet<>();
    private final ImString name = new ImString(200);
    private final ImDouble batchOffset = new ImDouble(1);
    private final ImDouble viewStart = new ImDouble(0);
    private final ImFloat viewSpan = new ImFloat(32);
    private final ImInt row = new ImInt();
    private String chartId, message = "";
    private int revision = -1, deleteId = -1, activateId = -1;
    private ChartManifest.Track draft;
    private boolean dirty, awaitingSave, stale, closeRequested;
    private float anchorX, anchorY;
    private NumEvent dragging;
    private boolean dragStart, dragEnd, box;
    private double originalStart, originalEnd;

    TrackEditorScreen() { super(Text.literal("轨道编辑器")); }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client == null || !RhythmcMakerClient.canEditTracks(client)) { super.close(); return; }
        if (chartId != null && !TrackEditorClient.matches(client, chartId)) { super.close(); return; }
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            sync();
            var io = ImGui.getIO();
            float width = Math.min(1450, io.getDisplaySizeX() - 20), height = Math.min(1000, io.getDisplaySizeY() - 20);
            ImGui.setNextWindowPos((io.getDisplaySizeX() - width) / 2, (io.getDisplaySizeY() - height) / 2, ImGuiCond.Appearing);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Appearing);
            if (ImGui.begin("轨道编辑器##track-editor", ImGuiWindowFlags.NoCollapse)) renderEditor();
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
            if (client.currentScreen != this) ImGuiRuntime.discardPendingDrawData();
        }
    }

    private void sync() {
        var state = TrackEditorClient.state;
        if (state == null) return;
        chartId = state.chart();
        if (state.busy()) return;
        if (awaitingSave && !TrackEditorClient.busy()) {
            awaitingSave = false;
            if (state.progress() == 100 && state.revision() != revision) dirty = false;
            else message = state.message().isBlank() ? "未收到保存确认，请重试" : state.message();
        }
        if (revision != state.revision() || draft == null || draft.id != state.active()) {
            if (dirty) stale = true;
            else loadDraft();
        }
    }

    private void loadDraft() {
        var state = TrackEditorClient.state;
        if (state == null) return;
        revision = state.revision();
        draft = TrackEditorClient.tracks.stream().filter(track -> track.id == state.active())
                .findFirst().map(ChartTrackRules::copy).orElse(null);
        if (draft != null) name.set(draft.name == null ? "" : draft.name);
        selected.clear(); dragging = null; box = false;
        dirty = false; stale = false; message = "";
    }

    private void renderEditor() {
        if (ImGui.button("关闭")) close();
        ImGui.sameLine();
        ImGui.text(TrackEditorClient.busy() ? "等待服务端完成…" : "工作区 · 轨道与事件");
        if (draft == null) {
            ImGui.textWrapped("正在读取轨道，或服务器没有启用轨道编辑器。");
            if (ImGui.button("重新读取")) TrackEditorClient.fetch();
            return;
        }
        if (stale) {
            ImGui.textWrapped("服务器的轨道已更新。为避免覆盖其他玩家的改动，请重新读取后再编辑。");
            if (ImGui.button("放弃草稿并重新读取")) loadDraft();
        }
        boolean locked = TrackEditorClient.busy() || stale;
        ImGui.beginDisabled(locked);
        float top = Math.max(90, ImGui.getContentRegionAvailY() * .45f);
        if (ImGui.beginChild("##tracks", Math.max(110, ImGui.getContentRegionAvailX() * .24f), top, true)) renderList();
        ImGui.endChild(); ImGui.sameLine();
        if (ImGui.beginChild("##inspector", 0, top, true)) renderInspector();
        ImGui.endChild();
        if (ImGui.beginChild("##track-timeline", 0, 0, true)) renderTimeline(!locked);
        ImGui.endChild();
        ImGui.endDisabled();
        if (pendingDelete >= 0) {
            deleteId = pendingDelete; pendingDelete = -1; ImGui.openPopup(DELETE_TRACK);
        }
        if (ImGui.beginPopupModal(DELETE_TRACK, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text("将永久删除这条轨道的事件和音符。");
            if (ImGui.button("确认删除") && TrackEditorClient.send(Action.DELETE, deleteId, null)) ImGui.closeCurrentPopup();
            ImGui.sameLine();
            if (ImGui.button("取消")) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }
        if (closeRequested || activateId >= 0) ImGui.openPopup(DISCARD);
        if (ImGui.beginPopupModal(DISCARD, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text("未应用的轨道设置和事件将被丢弃。");
            if (ImGui.button("放弃改动")) {
                ImGui.closeCurrentPopup();
                loadDraft();
                if (closeRequested) super.close();
                else TrackEditorClient.send(Action.SELECT, activateId, null);
                closeRequested = false; activateId = -1;
            }
            ImGui.sameLine();
            if (ImGui.button("取消")) { closeRequested = false; activateId = -1; ImGui.closeCurrentPopup(); }
            ImGui.endPopup();
        }
    }

    private void renderList() {
        ImGui.text("轨道列表");
        if (ImGui.beginChild("##track-list", 0, -ImGui.getFrameHeightWithSpacing(), false)) {
            for (var track : TrackEditorClient.tracks) {
                if (ImGui.selectable(ChartTrackRules.label(track) + "##track-" + track.id, track.id == draft.id) && track.id != draft.id) {
                    if (dirty) activateId = track.id;
                    else TrackEditorClient.send(Action.SELECT, track.id, null);
                }
                if (ImGui.isItemHovered()) ImGui.setTooltip(ChartTrackRules.label(track) + "  ·  " + track.id);
                if (ImGui.beginPopupContextItem("##track-actions-" + track.id)) {
                    if (dirty) ImGui.text("请先应用或放弃草稿");
                    else if (track.id == 0) ImGui.text("默认轨道不可删除");
                    else if (track.id == draft.id) ImGui.text("先切换到其他轨道，再右键删除此轨道");
                    else if (ImGui.menuItem("删除轨道")) pendingDelete = track.id;
                    ImGui.endPopup();
                }
            }
        }
        ImGui.endChild();
        ImGui.beginDisabled(dirty);
        if (ImGui.button("＋ 新建轨道", -1, 0)) TrackEditorClient.send(Action.CREATE, 0, null);
        ImGui.endDisabled();
    }

    private int pendingDelete = -1;

    private void renderInspector() {
        ImGui.text(selected.isEmpty() ? "轨道属性" : selected.size() == 1 ? "事件属性" : "已选 " + selected.size() + " 个事件");
        ImGui.sameLine();
        ImGui.beginDisabled(!dirty);
        if (ImGui.button("应用修改")) save();
        ImGui.endDisabled();
        if (!message.isBlank()) ImGui.textWrapped(message);
        else if (TrackEditorClient.state != null && TrackEditorClient.state.progress() < 0) ImGui.textWrapped(TrackEditorClient.state.message());
        ImGui.separator();
        if (selected.isEmpty()) {
            ImGui.setNextItemWidth(220);
            if (ImGui.inputText("名称", name)) { draft.name = name.get(); dirty = true; }
            ImInt entrance = new ImInt(draft.entrance == null ? 0 : "rise".equals(draft.entrance.preset) ? 1 : 2);
            ImGui.setNextItemWidth(160);
            if (ImGui.combo("入场方式", entrance, ENTRANCES)) {
                if (entrance.get() == 0) draft.entrance = null;
                else {
                    if (draft.entrance == null) draft.entrance = new ChartManifest.TrackEntrance();
                    draft.entrance.preset = entrance.get() == 1 ? "rise" : "grow";
                }
                dirty = true;
            }
            if (draft.entrance != null) {
                var e = draft.entrance;
                e.lead = number("提前拍数", e.lead); e.duration = number("持续拍数", e.duration);
                var hidden = new imgui.type.ImBoolean(e.hideBeforeStart);
                if (ImGui.checkbox("入场前隐藏", hidden)) { e.hideBeforeStart = hidden.get(); dirty = true; }
            }
            ImGui.beginDisabled(dirty);
            if (ImGui.button("复制轨道")) TrackEditorClient.send(Action.COPY, draft.id, null);
            ImGui.sameLine();
            if (ImGui.button("连同音符复制")) TrackEditorClient.send(Action.COPY_NOTES, draft.id, null);
            ImGui.endDisabled();
            ImGui.textWrapped(draft.id == 0 ? "默认轨道不可删除。" : "删除此轨道：先切至其他轨道，再从左侧列表右键删除。");
        } else if (selected.size() == 1) {
            var e = selected.iterator().next();
            e.startBeat = number("起始拍", e.startBeat); e.endBeat = number("结束拍", e.endBeat);
            e.startValue = number("起始值", e.startValue); e.endValue = number("结束值", e.endValue);
            ImInt easing = new ImInt(e.easingType);
            ImGui.setNextItemWidth(170);
            if (ImGui.combo("缓动", easing, EASINGS)) { e.easingType = easing.get(); dirty = true; }
        } else {
            ImGui.setNextItemWidth(100);
            ImGui.inputDouble("偏移（拍）", batchOffset);
            if (ImGui.button("平移所选")) batch(false);
            ImGui.sameLine();
            if (ImGui.button("复制所选")) batch(true);
        }
        if (!selected.isEmpty() && ImGui.button("删除所选事件")) {
            for (var channel : ROWS) channel.events(draft).removeIf(selected::contains);
            selected.clear(); dirty = true;
        }
    }

    private double number(String label, double old) {
        ImDouble value = new ImDouble(old);
        ImGui.setNextItemWidth(125);
        if (ImGui.inputDouble(label, value, 0, 0, "%.5g")) dirty = true;
        return value.get();
    }

    private void save() {
        try {
            var copy = ChartTrackRules.copy(draft);
            ChartTrackRules.validate(copy);
            awaitingSave = TrackEditorClient.send(Action.UPDATE, draft.id, copy);
            if (awaitingSave) message = "正在应用…";
        } catch (RuntimeException e) { message = e.getMessage() == null ? "事件数值无效" : e.getMessage(); }
    }

    private void batch(boolean copy) {
        double offset = batchOffset.get();
        if (!Double.isFinite(offset) || offset == 0) return;
        var added = new LinkedHashSet<NumEvent>();
        for (var channel : ROWS) {
            var events = channel.events(draft);
            for (var e : new ArrayList<>(events)) if (selected.contains(e)) {
                if (copy) {
                    var item = new NumEvent(e.startBeat + offset, e.endBeat + offset, e.startValue, e.endValue, e.easingType);
                    events.add(item); added.add(item);
                } else { e.startBeat += offset; e.endBeat += offset; }
            }
        }
        if (copy) { selected.clear(); selected.addAll(added); }
        dirty = true;
    }

    private void renderTimeline(boolean interactive) {
        ImGui.text("事件时间轴");
        ImGui.setNextItemWidth(108);
        ImGui.combo("##track-new-row", row, CHANNEL_LABELS);
        ImGui.sameLine();
        if (ImGui.button("新建事件")) addEvent(ROWS[row.get()], viewStart.get());
        ImGui.sameLine();
        ImGui.setNextItemWidth(85); ImGui.inputDouble("起拍", viewStart, 0, 0, "%.2f");
        ImGui.sameLine();
        ImGui.setNextItemWidth(95); ImGui.sliderFloat("范围", viewSpan.getData(), 4, 128, "%.0f 拍");
        ImGui.textWrapped("拖动条目调整拍点，拖动两端调整长度；Ctrl 多选，空白处拖动框选，空白处右键新建。");
        if (!Double.isFinite(viewStart.get())) viewStart.set(0);
        viewStart.set(Math.clamp(viewStart.get(), 0, 1_000_000));
        float left = ImGui.getCursorScreenPosX(), top = ImGui.getCursorScreenPosY();
        float width = Math.max(1, ImGui.getContentRegionAvailX());
        float right = left + width, labelWidth = Math.min(90, width * .32f), axis = left + labelWidth;
        float header = 24, height = 26, bottom = top + header + height * ROWS.length;
        float unit = (width - labelWidth) / viewSpan.get();
        ImGui.invisibleButton("##track-event-canvas", width, bottom - top);
        boolean hovered = interactive && ImGui.isItemHovered();
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(left, top, right, bottom, 0xFF17120F);
        float mx = ImGui.getMousePosX(), my = ImGui.getMousePosY();
        double start = viewStart.get(), end = start + viewSpan.get();
        double beat = Math.clamp(Math.rint((start + (mx - axis) / unit) * 4) / 4, 0, 1_000_000);
        NumEvent hit = null;
        boolean hitStart = false, hitEnd = false;
        var boxed = new LinkedHashSet<NumEvent>();
        for (int i = 0; i < ROWS.length; i++) {
            var channel = ROWS[i];
            float y = top + header + i * height;
            if (i % 2 == 0) draw.addRectFilled(left, y, right, y + height, 0xFF221B16);
            draw.addText(left + 6, y + 4, 0xFFCFBFB0, channel.label());
        }
        int step = Math.max(1, (int)Math.ceil(48 / unit));
        for (int b = (int)Math.ceil(start / step) * step; b <= end; b += step) {
            float x = axis + (float)(b - start) * unit;
            draw.addLine(x, top, x, bottom, 0xFF44382E);
            draw.addText(x + 3, top + 3, 0xFFAFA095, Integer.toString(b));
        }
        draw.pushClipRect(axis, top, right, bottom, true);
        for (int i = 0; i < ROWS.length; i++) {
            float y = top + header + i * height;
            for (var e : ROWS[i].events(draft)) {
                if (e.startBeat > end || e.endBeat < start) continue;
                float x1 = axis + (float)(e.startBeat - start) * unit, x2 = axis + (float)(e.endBeat - start) * unit;
                x2 = Math.max(x1 + 7, x2);
                draw.addRectFilled(x1, y + 3, x2, y + height - 3, selected.contains(e) ? 0xFFD4975B : 0xFF906342, 4);
                if (x2 - x1 > 15) {
                    draw.pushClipRect(x1 + 3, y, x2 - 2, y + height, true);
                    draw.addText(x1 + 5, y + 4, 0xFFFFFFFF, String.format(Locale.ROOT, "%.3g → %.3g", e.startValue, e.endValue));
                    draw.popClipRect();
                }
                if (hovered && mx >= Math.max(axis, x1) && mx <= x2 && my >= y + 3 && my <= y + height - 3) {
                    hit = e; hitStart = x2 - x1 > 14 && mx - x1 < 5; hitEnd = x2 - mx < 5;
                }
                if (box && x1 <= Math.max(anchorX, mx) && x2 >= Math.min(anchorX, mx)
                        && y <= Math.max(anchorY, my) && y + height >= Math.min(anchorY, my)) boxed.add(e);
            }
        }
        if (box) {
            draw.addRectFilled(Math.min(anchorX, mx), Math.min(anchorY, my), Math.max(anchorX, mx), Math.max(anchorY, my), 0x40CFAB6D);
            draw.addRect(Math.min(anchorX, mx), Math.min(anchorY, my), Math.max(anchorX, mx), Math.max(anchorY, my), 0xFFCFAB6D);
        }
        draw.popClipRect();
        if (!interactive) { dragging = null; box = false; return; }
        if (hovered && mx >= axis && my >= top + header && ImGui.isMouseClicked(1) && hit == null) {
            addEvent(ROWS[Math.clamp((int)((my - top - header) / height), 0, ROWS.length - 1)], beat);
        }
        if (hovered && ImGui.isMouseClicked(0)) {
            anchorX = mx; anchorY = my;
            boolean ctrl = ImGui.getIO().getKeyCtrl();
            if (!ctrl) selected.clear();
            if (hit == null) box = mx >= axis && my >= top + header;
            else if (ctrl && selected.contains(hit)) selected.remove(hit);
            else {
                selected.add(hit);
                if (!ctrl) {
                    dragging = hit; originalStart = hit.startBeat; originalEnd = hit.endBeat;
                    dragStart = hitStart; dragEnd = hitEnd;
                }
            }
        }
        if (dragging != null && ImGui.isMouseDragging(0)) {
            double delta = Math.rint((mx - anchorX) / unit * 4) / 4;
            dragging.startBeat = dragEnd ? originalStart : Math.max(0, dragStart ? Math.min(originalEnd, originalStart + delta) : originalStart + delta);
            dragging.endBeat = dragStart ? originalEnd : Math.max(dragging.startBeat, dragEnd ? originalEnd + delta : dragging.startBeat + originalEnd - originalStart);
            dirty = true;
        }
        if (!ImGui.isMouseDown(0)) {
            if (box) selected.addAll(boxed);
            box = false; dragging = null;
        }
    }

    private void addEvent(TrackEventChannel channel, double beat) {
        var events = channel.events(draft);
        double start = beat;
        for (var event : events.stream().sorted(java.util.Comparator.comparingDouble(e -> e.startBeat)).toList()) {
            if (start == event.startBeat || (start >= event.startBeat && start < event.endBeat)) start = Math.max(start + .25, event.endBeat);
        }
        double end = start + 1;
        double value = channel == TrackEventChannel.SPEED ? 1 : channel.defaultValue(), latest = -1;
        for (var event : events) {
            if (event.startBeat > start) end = Math.min(end, event.startBeat);
            else if (event.endBeat <= start && event.endBeat >= latest) { value = event.endValue; latest = event.endBeat; }
        }
        var event = new NumEvent(start, end, value, value, 0);
        events.add(event); selected.clear(); selected.add(event); dirty = true;
        if (start > viewStart.get() + viewSpan.get()) viewStart.set(start);
    }

    private static String[] easingNames() {
        var names = new String[34];
        names[0] = "线性";
        String[] modes = {"正弦", "二次", "三次", "四次", "五次", "指数", "圆形", "回弹", "弹性", "跳跃"};
        for (int i = 0; i < modes.length; i++) {
            names[1 + i * 3] = modes[i] + " · 入";
            names[2 + i * 3] = modes[i] + " · 出";
            names[3 + i * 3] = modes[i] + " · 入出";
        }
        names[31] = "保持起始值"; names[32] = "立即结束值"; names[33] = "中点跳变";
        return names;
    }

    @Override public void close() { if (dirty) closeRequested = true; else super.close(); }
    @Override public boolean keyPressed(KeyInput input) { if (input.isEscape()) close(); return true; }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
}
