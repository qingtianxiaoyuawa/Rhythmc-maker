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
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiDockNodeFlags;
import imgui.flag.ImGuiStyleVar;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectPreviewViewport;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.EditorTimelineControls;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiDockNodeAccess;
import org.lwjgl.glfw.GLFW;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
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
    private final EffectPreviewViewport viewport = new EffectPreviewViewport();
    private final ImDouble pitch = new ImDouble(RhythmcMakerClient.getPlaybackPitchPercent());
    private final ImInt divisionsField = new ImInt(1);
    private int divisionsSeen;
    private boolean spaceDown, timelineFocused, pendingPlay;
    private static final String LIBRARY = "轨道列表##track-library";
    private static final String INSPECTOR = "轨道参数设置##track-inspector";
    private static final String TIMELINE = "轨道时间轴##track-timeline";
    private static final float TOOLBAR_HEIGHT = 46;
    private static final int PANEL_BG = 0xFF171D26;
    private static final String[] EASINGS = easingNames();
    private static final String DELETE_TRACK = "删除轨道？##track-delete";
    private static final String DISCARD = "保存轨道改动？##track-discard";
    private final Set<NumEvent> selected = new LinkedHashSet<>();
    private final ImString name = new ImString(200);
    private final ImDouble batchOffset = new ImDouble(1);
    private final cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange range = new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange();
    private int rowScroll;
    private boolean rangeDrag;
    private double rangeGrab;
    private final java.util.Map<Integer, java.util.ArrayDeque<ChartManifest.Track>> undo = new java.util.HashMap<>(), redo = new java.util.HashMap<>();
    private boolean dragRecorded;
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
            if (client.currentScreen == this) renderEditor();
        } finally {
            ImGuiRuntime.endFrame();
            if (client.currentScreen != this) ImGuiRuntime.discardPendingDrawData();
        }
    }

    @Override public void tick() {
        if (client == null || !RhythmcMakerClient.canEditTracks(client) || draft == null
                || !TrackEditorClient.matches(client, chartId)) return;
        if (!TrackEditorClient.busy() && !RhythmcMakerClient.isEffectEditorPreviewPrepared()) {
            RhythmcMakerClient.seekEffectEditorPreview(playhead);
            RhythmcMakerClient.prepareEffectEditorPreview();
        }
        if (pendingPlay && !TrackEditorClient.busy() && previewChunkReady()) {
            pendingPlay = false;
            RhythmcMakerClient.playEffectEditorPlayback();
        }
        if (RhythmcMakerClient.isEffectEditorPreviewPrepared()) {
            playhead = RhythmcMakerClient.effectEditorCurrentBeat();
        }
    }

    public void presentPreview(net.minecraft.client.MinecraftClient client) { viewport.present(client); }

    private void sync() {
        var state = TrackEditorClient.state;
        if (state == null) return;
        chartId = state.chart();
        if (state.busy() || state.rebuilding()) return;
        remember();
        if (divisionsSeen != state.divisions()) { divisionsSeen = state.divisions(); divisionsField.set(divisionsSeen); }
        if (awaitingSave && !TrackEditorClient.busy()) {
            awaitingSave = false;
            var json = new com.google.gson.Gson();
            boolean confirmed = TrackEditorClient.tracks.stream().filter(t -> submitted.containsKey(t.id))
                    .filter(t -> json.toJsonTree(t).equals(submitted.get(t.id))).count() == submitted.size();
            if (confirmed && state.progress() == 100 && state.revision() != revision) {
                drafts.clear(); undo.clear(); redo.clear(); dirty = false; message = "";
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
        var io = ImGui.getIO();
        float width = io.getDisplaySizeX(), height = io.getDisplaySizeY();
        ImGui.pushStyleColor(ImGuiCol.WindowBg, PANEL_BG);
        ImGui.pushStyleColor(ImGuiCol.ChildBg, PANEL_BG);
        ImGui.pushStyleColor(ImGuiCol.DockingEmptyBg, PANEL_BG);
        ImGui.pushStyleColor(ImGuiCol.PopupBg, 0xFF202A36);
        try {
            renderToolbar(width);
            renderDock(width, height);
            boolean locked = TrackEditorClient.busy() || stale || draft == null || closeRequested;
            ImGui.beginDisabled(locked);
            if (ImGui.begin(LIBRARY)) renderList();
            ImGui.end();
            if (ImGui.begin(INSPECTOR) && draft != null) renderInspector();
            ImGui.end();
            if (ImGui.begin(TIMELINE, ImGuiWindowFlags.NoScrollWithMouse | ImGuiWindowFlags.NoScrollbar) && draft != null) renderTimeline(!locked);
            else timelineFocused = false;
            ImGui.end();
            ImGui.endDisabled();
            // Keep the popup owner stable across dock changes.
            ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
            ImGui.setNextWindowSize(1, 1, ImGuiCond.Always);
            if (ImGui.begin("##track-dialog-owner", ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoInputs
                    | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoBackground | ImGuiWindowFlags.NoSavedSettings)) renderDialogs();
            ImGui.end();
        } finally { ImGui.popStyleColor(4); }
    }

    private void renderToolbar(float width) {
        ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
        ImGui.setNextWindowSize(width, TOOLBAR_HEIGHT, ImGuiCond.Always);
        if (ImGui.begin("##track-toolbar", ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings)) {
            ImGui.setCursorPosY(Math.max(0, (TOOLBAR_HEIGHT - ImGui.getFrameHeight()) * .5f));
            ImGui.alignTextToFramePadding();
            ImGui.textColored(0xFF66CCFF, "RhythMC Maker"); ImGui.sameLine(); ImGui.text("轨道编辑器");
            var chart = ClientChartAccess.activeChart();
            var state = TrackEditorClient.state;
            boolean busy = TrackEditorClient.busy();
            String status = pendingPlay ? "等待预览区块…" : awaitingSave ? "正在保存…" : busy ? state != null && state.rebuilding() ? "正在重建制谱器轨道…"
                    : state != null && state.busy() && state.progress() >= 0 ? state.message() + "  " + state.progress() + "%" : "等待服务端…"
                    : drafts.isEmpty() && !dirty ? "已保存" : "未保存";
            float gap = ImGui.getStyle().getItemSpacingX();
            float buttons = 4 * textWidth("保存") + 8 * ImGui.getStyle().getFramePaddingX() + 3 * gap;
            float actionX = ImGui.getWindowContentRegionMaxX() - buttons;
            float titleEnd = ImGui.getItemRectMaxX() - ImGui.getWindowPosX();
            String info = chart == null ? status : chart.title + "  ·  BPM " + chart.bpm + "  ·  " + status;
            if (textWidth(info) + 2 * gap > actionX - titleEnd) info = status;
            float infoX = actionX - gap - textWidth(info);
            if (infoX >= titleEnd + gap) { ImGui.sameLine(infoX); ImGui.textUnformatted(info); }
            ImGui.sameLine(Math.max(titleEnd + gap, actionX));
            ImGui.beginDisabled(busy || stale || !hasHistory(undo));
            if (ImGui.button("撤销")) restore(undo, redo);
            ImGui.endDisabled(); ImGui.sameLine();
            ImGui.beginDisabled(busy || stale || !hasHistory(redo));
            if (ImGui.button("恢复")) restore(redo, undo);
            ImGui.endDisabled(); ImGui.sameLine();
            ImGui.beginDisabled(busy || stale || drafts.isEmpty() && !dirty);
            if (ImGui.button("保存")) save(false);
            ImGui.endDisabled(); ImGui.sameLine();
            if (ImGui.button("关闭")) close();
        }
        ImGui.end();
    }

    private void renderDock(float width, float height) {
        ImGui.setNextWindowPos(0, TOOLBAR_HEIGHT, ImGuiCond.Always);
        ImGui.setNextWindowSize(width, Math.max(1, height - TOOLBAR_HEIGHT), ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0, 0);
        if (ImGui.begin("##track-dock-host", ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoBackground
                | ImGuiWindowFlags.NoBringToFrontOnFocus | ImGuiWindowFlags.NoNavFocus)) {
            int dock = ImGui.getID("track-dock-v1");
            var access = ImGuiDockNodeAccess.getInstance();
            if (!access.hasCentralDockspace(dock)) {
                if (access.exists(dock)) imgui.internal.ImGui.dockBuilderRemoveNode(dock);
                access.addDockSpaceNode(dock);
                imgui.internal.ImGui.dockBuilderSetNodeSize(dock, width, Math.max(1, height - TOOLBAR_HEIGHT));
                ImInt panel = new ImInt(), rest = new ImInt();
                imgui.internal.ImGui.dockBuilderSplitNode(dock, ImGuiDir.Down, .30f, panel, rest);
                imgui.internal.ImGui.dockBuilderDockWindow(TIMELINE, panel.get());
                int main = rest.get();
                imgui.internal.ImGui.dockBuilderSplitNode(main, ImGuiDir.Left, .18f, panel, rest);
                imgui.internal.ImGui.dockBuilderDockWindow(LIBRARY, panel.get());
                imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Right, .29f, panel, rest);
                imgui.internal.ImGui.dockBuilderDockWindow(INSPECTOR, panel.get());
                imgui.internal.ImGui.dockBuilderFinish(dock);
            }
            ImGui.dockSpace(dock, 0, 0, ImGuiDockNodeFlags.PassthruCentralNode);
            if (access.hasCentralDockspace(dock)) {
                var center = access.centralNode(dock);
                viewport.setBounds(center.getPosX(), center.getPosY(), center.getSizeX(), center.getSizeY());
                viewport.drawPreview(ImGui.getWindowDrawList());
                if (!ImGui.isMouseDown(2) || TrackEditorClient.busy() || closeRequested) cameraDrag = false;
                if (!TrackEditorClient.busy() && !closeRequested && viewport.contains(ImGui.getMousePosX(), ImGui.getMousePosY())
                        && !ImGui.getIO().getWantCaptureMouse()) {
                    if (ImGui.isMouseClicked(2)) cameraDrag = true;
                    cameraHeight = Math.clamp(cameraHeight - ImGui.getIO().getMouseWheel(), 72, 98);
                }
                if (cameraDrag && ImGui.isMouseDragging(2)) {
                    cameraZOffset += ImGui.getIO().getMouseDeltaX() * .04;
                    cameraX -= ImGui.getIO().getMouseDeltaY() * .04;
                }
            } else viewport.setBounds(0, 0, 0, 0);
        }
        ImGui.end();
        ImGui.popStyleVar();
    }

    private void renderDialogs() {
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
        if (draft == null) { ImGui.textWrapped("正在读取轨道…"); return; }
        ImGui.setNextItemWidth(Math.max(55, ImGui.getContentRegionAvailX() - 110));
        boolean enter = ImGui.inputInt("##track-cells-per-beat", divisionsField, 0, 0, imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
        ImGui.sameLine(); if (ImGui.smallButton("−")) requestDivisions(divisionsSeen - 1);
        ImGui.sameLine(); if (ImGui.smallButton("＋")) requestDivisions(divisionsSeen + 1);
        if (enter) requestDivisions(divisionsField.get());
        ImGui.textDisabled("每 Beat 分数");
        ImGui.separator();
        if (ImGui.beginChild("##track-list", 0, -ImGui.getFrameHeightWithSpacing(), false)) {
            for (var track : TrackEditorClient.tracks) {
                var entry = drafts.getOrDefault(track.id, track);
                if (ImGui.selectable(ChartTrackRules.label(entry) + (drafts.containsKey(track.id) ? "  *" : "") + "##track-" + track.id, track.id == draft.id) && track.id != draft.id) {
                    remember(); pendingPlay = false; RhythmcMakerClient.stopEffectEditorPreview(); TrackEditorClient.send(Action.SELECT, track.id, null);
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

    private void requestDivisions(int value) {
        pendingPlay = false;
        int target = Math.clamp(value, 1, 32);
        divisionsField.set(divisionsSeen);
        if (target == divisionsSeen) return;
        RhythmcMakerClient.stopEffectEditorPreview();
        TrackEditorClient.send(Action.DIVISIONS, target, null);
    }

    private int pendingDelete = -1;

    private void renderInspector() {
        ImGui.textColored(0xFF66CCFF, selected.isEmpty() ? "轨道属性" : selected.size() == 1 ? "事件属性" : "已选 " + selected.size() + " 个事件");
        if (!message.isBlank()) ImGui.textWrapped(message);
        else if (TrackEditorClient.state != null && TrackEditorClient.state.progress() < 0) ImGui.textWrapped(TrackEditorClient.state.message());
        ImGui.separator();
        if (selected.isEmpty()) {
            section("基本信息");
            field("名称");
            if (ImGui.inputText("##轨道名称", name)) { checkpoint(); draft.name = name.get(); dirty = true; }
            section("音符入场");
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
            field("入场方式");
            if (ImGui.combo("##入场方式", entrance, labels.toArray(String[]::new))) {
                checkpoint();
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
                if (ImGui.checkbox("入场前隐藏", hidden)) { checkpoint(); e.hideBeforeStart = hidden.get(); dirty = true; }
            }
            section("轨道操作");
            ImGui.beginDisabled(dirty);
            if (ImGui.button("复制轨道")) TrackEditorClient.send(Action.COPY, draft.id, null);
            if (ImGui.button("连同音符复制")) TrackEditorClient.send(Action.COPY_NOTES, draft.id, null);
            ImGui.endDisabled();
            ImGui.textWrapped(draft.id == 0 ? "默认轨道不可删除。" : "删除此轨道：先切至其他轨道，再从左侧列表右键删除。");
        } else if (selected.size() == 1) {
            var e = selected.iterator().next();
            section("事件拍点");
            e.startBeat = number("起始拍", e.startBeat); e.endBeat = number("结束拍", e.endBeat);
            section("数值与缓动");
            e.startValue = number("起始值", e.startValue); e.endValue = number("结束值", e.endValue);
            ImInt easing = new ImInt(e.easingType);
            field("缓动");
            if (ImGui.combo("##缓动", easing, EASINGS)) { checkpoint(); e.easingType = easing.get(); dirty = true; }
        } else {
            section("批量管理");
            field("偏移（拍）");
            ImGui.inputDouble("##偏移（拍）", batchOffset);
            if (ImGui.button("平移所选")) batch(false);
            ImGui.sameLine();
            if (ImGui.button("复制所选")) batch(true);
        }
        if (!selected.isEmpty()) {
            section("事件操作");
            if (ImGui.button("删除所选事件")) deleteSelected();
        }
        if (stale) ImGui.textWrapped("轨道定义已被其他玩家修改；当前草稿不会覆盖服务端版本，可关闭后选择放弃。");
    }

    private static void section(String label) {
        ImGui.spacing(); ImGui.separator(); ImGui.textColored(0xFF66CCFF, label);
    }

    private static void field(String label) { ImGui.text(label); ImGui.setNextItemWidth(-1); }

    private double number(String label, double old) {
        ImDouble value = new ImDouble(old);
        field(label);
        if (ImGui.inputDouble("##" + label, value, 0, 0, "%.5g", imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue)) {
            checkpoint(); dirty = true;
        } else return old;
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
        checkpoint();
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

    private int divisions() { return Math.clamp(divisionsSeen, 1, 32); }

    private double maxBeat() {
        var chart = ClientChartAccess.activeChart();
        double length = chart == null ? 1 : chart.totalBeats;
        if (draft != null) for (var channel : ROWS) for (var event : channel.events(draft)) {
            if (Double.isFinite(event.endBeat)) length = Math.max(length, Math.min(1_000_000, event.endBeat));
        }
        return Math.max(1, Math.ceil(length));
    }

    private void renderTimeline(boolean interactive) {
        timelineFocused = ImGui.isWindowFocused();
        if (RhythmcMakerClient.isEffectEditorPlaybackRequested()) {
            playhead = RhythmcMakerClient.effectEditorCurrentBeat();
            range.reveal(playhead, maxBeat());
        }
        int divisions = divisions();
        ImGui.textColored(0xFF66CCFF, "轨道时间轴"); ImGui.sameLine();
        if (EditorTimelineControls.button("track-play", "播放 / 暂停（空格）", RhythmcMakerClient.isEffectEditorPlaybackRequested() || pendingPlay ? EditorTimelineControls.PAUSE : EditorTimelineControls.PLAY)) togglePreview();
        ImGui.sameLine(); if (EditorTimelineControls.button("track-restart", "停止并回到开头", EditorTimelineControls.STOP)) { pendingPlay = false; RhythmcMakerClient.replayEffectEditorPlayback(); seek(0); }
        ImGui.sameLine(); if (EditorTimelineControls.button("track-previous", "上一分拍（←；Shift 整拍）", EditorTimelineControls.PREVIOUS)) seek(playhead - 1.0 / divisions);
        ImGui.sameLine(); if (EditorTimelineControls.button("track-next", "下一分拍（→；Shift 整拍）", EditorTimelineControls.NEXT)) seek(playhead + 1.0 / divisions);
        ImGui.sameLine(); ImGui.text("音高"); ImGui.sameLine();
        ImGui.setNextItemWidth(78);
        if (ImGui.inputDouble("##track-pitch", pitch, 0, 0, "%.1f", imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue)) {
            RhythmcMakerClient.setPlaybackPitchPercent(pitch.get()); pitch.set(RhythmcMakerClient.getPlaybackPitchPercent());
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip("1%–1000%，按 Enter 应用；与特效编辑器共用音高设置。");
        ImGui.sameLine(); ImGui.text("%");
        ImGui.text(beatLabel(playhead, divisions));
        float left = ImGui.getCursorScreenPosX(), top = ImGui.getCursorScreenPosY();
        float width = Math.max(1, ImGui.getContentRegionAvailX());
        float right = left + width, labelWidth = Math.min(240, width * .24f), axis = left + labelWidth;
        float header = 34, height = 24, category = 20, footer = 22;
        float bottom = top + Math.max(header + 1, ImGui.getContentRegionAvailY() - footer);
        float rowsTop = top + header;
        int contentHeight = (int) (height * ROWS.length + category * GROUPS.length);
        int maxRowScroll = Math.max(0, contentHeight - (int) (bottom - rowsTop));
        rowScroll = Math.clamp(rowScroll, 0, maxRowScroll);
        double total = maxBeat(), start = range.left() * total, end = (range.left() + range.span()) * total;
        float unit = (width - labelWidth) / (float) (end - start);
        ImGui.invisibleButton("##track-event-canvas", width, bottom + footer - top);
        boolean hovered = interactive && ImGui.isItemHovered();
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(left, top, right, bottom, 0xFF17120F);
        float mx = ImGui.getMousePosX(), my = ImGui.getMousePosY();
        double beat = Math.clamp(Math.round((start + (mx - axis) / unit) * divisions) / (double) divisions, 0, total);
        draw.pushClipRect(left, rowsTop, right, bottom, true);
        int mouseRow = -1;
        NumEvent hit = null;
        boolean hitStart = false, hitEnd = false;
        var boxed = new LinkedHashSet<NumEvent>();
        for (int i = 0; i < ROWS.length; i++) {
            var channel = ROWS[i];
            float y = rowsTop + i * height + (1 + i / 3) * category - rowScroll;
            if (i % 3 == 0) {
                draw.addRectFilled(left, y - category, right, y, 0xFF2D3745);
                draw.addText(left + 7, y - category + 2, 0xFFB6D8FF, GROUPS[i / 3]);
            }
            if (my >= y && my < y + height) mouseRow = i;
            if (i % 2 == 0) draw.addRectFilled(left, y, right, y + height, 0xFF241D17);
            draw.addText(left + 17, y + 3, 0xFFCFBFB0, channel.label());
        }
        draw.popClipRect();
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
        draw.pushClipRect(axis, rowsTop, right, bottom, true);
        for (int i = 0; i < ROWS.length; i++) {
            float y = rowsTop + i * height + (1 + i / 3) * category - rowScroll;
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
                if (hovered && my >= rowsTop && my < bottom && mx >= Math.max(axis, x1) && mx <= x2 && my >= y + 3 && my <= y + height - 3) {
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
        draw.pushClipRect(axis, top, right, bottom, true);
        float head = axis + (float)(playhead - start) * unit;
        if (head >= axis && head <= right) {
            draw.addLine(head, top + 7, head, bottom, 0xFFFFFFFF);
            draw.addTriangleFilled(head - 6, top, head + 6, top, head, top + 9, 0xFFFFFFFF);
        }
        draw.popClipRect();
        draw.addRectFilled(left, bottom, right, bottom + footer, 0xFF151B23);
        draw.addRectFilled(axis, bottom + 6, right, bottom + 14, 0xFF303A47);
        draw.addRectFilled(axis + (float) range.left() * (right - axis), bottom + 4,
                axis + (float) (range.left() + range.span()) * (right - axis), bottom + 16, 0xFF61A7D8);
        draw.addText(left + 8, bottom + 3, 0xFFB6C1CC, String.format(Locale.ROOT, "%.0f%%", 100 / range.span()));
        if (!interactive) { dragging = null; box = rulerDrag = rangeDrag = false; return; }
        var io = ImGui.getIO();
        if (hovered && ImGui.isMouseClicked(0) && mx >= axis && my >= bottom) {
            double cursor = (mx - axis) / (right - axis);
            rangeGrab = cursor >= range.left() && cursor <= range.left() + range.span() ? cursor - range.left() : range.span() * .5;
            rangeDrag = true;
        }
        if (rangeDrag) {
            if (ImGui.isMouseDown(0)) { range.pan((mx - axis) / (right - axis) - rangeGrab); return; }
            rangeDrag = false;
        }
        if (hovered && io.getMouseWheel() != 0) {
            float wheel = io.getMouseWheel();
            if (io.getKeyAlt()) seek(playhead + Math.copySign(10, -wheel));
            else if (io.getKeyShift()) seek(playhead + Math.copySign(1, -wheel));
            else if (io.getKeyCtrl() && mx >= axis) range.zoom((mx - axis) / (right - axis), wheel, total * divisions);
            else if (!io.getKeyCtrl()) rowScroll = Math.clamp(rowScroll + (wheel > 0 ? -1 : 1) * 3 * (int) height, 0, maxRowScroll);
            io.setMouseWheel(0);
        }
        if (hit != null && !ImGui.isMouseDown(0)) ImGui.setTooltip(beatLabel(hit.startBeat, divisions) + " → "
                + beatLabel(hit.endBeat, divisions) + "\n" + hit.startValue + " → " + hit.endValue);
        if (hovered && mx >= axis && my >= rowsTop && my < bottom && mouseRow >= 0 && ImGui.isMouseClicked(1)) {
            if (hit == null) {
                selected.clear(); contextChannel = mouseRow; contextBeat = beat; ImGui.openPopup("##new-track-event");
            } else {
                if (!selected.contains(hit)) { selected.clear(); selected.add(hit); }
                ImGui.openPopup("##track-event-actions");
            }
        }
        if (ImGui.beginPopup("##track-event-actions")) {
            if (ImGui.menuItem("复制选中事件")) batch(true);
            if (ImGui.menuItem("删除所选事件")) deleteSelected();
            ImGui.endPopup();
        }
        if (ImGui.beginPopup("##new-track-event")) {
            if (ImGui.menuItem("新建音符事件 · " + ROWS[contextChannel].label())) addEvent(ROWS[contextChannel], contextBeat);
            ImGui.endPopup();
        }
        if (hovered && mx >= axis && my < rowsTop && ImGui.isMouseClicked(0)) rulerDrag = true;
        if (rulerDrag) {
            if (ImGui.isMouseDown(0)) { seek(beat); return; }
            rulerDrag = false; RhythmcMakerClient.flushEffectEditorPreviewSeek();
        }
        if (hovered && ImGui.isMouseClicked(0)) {
            anchorX = mx; anchorY = my;
            boolean ctrl = ImGui.getIO().getKeyCtrl();
            if (!ctrl) selected.clear();
            if (hit == null) box = mx >= axis && my >= rowsTop && my < bottom;
            else if (ctrl && selected.contains(hit)) selected.remove(hit);
            else {
                selected.add(hit);
                if (!ctrl) {
                    dragging = hit; originalStart = hit.startBeat; originalEnd = hit.endBeat;
                    dragStart = hitStart; dragEnd = hitEnd; dragRecorded = false;
                }
            }
        }
        if (dragging != null && ImGui.isMouseDragging(0)) {
            double delta = Math.rint((mx - anchorX) / unit * divisions) / divisions;
            if (!dragRecorded && delta != 0) { checkpoint(); dragRecorded = true; }
            if (!dragRecorded) return;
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
        double limit = ClientChartAccess.activeChart() == null ? 0 : ClientChartAccess.activeChart().totalBeats;
        playhead = Math.clamp(beat, 0, Math.max(0, limit));
        range.reveal(playhead, maxBeat());
        RhythmcMakerClient.seekEffectEditorPreview(playhead);
    }

    private boolean previewChunkReady() {
        if (client == null || client.world == null || !RhythmcMakerClient.isEffectEditorPreviewPrepared()) return false;
        var chart = ClientChartAccess.activeChart();
        if (chart == null) return false;
        double z = cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates.editorWorldZAtBeat(chart, playhead);
        return client.world.getChunkManager().isChunkLoaded(0, Math.floorDiv((int)Math.floor(z), 16));
    }

    private void togglePreview() {
        if (pendingPlay) { pendingPlay = false; return; }
        if (RhythmcMakerClient.isEffectEditorPlaybackRequested() || previewChunkReady()) RhythmcMakerClient.toggleEffectEditorPlayback();
        else pendingPlay = true;
    }

    @Override public void removed() {
        RhythmcMakerClient.stopEffectEditorPreview();
        viewport.close();
        if (client != null && previousPerspective != null) client.options.setPerspective(previousPerspective);
        previousPerspective = null;
        ImGuiRuntime.saveWindowSettings();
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
        checkpoint();
        var event = new NumEvent(start, end, value, value, 0);
        events.add(event); selected.clear(); selected.add(event); dirty = true;
        range.reveal(start, maxBeat());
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
    private void deleteSelected() {
        if (selected.isEmpty()) return;
        checkpoint();
        for (var channel : ROWS) channel.events(draft).removeIf(selected::contains);
        selected.clear(); dirty = true;
    }

    private boolean hasHistory(java.util.Map<Integer, java.util.ArrayDeque<ChartManifest.Track>> history) {
        return draft != null && history.containsKey(draft.id) && !history.get(draft.id).isEmpty();
    }

    private void push(java.util.Map<Integer, java.util.ArrayDeque<ChartManifest.Track>> history) {
        var stack = history.computeIfAbsent(draft.id, ignored -> new java.util.ArrayDeque<>());
        if (stack.size() == 32) stack.removeLast();
        stack.push(ChartTrackRules.copy(draft));
    }

    private void checkpoint() { push(undo); redo.remove(draft.id); }

    private void restore(java.util.Map<Integer, java.util.ArrayDeque<ChartManifest.Track>> from, java.util.Map<Integer, java.util.ArrayDeque<ChartManifest.Track>> to) {
        if (!hasHistory(from)) return;
        push(to);
        draft = from.get(draft.id).pop();
        name.set(draft.name);
        selected.clear(); dragging = null; box = false;
        dirty = true;
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) { close(); return true; }
        if (!ImGuiRuntime.isInitialized() || TrackEditorClient.busy() || stale || closeRequested || draft == null) return true;
        var io = ImGui.getIO();
        if (io.getWantTextInput() || ImGui.isAnyItemActive()) return true;
        int key = input.key(), mods = input.modifiers();
        boolean control = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (control && key == GLFW.GLFW_KEY_Z && !shift) restore(undo, redo);
        else if (control && (key == GLFW.GLFW_KEY_Y || key == GLFW.GLFW_KEY_Z)) restore(redo, undo);
        else if (control && key == GLFW.GLFW_KEY_A && timelineFocused) {
            for (var channel : ROWS) selected.addAll(channel.events(draft));
        } else if (timelineFocused && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) deleteSelected();
        else if (key == GLFW.GLFW_KEY_SPACE && !spaceDown) { spaceDown = true; togglePreview(); }
        else if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            seek(playhead + (key == GLFW.GLFW_KEY_LEFT ? -1 : 1) * (shift ? 1.0 : 1.0 / divisions()));
        }
        return true;
    }
    @Override public boolean keyReleased(KeyInput input) { if (input.key() == GLFW.GLFW_KEY_SPACE) spaceDown = false; return true; }
    @Override public boolean charTyped(net.minecraft.client.input.CharInput input) { return true; }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) { return true; }
    @Override public void blur() {}
    @Override protected void applyBlur(DrawContext context) {}
}
