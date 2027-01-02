package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackPoints.Point;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.TimelineDot;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.TimelineHelp;
import java.util.List;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackPoints;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackEventChannel;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Action;
import imgui.ImGui;
import imgui.ImDrawList;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiDataType;
import imgui.flag.ImGuiDockNodeFlags;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiSliderFlags;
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

final class TrackEditorScreen extends Screen implements TrackPreviewScreen {
    private final TimelineHelp help=new TimelineHelp();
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
    private final TempoTimeline tempoPanel = new TempoTimeline();
    private boolean enteringTempo, enterAfterSave, savingTempo, leaveAfterSave;
    private int destination;
    private double savedSeconds;
    private long tempoBaseRevision;
    private void openTempo() {
        if(TrackEditorClient.tempos.isEmpty() || TrackEditorClient.tempoRevision!=revision){
            message="节奏表尚未同步或超过编辑上限";return;
        }
        tempoBaseRevision=revision;
        tempoPanel.open(TrackEditorClient.tempos);
        tempoOpen=true;message="";box=false;drag=null;dragging=null;
    }
    private void returnToTrack(int id) {
        destination=id;
        if(tempoPanel.dirty()){closeRequested=true;return;}
        leaveTempo();
    }
    private void leaveTempo() {
        tempoOpen=false;message="";closeRequested=false;
        if(destination!=draft.id) {
            pendingPlay=false;RhythmcMakerClient.stopEffectEditorPreview();
            TrackEditorClient.send(Action.SELECT,destination,null);
        }
    }
    private boolean saveTempo(boolean exit) {
        if(savingTempo||TrackEditorClient.busy()||!tempoPanel.dirty())return false;
        if(tempoBaseRevision!=TrackEditorClient.state.revision()){message="谱面已更新，请重新进入全谱 BPM";return false;}
        try {
            pendingPlay=false;
            savedSeconds=cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(TrackEditorClient.tempos,120).beatToSeconds(playhead);
            RhythmcMakerClient.stopEffectEditorPreview();
            if(!TrackEditorClient.send(Action.TEMPO,draft.id,tempoPanel.data()))return false;
            savingTempo=true;leaveAfterSave=exit;message="正在保存全谱 BPM…";return true;
        }catch(IllegalArgumentException bad){message=bad.getMessage();return false;}
    }
    private boolean tempoOpen;
    private long tempoEpoch;
    private int divisionsSeen;
    private long layoutNoticeUntil;
    private String layoutNotice = "";
    void layoutCompleted(String notice) {
        layoutNotice=notice;
        layoutNoticeUntil=System.nanoTime()+4_000_000_000L;
    }
    private boolean spaceDown, timelineFocused, pendingPlay;
    private static final String LIBRARY = "轨道列表##track-library";
    private static final String INSPECTOR = "轨道参数设置##track-inspector";
    private static final String TIMELINE = "轨道时间轴##track-timeline";
    private static final float TOOLBAR_HEIGHT = 46;
    private static final int TIMELINE_GOLD = EditorTimelineControls.ACCENT;
    private static final int TIMELINE_RULE = EditorTimelineControls.RULE;
    private static final String[] EASINGS = easingNames();
    private static final String DELETE_TRACK = "删除轨道？##track-delete";
    private static final String DISCARD = "保存轨道改动？##track-discard";
    private static final String CONVERT = "转换旧轨道事件？##track-convert";
    private static final int[] ACCENTS = {0xfff6b564, 0xffff9cb6, 0xffadd661, 0xff64b8ff};
    private final Set<Point> selected = new LinkedHashSet<>();
    private final ImString name = new ImString(200);
    private TrackPoints points;
    private static List<Point> clipboard = List.of();
    private static int copiedCurve = -1;
    private boolean createHeld, createRequested;
    private long stageRevision, noticeUntil;
    private String notice = "";
    private boolean popupOpen;
    private void notifyTimeline(String text) {
        notice = text;
        noticeUntil = System.nanoTime() + 1_800_000_000L;
    }
    private void modified() { dirty = true; stageRevision++; }
    long stageRevision() { return stageRevision; }
    ChartManifest.Track cameraTrack(int id) {
        if (draft != null && draft.id == id) return draft;
        return drafts.get(id);
    }
    private int curveFilter;
    private TrackEventChannel pendingConvert, converting;
    private final cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange range = new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange();
    private int rowScroll;
    private boolean rangeDrag;
    private double rangeGrab;
    private final java.util.Map<Integer, java.util.ArrayDeque<ChartManifest.Track>> undo = new java.util.HashMap<>(), redo = new java.util.HashMap<>();
    private boolean dragRecorded, box;
    private double dragTotal, appliedDragDelta;
    private String chartId, message = "";
    private int revision = -1, deleteId = -1;
    private final java.util.Map<Integer, ChartManifest.Track> drafts = new java.util.LinkedHashMap<>();
    private final java.util.Map<Integer, com.google.gson.JsonElement> submitted = new java.util.HashMap<>();
    private boolean closeAfterSave;
    private ChartManifest.Track draft;
    private boolean dirty, awaitingSave, stale, closeRequested;
    private float anchorX, anchorY;
    private Point dragging, valueEditEvent;
    private TrackPoints.Drag drag;
    private int valueEditField;
    private boolean focusValueEdit, sliderRecorded, numericEditRecorded;
    private final ImDouble exactValue = new ImDouble();
    private final ImDouble sliderValue = new ImDouble();
    private void reloadPoints() {
        points = draft == null ? null : new TrackPoints(draft, divisions());
        selected.clear();
        dragging = valueEditEvent = null;
        drag = null;
        box = false;
        pendingConvert = converting = null;
    }

    TrackEditorScreen() { super(Text.literal("轨道编辑器")); }

    @Override protected void init() {
        if (previousPerspective == null && client != null) {
            previousPerspective = client.options.getPerspective();
            previewFov = client.options.getFov().getValue().floatValue();
        }
        if (client != null) client.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
    }

    public double idleCameraBeat() { return playhead; }

    private static final com.google.gson.Gson STAGE_JSON = new com.google.gson.Gson();

    String stageDraft() {
        remember();
        return drafts.isEmpty() ? "" : STAGE_JSON.toJson(drafts.values());
    }

    void stageMessage(String text) { message = text; }

    public net.minecraft.util.math.Vec3d cameraPosition(double beat) {
        var chart = ClientChartAccess.activeChart();
        double z = chart == null ? -3
                : cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        return new net.minecraft.util.math.Vec3d(cameraX, cameraHeight, z + cameraZOffset);
    }

