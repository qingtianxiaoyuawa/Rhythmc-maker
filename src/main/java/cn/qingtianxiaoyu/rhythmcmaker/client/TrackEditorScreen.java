package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.NumEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Action;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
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
    private static final String[] GROUPS = {"位移", "旋转", "缩放", "速度"};
    private int contextChannel;
    private double contextBeat, playhead;
    private double cameraX, cameraZOffset, cameraHeight = 79;
    private boolean cameraDrag;
    private float previewFov;
    private net.minecraft.client.option.Perspective previousPerspective;
    private boolean previewPlaying;
    private java.util.concurrent.CompletableFuture<Void> previewOpen;
    private cn.qingtianxiaoyu.rhythmcmaker.client.playback.InternalAudioEngine preview;
    private cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore previewScore;
    private static final String[] EASINGS = easingNames();
    private static final String DELETE_TRACK = "删除轨道？##track-delete";
    private static final String DISCARD = "保存轨道改动？##track-discard";
    private final Set<NumEvent> selected = new LinkedHashSet<>();
    private final ImString name = new ImString(200);
    private final ImDouble batchOffset = new ImDouble(1);
    private final ImDouble viewStart = new ImDouble(0);
    private final ImFloat viewSpan = new ImFloat(32);
    private String chartId, message = "";
    private int revision = -1, deleteId = -1;
    private final java.util.Map<Integer, ChartManifest.Track> drafts = new java.util.LinkedHashMap<>();
    private final java.util.Map<Integer, com.google.gson.JsonElement> submitted = new java.util.HashMap<>();
    private boolean closeAfterSave;
    private ChartManifest.Track draft;
    private boolean dirty, awaitingSave, stale, closeRequested;
    private float anchorX, anchorY;
    private NumEvent dragging;
    private boolean dragStart, dragEnd, box;
    private double originalStart, originalEnd;

    TrackEditorScreen() { super(Text.literal("轨道编辑器")); }

    @Override protected void init() {
        if (previousPerspective == null && client != null) {
            previousPerspective = client.options.getPerspective();
            previewFov = client.options.getFov().getValue().floatValue();
        }
        if (client != null) client.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
    }

    net.minecraft.util.math.Vec3d cameraPosition() {
        var chart = ClientChartAccess.activeChart();
        double z = chart == null ? -3
                : cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates.editorWorldZAtBeat(chart, playhead);
        return new net.minecraft.util.math.Vec3d(cameraX, cameraHeight, z + cameraZOffset);
    }

    float previewFov() { return previewFov; }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client == null || !RhythmcMakerClient.canEditTracks(client)) { super.close(); return; }
        if (chartId != null && !TrackEditorClient.matches(client, chartId)) { super.close(); return; }
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            sync();
            var io = ImGui.getIO();
            ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
            ImGui.setNextWindowSize(io.getDisplaySizeX(), io.getDisplaySizeY(), ImGuiCond.Always);
            if (client.currentScreen == this) {
                ImGui.setNextWindowBgAlpha(0);
                if (ImGui.begin("轨道编辑器##track-editor", ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoMove
                        | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings)) renderEditor();
                ImGui.end();
            }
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
        remember();
        if (awaitingSave && !TrackEditorClient.busy()) {
            awaitingSave = false;
            var json = new com.google.gson.Gson();
            boolean confirmed = TrackEditorClient.tracks.stream().filter(t -> submitted.containsKey(t.id))
                    .filter(t -> json.toJsonTree(t).equals(submitted.get(t.id))).count() == submitted.size();
            if (confirmed && state.progress() == 100 && state.revision() != revision) {
                drafts.clear(); dirty = false; message = "";
                if (closeAfterSave) { super.close(); return; }
            } else message = state.message().isBlank() ? "未收到保存确认，请重试" : state.message();
            closeAfterSave = false;
        }
        if (revision != state.revision()) {
            if (!drafts.isEmpty()) stale = true;
            else { revision = state.revision(); loadDraft(); }
        } else if (draft == null || draft.id != state.active()) loadDraft();
    }

    private void remember() { if (dirty && draft != null) drafts.put(draft.id, draft); }

    private void loadDraft() {
        var state = TrackEditorClient.state;
        if (state == null) return;
        draft = drafts.get(state.active());
        dirty = draft != null;
        if (draft == null) draft = TrackEditorClient.tracks.stream().filter(t -> t.id == state.active())
                .findFirst().map(ChartTrackRules::copy).orElse(null);
        if (draft != null) name.set(draft.name == null ? "" : draft.name);
        selected.clear(); dragging = null; box = false;
    }

    private final imgui.ImVec2 measuredText = new imgui.ImVec2();

    private float textWidth(String text) {
        ImGui.calcTextSize(measuredText, text);
        return measuredText.x;
    }

    private void renderEditor() {
        var chart = ClientChartAccess.activeChart();
        ImGui.pushStyleColor(ImGuiCol.ChildBg, 0xFF171D26);
        if (ImGui.beginChild("##track-toolbar", 0, ImGui.getFrameHeightWithSpacing() + 12, true, ImGuiWindowFlags.NoScrollbar)) {
            ImGui.alignTextToFramePadding();
            ImGui.textColored(0xFF66CCFF, "RhythMC Maker"); ImGui.sameLine(); ImGui.text("轨道编辑器");
            String status = awaitingSave ? "正在保存…" : drafts.isEmpty() && !dirty ? "已保存" : "未保存";
            var state = TrackEditorClient.state;
            if (!awaitingSave && TrackEditorClient.busy()) status = state != null && state.busy() && state.progress() >= 0
                    ? state.message() + "  " + state.progress() + "%" : "等待服务端…";
            float gap = ImGui.getStyle().getItemSpacingX();
            float buttons = textWidth("保存") + textWidth("关闭") + 4 * ImGui.getStyle().getFramePaddingX() + gap;
            float actionX = ImGui.getWindowContentRegionMaxX() - buttons;
            float titleEnd = ImGui.getItemRectMaxX() - ImGui.getWindowPosX();
            String info = chart == null ? status : chart.title + "  ·  BPM " + chart.bpm + "  ·  " + status;
            if (textWidth(info) + 2 * gap > actionX - titleEnd) info = status;
            float infoX = actionX - gap - textWidth(info);
            if (infoX >= titleEnd + gap) { ImGui.sameLine(infoX); ImGui.textUnformatted(info); }
            ImGui.sameLine(Math.max(titleEnd + gap, actionX));
            ImGui.beginDisabled(TrackEditorClient.busy() || stale || drafts.isEmpty() && !dirty);
            if (ImGui.button("保存")) save(false);
            ImGui.endDisabled(); ImGui.sameLine();
            if (ImGui.button("关闭")) close();
        }
        ImGui.endChild();
        ImGui.popStyleColor();
        if (draft == null) {
            ImGui.textWrapped("正在读取轨道，或服务器没有启用轨道编辑器。");
            if (ImGui.button("重新读取")) TrackEditorClient.fetch();
            return;
        }
        if (stale) {
            ImGui.textWrapped("其他玩家已修改轨道定义。保留草稿以防误覆盖；放弃后可重新读取。");
            if (ImGui.button("放弃草稿并重新读取")) {
                drafts.clear(); dirty = stale = false; revision = TrackEditorClient.state.revision(); loadDraft();
            }
        }
        boolean locked = TrackEditorClient.busy() || stale;
        ImGui.beginDisabled(locked);
        float width = ImGui.getContentRegionAvailX();
        float top = Math.max(95, ImGui.getContentRegionAvailY() * .65f);
        ImGui.pushStyleColor(ImGuiCol.ChildBg, 0xFF171D26);
        if (ImGui.beginChild("##tracks", Math.min(305, width * .19f), top, true)) renderList();
        ImGui.endChild(); ImGui.sameLine();
        if (ImGui.beginChild("##track-preview", Math.max(1, width - Math.min(305, width * .19f) - Math.min(430, width * .24f) - 2 * ImGui.getStyle().getItemSpacingX()), top, false,
                ImGuiWindowFlags.NoBackground | ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse)) {
            if (!ImGui.isMouseDown(2) || locked) cameraDrag = false;
            if (!locked && ImGui.isWindowHovered()) {
                if (ImGui.isMouseClicked(2)) cameraDrag = true;
                cameraHeight = Math.clamp(cameraHeight - ImGui.getIO().getMouseWheel(), 72, 98);
            }
            if (cameraDrag && ImGui.isMouseDragging(2)) {
                cameraZOffset += ImGui.getIO().getMouseDeltaX() * .04;
                cameraX -= ImGui.getIO().getMouseDeltaY() * .04;
            }
        }
        ImGui.endChild(); ImGui.sameLine();
        if (ImGui.beginChild("##inspector", 0, top, true)) renderInspector();
        ImGui.endChild();
        if (ImGui.beginChild("##track-timeline", 0, 0, true)) renderTimeline(!locked);
        ImGui.endChild();
        ImGui.popStyleColor();
        ImGui.endDisabled();
        if (pendingDelete >= 0) { deleteId = pendingDelete; pendingDelete = -1; ImGui.openPopup(DELETE_TRACK); }
        if (ImGui.beginPopupModal(DELETE_TRACK, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text("将永久删除这条轨道的事件和音符。");
            if (ImGui.button("确认删除") && TrackEditorClient.send(Action.DELETE, deleteId, null)) ImGui.closeCurrentPopup();
            ImGui.sameLine(); if (ImGui.button("取消")) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }
        if (closeRequested && !awaitingSave) ImGui.openPopup(DISCARD);
        if (ImGui.beginPopupModal(DISCARD, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text("有未保存的轨道设置和事件。");
            if (!message.isBlank()) ImGui.textWrapped(message);
            ImGui.beginDisabled(stale || TrackEditorClient.busy());
            if (ImGui.button("保存并退出") && save(true)) { closeRequested = false; ImGui.closeCurrentPopup(); }
            ImGui.endDisabled(); ImGui.sameLine();
            if (ImGui.button("不保存退出")) { ImGui.closeCurrentPopup(); super.close(); }
            ImGui.sameLine(); if (ImGui.button("继续编辑")) { closeRequested = false; ImGui.closeCurrentPopup(); }
            ImGui.endPopup();
        }
    }

    private void renderList() {
        ImGui.textColored(0xFF66CCFF, "轨道列表");
        ImGui.separator();
        if (ImGui.beginChild("##track-list", 0, -ImGui.getFrameHeightWithSpacing(), false)) {
            for (var track : TrackEditorClient.tracks) {
                var entry = drafts.getOrDefault(track.id, track);
                if (ImGui.selectable(ChartTrackRules.label(entry) + (drafts.containsKey(track.id) ? "  *" : "") + "##track-" + track.id, track.id == draft.id) && track.id != draft.id) {
                    remember(); TrackEditorClient.send(Action.SELECT, track.id, null);
                }
                if (ImGui.isItemHovered()) ImGui.setTooltip(ChartTrackRules.label(entry) + "  ·  " + track.id);
                if (ImGui.beginPopupContextItem("##track-actions-" + track.id)) {
                    if (!drafts.isEmpty() || dirty) ImGui.text("请先保存草稿");
                    else if (track.id == 0) ImGui.text("默认轨道不可删除");
                    else if (track.id == draft.id) ImGui.text("先切换到其他轨道，再右键删除此轨道");
                    else if (ImGui.menuItem("删除轨道")) pendingDelete = track.id;
                    ImGui.endPopup();
                }
            }
        }
        ImGui.endChild();
        ImGui.beginDisabled(dirty || !drafts.isEmpty());
        if (ImGui.button("＋ 新建轨道", -1, 0)) TrackEditorClient.send(Action.CREATE, 0, null);
        ImGui.endDisabled();
    }

    private int pendingDelete = -1;

    private void renderInspector() {
        ImGui.textColored(0xFF66CCFF, selected.isEmpty() ? "轨道属性" : selected.size() == 1 ? "事件属性" : "已选 " + selected.size() + " 个事件");
        if (!message.isBlank()) ImGui.textWrapped(message);
        else if (TrackEditorClient.state != null && TrackEditorClient.state.progress() < 0) ImGui.textWrapped(TrackEditorClient.state.message());
        ImGui.separator();
        if (selected.isEmpty()) {
            ImGui.setNextItemWidth(220);
            if (ImGui.inputText("名称", name)) { draft.name = name.get(); dirty = true; }
            var presets = new ArrayList<>(cn.qingtianxiaoyu.rhythmcmaker.chart.NoteEntranceAnimation.PRESETS);
            var labels = new ArrayList<>(cn.qingtianxiaoyu.rhythmcmaker.chart.NoteEntranceAnimation.LABELS);
            presets.addFirst(""); labels.addFirst("无");
            var chart = ClientChartAccess.activeChart();
            if (chart != null && chart.noteAnimations != null) for (var preset : chart.noteAnimations.keySet()) {
                if (!presets.contains(preset)) { presets.add(preset); labels.add("自定义 · " + preset); }
            }
            if (draft.entrance != null && !presets.contains(draft.entrance.preset)) {
                presets.add(draft.entrance.preset); labels.add("自定义 · " + draft.entrance.preset);
            }
            ImInt entrance = new ImInt(draft.entrance == null ? 0 : presets.indexOf(draft.entrance.preset));
            ImGui.setNextItemWidth(160);
            if (ImGui.combo("入场方式", entrance, labels.toArray(String[]::new))) {
                if (entrance.get() == 0) draft.entrance = null;
                else {
                    if (draft.entrance == null) draft.entrance = new ChartManifest.TrackEntrance();
                    draft.entrance.preset = presets.get(entrance.get());
                    draft.entrance.definition = chart == null || chart.noteAnimations == null ? null : chart.noteAnimations.get(draft.entrance.preset);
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

    private boolean save(boolean exit) {
        remember();
        try {
            var changes = new ArrayList<ChartManifest.Track>();
            var json = new com.google.gson.Gson();
            submitted.clear();
            for (var pending : drafts.values()) {
                var copy = ChartTrackRules.copy(pending);
                ChartTrackRules.validate(copy);
                changes.add(copy); submitted.put(copy.id, json.toJsonTree(copy));
            }
            awaitingSave = !changes.isEmpty() && TrackEditorClient.send(Action.UPDATE, draft.id, changes);
            if (awaitingSave) { message = "正在保存…"; closeAfterSave = exit; }
        } catch (RuntimeException e) { message = e.getMessage() == null ? "事件数值无效" : e.getMessage(); }
        return awaitingSave;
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
        ImGui.text("轨道时间轴"); ImGui.sameLine();
        var chart = ClientChartAccess.activeChart();
        int divisions = chart == null ? 1 : Math.clamp(chart.divisionsPerBeat, 1, 32);
        updatePlayhead();
        if (ImGui.smallButton(previewPlaying ? "Ⅱ 暂停" : "▶ 播放")) togglePreview(chart);
        ImGui.sameLine(); if (ImGui.smallButton("■ 停止")) { stopPreview(); seek(0); }
        ImGui.sameLine(); if (ImGui.smallButton("◀ 上一拍")) seek(Math.max(0, playhead - 1));
        ImGui.sameLine(); if (ImGui.smallButton("下一拍 ▶")) seek(playhead + 1);
        ImGui.sameLine(); ImGui.text(beatLabel(playhead, divisions));
        ImGui.setNextItemWidth(95); ImGui.inputDouble("视窗起拍", viewStart, 0, 0, "%.2f");
        ImGui.sameLine(); ImGui.setNextItemWidth(110); ImGui.sliderFloat("缩放", viewSpan.getData(), 4, 256, "%.0f 拍");
        if (!Double.isFinite(viewStart.get())) viewStart.set(0);
        viewStart.set(Math.clamp(viewStart.get(), 0, 1_000_000));
        float left = ImGui.getCursorScreenPosX(), top = ImGui.getCursorScreenPosY();
        float width = Math.max(1, ImGui.getContentRegionAvailX());
        float right = left + width, labelWidth = Math.min(90, width * .32f), axis = left + labelWidth;
        float header = 30, height = 24, category = 20;
        float bottom = top + header + height * ROWS.length + category * GROUPS.length;
        float unit = (width - labelWidth) / viewSpan.get();
        ImGui.invisibleButton("##track-event-canvas", width, bottom - top);
        boolean hovered = interactive && ImGui.isItemHovered();
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(left, top, right, bottom, 0xFF17120F);
        float mx = ImGui.getMousePosX(), my = ImGui.getMousePosY();
        double start = viewStart.get(), end = start + viewSpan.get();
        double beat = Math.clamp(Math.rint((start + (mx - axis) / unit) * divisions) / divisions, 0, 1_000_000);
        int mouseRow = -1;
        NumEvent hit = null;
        boolean hitStart = false, hitEnd = false;
        var boxed = new LinkedHashSet<NumEvent>();
        for (int i = 0; i < ROWS.length; i++) {
            var channel = ROWS[i];
            float y = top + header + i * height + (1 + i / 3) * category;
            if (i % 3 == 0) {
                draw.addRectFilled(left, y - category, right, y, 0xFF2D3745);
                draw.addText(left + 7, y - category + 2, 0xFFB6D8FF, GROUPS[i / 3]);
            }
            if (my >= y && my < y + height) mouseRow = i;
            if (i % 2 == 0) draw.addRectFilled(left, y, right, y + height, 0xFF241D17);
            draw.addText(left + 17, y + 3, 0xFFCFBFB0, channel.label());
        }
        double labelStep = 1.0 / divisions;
        while (labelStep * unit < 128) labelStep *= 2;
        double gridStep = 1.0 / divisions;
        while (gridStep * unit < 10) gridStep *= 2;
        int labelStride = Math.max(1, (int)Math.round(labelStep / gridStep));
        for (int marker = (int)Math.ceil(start / gridStep); marker * gridStep <= end; marker++) {
            double b = marker * gridStep;
            float x = axis + (float)(b - start) * unit;
            boolean labeled = marker % labelStride == 0;
            draw.addLine(x, top, x, bottom, labeled ? 0xFF44382E : 0xFF322820);
            if (labeled && x + 115 < right) draw.addText(x + 4, top + 6, 0xFFD5DCE5, beatLabel(b, divisions));
        }
        draw.pushClipRect(axis, top, right, bottom, true);
        for (int i = 0; i < ROWS.length; i++) {
            float y = top + header + i * height + (1 + i / 3) * category;
            for (var e : ROWS[i].events(draft)) {
                if (e.startBeat > end || e.endBeat < start) continue;
                float x1 = axis + (float)(e.startBeat - start) * unit, x2 = axis + (float)(e.endBeat - start) * unit;
                x2 = Math.max(x1 + 7, x2);
                draw.addRectFilled(x1, y + 3, x2, y + height - 3, selected.contains(e) ? 0xFFE3AC5D : 0xFFC69257, 4);
                if (x2 - x1 > 15) {
                    draw.pushClipRect(x1 + 3, y, x2 - 2, y + height, true);
                    draw.addText(Math.max(axis, x1) + 5, y + 4, 0xFFFFFFFF, String.format(Locale.ROOT, "%.3g → %.3g", e.startValue, e.endValue));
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
        float head = axis + (float)(playhead - start) * unit;
        if (head >= axis && head <= right) {
            draw.addLine(head, top + 7, head, bottom, 0xFFFFFFFF);
            draw.addTriangleFilled(head - 6, top, head + 6, top, head, top + 9, 0xFFFFFFFF);
        }
        draw.popClipRect();
        if (!interactive) { dragging = null; box = false; rulerDrag = false; return; }
        if (hit != null && !ImGui.isMouseDown(0)) ImGui.setTooltip(beatLabel(hit.startBeat, divisions) + " → "
                + beatLabel(hit.endBeat, divisions) + "\n" + hit.startValue + " → " + hit.endValue);
        if (hovered && mx >= axis && mouseRow >= 0 && ImGui.isMouseClicked(1) && hit == null) {
            contextChannel = mouseRow; contextBeat = beat; ImGui.openPopup("##new-track-event");
        }
        if (ImGui.beginPopup("##new-track-event")) {
            if (ImGui.menuItem("新建音符事件 · " + ROWS[contextChannel].label())) addEvent(ROWS[contextChannel], contextBeat);
            ImGui.endPopup();
        }
        if (hovered && mx >= axis && my < top + header && (ImGui.isMouseClicked(0) || ImGui.isMouseDragging(0) && rulerDrag)) {
            rulerDrag = true;
            seek(beat);
            return;
        }
        if (!ImGui.isMouseDown(0)) rulerDrag = false;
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
            double delta = Math.rint((mx - anchorX) / unit * divisions) / divisions;
            dragging.startBeat = dragEnd ? originalStart : Math.max(0, dragStart ? Math.min(originalEnd, originalStart + delta) : originalStart + delta);
            dragging.endBeat = dragStart ? originalEnd : Math.max(dragging.startBeat, dragEnd ? originalEnd + delta : dragging.startBeat + originalEnd - originalStart);
            dirty = true;
        }
        if (!ImGui.isMouseDown(0)) {
            if (box) selected.addAll(boxed);
            box = false; dragging = null;
        }
    }

    private boolean rulerDrag;

    private static String beatLabel(double beat, int divisions) {
        return new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout.Position("", beat, divisions).label();
    }

    private void seek(double beat) {
        playhead = Math.clamp(beat, 0, 1_000_000);
        if (preview != null && previewScore != null) preview.seek(Math.max(0, previewScore.secondsAt(playhead)), previewPlaying);
        if (playhead < viewStart.get() || playhead > viewStart.get() + viewSpan.get()) viewStart.set(playhead);
    }

    private void togglePreview(ChartManifest chart) {
        if (chart == null) return;
        if (previewPlaying) { preview.pause(); previewPlaying = false; return; }
        try {
            if (preview == null) {
                var path = ClientChartAccess.activeAudioPath();
                if (path == null) { message = "歌曲尚未就绪"; return; }
                preview = new cn.qingtianxiaoyu.rhythmcmaker.client.playback.InternalAudioEngine();
                previewScore = new cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore(chart, 1);
                previewOpen = preview.open(path, Math.max(0, previewScore.secondsAt(playhead)), 1, ClientChartAccess.config().musicVolumeMultiplier, true);
            } else preview.resume();
            previewPlaying = true;
        } catch (java.io.IOException failure) { stopPreview(); message = "无法打开歌曲试听"; }
    }

    private void updatePlayhead() {
        if (preview == null) return;
        if (previewOpen != null && previewOpen.isCompletedExceptionally() || preview.outputFailure() != null) { stopPreview(); message = "歌曲试听失败"; return; }
        if (!previewPlaying || !preview.isPlaying()) { if (preview.isAtEnd()) stopPreview(); return; }
        playhead = Math.max(0, previewScore.beatAt(preview.seconds()));
        if (playhead > viewStart.get() + viewSpan.get()) viewStart.set(Math.floor(playhead));
    }

    private void stopPreview() {
        if (preview != null) preview.close();
        preview = null; previewPlaying = false; previewScore = null; previewOpen = null;
    }

    @Override public void removed() {
        stopPreview();
        if (client != null && previousPerspective != null) client.options.setPerspective(previousPerspective);
        previousPerspective = null;
        ImGuiRuntime.discardPendingDrawData();
        super.removed();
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

    @Override public void close() { if (awaitingSave) return; if (dirty || !drafts.isEmpty()) closeRequested = true; else super.close(); }
    @Override public boolean keyPressed(KeyInput input) { if (input.isEscape()) close(); return true; }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) { return true; }
    @Override public void blur() {}
    @Override protected void applyBlur(DrawContext context) {}
}