    public float previewFov() { return previewFov; }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client == null || !RhythmcMakerClient.canEditTracks(client)) { super.close(); return; }
        if (chartId != null && !TrackEditorClient.matches(client, chartId)) { super.close(); return; }
        if (!ImGuiRuntime.beginFrame(client,waveform::captureWheel)) return;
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
        if(!EditorStageCamera.down(client,GLFW.GLFW_KEY_R))createHeld=false;
        if(!EditorStageCamera.down(client,GLFW.GLFW_KEY_SPACE))spaceDown=false;
        chartId = state.chart();
        if (tempoOpen
                && !TrackEditorClient.busy()
                && state.progress() < 0
                && !state.message().isBlank()) message = state.message();
        else if (tempoOpen && !TrackEditorClient.busy() && message.startsWith("正在保存全谱 BPM"))
            message = "";
        if (tempoEpoch != TrackEditorClient.tempoEpoch) {
            undo.clear();
            redo.clear();
            tempoEpoch = TrackEditorClient.tempoEpoch;
        }
        if (state.busy() || state.rebuilding()) return;
        if(savingTempo && !TrackEditorClient.busy()){
            savingTempo=false;
            if(state.progress()>=0 && state.revision()!=tempoBaseRevision && tempoPanel.matches(TrackEditorClient.tempos)){
                tempoBaseRevision=state.revision();
                tempoPanel.acknowledged();
                tempoPanel.open(TrackEditorClient.tempos);
                playhead=cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(TrackEditorClient.tempos,120).secondsToBeat(savedSeconds);
                message="全谱 BPM 已保存";
                if(leaveAfterSave)leaveTempo();
            } else message=state.message().isBlank()?"未收到 BPM 保存确认，草稿已保留":state.message();
            leaveAfterSave=false;
        }
        remember();
        if (divisionsSeen != state.divisions()) { divisionsSeen = state.divisions(); divisionsField.set(divisionsSeen); }
        if (awaitingSave && !TrackEditorClient.busy()) {
            awaitingSave = false;
            var json = new com.google.gson.Gson();
            boolean confirmed = TrackEditorClient.tracks.stream().filter(t -> submitted.containsKey(t.id))
                    .filter(t -> json.toJsonTree(t).equals(submitted.get(t.id))).count() == submitted.size();
            if (confirmed && state.progress() == 100 && state.revision() != revision) {
                for(var entry:submitted.entrySet())EditSessions.saved("轨道 "+entry.getKey(),entry.getValue(),
                        undo.getOrDefault(entry.getKey(),new java.util.ArrayDeque<>()),redo.getOrDefault(entry.getKey(),new java.util.ArrayDeque<>()));
                drafts.clear(); undo.clear(); redo.clear(); dirty = false; message = "";
                if (closeAfterSave) { super.close(); return; }
                if(enterAfterSave){revision=state.revision();loadDraft();openTempo();}
            } else message = state.message().isBlank() ? "未收到保存确认，请重试" : state.message();
            closeAfterSave = false;enterAfterSave=false;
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
        reloadPoints();
        if(draft!=null&&!dirty&&!undo.containsKey(draft.id)&&!redo.containsKey(draft.id)){
            int steps=EditSessions.restore("轨道 "+draft.id,new com.google.gson.Gson().toJsonTree(draft),
                    undo.computeIfAbsent(draft.id,id->new java.util.ArrayDeque<>()),redo.computeIfAbsent(draft.id,id->new java.util.ArrayDeque<>()));
            while(steps<0&&hasHistory(undo)){restore(undo,redo);steps++;}
            while(steps>0&&hasHistory(redo)){restore(redo,undo);steps--;}
            if(EditSessions.tempoRequested()&&!tempoOpen)openTempo();
        }
    }

    private final imgui.ImVec2 measuredText = new imgui.ImVec2();

    private float textWidth(String text) {
        ImGui.calcTextSize(measuredText, text);
        return measuredText.x;
    }

    private void renderEditor() {
        var io = ImGui.getIO();
        float width = io.getDisplaySizeX(), height = io.getDisplaySizeY();
        ImGuiRuntime.pushEditorStyle();
        try {
            renderToolbar(width);
            renderDock(width, height);
            boolean locked = help.active() || TrackEditorClient.busy() || stale || draft == null || closeRequested;
            ImGui.beginDisabled(locked);
            if (ImGui.begin(LIBRARY)) renderList();
            ImGui.end();
            if (ImGui.begin(INSPECTOR) && draft != null) renderInspector();
            ImGui.end();
            renderTimelinePanel(locked);
            createRequested = false;
            EditorStageCamera.frame(viewport, locked || converting != null || deleteId >= 0 && ImGui.isPopupOpen(DELETE_TRACK), stageRevision);
            ImGui.endDisabled();
            // Keep the popup owner stable across dock changes.
            ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
            ImGui.setNextWindowSize(1, 1, ImGuiCond.Always);
            if (ImGui.begin("##track-dialog-owner", ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoInputs
                    | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoBackground | ImGuiWindowFlags.NoSavedSettings)) renderDialogs();
            popupOpen = ImGui.isPopupOpen("",imgui.flag.ImGuiPopupFlags.AnyPopup);
            ImGui.end();
        } finally { ImGuiRuntime.popEditorStyle(); }
    }

    private void renderTimelinePanel(boolean locked) {
        // Use the same ImGui dock and input colours as the effect timeline.
        if (ImGui.begin(TIMELINE, ImGuiWindowFlags.NoScrollWithMouse | ImGuiWindowFlags.NoScrollbar) && draft != null) renderTimeline(!locked);
        else timelineFocused = false;
        waveform.bookmarkMenu(ClientChartAccess.activeChart());
        ImGui.end();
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
                    : (tempoOpen?!tempoPanel.dirty():drafts.isEmpty() && !dirty) ? "已保存" : "未保存";
            if(!busy && !pendingPlay && !awaitingSave && System.nanoTime()<layoutNoticeUntil)
                status=layoutNotice;
            float gap = ImGui.getStyle().getItemSpacingX();
            float buttons = (tempoOpen?textWidth(" BPM"):0) + 5 * textWidth("保存") + 10 * ImGui.getStyle().getFramePaddingX() + 4 * gap;
            float actionX = ImGui.getWindowContentRegionMaxX() - buttons;
            float titleEnd = ImGui.getItemRectMaxX() - ImGui.getWindowPosX();
            String info =
                    chart == null
                            ? status
                            : chart.title
                                    + "  ·  BPM "
                                    + (TrackEditorClient.tempos.isEmpty()
                                            ? chart.bpm
                                            : cn.qingtianxiaoyu.rhythmcmaker.chart.editing
                                                    .ChartTempoEdit.current(
                                                    tempoOpen?tempoPanel.data():TrackEditorClient.tempos, timelineHead()))
                                    + "  ·  "
                                    + status;
            if (textWidth(info) + 2 * gap > actionX - titleEnd) info = status;
            float infoX = actionX - gap - textWidth(info);
            if (infoX >= titleEnd + gap) { ImGui.sameLine(infoX); ImGui.textUnformatted(info); }
            ImGui.sameLine(Math.max(titleEnd + gap, actionX));
            help.button(tempoOpen?TimelineHelp.Mode.TEMPO:TimelineHelp.Mode.TRACK);
            ImGui.sameLine();
            if(tempoOpen){
                tempoPanel.toolbar(()->saveTempo(false),()->returnToTrack(0),busy||savingTempo||closeRequested);
                ImGui.end();return;
            }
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
            ImGui.dockSpace(dock, 0, 0, ImGuiDockNodeFlags.PassthruCentralNode | ImGuiDockNodeFlags.NoDockingInCentralNode);
            if (access.hasCentralDockspace(dock)) {
                var center = access.centralNode(dock);
                viewport.setBounds(center.getPosX(), center.getPosY(), center.getSizeX(), center.getSizeY());
                if (!ImGui.isMouseDown(2) || EditorStageCamera.requested() || TrackEditorClient.busy() || closeRequested) cameraDrag = false;
                if (!help.active() && !EditorStageCamera.requested() && !TrackEditorClient.busy() && !closeRequested && viewport.contains(ImGui.getMousePosX(), ImGui.getMousePosY())
                        && !ImGui.getIO().getWantCaptureMouse()) {
                    if (ImGui.isMouseClicked(2)) cameraDrag = true;
                    cameraHeight = Math.clamp(cameraHeight - ImGui.getIO().getMouseWheel(), 72, 98);
                }
                if (cameraDrag && ImGui.isMouseDragging(2)) {
                    cameraZOffset += ImGui.getIO().getMouseDeltaX() * .04;
                    cameraX -= ImGui.getIO().getMouseDeltaY() * .04;
                }
            } else viewport.setBounds(0, 0, 0, 0);
        } else viewport.setBounds(0, 0, 0, 0);
        ImGui.end();
        ImGui.popStyleVar();
        viewport.drawPreview();
    }

    private void renderDialogs() {
        if (pendingConvert != null) {
            converting = pendingConvert;
            pendingConvert = null;
            ImGui.openPopup(CONVERT);
        }
        if (ImGui.beginPopupModal(CONVERT, ImGuiWindowFlags.AlwaysAutoResize)) {
            if (converting != null) {
                ImGui.textColored(0xff64b8ff, converting.label() + " · 旧事件重叠或无法直接编辑");
                ImGui.text("转换会在原段边界采样，段内改为线性，可能改变播放效果。");
                ImGui.text("取消将保留原数据，不影响其他通道。");
                if (ImGui.button("确认转换") && !stale && !TrackEditorClient.busy()) {
                    try {
                        points.convert(converting, divisions(), this::checkpoint);
                        selected.clear(); modified(); message = "";
                    } catch (IllegalArgumentException invalid) { message = invalid.getMessage(); }
                    ImGui.closeCurrentPopup();
                }
                ImGui.sameLine();
            }
            if (ImGui.button("取消") || converting == null) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        } else converting = null;
        if (pendingDelete >= 0) { deleteId = pendingDelete; pendingDelete = -1; ImGui.openPopup(DELETE_TRACK); }
        if (ImGui.beginPopupModal(DELETE_TRACK, ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text("将永久删除这条轨道的事件和音符。");
            if (ImGui.button("确认删除") && TrackEditorClient.send(Action.DELETE, deleteId, null)) ImGui.closeCurrentPopup();
            ImGui.sameLine(); if (ImGui.button("取消")) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }
        if (closeRequested && !awaitingSave) ImGui.openPopup(DISCARD);
        if (ImGui.beginPopupModal(DISCARD, ImGuiWindowFlags.AlwaysAutoResize)) {
            if(tempoOpen||enteringTempo){
                ImGui.text(tempoOpen?"全谱 BPM 尚未保存。":"修改 BPM 前，请先处理轨道草稿。");
                ImGui.beginDisabled(TrackEditorClient.busy()||stale);
                if(ImGui.button(tempoOpen?"保存并退出":"保存并进入") && (tempoOpen?saveTempo(true):save(false))){
                    enterAfterSave=enteringTempo;enteringTempo=closeRequested=false;ImGui.closeCurrentPopup();
                }
                ImGui.endDisabled();ImGui.sameLine();
                if(ImGui.button(tempoOpen?"丢弃并退出":"丢弃并进入")){
                    ImGui.closeCurrentPopup();closeRequested=enteringTempo=false;
                    if(tempoOpen)leaveTempo();
                    else {drafts.clear();dirty=false;undo.clear();redo.clear();loadDraft();openTempo();}
                }
                ImGui.sameLine();
                if(ImGui.button("继续编辑")){closeRequested=enteringTempo=false;ImGui.closeCurrentPopup();}
                ImGui.endPopup();return;
            }
            ImGui.text("有未保存的轨道设置和事件。");
            if (!message.isBlank()) ImGui.textWrapped(message);
            ImGui.beginDisabled(stale || TrackEditorClient.busy());
            if (ImGui.button("保存并退出") && save(true)) { closeRequested = false; ImGui.closeCurrentPopup(); }
            ImGui.endDisabled(); ImGui.sameLine();
            if (ImGui.button("丢弃并退出")) { ImGui.closeCurrentPopup(); super.close(); }
            ImGui.sameLine(); if (ImGui.button("继续编辑")) { closeRequested = false; ImGui.closeCurrentPopup(); }
            ImGui.endPopup();
        }
    }

    private void renderList() {
        ImGui.textColored(0xFF66CCFF, "轨道列表");
        if (draft == null) { ImGui.textWrapped("正在读取轨道…"); return; }
        ImGui.beginDisabled(tempoOpen);
        ImGui.setNextItemWidth(Math.max(55, ImGui.getContentRegionAvailX() - 110));
        ImGui.inputInt("##track-cells-per-beat", divisionsField, 0, 0);
        if (ImGui.isItemDeactivatedAfterEdit()) requestDivisions(divisionsField.get());
        ImGui.sameLine(); if (ImGui.smallButton("−")) requestDivisions(divisionsSeen - 1);
        ImGui.sameLine(); if (ImGui.smallButton("＋")) requestDivisions(divisionsSeen + 1);
        ImGui.textDisabled("每 Beat 分数");
        ImGui.endDisabled();
        if (ImGuiRuntime.listItem("全谱 BPM##global-tempo", tempoOpen, ImGui.getTextLineHeight())&&!tempoOpen) {
            if(dirty||!drafts.isEmpty()){closeRequested=enteringTempo=true;}
            else openTempo();
        }
        ImGui.separator();
        if (ImGui.beginChild("##track-list", 0, -ImGui.getFrameHeightWithSpacing(), false)) {
            for (var track : TrackEditorClient.tracks) {
                var entry = drafts.getOrDefault(track.id, track);
                if (ImGuiRuntime.listItem(
                        ChartTrackRules.label(entry)
                                + (drafts.containsKey(track.id) ? "  *" : "")
                                + "##track-"
                                + track.id,
                        track.id == draft.id && !tempoOpen, ImGui.getTextLineHeight())) {
                    if(tempoOpen) returnToTrack(track.id);
                    else if (track.id != draft.id) {
                    remember(); pendingPlay = false; RhythmcMakerClient.stopEffectEditorPreview(); TrackEditorClient.send(Action.SELECT, track.id, null);
                    }
                }
                if (ImGui.isItemHovered()) ImGui.setTooltip(ChartTrackRules.label(entry) + "  ·  " + track.id);
                if (!tempoOpen && ImGui.beginPopupContextItem("##track-actions-" + track.id)) {
                    if (!drafts.isEmpty() || dirty) ImGui.text("请先保存草稿");
                    else if (track.id == 0) ImGui.text("默认轨道不可删除");
                    else if (track.id == draft.id) ImGui.text("先切换到其他轨道，再右键删除此轨道");
                    else if (ImGui.menuItem("删除轨道")) pendingDelete = track.id;
                    ImGui.endPopup();
                }
            }
        }
        ImGui.endChild();
        ImGui.beginDisabled(tempoOpen || dirty || !drafts.isEmpty());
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
        if (tempoOpen) {
            if (!message.isBlank()) ImGui.textWrapped(message);
            tempoPanel.inspector();
            return;
        }
        if (selected.size() != 1 || !selected.contains(valueEditEvent)) valueEditEvent = null;
        ImGui.textColored(0xFF66CCFF, selected.isEmpty() ? "轨道属性" : selected.size() == 1 ? "事件属性" : "事件属性 · 已选 " + selected.size() + " 个事件");
        if (!message.isBlank()) ImGui.textWrapped(message);
        else if (TrackEditorClient.state != null && TrackEditorClient.state.progress() < 0) ImGui.textWrapped(TrackEditorClient.state.message());
        ImGui.separator();
        if (selected.isEmpty()) {
            section("基本信息");
            field("名称");
            boolean renamed = ImGui.inputText("##轨道名称", name);
            if (ImGui.isItemActivated()) numericEditRecorded = false;
            if (renamed) { recordNumericEdit(); draft.name = name.get(); }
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
                modified();
            }
            if (draft.entrance != null) {
                var e = draft.entrance;
                e.lead = number("提前拍数", e.lead); e.duration = number("持续拍数", e.duration);
                var hidden = new imgui.type.ImBoolean(e.hideBeforeStart);
                if (ImGui.checkbox("入场前隐藏", hidden)) { checkpoint(); e.hideBeforeStart = hidden.get(); modified(); }
            }
            section("轨道操作");
            ImGui.beginDisabled(dirty);
            if (ImGui.button("复制轨道")) TrackEditorClient.send(Action.COPY, draft.id, null);
            if (ImGui.button("连同音符复制")) TrackEditorClient.send(Action.COPY_NOTES, draft.id, null);
            ImGui.endDisabled();
            ImGui.textWrapped(draft.id == 0 ? "默认轨道不可删除。" : "删除此轨道：先切至其他轨道，再从左侧列表右键删除。");
        } else if (selected.size() == 1) {
            var p = selected.iterator().next();
            section(p.channel.label());
            if (p.fixed()) ImGui.textDisabled("起始点 · Beat 1 · 时间固定");
            else {
                editPointBeat(p);
                if (ImGui.checkbox("瞬间变化", p.jump)) {
                    checkpoint(); p.setJump(!p.jump); changed(p);
                }
            }
            var limits = SliderLimits.forChannel(p.channel);
            double in = p.jump ? eventValue(p, 0, "进入值", p.in, limits) : p.in;
            double out = eventValue(p, 1, p.jump ? "离开值" : "数值", p.out, limits);
            if (in != p.in || out != p.out) {
                p.in = p.jump ? in : out; p.out = out;
                changed(p);
            }
            section("到下一事件的曲线");
            boolean last = points.row(p.channel).getLast() == p;
            if (last) ImGui.textWrapped("末点保持当前值，新增下一点后启用此曲线。");
            ImGui.beginDisabled(last);
            if (ImGui.button(EASINGS[p.curve] + "##curve", -1, 0)) ImGui.openPopup("##track-curves");
            float arrowX = ImGui.getItemRectMaxX() - 13;
            float arrowY = (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) / 2;
            EditorTimelineControls.sharpTriangle(ImGui.getWindowDrawList(), arrowX - 4, arrowY - 2,
                    arrowX + 4, arrowY - 2, arrowX, arrowY + 3, last ? 0xff877d72 : 0xffeadacc);
            curvePicker(p);
            drawEasing(p.curve);
            ImGui.endDisabled();
        } else {
            ImGui.textWrapped("不能编辑多个事件");
            ImGui.textDisabled("在时间轴拖动所选事件，或右键复制、删除。");
        }
        if (!message.isBlank()) ImGui.textWrapped(message);
        if (stale) ImGui.textWrapped("轨道定义已被其他玩家修改；当前草稿不会覆盖服务端版本，可关闭后选择放弃。");
    }

    private static void section(String label) {
        ImGui.spacing(); ImGui.separator(); ImGui.textColored(0xFF66CCFF, label);
    }

    private static void field(String label) { ImGui.text(label); ImGui.setNextItemWidth(-1); }

    private double number(String label, double old) {
        ImDouble value = new ImDouble(old);
        field(label);
        if (!inputDraftNumber("##" + label, value, "%.5g") || !Double.isFinite(value.get()) || value.get() == old) return old;
        recordNumericEdit();
        return value.get();
    }

    private boolean inputDraftNumber(String id, ImDouble value, String format) {
        boolean changed = ImGui.inputDouble(id, value, 0, 0, format);
        if (ImGui.isItemActivated()) numericEditRecorded = false;
        return changed;
    }

    private void recordNumericEdit() {
        // A multi-digit entry updates the draft live but remains a single undo step.
        if (!numericEditRecorded) { checkpoint(); numericEditRecorded = true; }
        modified();
    }

    private void changed(Point p) {
        points.commit(p.channel);
        modified(); message = "";
    }

    private boolean component(String id, ImInt n, float width) {
        ImGui.setNextItemWidth(width);
        boolean edited = ImGui.inputInt(id, n, 0, 0);
        if (ImGui.isItemActivated()) numericEditRecorded = false;
        return edited;
    }

    private void editPointBeat(Point p) {
        double beat;
        int div;
        if (p.position == null) {
            var raw = new ImDouble(p.beat + 1);
            field("拍点（原始小数）");
            if (!inputDraftNumber("##point-time", raw, "%.16g")) return;
            beat = raw.get() - 1; div = 0;
        } else {
            var pos = p.position;
            ImGui.text("整拍  +  分子 / 分母");
            float w = Math.max(28, (ImGui.getContentRegionAvailX() - 58) / 3);
            var whole = new ImInt(pos.whole() + 1);
            var num = new ImInt(pos.numerator());
            var den = new ImInt(pos.denominator());
            boolean edited = component("##point-whole", whole, w);
            ImGui.sameLine(); ImGui.text("+"); ImGui.sameLine();
            edited |= component("##point-num", num, w);
            ImGui.sameLine(); ImGui.text("/"); ImGui.sameLine();
            edited |= component("##point-den", den, w);
            if (!edited) return;
            var next = new EditorBeat(whole.get() - 1, num.get(), den.get());
            if (!next.isValid()) { message = "检查拍点和分数（分母 1–1000）"; return; }
            beat = next.value(); div = next.denominator();
        }
        try {
            if(beat>p.beat&&beat>cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(ClientChartAccess.activeChart())){message="超出歌曲末尾";return;}
            points.checkPlacement(List.of(p), beat - p.beat, false);
            recordNumericEdit();
            p.moveTo(beat, div);
            changed(p);
        } catch (IllegalArgumentException invalid) { message = invalid.getMessage(); }
    }

    private double eventValue(Point event, int fieldIndex, String label, double current, SliderLimits limits) {
        field(label);
        String id = "##event-value-" + fieldIndex;
        if (valueEditEvent == event && valueEditField == fieldIndex) {
            boolean focusing = focusValueEdit;
            if (focusing) { ImGui.setKeyboardFocusHere(); focusValueEdit = false; }
            boolean changed = inputDraftNumber(id + "-exact", exactValue, "%.10g");
            if (!focusing && !ImGui.isItemActive()) valueEditEvent = null;
            if (changed) {
                if (!ChartTrackRules.validValue(exactValue.get())) {
                    message = "请输入有限数值，绝对值不得大于 10,000。";
                    return current;
                }
                if (exactValue.get() == current) return current;
                recordNumericEdit(); message = "";
                return exactValue.get();
            }
            return current;
        }
        // Clamp only the thumb display. Existing exact values must not be rewritten just by drawing the slider.
        sliderValue.set(Math.clamp(current, limits.min(), limits.max()));
        String format = Math.abs(current - limits.snap(current)) > 1e-8
                ? String.format(Locale.ROOT, "%.8g（精确值）", current)
                : limits.stepsPerUnit()==1 ? "%.0f°" : "%.1f";
        boolean changed = ImGui.sliderScalar(id, ImGuiDataType.Double, sliderValue, limits.min(), limits.max(), format, ImGuiSliderFlags.NoInput);
        if (ImGui.isItemActivated()) sliderRecorded = false;
        if (ImGui.isItemHovered()) ImGui.setTooltip("拖动滑条  ·  Ctrl + 左键输入精确值（不受滑条区间限制）");
        if (ImGui.isItemHovered() && ImGui.getIO().getKeyCtrl() && ImGui.isMouseClicked(0)) {
            valueEditEvent = event; valueEditField = fieldIndex; focusValueEdit = true; exactValue.set(current);
            return current;
        }
        if (!changed) return current;
        sliderValue.set(limits.snap(sliderValue.get()));
        if (sliderValue.get() == current) return current;
        if (!sliderRecorded) { checkpoint(); sliderRecorded = true; }
        modified(); message = "";
        return sliderValue.get();
    }

    private record SliderLimits(double min, double max, int stepsPerUnit) {
        SliderLimits(double min,double max){this(min,max,10);}
        double snap(double value){
            return Math.clamp(Math.rint(value*stepsPerUnit)/stepsPerUnit,min,max);
        }
        static SliderLimits forChannel(TrackEventChannel channel) {
            return switch (channel) {
                case X_TRANSFORM, Y_TRANSFORM, Z_TRANSFORM -> new SliderLimits(-10, 10);
                case X_ROTATE, Y_ROTATE, Z_ROTATE -> new SliderLimits(-180, 180, 1);
                case X_SCALE, Y_SCALE, Z_SCALE -> new SliderLimits(.1, 3);
                case SPEED -> new SliderLimits(-5, 5);
            };
        }
    }

    private static final String[] FILTERS = {"全部", "缓入", "缓出", "缓入出"};

    private void curvePicker(Point point) {
        if (!ImGui.isPopupOpen("##track-curves")) return;
        ImGui.setNextWindowSize(Math.min(580, ImGui.getIO().getDisplaySizeX() - 24),
                Math.min(455, ImGui.getIO().getDisplaySizeY() - 24), ImGuiCond.Appearing);
        if (!ImGui.beginPopup("##track-curves")) return;
        for (int i = 0; i < FILTERS.length; i++) {
            if (i > 0) ImGui.sameLine();
            if (ImGui.smallButton((curveFilter == i ? "• " : "") + FILTERS[i])) curveFilter = i;
        }
        ImGui.separator();
        float width = ImGui.getContentRegionAvailX();
        int columns = Math.max(1, (int) (width / 116));
        float cell = Math.max(1, (width - (columns - 1) * ImGui.getStyle().getItemSpacingX()) / columns);
        int shown = 0;
        for (int i = 0; i < EASINGS.length; i++) {
            if (curveFilter != 0 && (i == 0 || i > 30 || (i - 1) % 3 + 1 != curveFilter)) continue;
            if (shown++ % columns > 0) ImGui.sameLine();
            float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
            boolean pick = ImGui.invisibleButton("##pick-curve-" + i, cell, 78);
            var draw = ImGui.getWindowDrawList();
            draw.addRectFilled(x, y, x + cell, y + 78, ImGui.isItemHovered() ? 0xff483324 : 0xff211911, 6);
            if (point.curve == i) draw.addRect(x, y, x + cell, y + 78, 0xfff6b564, 6, 0, 2);
            plot(draw, i, x + 12, y + 9, x + cell - 12, y + 47, 0xfff6b564, 32);
            draw.addText(x + (cell - textWidth(EASINGS[i])) / 2, y + 53, 0xfff3eae1, EASINGS[i]);
            if (pick) { setCurve(i); ImGui.closeCurrentPopup(); }
        }
        ImGui.endPopup();
    }

    private static void drawEasing(int easing) {
        ImGui.spacing();
        ImGui.textUnformatted("缓动曲线");
        float width = Math.max(1, ImGui.getContentRegionAvailX()), height = Math.clamp(width * .48f, 64, 130);
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        ImGui.dummy(width, height);
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + width, y + height, 0xFF13171D, 5);
        if (width < 32) return;
        float left = x + 12, top = y + 10, right = x + width - 12, bottom = y + height - 10;
        for (int i = 0; i <= 4; i++) {
            float f = i / 4f;
            draw.addLine(left + (right - left) * f, top, left + (right - left) * f, bottom, 0xFF2D3642);
            draw.addLine(left, top + (bottom - top) * f, right, top + (bottom - top) * f, 0xFF2D3642);
        }
        plot(draw, easing, left, top, right, bottom, 0xfff6b564, 64);
    }

    private static void plot(ImDrawList draw, int easing, float left, float top, float right, float bottom,
                             int color, int samples) {
        if (easing >= 31) {
            float step = easing == 31 ? right : easing == 32 ? left : (left + right) * .5f;
            draw.addLine(left, bottom, step, bottom, color, 2);
            draw.addLine(step, bottom, step, top, color, 2);
            draw.addLine(step, top, right, top, color, 2);
            return;
        }
        double min = 0, max = 1;
        for (int i = 0; i <= samples; i++) {
            double v = TrackPlayback.easingProgress((double) i / samples, easing);
            min = Math.min(min, v); max = Math.max(max, v);
        }
        float px = left, py = bottom;
        for (int i = 0; i <= samples; i++) {
            double t = (double) i / samples;
            float x = left + (float) t * (right - left);
            float y = bottom - (float) ((TrackPlayback.easingProgress(t, easing) - min) / (max - min)) * (bottom - top);
            if (i > 0) draw.addLine(px, py, x, y, color, 2);
            px = x; py = y;
        }
    }

    private boolean save(boolean exit) {
        remember();
        try {
            var changes = new ArrayList<ChartManifest.Track>();
            var json = new com.google.gson.Gson();
            submitted.clear();
            for (var pending : drafts.values()) {
                var copy = ChartTrackRules.copy(pending);
                var original =
                        TrackEditorClient.tracks.stream()
                                .filter(t -> t.id == copy.id)
                                .findFirst()
                                .orElseThrow();
                ChartTrackRules.validate(copy, original);
                copy.unitSpeedInGaps |=
                        cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage.changed(
                                original.speedEvents, copy.speedEvents);
                changes.add(copy); submitted.put(copy.id, json.toJsonTree(copy));
            }
            awaitingSave = !changes.isEmpty() && TrackEditorClient.send(Action.UPDATE, draft.id, changes);
            if (awaitingSave) { message = "正在保存…"; closeAfterSave = exit; }
        } catch (RuntimeException e) { message = e.getMessage() == null ? "事件数值无效" : e.getMessage(); }
        return awaitingSave;
    }

    private void copySelected() {
        if (selected.isEmpty()) return;
        clipboard = TrackPoints.copyOf(selected);
        notifyTimeline("已复制 " + clipboard.size() + " 个点");
    }

    private void pasteAt(double beat) {
        if (clipboard.isEmpty()) return;
        try {
            double limit=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(ClientChartAccess.activeChart());
            if(clipboard.stream().anyMatch(p->p.beat+beat>limit+1e-7)){notifyTimeline("粘贴超出歌曲末尾");return;}
            var pasted = points.paste(clipboard, beat, divisions(), this::checkpoint);
            tempoOpen = false;
            selected.clear(); selected.addAll(pasted);
            modified(); message = "";
            notifyTimeline("已粘贴 " + pasted.size() + " 个点");
        } catch (IllegalArgumentException invalid) { notifyTimeline(invalid.getMessage()); }
    }

    private void setCurve(int curve) {
        if (selected.stream().noneMatch(p -> p.curve != curve && points.row(p.channel).getLast() != p)) return;
        checkpoint();
        var changed = new ArrayList<Point>();
        for (var p : selected) if (p.curve != curve && points.row(p.channel).getLast() != p) {
            p.curve = curve;
            changed.add(p);
        }
        points.commit(changed);
        modified(); message = "";
    }

    private int divisions() { return Math.clamp(divisionsSeen, 1, 32); }

    private double maxBeat() {
        var chart = ClientChartAccess.activeChart();
        if(tempoOpen)return tempoPanel.canvas();
        double length = chart == null || chart.durationSeconds>0 ? 1 : chart.totalBeats;
        if (points != null) for (var channel : ROWS) {
            var row = points.row(channel);
            if (!row.isEmpty()) length = Math.max(length, row.getLast().beat);
        }
        return cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.canvas(chart,length);
    }

    private final WaveStrip waveform=new WaveStrip();
    private void renderTimeline(boolean interactive) {
        timelineFocused = ImGui.isWindowFocused();
        if (RhythmcMakerClient.isEffectEditorPlaybackRequested()) {
            playhead = RhythmcMakerClient.editorPreviewFrameBeat();
            range.reveal(timelineHead(), maxBeat());
        }
        int divisions = divisions();
        ImGui.textColored(0xFF66CCFF, tempoOpen?"BPM 时间轴":"轨道时间轴"); ImGui.sameLine();
        if (EditorTimelineControls.button("track-play", "播放 / 暂停（空格）", RhythmcMakerClient.isEffectEditorPlaybackRequested() || pendingPlay ? EditorTimelineControls.PAUSE : EditorTimelineControls.PLAY)) togglePreview();
        ImGui.sameLine(); if (EditorTimelineControls.button("track-restart", "停止并回到开头", EditorTimelineControls.STOP)) { pendingPlay = false; RhythmcMakerClient.replayEffectEditorPlayback(); seek(0); }
        ImGui.sameLine(); if (EditorTimelineControls.button("track-previous", "上一分拍（←；Shift 整拍）", EditorTimelineControls.PREVIOUS)) seek(timelineHead() - 1.0 / divisions);
        ImGui.sameLine(); if (EditorTimelineControls.button("track-next", "下一分拍（→；Shift 整拍）", EditorTimelineControls.NEXT)) seek(timelineHead() + 1.0 / divisions);
        ImGui.sameLine(); ImGui.text("音高"); ImGui.sameLine();
        ImGui.setNextItemWidth(78);
        ImGui.inputDouble("##track-pitch", pitch, 0, 0, "%.1f");
        if (ImGui.isItemDeactivatedAfterEdit()) {
            RhythmcMakerClient.setPlaybackPitchPercent(pitch.get()); pitch.set(RhythmcMakerClient.getPlaybackPitchPercent());
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip("1%–1000%，离开输入框时应用；与特效编辑器共用音高设置。");
        ImGui.sameLine(); ImGui.text("%");
        if(ImGui.getWindowContentRegionMaxX()-ImGui.getCursorPosX()>650)ImGui.sameLine();
        ImGui.text(beatLabel(timelineHead(), divisions));
        float left = ImGui.getCursorScreenPosX(), top = ImGui.getCursorScreenPosY();
        float width = Math.max(1, ImGui.getContentRegionAvailX());
        float axis = left + Math.min(240, width * .24f) + TimelineDot.HIT;
        float right = Math.max(axis + 1, left + width - TimelineDot.HIT);
        float header = 34, height = Math.max(TimelineDot.ROW, ImGui.getTextLineHeight() + 15), category = 21, footer = 22;
        var audioChart=ClientChartAccess.activeChart();
        double extent=dragging==null?maxBeat():dragTotal;
        float space=ImGui.getContentRegionAvailY();
        if(space<155)header=26;
        float waveRoom=space-header-footer-(tempoOpen?34:Math.min(height+category,46))-ImGui.getStyle().getItemSpacingY();
        waveform.timeline(audioChart,axis-left,right-left,waveRoom,
                range.left()*extent,(range.left()+range.span())*extent,timelineHead(),
                b->tempoOpen?tempoPanel.sourceBeat(b):b,b->tempoOpen?tempoPanel.draftBeat(b):b,
                this::seek,(focus,wheel)->range.zoom(focus,wheel,extent*divisions),interactive);
        top=ImGui.getCursorScreenPosY();
        float bottom = top + Math.max(header + 1, ImGui.getContentRegionAvailY() - footer);
        float rowsTop = top + header;
        int contentHeight = (int) (height * ROWS.length + category * GROUPS.length);
        int maxRowScroll = Math.max(0, contentHeight - (int) height);
        rowScroll = Math.clamp(rowScroll, 0, maxRowScroll);
        double total = dragging == null ? maxBeat() : dragTotal, start = range.left() * total, end = (range.left() + range.span()) * total;
        float unit = (right - axis) / (float) (end - start);
        ImGui.invisibleButton("##track-event-canvas", width, bottom + footer - top);
        boolean hovered = interactive && ImGui.isItemHovered();
        var draw = ImGui.getWindowDrawList();
        EditorTimelineControls.canvas(draw, left, top, axis, rowsTop, right, bottom);
        float mx = ImGui.getMousePosX(), my = ImGui.getMousePosY();
        double rawBeat=start+(mx-axis)/unit;
        double gridBeat=Math.clamp(Math.round(rawBeat*divisions)/(double)divisions,0,total);
        double beat=Math.clamp(waveform.snapMark(audioChart,rawBeat,gridBeat,unit,
                b->tempoOpen?tempoPanel.sourceBeat(b):b,b->tempoOpen?tempoPanel.draftBeat(b):b),0,total);
        draw.pushClipRect(left, rowsTop, right, bottom, true);
        int mouseRow = -1;
        Point hit = null;
        double closest = TimelineDot.HIT;
        var boxed = new LinkedHashSet<Point>();
        if(!tempoOpen) for (int i = 0; i < ROWS.length; i++) {
            var channel = ROWS[i];
            float y = rowsTop + i * height + (1 + i / 3) * category - rowScroll;
            if (i % 3 == 0) {
                EditorTimelineControls.group(draw, left, y - category, axis, right, category, GROUPS[i / 3], ACCENTS[i / 3]);
            }
            if (my >= y && my < y + height) mouseRow = i;
            if (i % 2 == 0) draw.addRectFilled(left, y, right, y + height, 0x552F231B);
            if (hovered && i == mouseRow) draw.addRectFilled(left, y, right, y + height, 0x305F402A);
            draw.addLine(left, y + height, right, y + height, TIMELINE_RULE);
            draw.pushClipRect(left, y, axis, y + height, true);
            draw.addText(left + 17, y + (height - ImGui.getTextLineHeight()) / 2, ACCENTS[i / 3], channel.label());
            draw.popClipRect();
        }
        draw.popClipRect();
        double snap = 1.0 / divisions;
        double labelStep = Math.max(snap, Math.ceil(EditorTimelineControls.majorStep(end - start, right - axis) / snap) * snap);
        double gridStep = Math.max(snap, Math.ceil(labelStep / (4 * snap)) * snap);
        for (double b = Math.ceil(start / gridStep) * gridStep; b <= end; b += gridStep) {
            float x = axis + (float)(b - start) * unit;
            draw.addLine(x, rowsTop, x, bottom, EditorTimelineControls.GRID);
        }
        draw.pushClipRect(axis, top, right, rowsTop, true);
        for (double b = Math.ceil(start / labelStep) * labelStep; b <= end; b += labelStep) {
            float x = axis + (float)(b - start) * unit;
            draw.addLine(x, top, x, rowsTop, TIMELINE_RULE);
            draw.pushClipRect(x + 2, top, x + (float)(labelStep * unit) - 2, rowsTop, true);
            draw.addText(x + 4, top + 6, 0xFFD5DCE5, beatLabel(b, divisions));
            draw.popClipRect();
        }
        draw.popClipRect();
        double musicEnd=tempoOpen?tempoPanel.end():cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(ClientChartAccess.activeChart());
        if(musicEnd<end)draw.addRectFilled(Math.max(axis,axis+(float)(musicEnd-start)*unit),top,right,bottom,0x80080808);
        if(tempoOpen)tempoPanel.row(draw,left,axis,right,rowsTop,bottom,start,unit,beat,hovered,interactive&&createRequested,divisions);
        draw.pushClipRect(axis - TimelineDot.HIT, rowsTop, right + TimelineDot.HIT, bottom, true);
        if(!tempoOpen)for (int i = 0; i < ROWS.length; i++) {
            float y = rowsTop + (i + .5f) * height + (1 + i / 3) * category - rowScroll;
            if (y + 12 < rowsTop || y - 12 > bottom) continue;
            var ch = ROWS[i];
            if (points.locked(ch)) {
                draw.addText(axis, y - ImGui.getTextLineHeight() / 2, 0xff66ddff, "旧事件重叠或不兼容 · 已保护 · 点击转换");
                continue;
            }
            var row = points.row(ch);
            int color = ACCENTS[i / 3];
            int first = 0;
            while (first < row.size() && row.get(first).beat < start) first++;
            for (int pass = 0; pass < 2; pass++) for (int j = first; j < row.size(); j++) {
                var p = row.get(j);
                if (p.beat > end) break;
                boolean active = selected.contains(p);
                if (active != (pass == 1)) continue;
                float x = axis + (float)(p.beat - start) * unit;
                boolean last = j + 1 == row.size();
                float next = last ? right + 12 : Math.min(right + 12, axis + (float)(row.get(j+1).beat - start) * unit);
                if (active && !last && next - x > 38) {
                    for (float dx = x + 14; dx < next - 14; dx += 6)
                        draw.addLine(dx, y + 13, dx + 3, y + 13, color);
                    if (next - x > 86) {
                        plot(draw, p.curve, next - 51, y - 8, next - 17, y + 8, color, 16);
                        next -= 42;
                    }
                }
                TimelineDot.draw(draw, x, y, color, active, p.fixed());
                if (next - x > 36) TimelineDot.label(draw, x, y, next, valueLabel(p));
                if (hovered && my >= rowsTop && my < bottom) {
                    double distance = Math.hypot(mx - x, my - y);
                    if (distance <= closest) { closest = distance; hit = p; }
                }
                if (box && x >= Math.min(anchorX, mx) && x <= Math.max(anchorX, mx)
                        && y >= Math.min(anchorY, my) && y <= Math.max(anchorY, my)) boxed.add(p);
            }
        }
        if (box) {
            draw.addRectFilled(Math.min(anchorX, mx), Math.min(anchorY, my), Math.max(anchorX, mx), Math.max(anchorY, my), 0x404DB7FF);
            draw.addRect(Math.min(anchorX, mx), Math.min(anchorY, my), Math.max(anchorX, mx), Math.max(anchorY, my), TIMELINE_GOLD);
        }
        draw.popClipRect();
        draw.pushClipRect(axis, top, right, bottom, true);
        waveform.ruler(audioChart,axis,top,right-axis,header,bottom,start,end,
                b->tempoOpen?tempoPanel.sourceBeat(b):b,b->tempoOpen?tempoPanel.draftBeat(b):b,interactive);
        float head = axis + (float)(timelineHead() - start) * unit;
        if (head >= axis && head <= right) {
            EditorTimelineControls.playhead(draw, head, top, bottom);
        }
        draw.popClipRect();
        EditorTimelineControls.rangeBar(draw, left, axis, right, bottom, bottom + footer,
                axis + (float) range.left() * (right - axis), axis + (float) (range.left() + range.span()) * (right - axis));
        draw.addText(left + 8, bottom + 3, 0xFFB6C1CC, String.format(Locale.ROOT, "%.0f%%", 100 / range.span()));
        if (System.nanoTime() < noticeUntil) {
            float x = Math.max(left+4,right-textWidth(notice)-22);
            draw.addRectFilled(x, top+2, right-4, top+ImGui.getTextLineHeight()+10, 0xf03b291b, 5);
            draw.addText(x+7,top+6,0xfff6efe5,notice);
        }
        if (!interactive||waveform.bookmarkActive()) { dragging = null; drag = null; box = rulerDrag = rangeDrag = false; return; }
        var io = ImGui.getIO();
        if(hovered&&ImGui.isMouseDragging(2))range.pan(range.left()-io.getMouseDeltaX()/Math.max(1,right-axis)*range.span());
        if(hovered&&my>=bottom&&ImGui.isMouseDoubleClicked(0)){range.zoom(0,-100,1);rangeDrag=false;return;}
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
            if (io.getKeyAlt()) seek(timelineHead() + Math.copySign(10, -wheel));
            else if (io.getKeyShift()) seek(timelineHead() + Math.copySign(1, -wheel));
            else if (io.getKeyCtrl() && mx >= axis) range.zoom((mx - axis) / (right - axis), wheel, total * divisions);
            else if (!io.getKeyCtrl()) rowScroll = Math.clamp(rowScroll + (wheel > 0 ? -1 : 1) * 3 * (int) height, 0, maxRowScroll);
            io.setMouseWheel(0);
        }
        if(tempoOpen){
            if(hovered&&mx>=axis&&my<rowsTop&&ImGui.isMouseClicked(0))rulerDrag=true;
            if(rulerDrag){if(ImGui.isMouseDown(0))seek(beat);else rulerDrag=false;}
            return;
        }
        boolean onRows = hovered && mx >= axis - TimelineDot.HIT && my >= rowsTop && my < bottom && mouseRow >= 0;
        if (dragging != null || (hit != null && !hit.fixed() && !io.getKeyCtrl()))
            ImGui.setMouseCursor(imgui.flag.ImGuiMouseCursor.ResizeEW);
        if (hit != null && !ImGui.isMouseDown(0)) {
            var pos = hit.position;
            String time = pos == null ? "Beat " + (hit.beat + 1)
                    : "Beat " + (pos.whole() + 1) + " + " + pos.numerator() + "/" + pos.denominator();
            ImGui.setTooltip(hit.channel.label() + (hit.fixed() ? " · 固定起点" : "") + "\n"
                    + time + "\n" + valueLabel(hit) + " · "
                    + (points.row(hit.channel).getLast() == hit ? "保持至结束" : EASINGS[hit.curve]));
        }
        if (onRows && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1))) tempoOpen = false;
        if (onRows && points.locked(ROWS[mouseRow]) && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1))) {
            pendingConvert = ROWS[mouseRow];
            return;
        }
        if (onRows && createRequested && !io.getWantTextInput() && !ImGui.isMouseDown(0)) {
            tempoOpen = false;
            var channel = ROWS[mouseRow];
            if (points.locked(channel)) { message = "请先确认旧事件转换"; return; }
            if (hit == null) for (var p : points.row(channel)) if (Math.abs(p.beat - beat) < 1e-9) { hit = p; break; }
            if (hit == null) addEvent(channel, beat);
            else { selected.clear(); selected.add(hit); }
            return;
        }
        if (onRows && ImGui.isMouseClicked(1)) {
            contextChannel = mouseRow; contextBeat = beat;
            if (hit == null) {
                selected.clear(); ImGui.openPopup("##new-track-event");
            } else {
                if (!selected.contains(hit)) { selected.clear(); selected.add(hit); }
                ImGui.openPopup("##track-event-actions");
            }
        }
        pointMenus();
        if (hovered && mx >= axis && my < rowsTop && ImGui.isMouseClicked(0)) rulerDrag = true;
        if (rulerDrag) {
            if (ImGui.isMouseDown(0)) { seek(beat); return; }
            rulerDrag = false; RhythmcMakerClient.flushEffectEditorPreviewSeek();
        }
        if (onRows && hit == null && ImGui.isMouseDoubleClicked(0)) {
            box = false;
            addEvent(ROWS[mouseRow], beat);
            return;
        }
        if (hovered && mx >= axis - TimelineDot.HIT && my >= rowsTop && my < bottom && ImGui.isMouseClicked(0)) {
            anchorX = mx; anchorY = my;
            boolean ctrl = io.getKeyCtrl();
            if (!ctrl && (hit == null || !selected.contains(hit))) selected.clear();
            if (hit == null) box = true;
            else if (ctrl && selected.contains(hit)) selected.remove(hit);
            else {
                selected.add(hit);
                if (!ctrl && !hit.fixed()) {
                    dragging = hit; dragTotal = total;
                    drag = points.new Drag(selected);
                    appliedDragDelta = 0; dragRecorded = false;
                } else if (!ctrl) { selected.clear(); selected.add(hit); }
            }
        }
        if (dragging != null && ImGui.isMouseDragging(0)) {
            double origin=dragging.beat-appliedDragDelta;
            double distance=(mx-anchorX)/unit;
            double delta=waveform.snapMark(audioChart,origin+distance,
                    origin+Math.round(distance*divisions)/(double)divisions,unit,b->b,b->b)-origin;
            if (delta != appliedDragDelta) {
                try {
                    if(delta>appliedDragDelta&&selected.stream().anyMatch(p->!p.fixed()&&p.beat+delta-appliedDragDelta>musicEnd+1e-7))
                        throw new IllegalArgumentException("超出歌曲末尾");
                    drag.move(delta, divisions, () -> {
                        if (!dragRecorded) { checkpoint(); dragRecorded = true; }
                    });
                    appliedDragDelta = delta; modified(); message = "";
                } catch (IllegalArgumentException invalid) { message = invalid.getMessage(); }
            } else message = "";
        }
        if (!ImGui.isMouseDown(0)) {
            if (box) selected.addAll(boxed);
            if (dragging != null && !dragRecorded) { selected.clear(); selected.add(dragging); }
            box = false; dragging = null; drag = null;
        }
    }

    private static String valueLabel(Point p) {
        String unit = switch (p.channel) {
            case X_ROTATE, Y_ROTATE, Z_ROTATE -> "°";
            case SPEED, X_SCALE, Y_SCALE, Z_SCALE -> "×";
            default -> "";
        };
        return (p.jump ? p.in + unit + " → " : "") + p.out + unit;
    }

    private void pointMenus() {
        if (ImGui.beginPopup("##track-event-actions")) {
            if (ImGui.menuItem("复制所选事件  Ctrl+C")) copySelected();
            pasteMenu();
            if (selected.size() == 1) {
                var point = selected.iterator().next();
                if (ImGui.menuItem("复制曲线 · " + EASINGS[point.curve])) copiedCurve = point.curve;
                if (point.fixed() && ImGui.menuItem("恢复起始默认值")) {
                    checkpoint(); point.reset(); changed(point);
                }
            }
            ImGui.beginDisabled(selected.stream().allMatch(p -> points.row(p.channel).getLast() == p));
            if (copiedCurve >= 0 && ImGui.menuItem("粘贴曲线 · " + EASINGS[copiedCurve])) setCurve(copiedCurve);
            if (ImGui.menuItem("重置为线性")) setCurve(0);
            ImGui.endDisabled();
            if (selected.stream().anyMatch(p -> !p.fixed()) && ImGui.menuItem("删除所选事件（保留起点）")) deleteSelected();
            ImGui.endPopup();
        }
        if (ImGui.beginPopup("##new-track-event")) {
            if (ImGui.menuItem("新建事件 · " + ROWS[contextChannel].label())) addEvent(ROWS[contextChannel], contextBeat);
            pasteMenu();
            ImGui.endPopup();
        }
    }

    private void pasteMenu() {
        if (clipboard.isEmpty()) return;
        int lane = clipboard.stream().mapToInt(p -> java.util.Arrays.asList(ROWS).indexOf(p.channel)).min().orElse(-1);
        if (lane < 0) return;
        ImGui.beginDisabled(lane != contextChannel);
        if (ImGui.menuItem("在此粘贴 · 保留原通道")) pasteAt(contextBeat);
        ImGui.endDisabled();
        if (lane != contextChannel) ImGui.textDisabled("请在" + ROWS[lane].label() + "行粘贴");
    }

    private boolean rulerDrag;

    private static String beatLabel(double beat, int divisions) {
        return new cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout.Position("", beat, divisions).label();
    }

    private double timelineHead() {
        return tempoOpen ? tempoPanel.draftBeat(playhead) : playhead;
    }

    private void seek(double beat) {
        var chart=ClientChartAccess.activeChart();
        double limit=chart==null?0:chart.durationSeconds>0
                ?cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart):chart.totalBeats;
        playhead=Math.clamp(tempoOpen?tempoPanel.sourceBeat(beat):beat,0,Math.max(0,limit));
        range.reveal(timelineHead(),maxBeat());
        RhythmcMakerClient.seekEffectEditorPreview(playhead);
    }

    private boolean previewChunkReady() {
        if (client == null || client.world == null || !RhythmcMakerClient.isEffectEditorPreviewPrepared()) return false;
        var chart = ClientChartAccess.activeChart();
        if (chart == null) return false;
        if (EditorStageCamera.active() && client.player != null) {
            var pos = client.player.getChunkPos();
            return client.world.getChunkManager().isChunkLoaded(pos.x, pos.z);
        }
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
        try {
            if(beat>cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(ClientChartAccess.activeChart())+1e-7){notifyTimeline("超出歌曲末尾");return;}
            var p = points.insertion(channel, beat, divisions());
            checkpoint();
            points.row(channel).add(p);
            selected.clear(); selected.add(p);
            changed(p);
        } catch (IllegalArgumentException invalid) { message = invalid.getMessage(); }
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

    @Override public void close() { if (awaitingSave||savingTempo||closeRequested) return; if(tempoOpen){returnToTrack(0);return;} if (dirty || !drafts.isEmpty()) closeRequested = true; else super.close(); }
    private void deleteSelected() {
        var removed = selected.stream().filter(p -> !p.fixed()).toList();
        if (removed.isEmpty()) return;
        checkpoint();
        for (var ch : ROWS) points.row(ch).removeIf(p -> !p.fixed() && selected.contains(p));
        points.commit(removed);
        selected.clear(); modified(); message = "";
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
        reloadPoints();
        modified();
    }

    @Override public boolean keyPressed(KeyInput input) {
        if(waveform.bookmarkKey(input))return true;
        if(help.key(input,popupOpen||closeRequested||converting!=null||pendingConvert!=null||StageFlight.captured()))return true;
        if (EditorStageCamera.control(input)) return true;
        if (converting != null || pendingConvert != null) {
            if (input.isEscape()) converting = pendingConvert = null;
            return true;
        }
        if (input.isEscape()) { close(); return true; }
        boolean locked = TrackEditorClient.busy() || stale || closeRequested || draft == null;
        if (popupOpen || EditorStageCamera.press(input, locked)) return true;
        if (!ImGuiRuntime.isInitialized() || locked) return true;
        var io = ImGui.getIO();
        if (io.getWantTextInput() || ImGui.isMouseDown(0)) return true;
        int key = input.key(), mods = input.modifiers();
        boolean control = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if(Workstation.key(input,ClientChartAccess.activeChart(),playhead,b->seek(tempoOpen?tempoPanel.draftBeat(b):b)))return true;
        if(QuickTools.saveKey(input)){
            if(tempoOpen){if(!savingTempo)saveTempo(false);}
            else if(!drafts.isEmpty()||dirty)save(false);
            return true;
        }
        if(tempoOpen){
            if(tempoPanel.key(key,control,shift,timelineHead()))return true;
        }
        if (key == GLFW.GLFW_KEY_R && (mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SHIFT)) == 0) {
            if (!createHeld) createRequested = true;
            createHeld = true;
        } else if (control && key == GLFW.GLFW_KEY_Z && !shift) restore(undo, redo);
        else if (control && (key == GLFW.GLFW_KEY_Y || key == GLFW.GLFW_KEY_Z)) restore(redo, undo);
        else if (control && key == GLFW.GLFW_KEY_C) copySelected();
        else if (control && key == GLFW.GLFW_KEY_V) pasteAt(playhead);
        else if (control && key == GLFW.GLFW_KEY_A && timelineFocused) {
            for (var channel : ROWS) selected.addAll(points.row(channel));
        } else if (timelineFocused && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) deleteSelected();
        else if (key == GLFW.GLFW_KEY_SPACE && !spaceDown) { spaceDown = true; togglePreview(); }
        else if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            seek(timelineHead() + (key == GLFW.GLFW_KEY_LEFT ? -1 : 1) * (shift ? 1.0 : 1.0 / divisions()));
        }
        return true;
    }
    @Override public boolean keyReleased(KeyInput input) { EditorStageCamera.release(input.key()); if (input.key() == GLFW.GLFW_KEY_R) createHeld = false; if (input.key() == GLFW.GLFW_KEY_SPACE) spaceDown = false; return true; }
    @Override public boolean charTyped(net.minecraft.client.input.CharInput input) { return true; }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) { return true; }
    @Override public void blur() {}
    @Override protected void applyBlur(DrawContext context) {}
}
