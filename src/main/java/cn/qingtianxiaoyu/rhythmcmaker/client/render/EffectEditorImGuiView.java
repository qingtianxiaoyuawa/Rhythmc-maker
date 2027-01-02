package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import cn.qingtianxiaoyu.rhythmcmaker.client.StageFlight;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectTypeDefinition;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectTypeRegistry;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.animation.EffectAnimationEvaluator;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiDockNodeFlags;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * ImGui view for the effect track. Raw JSON remains the persistence boundary,
 * so an unrecognised effect is displayed read-only and survives a save intact.
 */
public final class EffectEditorImGuiView {
    private static final int PANEL_FLAGS = ImGuiWindowFlags.None;
    private static final int TOOLBAR_FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoSavedSettings;
    private static final int DOCKSPACE_FLAGS = ImGuiWindowFlags.NoDecoration
            | ImGuiWindowFlags.NoMove
            | ImGuiWindowFlags.NoResize
            | ImGuiWindowFlags.NoSavedSettings
            | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoBackground
            | ImGuiWindowFlags.NoBringToFrontOnFocus
            | ImGuiWindowFlags.NoNavFocus;

    private final ChartManifest chart;
    private final java.util.Map<Integer,cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.Prepared> pictureTracks=new java.util.HashMap<>();
    private cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.Prepared pictureTrack(int id){
        return pictureTracks.computeIfAbsent(id,k->cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback.prepare(
                cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.find(chart,k),List.of()));
    }
    private final List<JsonObject> workingEffects = new ArrayList<>();
    private final boolean second;
    private final EffectClipboard clipboard;
    private boolean createHeld, createRequested, timelineFocused;
    private long stageRevision;
    private record VisibleKeys(java.util.NavigableMap<Double,Integer> times, String labels) {}
    private final Map<JsonObject,VisibleKeys> keyIndex=new java.util.IdentityHashMap<>();
    private VisibleKeys indexedKeys(JsonObject d) {
        return keyIndex.computeIfAbsent(d,clip->{
            var times=new java.util.TreeMap<Double,Integer>();
            var labels=new LinkedHashSet<String>();
            int i=0;
            for(var value:clip.getAsJsonArray("frames")){
                var k=value.getAsJsonObject();
                times.putIfAbsent(k.get("at").getAsDouble(),i++);
                labels.add(EffectClipFrames.label(k.get("channel").getAsString()));
            }
            return new VisibleKeys(times,String.join(" / ",labels));
        });
    }
    private void modified() { dirty = true; stageRevision++; keyIndex.clear(); }
    public long stageRevision() { return stageRevision; }
    public EffectPreviewViewport viewport() { return viewport; }
    private final ClipInspector clipInspector = new ClipInspector();
    private final TimelineHelp help=new TimelineHelp();
    public boolean helpKey(net.minecraft.client.input.KeyInput input){
        if(audioWave.bookmarkKey(input))return true;
        return help.key(input,spatial.active()||inputLocked||closeRequested||stagePopupOpen);
    }
    private final StudioLibrary studioLibrary=new StudioLibrary();
    public boolean escapePressed(boolean consumed){
        if(audioWave.bookmarkActive())return true;
        if (captionEdit!=null){dismissCaption=true;escapeHeld=true;return true;}
        if (spatial.active()) { spatial.finish(spatialHistory,true); escapeHeld=true; return true; }
        if(!second)return consumed || escapeHeld;
        if(escapeHeld)return true;
        escapeHeld=true;
        return consumed||cancelStudioTool();
    }
    public boolean cancelStudioTool(){
        if(!second)return false;
        if(inputLocked)return true;
        if(editPopupOpen){dismissEditPopup=true;return true;}
        if(closeRequested||closePopupOpen){closeRequested=false;dismissClose=true;return true;}
        if(studioLibrary.cancel())return true;
        // The GLFW backend also receives Escape. Let an open combo or text field consume it first.
        if(stagePopupOpen||ImGuiRuntime.isInitialized()&&ImGui.getIO().getWantTextInput())return true;
        if(clipInspector.curves.cancel())return true;
        if(cancelTimelineGesture())return true;
        if(parents.isEmpty())return false;
        leaveCompound(parents.size()-1,false);return true;
    }
    private boolean timelineGestureActive(){
        return timelineDragSnapshot!=null || timelineDraggedEvent>=0 || selectionDragging
                || timelineDraggingPlayhead || timelineDraggingRange || timelineDraggingScrollBar;
    }
    private boolean cancelTimelineGesture(){
        if(!timelineGestureActive())return false;
        if(timelineDragSnapshot!=null){
            restoreSnapshot(timelineDragSnapshot);
            dirty=timelineDragWasDirty;
            stageRevision++;
        }
        clearGesture();
        return true;
    }
    private void clearGesture(){
        if(timelineDraggingPlayhead)RhythmcMakerClient.endStageScrub();
        timelineDragSnapshot=null;
        timelineDragOrigins.clear();timelineDraggedEventIndices.clear();
        timelineDraggingPlayhead=timelineDraggingRange=timelineDraggingScrollBar=selectionDragging=false;
        timelineControlSelection=copyDrag=false;
        timelineDraggedEvent=timelineDraggedChannel=timelineDraggedKeyframe=-1;
        resizeEdge=fadeEdge=0;
        guide=null;
        timelineLastSeekBeat=Double.NaN;
    }
    private int resizeEdge;
    private final Runnable saveAction;
    private final Runnable closeAction;
    private final Runnable togglePlaybackAction;
    private final Runnable replayAction;
    private final Consumer<Double> seekAction;
    private final Consumer<String> statusAction;
    private final Consumer<Double> pitchAction;
    private final EffectTypeRegistry registry = EffectTypeRegistry.getInstance();
    private final ImGuiDockNodeAccess dockNodeAccess = ImGuiDockNodeAccess.getInstance();
    private final EffectParameterEditor parameterEditor =
            new EffectParameterEditor(this::beforeParameterMutation);
    private final EffectTrackLayoutModel layoutModel;
    private final EffectPreviewViewport viewport = new EffectPreviewViewport();
    private final Consumer<Integer> divisionsAction;
    private final ImInt divisionsField = new ImInt();
    private final ImDouble pitchPercentField = new ImDouble(100.0);
    private final imgui.ImVec2 toolbarTextSize = new imgui.ImVec2();
    private boolean inputLocked;
    private final List<EffectEditorLayout.KeyframePosition> keyframePositions = new ArrayList<>();
    private List<TimelineRow> cachedTimelineRows;
    private double cachedTimelineMaxBeat,cachedSongDuration=-1;
    private double previousResize=Double.NaN;
    private boolean previousScale;
    private long cachedTimelineRevision = Long.MIN_VALUE;
    private String contextTrackId;
    private double contextBeat, contextKeyBeat;
    private int contextKeyEvent = -1;
    private final List<Integer> overlappingContext = new ArrayList<>();
    private String pendingDeleteTrack;
    private String deletionNotice;
    private long deletionNoticeUntil;
    private boolean closeRequested, stagePopupOpen, closePopupOpen, dismissClose;
    private boolean compoundHeld, backHeld, escapeHeld;
    private Runnable confirmedCloseAction;
    private final Runnable saveAndCloseAction;
    private final ImDouble beatField = new ImDouble();
    private final float[] playhead = new float[1];
    private double timelineZoomMin;
    private double timelineZoomMax = 1.0;
    private int timelineDraggedEvent = -1;
    private int timelineDraggedChannel = -1;
    private int timelineDraggedKeyframe = -1;
    private double timelineDragBeatOffset;
    private boolean timelineDraggingPlayhead;
    private boolean timelineDraggingRange;
    private boolean spaceKeyDown;
    private double timelineLastSeekBeat = Double.NaN;
    private int timelineRowOffset;
    private boolean timelineDraggingScrollBar;
    private float timelineScrollBarDragOffset;
    private float timelineBoundsLeft = -1.0f;
    private float timelineBoundsTop = -1.0f;
    private float timelineBoundsRight = -1.0f;
    private float timelineBoundsBottom = -1.0f;
    private int timelineVisibleRowCapacity;
    private float timelineAvailableRowsHeight;
    private boolean applyDefaultDockLayout;
    private int libraryDockNodeId;
    private int inspectorDockNodeId;
    private int timelineDockNodeId;
    private int selectedIndex;
    private int bufferIndex = Integer.MIN_VALUE;
    private String bufferType = "";
    private boolean dirty;
    private String status = "就绪";
    private boolean cameraDragging;
    private final Set<Integer> selectedIndices = new LinkedHashSet<>();
    private final Deque<EditorSnapshot> undoHistory = new ArrayDeque<>();
    private final Deque<EditorSnapshot> redoHistory = new ArrayDeque<>();
    private boolean restoringSnapshot;
    private boolean selectionDragging;
    private boolean timelineControlSelection;
    private float selectionStartX;
    private float selectionStartY;
    private float selectionEndX;
    private float selectionEndY;
    private boolean parameterEditHistoryArmed;

    private enum TimelineMarkerKind { EVENT, KEYFRAME }

    private enum TimelineControl { PLAY_PAUSE, RETURN_TO_START, PREVIOUS, NEXT }

    private record TimelineMarker(int eventIndex, int channelIndex, int keyframeIndex, double beat,
                                  TimelineMarkerKind kind) {
    }

    private record TimelineRow(
            String groupLabel,
            String label,
            int eventIndex,
            List<TimelineMarker> markers,
            boolean groupHeader,
            EffectIntervalIndex spans) {
        TimelineRow(
                String groupLabel,
                String label,
                int eventIndex,
                List<TimelineMarker> markers,
                boolean groupHeader) {
            this(groupLabel, label, eventIndex, markers, groupHeader, null);
        }
    }

    private record EditorSnapshot(
            List<JsonObject> effects,
            EffectEditorLayout layout,
            List<EffectEditorLayout.KeyframePosition> keyframes,
            int selectedIndex,
            List<Integer> selectedIndices,
            ClipInspector.Selection frameSelection) {}

    private record DragOrigin(int eventIndex, double beat, String trackId) {
    }

    private final List<DragOrigin> timelineDragOrigins = new ArrayList<>();
    private final Set<Integer> timelineDraggedEventIndices = new HashSet<>();
    private EditorSnapshot timelineDragSnapshot;
    private boolean timelineDragWasDirty;
    private float timelinePressX;
    private float timelinePressY;
    private float timelineTrackAnchorY;
    private double timelineDragStartBeat;
    private double timelineDragMaximumBeat;
    private boolean timelineMenuHovered;

    public EffectEditorImGuiView(ChartManifest chart, Runnable saveAction, Runnable closeAction,
                                 Runnable togglePlaybackAction, Runnable replayAction,
                                 Consumer<Double> seekAction, Consumer<String> statusAction, Consumer<Integer> divisionsAction,
                                 Consumer<Double> pitchAction) {
        this(chart,saveAction,closeAction,togglePlaybackAction,replayAction,seekAction,statusAction,divisionsAction,pitchAction,false);
    }

    public EffectEditorImGuiView(ChartManifest chart, Runnable saveAction, Runnable closeAction,
                                 Runnable togglePlaybackAction, Runnable replayAction, Consumer<Double> seekAction,
                                 Consumer<String> statusAction, Consumer<Integer> divisionsAction, Consumer<Double> pitchAction, boolean second) {
        this(chart, saveAction, closeAction, togglePlaybackAction, replayAction, seekAction, statusAction,
                divisionsAction, pitchAction, second, saveAction);
    }

    public EffectEditorImGuiView(ChartManifest chart, Runnable saveAction, Runnable closeAction,
                                 Runnable togglePlaybackAction, Runnable replayAction, Consumer<Double> seekAction,
                                 Consumer<String> statusAction, Consumer<Integer> divisionsAction, Consumer<Double> pitchAction,
                                 boolean second, Runnable saveAndCloseAction) {
        this.second = second;
        this.clipboard = second ? EffectClipboard.STUDIO : EffectClipboard.CLASSIC;
        parameterEditor.panel=clipInspector.panel;
        clipInspector.timeOrigin(this::incomingTime);
        clipInspector.seek=beat->seekExact(beat,timelineMaxBeat());
        this.saveAndCloseAction = saveAndCloseAction;
        this.chart = chart;
        if(second)parameterEditor.animatedField=(d,field)->clipInspector.fieldControls(d,field,
                RhythmcMakerClient.isEffectEditorPreviewPrepared()?localFrame():playhead[0],
                this::beforeParameterMutation,()->{cachedTimelineRows=null;modified();});
        this.saveAction = saveAction;
        this.closeAction = closeAction;
        this.togglePlaybackAction = togglePlaybackAction;
        this.replayAction = replayAction;
        this.seekAction = seekAction;
        this.statusAction = statusAction;
        this.divisionsAction = divisionsAction;
        this.pitchAction = pitchAction;
        pitchPercentField.set(RhythmcMakerClient.getPlaybackPitchPercent());
        divisionsField.set(chart == null ? 1 : chart.divisionsPerBeat);
        EffectEditorLayout savedLayout = chart == null || chart.effectEditorLayout == null ? null : second ? chart.effectEditorLayout.second : chart.effectEditorLayout;
        this.layoutModel = new EffectTrackLayoutModel(savedLayout, second);
        if (chart != null && chart.effects != null) workingEffects.addAll(EffectClips.read(chart,second,true));
        for (int index = 0; index < workingEffects.size(); index++) {
            JsonObject event = workingEffects.get(index);
            EffectEditorLayout.Position saved = savedLayout != null
                    && savedLayout.positions != null && index < savedLayout.positions.size()
                    ? savedLayout.positions.get(index) : null;
            int denominator = saved != null && saved.denominator >= 1 && saved.denominator <= 32
                    ? saved.denominator : inferDenominator(eventBeat(event));
            layoutModel.restoreEvent(
                    eventType(event),
                    eventBeat(event),
                    denominator,
                    saved == null ? null : saved.trackId,
                    second && CanvasPicture.is(event));
        }
        this.selectedIndex = -1;
        if (savedLayout != null && savedLayout.keyframes != null) {
            for (EffectEditorLayout.KeyframePosition position : savedLayout.keyframes) {
                keyframePositions.add(new EffectEditorLayout.KeyframePosition(position.eventIndex,
                        position.channelIndex, position.keyframeIndex, position.beat, position.denominator));
            }
        }
        this.playhead[0] = 0.0f;
        syncBuffers();
        if(chart!=null&&chart.id!=null){
            int steps=cn.qingtianxiaoyu.rhythmcmaker.client.EditSessions.restore(historyKey(),historySource(),undoHistory,redoHistory);
            while(steps<0&&!undoHistory.isEmpty()){undo();steps++;}
            while(steps>0&&!redoHistory.isEmpty()){redo();steps--;}
        }
    }

    private PictureEditor picture, releasedPicture;
    private void releasePicture(){
        if(releasedPicture!=null){releasedPicture.releaseTextures();releasedPicture=null;}
    }
    public boolean drawingPicture(){return second && picture!=null;}
    public boolean pictureKey(KeyInput key){
        if(!drawingPicture())return false;
        picture.key(key);return true;
    }
    private void openPicture(int index, double at, String row) {
        if(!second || inputLocked || chart==null || !parents.isEmpty() || picture!=null || timelineDragSnapshot!=null)return;
        if(index>=0 && (index>=workingEffects.size() || protectedSelection() || !CanvasPicture.is(workingEffects.get(index))))return;
        if(row!=null && layoutModel.locked(row)){showDeletionNotice("轨道已锁定");return;}
        double beat=index<0?snapPosition(at):eventBeat(workingEffects.get(index));
        double length=Math.min(2,cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart)-beat);
        if(index<0 && length+1e-8<1d/Math.max(1,chart.divisionsPerBeat)){showDeletionNotice("请将播放头移到歌曲结束前");return;}
        var existing=index<0?null:workingEffects.get(index);
        try{
            var items=existing==null?List.<CanvasPicture.Item>of():CanvasPicture.items(existing);
            if(RhythmcMakerClient.isEffectEditorPlaybackRequested())togglePlaybackAction.run();
            spatial.finish(spatialHistory,true);
            cameraDragging=false;emptyPress=false;stagePopupOpen=false;
            lastCaption=lastCaptionOwner=null;
            picture=new PictureEditor(chart.laneCount,chart.trackHeight,beat,items,edited->{
                if(inputLocked)throw new IllegalStateException("正在同步轨道，请稍后重试");
                if(existing!=null){
                    if(index>=workingEffects.size() || existing!=workingEffects.get(index) || protectedSelection())
                        throw new IllegalStateException("轨道状态已变更，请重新打开画面");
                    if(items.equals(edited))return;
                    var replacement=CanvasPicture.replace(existing,edited);
                    EffectClips.compile(chart,replacement);
                    rememberForUndo();
                    workingEffects.set(index,replacement);
                    bufferIndex=Integer.MIN_VALUE;
                    select(index);
                }else{
                    double span=length;
                    String destination=row;
                    if(row!=null){
                        if(layoutModel.locked(row)||!layoutModel.track(row).drawing())throw new IllegalStateException("画面轨道不可用");
                        for(int i=0;i<workingEffects.size();i++)if(row.equals(layoutModel.position(i).trackId)){
                            var old=workingEffects.get(i);
                            if(eventBeat(old)>beat)span=Math.min(span,eventBeat(old)-beat);
                            else if(StudioEdit.end(old)>beat+1e-8)throw new IllegalArgumentException("这里已有画面，请选择空白位置");
                        }
                    }else{
                        var ids=new java.util.LinkedHashSet<String>();
                        for(var t:layoutModel.tracks())if(t.drawing()&&!t.locked&&!t.categoryClosed&&!muted.contains(t.id))ids.add(t.id);
                        for(int i=0;i<workingEffects.size() && !ids.isEmpty();i++){
                            var old=workingEffects.get(i);
                            if(eventBeat(old)<beat+span-1e-8&&StudioEdit.end(old)>beat+1e-8)ids.remove(layoutModel.position(i).trackId);
                        }
                        if(!ids.isEmpty())destination=ids.getFirst();
                    }
                    if(span+1e-8<1d/Math.max(1,chart.divisionsPerBeat))throw new IllegalArgumentException("画面间距不足一个分拍");
                    var used=new java.util.HashSet<String>();
                    for(var d:workingEffects)if(CanvasPicture.is(d))used.add(TextCompound.name(d));
                    int n=1;while(used.contains(CanvasPicture.NAME+" "+n))n++;
                    var created=CanvasPicture.create(CanvasPicture.NAME+" "+n,beat,span,chart.trackHeight,edited);
                    EffectClips.compile(chart,created);
                    EffectClips.detachCopy(created);
                    var plan=new EffectTrackLayoutModel(null,true);
                    plan.restore(layoutModel.snapshot());
                    if(destination==null)destination=plan.addPictureTrack().id;
                    for(var lane:plan.tracks())if(lane.drawing())lane.categoryClosed=false;
                    plan.addEvent(TextCompound.TEXT,beat,Math.clamp(chart.divisionsPerBeat,1,32),destination);
                    rememberForUndo();
                    layoutModel.restore(plan.snapshot());
                    workingEffects.add(created);
                    select(workingEffects.size()-1);
                }
                modified();cachedTimelineRows=null;
                status="已应用画面 · 双击片段继续绘制";
            });
        }catch(RuntimeException invalid){showDeletionNotice("无法打开画面 · "+invalid.getMessage());}
    }

    public void render(MinecraftClient client) {
        releasePicture(); // previous frame has been submitted by ImGuiRuntime
        ImGuiIO io = ImGui.getIO();
        float width = Math.max(1.0f, io.getDisplaySizeX());
        float height = Math.max(1.0f, io.getDisplaySizeY());
        if(drawingPicture()){
            ImGuiRuntime.pushEditorStyle();
            try {
                if(picture.render(width,height,client==null||client.isWindowFocused())){
                    releasedPicture=picture;picture=null;stagePopupOpen=false;createRequested=false;cameraDragging=false;
                }
            } finally { ImGuiRuntime.popEditorStyle(); }
            return;
        }
        ImGui.beginDisabled(inputLocked);
        ImGuiRuntime.pushEditorStyle();
        drawToolbar(width);
        drawDockspace(width, height);
        if(second){
            drawSpatial(client);
            captionDialog();
        }
        if(!help.active())handleCameraDrag();
        if (chart == null) {
            drawEmptyState(width, height);
            ImGui.endDisabled();
            ImGuiRuntime.popEditorStyle();
            return;
        }
        float leftWidth = Math.min(270.0f, Math.max(120.0f, width * 0.18f));
        float rightWidth = Math.min(360.0f, Math.max(190.0f, width * 0.24f));
        float centerWidth = Math.max(1.0f, width - leftWidth - rightWidth);
        float top = 54.0f;
        float timelineHeight = height * 0.32f;
        float contentHeight = Math.max(1.0f, height - top - timelineHeight);
        drawLibrary(0.0f, top, leftWidth, contentHeight);
        if(second&&compoundPanel.renaming(selectedEvent()))ImGui.setWindowFocus("特效参数设置##effect-inspector");
        drawInspector(leftWidth + centerWidth, top, rightWidth, contentHeight);
        drawTimeline(0.0f, top + contentHeight, width, timelineHeight);
        drawCloseConfirmation();
        drawDeletionNotice(width);
        if(!help.active())handleCameraWheelOutsideTimeline();
        ImGui.endDisabled();
        ImGuiRuntime.popEditorStyle();
        if (inputLocked) {
            ImGui.openPopup("正在同步轨道");
        }
        if (ImGui.beginPopupModal(
                "正在同步轨道", ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoMove)) {
            if (!inputLocked) ImGui.closeCurrentPopup();
            ImGui.text(status);
            ImGui.endPopup();
        }
        createRequested = false;
        closePopupOpen = ImGui.isPopupOpen("关闭特效编辑器");
        stagePopupOpen = ImGui.isPopupOpen("",imgui.flag.ImGuiPopupFlags.AnyPopup);
        if(pendingScope!=null){
            var operation=pendingScope;pendingScope=null;operation.run();
        }
        applyDefaultDockLayout = false;
    }

    private final SpatialGizmo spatial = new SpatialGizmo();
    private final SpatialGizmo.History spatialHistory = new SpatialGizmo.History() {
        private EditorSnapshot before;
        private boolean wasDirty, moved;
        public void begin() {
            before=snapshot();
            wasDirty=dirty;
            moved=false;
            parameterEditHistoryArmed=false;
        }
        public void changed() {
            lastCaption=lastCaptionOwner=null;
            moved=true;
            cachedTimelineRows=null;
            modified();
        }
        public void finish(boolean cancel) {
            var saved=before;
            before=null;
            if (saved==null || !moved) return;
            if (!cancel && (TextCompound.is(selectedEvent()) || !parents.isEmpty())) {
                try {
                    var outer=parents.isEmpty()?selectedEvent():root(false).edits.get(parents.getLast().index);
                    EffectClips.compile(chart,outer);
                } catch (RuntimeException conflict) {
                    cancel=true;
                    showDeletionNotice("已还原变换 · "+conflict.getMessage());
                }
            }
            if (cancel || saved.effects().equals(workingEffects)) {
                restoreSnapshot(saved);
                spatial.restored(selectedEvent());
                dirty=wasDirty;
                stageRevision++;
            } else {
                rememberForUndo(saved);
            }
        }
    };

    public boolean draggingSpatial() { return spatial.active(); }

    public void routeSpatialInput() { if(second&&!drawingPicture())spatial.routeInput(); }

    private void drawSpatial(MinecraftClient client) {
        var origin=StageFlight.stageOrigin();
        if (client==null || !RhythmcMakerClient.isEditorStageView() || origin==null || viewport.height()<120
                || viewport.width()<180 || chart==null) {
            emptyPress=false;
            spatial.finish(spatialHistory,true);
            return;
        }
        drawSpatialView(SpatialProjection.capture(client,viewport),SpatialProjection.vec(origin),
                client.isWindowFocused(),RhythmcMakerClient.isEffectEditorPlaybackRequested(),localFrame());
    }

    private boolean emptyPress,dismissCaption,insertCaptionKey;
    private StageSelection.Pick captionEdit;
    private JsonObject lastCaption, lastCaptionOwner;
    private imgui.type.ImString captionBuffer;
    private static final String EDIT_CAPTION="编辑文字##stage-caption";

    private void captionDialog(){
        if(captionEdit==null)return;
        if(!ImGui.beginPopupModal(EDIT_CAPTION,ImGuiWindowFlags.AlwaysAutoResize)){
            captionEdit=null;return;
        }
        try{
            var pick=captionEdit;
            boolean canInsert=pick.canInsertTextKey();
            if(canInsert && ImGui.checkbox("在当前拍新增文字关键帧",insertCaptionKey))insertCaptionKey=!insertCaptionKey;
            if(!canInsert || !insertCaptionKey)ImGui.textDisabled(pick.editLabel());
            if(ImGui.isWindowAppearing())ImGui.setKeyboardFocusHere();
            ImGui.inputTextMultiline("##caption",captionBuffer,Math.min(460,ImGui.getIO().getDisplaySizeX()*.7f),
                    ImGui.getTextLineHeightWithSpacing()*5);
            boolean apply=ImGui.button("确定",96,0);
            ImGui.sameLine();
            if(ImGui.button("取消",96,0)||dismissCaption||apply){
                if(apply && !dismissCaption && selectedIndex==pick.index() && !protectedSelection()
                        && !pick.value().equals(captionBuffer.get())){
                    var before=snapshot();
                    try{
                        if(canInsert && insertCaptionKey)pick.writeAtPlayhead(captionBuffer.get());
                        else pick.write(captionBuffer.get());
                        if(second){
                            var outer=parents.isEmpty()?selectedEvent():root(false).edits.get(parents.getLast().index);
                            EffectClips.compile(chart,outer);
                        }
                        rememberForUndo(before);
                        parameterEditor.refresh(pick.leaf());
                        compoundPanel.refresh(pick.leaf());
                        cachedTimelineRows=null;
                        modified();
                    }catch(RuntimeException invalid){
                        restoreSnapshot(before);
                        showDeletionNotice("文字修改已撤销 · "+invalid.getMessage());
                    }
                }
                ImGui.closeCurrentPopup();captionEdit=null;dismissCaption=false;
            }
        }finally{ImGui.endPopup();}
    }

    private boolean stageVisible(int index,double beat){
        if(index<0 || index>=workingEffects.size() || !StageSelection.active(workingEffects.get(index),beat))return false;
        String row=layoutModel.position(index).trackId;
        return !muted.contains(row) && (solo.isEmpty() || solo.contains(row));
    }

    private void drawSpatialView(SpatialProjection camera,org.joml.Vector3d origin,boolean focus,boolean playing,double beat) {
        if (!second || !focus || inputLocked || blocksStageShortcut() || timelineDragSnapshot!=null
                || viewport.width()<180 || viewport.height()<120 || studioLibrary.dragging() || pendingScope!=null) {
            emptyPress=false;
            spatial.finish(spatialHistory,true);
            return;
        }
        if(emptyPress){
            if(StageFlight.turning() || ImGui.isMouseDragging(0,4) && !StageFlight.captured())emptyPress=false;
            if(ImGui.isMouseReleased(0)){
                if(emptyPress){clearEffectSelection();cachedTimelineRows=null;}
                emptyPress=false;
            }
        }
        var event=selectedEvent();
        var window=visibleWindow();
        if(beat<window.start() || beat>=window.start()+window.length()){
            spatial.finish(spatialHistory,true);return;
        }
        var chain=inherit ? parents.stream().map(Parent::clip).toList() : List.<JsonObject>of();
        boolean visible=stageVisible(selectedIndex,beat);
        boolean single=visible && selectedIndices.size()<=1;
        String blocked=playing?"暂停后可拖动":protectedSelection()?"轨道已锁定":
                event!=null && parameterEditor.pendingInput(event)?"请先完成参数输入":"";
        if(single)spatial.advance(viewport,camera,origin,event,clipInspector,beat,!blocked.isEmpty(),spatialHistory);
        else spatial.finish(spatialHistory,true);
        float x=ImGui.getMousePosX(),y=ImGui.getMousePosY();
        boolean click=ImGui.isMouseClicked(0) && viewport.contains(x,y) && !viewport.pointerClaimed()
                && !StageFlight.captured() && !ImGui.getIO().getWantCaptureMouse() && !ImGui.getIO().getWantTextInput()
                && !ImGui.isAnyItemActive() && !(x>=viewport.right()-153 && y<=viewport.top()+44);
        var scene=new StageSelection(camera,origin,click?new org.joml.Vector2d(x,y):null,spatial.active());
        scene.tracks(this::pictureTrack);
        var draw=ImGui.getBackgroundDrawList();
        draw.pushClipRect(viewport.right()-viewport.width(),viewport.top(),viewport.right(),viewport.top()+viewport.height(),true);
        try{
            if(click){
                for(int i=workingEffects.size()-1;i>=0;i--)if(stageVisible(i,beat)){
                    try{scene.visit(i,workingEffects.get(i),beat,chain,selectedIndices.contains(i),false);}
                    catch(RuntimeException incomplete){ /* Other valid layers remain selectable. */ }
                }
            }else{
                for(int i:selectedIndices)if(stageVisible(i,beat))scene.visit(i,workingEffects.get(i),beat,chain,true,false);
            }
            var pick=scene.nearest();
            boolean edit=click && pick!=null && pick.text() && ImGui.isMouseDoubleClicked(0)
                    && lastCaption==pick.leaf() && lastCaptionOwner==workingEffects.get(pick.index());
            if(click){
                lastCaption=pick!=null && pick.text()?pick.leaf():null;
                lastCaptionOwner=lastCaption==null?null:workingEffects.get(pick.index());
            }
            if(single && !edit){
                var target=SpatialTarget.read(selectedEvent(),beat,chain,clipInspector);
                if(target!=null){
                    scene.attachPictureTrack(target,beat);
                    spatial.draw(viewport,camera,origin,target,blocked,playing,spatialHistory);
                }
                else spatial.finish(spatialHistory,true);
            }
            if(!click || viewport.pointerClaimed())return;
            if(pick==null){
                emptyPress=true; // Flight can still capture this press. Clear only on a stationary release.
                return;
            }
            viewport.claimPointer();
            select(pick.index());
            spatial.selectPoint(selectedEvent(),pick.point());
            if(edit){
                if(playing || pick.locked() || protectedSelection() || parameterEditor.pendingInput(pick.leaf())){
                    showDeletionNotice(playing?"暂停后可编辑文字":pick.locked()||protectedSelection()?"轨道已锁定":"请先完成参数输入");
                    return;
                }
                if(CanvasPicture.is(pick.leaf())){pendingScope=this::enterCompound;return;}
                captionEdit=pick;dismissCaption=false;insertCaptionKey=true;
                String value=pick.value();
                captionBuffer=new imgui.type.ImString(value,Math.max(8192,value.length()*4+2048));
                ImGui.openPopup(EDIT_CAPTION);
            }
        }catch(RuntimeException invalid){
            if(spatial.active()){
                spatial.finish(spatialHistory,true);
                showDeletionNotice("已取消拖动，请检查变换参数");
            }
        }finally{draw.popClipRect();}
    }

    private void handleCameraDrag() {
        if (inputLocked || RhythmcMakerClient.isEditorStageView() || !ImGui.isMouseDown(2)) {
            cameraDragging = false;
            return;
        }
        if (ImGui.isMouseClicked(2)) {
            cameraDragging = viewport.contains(ImGui.getMousePosX(), ImGui.getMousePosY());
            return;
        }
        if (cameraDragging) {
            ImGuiIO io = ImGui.getIO();
            RhythmcMakerClient.adjustEffectEditorCamera(io.getMouseDeltaX(), io.getMouseDeltaY());
        }
    }

    private void drawDockspace(float width, float height) {
        ImGui.setNextWindowPos(0.0f, 46.0f, ImGuiCond.Always);
        ImGui.setNextWindowSize(width, Math.max(1.0f, height - 46.0f), ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0.0f, 0.0f);
        if (ImGui.begin("##effect-editor-dockspace", DOCKSPACE_FLAGS)) {
            int dockspaceId = ImGui.getID("##effect-editor-dockspace-node-v4");
            initializeDefaultDockLayout(dockspaceId, ImGui.getContentRegionAvailX(),
                    ImGui.getContentRegionAvailY());
            ImGui.dockSpace(dockspaceId, 0.0f, 0.0f,
                    ImGuiDockNodeFlags.PassthruCentralNode | ImGuiDockNodeFlags.NoDockingInCentralNode);
            if (dockNodeAccess.hasCentralDockspace(dockspaceId)) {
                imgui.internal.ImGuiDockNode center = dockNodeAccess.centralNode(dockspaceId);
                viewport.setBounds(center.getPosX(), center.getPosY(), center.getSizeX(), center.getSizeY());
            } else {
                viewport.setBounds(0.0f, 0.0f, 0.0f, 0.0f);
            }
        } else {
            viewport.setBounds(0, 0, 0, 0);
        }
        ImGui.end();
        ImGui.popStyleVar();
        viewport.drawPreview();
    }

    // The ruler, transport, tab and footer alone take ~120px. Keep space for the
    // category, clip and expanded property rows at the launcher's 854x480 size.
    private static float minimumTimelineHeight(float height) {
        return Math.min(252f, height * .60f);
    }

    private void initializeDefaultDockLayout(int dockspaceId, float width, float height) {
        if (dockNodeAccess.hasCentralDockspace(dockspaceId)) {
            // Repair undersized saved bottom splits only; never redock floating/custom panels.
            if (timelineDockNodeId != 0) {
                var root = imgui.internal.ImGui.dockBuilderGetNode(dockspaceId);
                var bottom = root.getChildNodeSecond();
                if (root.getSplitAxis() == 1 && dockNodeAccess.exists(bottom)
                        && bottom.getID() == timelineDockNodeId
                        && bottom.getSizeRefY() < minimumTimelineHeight(height)) {
                    bottom.setSizeRef(bottom.getSizeRefX(), minimumTimelineHeight(height));
                }
            }
            return;
        }
        if (dockNodeAccess.exists(dockspaceId)) imgui.internal.ImGui.dockBuilderRemoveNode(dockspaceId);

        int previousDockspaceId = ImGui.getID("##effect-editor-dockspace-node");
        if (dockNodeAccess.exists(previousDockspaceId)) {
            imgui.internal.ImGui.dockBuilderRemoveNode(previousDockspaceId);
        }
        int incompleteDockspaceId = ImGui.getID("##effect-editor-dockspace-node-v2");
        if (dockNodeAccess.exists(incompleteDockspaceId)) {
            imgui.internal.ImGui.dockBuilderRemoveNode(incompleteDockspaceId);
        }
        dockNodeAccess.addDockSpaceNode(dockspaceId);
        imgui.internal.ImGui.dockBuilderSetNodeSize(dockspaceId, Math.max(1.0f, width), Math.max(1.0f, height));

        ImInt timelineNode = new ImInt();
        ImInt mainNode = new ImInt();
        float ratio = Math.max(.30f, minimumTimelineHeight(height) / Math.max(1f, height));
        imgui.internal.ImGui.dockBuilderSplitNode(dockspaceId, ImGuiDir.Down, ratio, timelineNode, mainNode);

        ImInt libraryNode = new ImInt();
        ImInt centerAndInspectorNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(mainNode.get(), ImGuiDir.Left, 0.18f,
                libraryNode, centerAndInspectorNode);

        ImInt inspectorNode = new ImInt();
        ImInt centralNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(centerAndInspectorNode.get(), ImGuiDir.Right, 0.29f,
                inspectorNode, centralNode);

        imgui.internal.ImGui.dockBuilderDockWindow("特效库##effect-library", libraryNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("特效参数设置##effect-inspector", inspectorNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("特效时间轴##effect-timeline", timelineNode.get());
        imgui.internal.ImGui.dockBuilderFinish(dockspaceId);
        libraryDockNodeId = libraryNode.get();
        inspectorDockNodeId = inspectorNode.get();
        timelineDockNodeId = timelineNode.get();
        applyDefaultDockLayout = true;
    }

    public void dispose() {
        releasePicture();
        if(picture!=null)picture.releaseTextures();
        picture=null;
        spatial.finish(spatialHistory,true);
        viewport.close();
        cameraDragging = false;
        parameterEditor.clear();
    }

    public void applyPendingEdits() {
        if (chart == null) return;
        syncEventFromBuffers();
    }

    public boolean blocksStageShortcut() {
        return drawingPicture() || help.active() || closeRequested || stagePopupOpen;
    }

    public void setStageMessage(String message) { status = message; }

    private final CompoundInspector compoundPanel = new CompoundInspector();
    private record Parent(EditorSnapshot scene,int index,List<EditorSnapshot> undo,List<EditorSnapshot> redo,
                          Set<String> muted,Set<String> solo,double min,double max,int row,
                          boolean dirty,boolean soloStudio,StudioLibrary.Browser browser){
        JsonObject clip(){return scene.effects().get(index);}
    }
    private final Deque<Parent> parents=new ArrayDeque<>();
    private boolean external=true,inherit=true;
    private Runnable pendingScope;
    private double offset(){
        double total=0;
        for(var parent:parents)total+=TextCompound.origin(parent.clip());
        return total;
    }
    private double localFrame(){return RhythmcMakerClient.editorPreviewFrameBeat()-offset();}
    private void changeCompound(boolean create,boolean preserve){
        if(inputLocked||timelineDragSnapshot!=null)return;
        if(protectedSelection()) {showDeletionNotice("所选轨道或组合已锁定");return;}
        if(!create&&(selectedIndices.size()!=1||!TextCompound.is(selectedEvent())))return;
        try{
            var change=create?CompoundTimeline.wrap(chart,workingEffects,layoutModel,selectedIndices,parents.size())
                    :CompoundTimeline.unwrap(chart,workingEffects,layoutModel,selectedIndex,preserve);
            rememberForUndo();
            workingEffects.clear();workingEffects.addAll(change.data());
            layoutModel.restore(change.layout());
            cachedTimelineRows=null;bufferIndex=Integer.MIN_VALUE;
            if(create&&parents.isEmpty())EffectClips.detachCopy(workingEffects.get(change.first()));
            selectedIndices.stream().sorted(Comparator.reverseOrder()).forEach(this::removeKeyframePositions);
            select(change.first());
            for(int i=change.first()+1;i<workingEffects.size();i++)selectedIndices.add(i);
            modified();
        }catch(IllegalArgumentException|IllegalStateException invalid){showDeletionNotice(invalid.getMessage());}
    }
    private void enterCompound(){
        var d=selectedEvent();
        if(inputLocked||!TextCompound.is(d)||protectedSelection()||timelineDragSnapshot!=null)return;
        if(CanvasPicture.is(d)){openPicture(selectedIndex,0,null);return;}
        if(parents.size()>=TextCompound.LIMIT)return;
        TextCompound.validate(d,parents.size());
        parents.push(new Parent(snapshot(),selectedIndex,List.copyOf(undoHistory),List.copyOf(redoHistory),
                Set.copyOf(muted),Set.copyOf(solo),timelineZoomMin,timelineZoomMax,timelineRowOffset,
                dirty,soloStudio,studioLibrary.browser()));
        studioLibrary.restoreBrowser(new StudioLibrary.Browser(false,""));
        soloStudio=false;
        undoHistory.clear();redoHistory.clear();muted.clear();solo.clear();
        timelineZoomMin=0;timelineZoomMax=1;timelineRowOffset=0;
        restoreSnapshot(new EditorSnapshot(TextCompound.children(d),TextCompound.layout(d),List.of(),-1,List.of(),null));
        select(0);
        var window=visibleWindow();
        double local=playhead[0]-TextCompound.origin(d);
        if(local<window.start()||local>=window.start()+window.length())
            local=window.length()>0?window.start():Math.max(0,EffectClips.number(TextCompound.info(d),"in",0));
        playhead[0]=(float)Math.max(0,local);
        scopeChanged();
        seekAction.accept(playheadBeat());
    }
    private void scopeChanged(){
        stageRevision++;clearGesture();
        lastCaption=lastCaptionOwner=null;
        contextTrackId=null;contextProperty=null;contextKeyEvent=-1;
        overlappingContext.clear();compoundPanel.cancelRename();
        createRequested=durationRequest=savePresetRequest=rippleRequest=false;
        parameterEditHistoryArmed=false;parameterEditor.clear();
        studioLibrary.cancel();studioLibrary.textOnly=!parents.isEmpty();clipInspector.localTime=!parents.isEmpty();
        status=parents.isEmpty()?"主时间轴":"正在编辑 · "+TextCompound.name(parents.peek().clip());
    }
    private void leaveCompound(int target,boolean discard){
        if(inputLocked||timelineDragSnapshot!=null||target<0)return;
        while(parents.size()>target){
            var p=parents.peek();
            var next=p.clip().deepCopy();
            if(!discard){
                TextCompound.contents(next,workingEffects,layoutModel.snapshot());
                try{TextCompound.validate(next,parents.size()-1);EffectClips.compile(chart,next);}
                catch(RuntimeException ex){showDeletionNotice(ex.getMessage()+" · 可撤销或放弃本层修改");return;}
            }
            parents.pop();
            playhead[0]=(float)Math.max(0,playhead[0]+TextCompound.origin(next));
            restoreSnapshot(p.scene);
            undoHistory.clear();undoHistory.addAll(p.undo);redoHistory.clear();redoHistory.addAll(p.redo);
            muted.clear();muted.addAll(p.muted);solo.clear();solo.addAll(p.solo);
            timelineZoomMin=p.min;timelineZoomMax=p.max;timelineRowOffset=p.row;
            dirty=p.dirty;soloStudio=p.soloStudio;
            studioLibrary.restoreBrowser(p.browser);
            if(!next.equals(p.clip())){
                rememberForUndo();workingEffects.set(p.index,next);bufferIndex=Integer.MIN_VALUE;syncBuffers();modified();
            }
            scopeChanged();
        }
    }
    private StudioEdit.Range visibleWindow(){
        double start=0,end=Double.POSITIVE_INFINITY,base=0;
        for(var parent:parents){
            base+=TextCompound.origin(parent.clip());
            start=Math.max(start,eventBeat(parent.clip())-base);
            end=Math.min(end,StudioEdit.end(parent.clip())-base);
        }
        return new StudioEdit.Range(start,Math.max(0,end-start));
    }
    private void breadcrumbs(){
        if(parents.isEmpty())return;
        if(ImGui.smallButton("主时间轴"))pendingScope=()->leaveCompound(0,false);
        var it=parents.descendingIterator();
        for(int i=1;it.hasNext();i++){
            int level=i;
            var title=TextCompound.name(it.next().clip());
            if(it.hasNext()){
                if(ImGui.smallButton("› "+title+"##level"+level))pendingScope=()->leaveCompound(level,false);
            }else ImGui.textWrapped("› "+title);
        }
        if(ImGui.smallButton("返回上级"))pendingScope=()->leaveCompound(parents.size()-1,false);
        if(ImGui.isItemHovered())ImGui.setTooltip("Esc 返回上级 · 右键可放弃本层修改");
        if(ImGui.beginPopupContextItem("discard-layer")){
            if(ImGui.menuItem("放弃本层修改并返回"))pendingScope=()->leaveCompound(parents.size()-1,true);
            ImGui.endPopup();
        }
        if(ImGui.checkbox("显示外部特效",external)){external=!external;stageRevision++;}
        if(ImGui.checkbox("应用上级变换",inherit)){inherit=!inherit;stageRevision++;}
        var window=visibleWindow();
        if(workingEffects.isEmpty())ImGui.textWrapped("请添加文本图层，或右键返回按钮放弃本层修改。");
        else if(window.length()==0)ImGui.textWrapped("当前片段已被上级完全裁剪。");
        else ImGui.textDisabled(String.format(Locale.ROOT,"显示区间  %.2f – %.2f beat",window.start(),window.start()+window.length()));
        ImGui.separator();
    }
    private record Root(List<JsonObject> edits,EffectEditorLayout layout){}
    // Rebuild from inner to outer, always on copies. Mutes and isolation only affect previews.
    private Root root(boolean preview){
        var data=new ArrayList<>(workingEffects);
        var rows=layoutModel.snapshot();
        if(preview)filter(data,rows,muted,solo);
        for(var p:parents){
            var clip=p.clip().deepCopy();
            if(!data.isEmpty()){
                TextCompound.contents(clip,data,rows);
                if(preview&&!inherit)TextCompound.reset(clip);
            }else if(!preview)throw new IllegalArgumentException("复合片段至少需要一个文本图层");
            var outer=new ArrayList<>(p.scene.effects());
            rows=new EffectEditorLayout();
            rows.tracks.addAll(p.scene.layout().tracks);
            rows.positions.addAll(p.scene.layout().positions);
            outer.set(p.index,clip);
            if(preview){
                for(int i=outer.size()-1;i>=0;i--)if(i==p.index?data.isEmpty():!external){
                    outer.remove(i);rows.positions.remove(i);
                }
                if(external)filter(outer,rows,p.muted,p.solo);
            }
            data=outer;
        }
        return new Root(data,rows);
    }
    private static void filter(List<JsonObject> data,EffectEditorLayout layout,Set<String> mute,Set<String> solo){
        for(int i=data.size()-1;i>=0;i--){
            String row=layout.positions.get(i).trackId;
            if(mute.contains(row)||!solo.isEmpty()&&!solo.contains(row)){
                data.remove(i);layout.positions.remove(i);
            }
        }
    }

    public String stageDraft() {
        muted.removeIf(id->layoutModel.track(id)==null);
        solo.removeIf(id->layoutModel.track(id)==null);
        if(!parents.isEmpty()){
            var root=root(true);
            for(int i=0;i<root.edits.size();i++)if("HIDE_NOTES".equals(eventType(root.edits.get(i)))){
                var copy=root.edits.get(i).deepCopy();
                copy.addProperty("hideLane",root.layout.positions.get(i).trackId);root.edits.set(i,copy);
            }
            boolean isolate=!external||soloStudio&&!solo.isEmpty()
                    ||parents.stream().anyMatch(p->p.soloStudio&&!p.solo.isEmpty());
            return isolate?"{\"studioOnly\":"+root.edits+"}":root.edits.toString();
        }
        if (!dirty&&muted.isEmpty()&&solo.isEmpty()) return "";
        if (!second && !parameterEditor.errors(workingEffects).isEmpty())
            throw new IllegalArgumentException("预览等待参数有效");
        var edits = new com.google.gson.JsonArray();
        for (int i = 0; i < workingEffects.size(); i++) {
            var d = workingEffects.get(i);
            String row=layoutModel.position(i).trackId;
            if(second&&(muted.contains(row)||!solo.isEmpty()&&!solo.contains(row)))continue;
            if (eventType(d).equals("HIDE_NOTES")) {
                d = d.deepCopy();
                d.addProperty("hideLane", layoutModel.position(i).trackId);
            }
            edits.add(d);
        }
        if(second&&soloStudio&&!solo.isEmpty())return "{\"studioOnly\":"+edits+"}";
        return second ? edits.toString() : "{\"classic\":" + edits + "}";
    }

    public void saveToChart() {
        if (chart == null) return;
        if (!validateParameters(true)) throw new IllegalStateException(status);
        if(!parents.isEmpty()){
            var root=root(false);
            EffectClips.save(chart,true,root.edits,root.layout);
            var outer=parents.getLast().clip();
            if(outer.has("_effectEditorSlot"))outer.add("_effectEditorSlot",root.edits.get(parents.getLast().index).get("_effectEditorSlot"));
            return;
        }
        applyPendingEdits();
        EffectEditorLayout layout = layoutModel.snapshot();
        layout.keyframes = new ArrayList<>();
        for (EffectEditorLayout.KeyframePosition position : keyframePositions) {
            layout.keyframes.add(new EffectEditorLayout.KeyframePosition(position.eventIndex,
                    position.channelIndex, position.keyframeIndex, position.beat, position.denominator));
        }
        EffectClips.save(chart, second, workingEffects, layout);
    }

    private EditorSnapshot snapshot() {
        List<JsonObject> effects = new ArrayList<>();
        for (JsonObject effect : workingEffects) effects.add(effect.deepCopy());
        EffectEditorLayout layout = layoutModel.snapshot();
        layout.keyframes = new ArrayList<>();
        for (EffectEditorLayout.KeyframePosition position : keyframePositions) {
            layout.keyframes.add(new EffectEditorLayout.KeyframePosition(position.eventIndex,
                    position.channelIndex, position.keyframeIndex, position.beat, position.denominator));
        }
        List<EffectEditorLayout.KeyframePosition> keyframes = new ArrayList<>();
        for (EffectEditorLayout.KeyframePosition position : keyframePositions) {
            keyframes.add(new EffectEditorLayout.KeyframePosition(position.eventIndex, position.channelIndex,
                    position.keyframeIndex, position.beat, position.denominator));
        }
        return new EditorSnapshot(
                effects,
                layout,
                keyframes,
                selectedIndex,
                List.copyOf(selectedIndices),
                clipInspector.snapshot(selectedEvent()));
    }

    private void beforeParameterMutation() {
        if (!parameterEditHistoryArmed && !restoringSnapshot) {
            rememberForUndo();
            parameterEditHistoryArmed = true;
        }
    }

    private void rememberForUndo() {
        if (restoringSnapshot) return;
        rememberForUndo(snapshot());
    }

    private void rememberForUndo(EditorSnapshot saved) {
        while(undoHistory.size()>=80)undoHistory.removeLast();
        undoHistory.push(saved);
        redoHistory.clear();
    }

    private void restoreSnapshot(EditorSnapshot snapshot) {
        keyIndex.clear();
        clipInspector.blur();
        restoringSnapshot = true;
        try {
            workingEffects.clear();
            for (JsonObject effect : snapshot.effects()) workingEffects.add(effect.deepCopy());
            layoutModel.restore(snapshot.layout());
            keyframePositions.clear();
            for (EffectEditorLayout.KeyframePosition position : snapshot.keyframes()) {
                keyframePositions.add(new EffectEditorLayout.KeyframePosition(position.eventIndex,
                        position.channelIndex, position.keyframeIndex, position.beat, position.denominator));
            }
            selectedIndex = snapshot.selectedIndex();
            selectedIndices.clear();
            selectedIndices.addAll(snapshot.selectedIndices());
            clipInspector.restore(selectedEvent(),snapshot.frameSelection());
            cachedTimelineRows = null;
            bufferIndex = Integer.MIN_VALUE;
            syncBuffers();
        } finally {
            restoringSnapshot = false;
        }
    }

    private void undo() {
        if (undoHistory.isEmpty()) return;
        redoHistory.push(snapshot());
        restoreSnapshot(undoHistory.pop());
        modified();
        status = "已撤销";
    }

    private void redo() {
        if (redoHistory.isEmpty()) return;
        undoHistory.push(snapshot());
        restoreSnapshot(redoHistory.pop());
        modified();
        status = "已恢复";
    }

    public boolean hasUnsavedChanges() {
        return dirty;
    }

    public boolean validateParameters() {
        return validateParameters(false);
    }

    private boolean validateParameters(boolean saving) {
        List<String> errors = parameterEditor.errors(workingEffects);
        if (errors.isEmpty() && second) try {
            for (JsonObject d : parents.isEmpty() ? workingEffects : root(false).edits) {
                // EffectClips.assemble validates every compiled layer before it publishes
                // the new chart. Compound layers never participate in shared-target merging.
                if (saving && TextCompound.is(d)) continue;
                for (JsonObject part : EffectClips.compile(chart, d))
                    cn.qingtianxiaoyu.rhythmcmaker.common.chart.Rhythmc3EffectCodec.exportEffect(part);
            }
        } catch (RuntimeException invalid) { errors = List.of(String.valueOf(invalid.getMessage())); }
        if (errors.isEmpty()) return true;
        status = "参数校验失败：" + errors.get(0);
        statusAction.accept(status);
        return false;
    }

    public void discardChanges() {
        dirty = false;
    }

    // Advance the discard point only after the server accepted the save. Each parent
    // keeps one undo step for the saved edit, just as if we had returned manually.
    private void checkpointParents(){
        if(parents.isEmpty())return;
        var saved=new ArrayDeque<Parent>();
        List<JsonObject> data=workingEffects;
        var rows=layoutModel.snapshot();
        for(var p:parents){
            var scene=p.scene;
            var clip=p.clip().deepCopy();
            TextCompound.contents(clip,data,rows);
            var undo=p.undo;
            var redo=p.redo;
            if(!clip.equals(p.clip())){
                var edits=new ArrayList<>(scene.effects());
                edits.set(p.index,clip);
                var history=new ArrayList<EditorSnapshot>();
                history.add(scene);
                history.addAll(undo.subList(0,Math.min(79,undo.size())));
                undo=List.copyOf(history);
                redo=List.of();
                scene=new EditorSnapshot(edits,scene.layout(),scene.keyframes(),scene.selectedIndex(),
                        scene.selectedIndices(),scene.frameSelection());
            }
            saved.addLast(new Parent(scene,p.index,undo,redo,p.muted,p.solo,p.min,p.max,p.row,
                    false,p.soloStudio,p.browser));
            data=scene.effects();rows=scene.layout();
        }
        parents.clear();parents.addAll(saved);
    }

    private String historyKey(){return second?"特效 2.0":"特效 1.0";}
    private Object historySource(){
        var layout = chart.effectEditorLayout;
        if (second && layout != null) layout = layout.second;
        var ownLayout = new EffectEditorLayout();
        if (layout != null) {
            ownLayout.tracks = layout.tracks;
            ownLayout.positions = layout.positions;
            ownLayout.keyframes = layout.keyframes;
        }
        // Include slot numbers so a reordered mixed timeline cannot replay against stale offsets.
        var events = chart.effects == null ? List.of() : EffectClips.read(chart, second, true);
        return java.util.List.of(chart.id, chart.divisionsPerBeat, events,
                new com.google.gson.Gson().toJsonTree(ownLayout));
    }
    public void markSaved(String message) {
        checkpointParents();
        if(chart!=null&&chart.id!=null&&parents.isEmpty())
            cn.qingtianxiaoyu.rhythmcmaker.client.EditSessions.saved(historyKey(),historySource(),undoHistory,redoHistory);
        dirty = false;
        status = message;
        statusAction.accept(message);
    }

    public void markSaveFailed(String message) {
        status = message;
        statusAction.accept(message);
    }

    private void drawToolbar(float width) {
        ImGui.setNextWindowPos(0.0f, 0.0f);
        ImGui.setNextWindowSize(width, 46.0f);
        if (!ImGui.begin("##effect-toolbar", TOOLBAR_FLAGS)) {
            ImGui.end();
            return;
        }
        float toolbarWidth = Math.max(1.0f, ImGui.getWindowSizeX());
        float toolbarHeight = Math.max(1.0f, ImGui.getWindowSizeY());
        float windowPaddingX = ImGui.getStyle().getWindowPaddingX();
        float windowPaddingY = ImGui.getStyle().getWindowPaddingY();
        float itemSpacingX = ImGui.getStyle().getItemSpacingX();
        float buttonHeight = ImGui.getFrameHeight();
        float toolbarButtonY = Math.max(windowPaddingY, (toolbarHeight - buttonHeight) * 0.5f);
        float toolbarTextY = Math.max(windowPaddingY, (toolbarHeight - ImGui.getTextLineHeight()) * 0.5f);
        String makerTitle = "RhythMC Maker";
        String editorTitle = second ? "特效编辑器 2.0" : "特效编辑器";
        ImGui.setCursorPos(windowPaddingX, toolbarTextY);
        ImGui.textColored(0xFF66CCFF, makerTitle);
        ImGui.sameLine(0.0f, itemSpacingX);
        ImGui.text(editorTitle);

        boolean canUndo = !undoHistory.isEmpty();
        boolean canRedo = !redoHistory.isEmpty();
        float controlsWidth = toolbarButtonWidth("帮助") + itemSpacingX + toolbarButtonWidth("撤销") + toolbarButtonWidth("恢复")
                + toolbarButtonWidth("保存") + toolbarButtonWidth("关闭") + itemSpacingX * 3.0f;
        float controlsStart = Math.max(windowPaddingX, toolbarWidth - windowPaddingX - controlsWidth);
        float informationStart = windowPaddingX + toolbarTextWidth(makerTitle) + itemSpacingX
                + toolbarTextWidth(editorTitle) + itemSpacingX;
        float informationRight = Math.max(informationStart, controlsStart - itemSpacingX);
        float informationAvailableWidth = Math.max(0.0f, informationRight - informationStart);
        String saveStatus = dirty ? "● 未保存" : "已保存";
        String informationSuffix =
                (chart == null ? "" : "  ·  BPM " + format(chart.bpm)) + "  ·  " + saveStatus;
        String chartTitle = chart == null ? "未加载谱面" : displayText(chartTitle());
        String visibleChartTitle = truncateToolbarText(chartTitle,
                Math.max(0.0f, informationAvailableWidth - toolbarTextWidth(informationSuffix)));
        String information = visibleChartTitle + informationSuffix;
        float informationX = Math.max(informationStart, informationRight - toolbarTextWidth(information));
        ImGui.setCursorPos(informationX, toolbarTextY);
        ImGui.text(information);

        ImGui.setCursorPos(controlsStart, toolbarButtonY);
        help.button(second?TimelineHelp.Mode.STUDIO:TimelineHelp.Mode.CLASSIC);
        ImGui.sameLine();
        ImGui.beginDisabled(!canUndo);
        if (ImGui.button("撤销##effect-undo")) undo();
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!canRedo);
        if (ImGui.button("恢复##effect-redo")) redo();
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("保存##effect-save")) saveAction.run();
        ImGui.sameLine();
        if (ImGui.button("关闭##effect-close")) closeAction.run();
        ImGui.end();
    }

    private float toolbarTextWidth(String value) {
        ImGui.calcTextSize(toolbarTextSize, value);
        return toolbarTextSize.x;
    }

    private float toolbarButtonWidth(String value) {
        return toolbarTextWidth(value) + ImGui.getStyle().getFramePaddingX() * 2.0f;
    }

    private String truncateToolbarText(String value, float availableWidth) {
        if (availableWidth <= 0.0f) return "";
        return ImGuiRuntime.fitLabel(toolbarTextSize, value, availableWidth, "...", false);
    }

    private void drawEmptyState(float width, float height) {
        ImGui.setNextWindowPos(24.0f, 66.0f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width - 48.0f, height - 90.0f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("特效编辑器##empty", PANEL_FLAGS)) {
            ImGui.text("请先从谱面列表加载一个谱面，再打开特效编辑器。");
            if (ImGui.button("返回##empty-close")) closeAction.run();
        }
        ImGui.end();
    }

    private void drawLibrary(float x, float y, float width, float height) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, height, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowBgAlpha(1.0f);
        if (applyDefaultDockLayout) ImGui.setNextWindowDockID(libraryDockNodeId, ImGuiCond.Always);
        if (!ImGui.begin("特效库##effect-library", PANEL_FLAGS)) {
            ImGui.end();
            return;
        }
        ImGui.textColored(0xFF66CCFF, "特效库");
        float available = ImGui.getContentRegionAvailX();
        float labelWidth = toolbarTextWidth("每 Beat 分数") + ImGui.getStyle().getItemInnerSpacingX();
        boolean stacked = available - labelWidth < 3 * ImGui.getFrameHeight();
        if (stacked) ImGui.textUnformatted("每 Beat 分数");
        ImGui.setNextItemWidth(Math.max(1, stacked ? available : available - labelWidth));
        boolean submitted=ImGui.inputInt(
                "##effect-divisions",
                divisionsField,
                1,
                1,
                imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
        if(submitted||ImGui.isItemDeactivatedAfterEdit()){
            int divisions = divisionsField.get();
            if (divisions >= 1 && divisions <= 32 && divisions != chart.divisionsPerBeat) {
                rememberForUndo();
                divisionsAction.accept(divisions);
            }
            else divisionsField.set(chart.divisionsPerBeat);
        }
        if (!stacked) { ImGui.sameLine(0, ImGui.getStyle().getItemInnerSpacingX()); ImGui.textUnformatted("每 Beat 分数"); }
        ImGui.textWrapped(status);
        ImGui.separator();
        breadcrumbs();
        if(second&&studioLibrary.render(chart,workingEffects,layoutModel,selectedIndices,playhead[0],this::applyPaste,this::showDeletionNotice)){
            ImGui.end();return;
        }
        if(second&&parents.isEmpty()&&studioLibrary.matches("MAKER_PICTURE",CanvasPicture.NAME+" 画布 绘制 画笔")){
            ImGui.pushID("MAKER_PICTURE");
            if(EffectLibraryTile.draw("MAKER_PICTURE",CanvasPicture.NAME,true))
                pendingScope=()->openPicture(-1,playhead[0],null);
            ImGui.popID();
        }
        for (EffectTypeDefinition definition : registry.definitions()) {
            if(!parents.isEmpty()&&!TextCompound.TEXT.equals(definition.eventType()))continue;
            if(second&&!studioLibrary.matches(definition.eventType(),definition.displayName()))continue;
            if (second && !EffectClips.libraryEntry(definition.eventType())) continue;
            ImGui.pushID(definition.eventType());
            boolean clicked =
                    second
                            ? EffectLibraryTile.draw(
                                    definition.eventType(),
                                    displayText(definition.displayName()),
                                    layoutModel.canAddTrack(definition.eventType()))
                            : ImGuiRuntime.listItem(
                                    displayText(definition.displayName()) + "##add",
                                    false,
                                    ImGui.getTextLineHeight());
            if (clicked) {
                rememberForUndo();
                layoutModel.addTrack(definition.eventType());
                cachedTimelineRows = null;
                modified();
                status = "已新增空轨道：" + definition.displayName();
            }
            ImGui.popID();
        }
        ImGui.end();
    }

    public double playheadBeat() {
        return Math.max(0.0, playhead[0]+offset());
    }

    public void presentPreview(MinecraftClient client) {
        viewport.present(client);
    }

    public boolean isInputLocked() {
        return inputLocked;
    }

    public void setInputLocked(boolean locked, String message) {
        inputLocked = locked;
        status = message;
        if (!locked) divisionsField.set(chart.divisionsPerBeat);
        timelineDraggedEvent = -1;
        timelineDraggingRange = false;
        timelineDraggingScrollBar = false;
        if(timelineDraggingPlayhead)RhythmcMakerClient.endStageScrub();
        timelineDraggingPlayhead = false;
        spaceKeyDown = false;
        statusAction.accept(message);
    }

    private void drawInspector(float x, float y, float width, float height) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, height, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowBgAlpha(1.0f);
        if (applyDefaultDockLayout) ImGui.setNextWindowDockID(inspectorDockNodeId, ImGuiCond.Always);
        if (!ImGui.begin("特效参数设置##effect-inspector", PANEL_FLAGS)) {
            ImGui.end();
            return;
        }
        if (!second) ImGui.textColored(0xFF66CCFF, "特效参数设置");
        boolean readOnly=protectedSelection();
        if(readOnly)ImGui.textDisabled("所选轨道或组合已锁定 · 只读");
        if (selectedIndices.size() > 1) {
            compoundPanel.cancelRename();
            ImGui.textDisabled("无法设置多个特效参数");
            ImGui.end();
            return;
        }
        JsonObject event = selectedEvent();
        if (event == null) {
            ImGui.textDisabled("请选择特效");
            ImGui.end();
            return;
        }
        EffectTypeDefinition definition = registry.find(eventType(event));
        if(second&&CanvasPicture.is(event))ImGui.textColored(PictureEditor.ACCENT,"自定义画面 · "+CanvasPicture.count(event)+" 个展示实体");
        else if(second&&TextCompound.is(event))ImGui.textColored(CompoundInspector.ACCENT,"复合片段 · "+TextCompound.children(event).size()+" 层");
        else if (second && definition != null)
            ImGui.textColored(ClipStyle.accent(eventType(event)), definition.displayName());
        else ImGui.text("类型：" + displayText(eventType(event)));
        if (definition == null) {
            ImGui.textColored(0xFFFFAA55, "未知类型：只读，保存时原样保留。");
            ImGui.textWrapped(displayText(event.toString()));
            ImGui.end();
            return;
        }
        if(second){
            clipInspector.panel.bind(chart);
            if(clipInspector.focused(event)) {
                if(ImGui.smallButton("返回事件"))select(selectedIndex);
                else {ImGui.sameLine();ImGui.textColored(InspectorPanel.MINT,"关键帧");}
            } else ImGui.textDisabled("起点  " + (parents.isEmpty()?layoutModel.position(selectedIndex).label():formatBeatPosition(eventBeat(event))));
        }
        else ImGui.text("位置：" + layoutModel.position(selectedIndex).label());
        ImGui.separator();
        ImGui.beginDisabled(readOnly);
        boolean parameterChanged = false;
        if (!second) {
            parameterChanged = parameterEditor.render(event, workingEffects, chart, false);
        } else {
            ImGui.pushID(selectedIndex);
            ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 8, 7);
            ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, 6, 4);
            try {
                if (EffectClips.SPANS.contains(eventType(event))) {
                    if(!clipInspector.focused(event)&&TextCompound.is(event)){
                        compoundPanel.render(event,clipInspector,RhythmcMakerClient.isEffectEditorPreviewPrepared()?localFrame():playhead[0],
                                this::beforeParameterMutation,()->{cachedTimelineRows=null;modified();},()->pendingScope=this::enterCompound);
                    }else if (!clipInspector.focused(event)) {
                        parameterChanged =
                                parameterEditor.render(event, workingEffects, chart, true);
                        if(eventType(event).equals("TEXT_DISPLAY")&&clipInspector.extraFields(event,
                                RhythmcMakerClient.isEffectEditorPreviewPrepared()?localFrame():playhead[0],
                                this::beforeParameterMutation,()->{cachedTimelineRows=null;modified();}))modified();
                        if (clipInspector.renderBehaviour(event, this::rememberForUndo))
                            modified();
                    }
                    if (EffectClipFrames.canAuthorKeys(eventType(event))) {
                        ImGui.spacing();
                        double activeBeat =
                                RhythmcMakerClient.isEffectEditorPreviewPrepared()
                                        ? localFrame()
                                        : playhead[0];
                        if (clipInspector.render(chart, event, activeBeat, this::rememberForUndo)) {
                            modified();
                            cachedTimelineRows = null;
                            if (clipInspector.focused(event)) selectedIndices.clear();
                            else select(selectedIndex);
                        }
                    } else if (!event.getAsJsonArray("frames").isEmpty())
                        ImGui.textWrapped("旧谱中的药水等级变化仅保留播放，不可编辑为关键帧。");
                } else {
                    if (eventType(event).equals("HIDE_NOTES"))
                        ImGui.textWrapped("从此拍起替换隐藏范围。两项都选“不限定”可恢复显示。");
                    parameterChanged = parameterEditor.render(event, workingEffects, chart, true);
                }
            } finally {
                ImGui.popStyleVar(2);
                ImGui.popID();
            }
        }
        if (parameterChanged) modified();
        if (!ImGui.isAnyItemActive()) parameterEditHistoryArmed = false;
        if (!second)
            EffectAnimationEvaluator.evaluate(event, (RhythmcMakerClient.effectEditorCurrentBeat()-offset()))
                    .ifPresent(
                            sample -> {
                                if (!sample.values().isEmpty()) {
                                    ImGui.separator();
                                    ImGui.text("动画采样 " + formatBeatPosition(sample.beat()));
                                    for (var value : sample.values())
                                        ImGui.textDisabled(
                                                displayText(value.channelName())
                                                        + "："
                                                        + displayText(value.value().toJson()));
                                }
                            });
        ImGui.separator();
        if ((!second || !EffectClips.SPANS.contains(eventType(event)))
                && ImGui.button("删除当前事件##delete-event")) deleteSelected();
        ImGui.endDisabled();
        ImGui.end();
    }

    private final cn.qingtianxiaoyu.rhythmcmaker.client.WaveStrip audioWave=new cn.qingtianxiaoyu.rhythmcmaker.client.WaveStrip();
    private void drawTimeline(float x, float y, float width, float height) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, height, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowBgAlpha(1.0f);
        if (applyDefaultDockLayout) ImGui.setNextWindowDockID(timelineDockNodeId, ImGuiCond.Always);
        if (!ImGui.begin("特效时间轴##effect-timeline", PANEL_FLAGS)) {
            ImGui.end();
            return;
        }
        timelineDockNodeId = ImGui.getWindowDockID();
        if(!second)drawTimelineControls();
        double maxBeat = timelineMaxBeat();
        if (RhythmcMakerClient.isEffectEditorPreviewPrepared()) {
            playhead[0] = (float) Math.max(0.0, Math.min(maxBeat, localFrame()));
        }
        String positionText = formatBeatPosition(playhead[0]);
        if(second){studioToolbar(positionText);clipInspector.curves.revision(chart,stageRevision);}
        else ImGui.text(positionText);
        float waveWidth=Math.max(1,ImGui.getContentRegionAvailX());
        double waveOffset=offset();
        audioWave.display(chart,Math.min(240,Math.max(96,waveWidth*.26f)),waveWidth,ImGui.getContentRegionAvailY()-107,
                timelineZoomMin*maxBeat,timelineZoomMax*maxBeat,playhead[0],waveOffset,b->seekExact(b,maxBeat),
                !inputLocked&&!help.active()&&!timelineGestureActive());
        audioWave.bookmarkMenu(chart);
        if(second&&!protectedSelection()&&clipInspector.curves.render(selectedEvent(),this::rememberForUndo,this::modified)){
            ImGui.end();return;
        }

        float canvasWidth = Math.max(1.0f, ImGui.getContentRegionAvailX());
        float canvasHeight = Math.max(1.0f, ImGui.getContentRegionAvailY());
        float canvasLeft = ImGui.getCursorScreenPosX();
        float canvasTop = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##timeline-canvas", canvasWidth, canvasHeight);
        drawTimelineCanvas(canvasLeft, canvasTop, canvasWidth, canvasHeight, maxBeat);
        // Query IDs inside the timeline window: the parent uses a different ID stack.
        durationOpen=second&&ImGui.isPopupOpen(DURATION);
        editPopupOpen=second&&timelinePopupOpen();
        dismissEditPopup=submitDuration=false;
        ImGui.end();
    }

    private void drawTimelineControls() {
        float contentWidth = ImGui.getContentRegionAvailX();
        ImGui.textColored(0xFF66CCFF, "特效时间轴");
        ImGui.sameLine();
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, 3.0f, 2.0f);
        drawTimelineControl("timeline-play-pause", "", TimelineControl.PLAY_PAUSE);
        ImGui.sameLine();
        drawTimelineControl("timeline-return-to-start", "回到开头", TimelineControl.RETURN_TO_START);
        ImGui.sameLine();
        if (contentWidth >= 540.0f) {
            drawTimelineControl("timeline-previous", "前移（←）", TimelineControl.PREVIOUS);
            ImGui.sameLine();
            drawTimelineControl("timeline-next", "后移（→）", TimelineControl.NEXT);
        } else {
            ImGui.newLine();
            ImGui.indent();
            drawTimelineControl("timeline-previous", "前移（←）", TimelineControl.PREVIOUS);
            ImGui.sameLine();
            drawTimelineControl("timeline-next", "后移（→）", TimelineControl.NEXT);
            ImGui.unindent();
        }
        ImGui.sameLine();
        pitchControl();
        ImGui.popStyleVar();
    }

    private void pitchControl(){
        ImGui.text("音高");
        ImGui.sameLine();
        ImGui.setNextItemWidth(78.0f);
        boolean submitted=ImGui.inputDouble("##effect-pitch-percent", pitchPercentField, 0.0, 0.0, "%.1f",
                imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
        if (submitted||ImGui.isItemDeactivatedAfterEdit()) {
            double requestedPercent = pitchPercentField.get();
            if (Double.isFinite(requestedPercent)) {
                double normalizedPercent = Math.max(1.0, Math.min(1000.0, requestedPercent));
                pitchPercentField.set(normalizedPercent);
                pitchAction.accept(normalizedPercent);
            } else {
                pitchPercentField.set(RhythmcMakerClient.getPlaybackPitchPercent());
            }
        }
        boolean pitchHovered = ImGui.isItemHovered();
        ImGui.sameLine();
        ImGui.text("%");
        if (pitchHovered) ImGui.setTooltip("范围：1%–1000%；100% 为原音高和原速度。全局生效，回车或失焦应用。");
    }

    private void drawTimelineControl(String id, String tooltip, TimelineControl control) {
        boolean playing = RhythmcMakerClient.isEffectEditorPlaybackRequested();
        int icon = switch (control) {
            case PLAY_PAUSE -> playing ? EditorTimelineControls.PAUSE : EditorTimelineControls.PLAY;
            case RETURN_TO_START -> EditorTimelineControls.STOP;
            case PREVIOUS -> EditorTimelineControls.PREVIOUS;
            case NEXT -> EditorTimelineControls.NEXT;
        };
        if (EditorTimelineControls.button(
                id,
                control == TimelineControl.PLAY_PAUSE ? playing ? "暂停" : "播放" : tooltip,
                icon)) {
            activateTimelineControl(control);
        }
    }

    private void activateTimelineControl(TimelineControl control) {
        switch (control) {
            case PLAY_PAUSE -> togglePlaybackAction.run();
            case RETURN_TO_START -> {
                if(!parents.isEmpty()){
                    var window=visibleWindow();
                    if(window.length()==0){showDeletionNotice("当前片段已被上级完全裁剪");return;}
                    timelineLastSeekBeat=Double.NaN;
                    seekExact(window.start(),timelineMaxBeat());
                    status="已回到片段显示起点";
                }else{
                    replayAction.run();
                    playhead[0]=0.0f;
                    timelineLastSeekBeat=0.0;
                    status="已回到开头";
                }
            }
            case PREVIOUS -> moveTimelinePlayhead(-1, false);
            case NEXT -> moveTimelinePlayhead(1, false);
        }
    }

    private static int vectorBit(String name){
        return switch(name){case "position"->1;case "rotation"->2;case "scale"->4;default->0;};
    }
    private EffectEditorLayout.Track category(String label){
        for(var t:layoutModel.tracks()){
            var def=registry.find(t.type);
            if(label.equals(second&&t.drawing()?CanvasPicture.NAME:def==null?t.type:def.displayName()))return t;
        }
        return null;
    }

    private static void disclosure(ImDrawList draw,float x,float y,boolean open){
        if(open)draw.addTriangleFilled(x-5,y-3,x+5,y-3,x,y+3,0xffded7cb);
        else draw.addTriangleFilled(x-3,y-5,x-3,y+5,x+3,y,0xffded7cb);
    }
    private static void rowButtons(ImDrawList draw,float right,float y,boolean locked,boolean hidden,boolean only){
        float x=right-46;
        int light=0xffe4ded0,active=0xffffb451;
        int col=locked?active:light;
        draw.addRectFilled(x-5,y-1,x+5,y+6,col,2);
        draw.addLine(x-3,y,x-3,y-5,col,1.6f);draw.addLine(x-3,y-5,x+3,y-5,col,1.6f);
        if(locked)draw.addLine(x+3,y-5,x+3,y,col,1.6f);
        x+=18;draw.addQuad(x-7,y,x,y-5,x+7,y,x,y+5,hidden?active:light,1.4f);
        draw.addCircleFilled(x,y,2,light,12);
        if(hidden)draw.addLine(x-6,y+6,x+6,y-6,active,2);
        x+=18;draw.addCircle(x,y,6,only?active:light,16,1.5f);
        draw.addTriangleFilled(x-2,y-3,x-2,y+3,x+3,y,only?active:light);
    }
    private void toggleRow(EffectEditorLayout.Track t,int slot){
        if(slot==0){
            rememberForUndo();t.locked=!t.locked;clearEffectSelection();modified();
        }else if(slot==1){
            if(!muted.remove(t.id))muted.add(t.id);solo.remove(t.id);stageRevision++;
        }else{
            if(!solo.remove(t.id))solo.add(t.id);muted.remove(t.id);stageRevision++;
        }
        cachedTimelineRows=null;
    }
    private boolean rowAction(TimelineRow row,float x,float left,float right){
        if(row.groupHeader()){
            var t=category(row.groupLabel());
            if(t==null)return false;
            rememberForUndo();
            boolean close=!t.categoryClosed;
            for(var other:layoutModel.tracks())if(t.type.equals(other.type)&&t.drawing()==other.drawing())other.categoryClosed=close;
        }else{
            var t=layoutModel.track(row.groupLabel());
            if(t==null)return false;
            if(row.eventIndex()==-3){
                rememberForUndo();t.foldedVectors^=vectorBit(row.label());
            }else if(row.eventIndex()==-2)return false;
            else if(x>=right-55){
                toggleRow(t,Math.clamp((int)((x-right+55)/18),0,2));return true;
            }else if(x<=left+36){
                rememberForUndo();t.expanded=!t.expanded;
            }else return false;
        }
        modified();cachedTimelineRows=null;return true;
    }

    private boolean groupLocked(int index){
        if(!second||index<0||index>=workingEffects.size())return false;
        if(locked(index))return true;
        String group=StudioEdit.group(workingEffects.get(index));
        if(group.isEmpty())return false;
        for(int i=0;i<workingEffects.size();i++)if(locked(i)&&group.equals(StudioEdit.group(workingEffects.get(i))))return true;
        return false;
    }
    private boolean rowProtected(String id){
        if(!second)return false;
        if(layoutModel.locked(id))return true;
        for(int i=0;i<workingEffects.size();i++)if(layoutModel.position(i).trackId.equals(id)&&groupLocked(i))return true;
        return false;
    }
    private boolean magnet=true, quantize=true, copyDrag, rippleRequest;
    private StudioEdit.Snap guide;
    private final Set<String> muted=new HashSet<>(),solo=new HashSet<>();
    private boolean soloStudio;
    private final imgui.type.ImString trackName=new imgui.type.ImString(128);

    private boolean locked(int index){
        return second&&index>=0&&index<workingEffects.size()&&layoutModel.locked(layoutModel.position(index).trackId);
    }
    private boolean protectedSelection(){
        if(!second)return false;
        if(groupLocked(selectedIndex)||selectedIndices.stream().anyMatch(this::locked))return true;
        Set<String> groups=new HashSet<>();
        for(int i:selectedIndices)groups.add(StudioEdit.group(workingEffects.get(i)));
        groups.remove("");
        if(!groups.isEmpty())for(int j=0;j<workingEffects.size();j++)
            if(locked(j)&&groups.contains(StudioEdit.group(workingEffects.get(j))))return true;
        return false;
    }
    private void trackTools(EffectEditorLayout.Track track){
        String id=track.id;
        if(ImGui.menuItem(track.locked?"解锁轨道":"锁定轨道"))toggleRow(track,0);
        if(ImGui.menuItem(muted.contains(id)?"恢复预览":"隐藏预览"))toggleRow(track,1);
        if(ImGui.menuItem(solo.contains(id)?"取消独奏":"独奏预览"))toggleRow(track,2);
        if(!solo.isEmpty()&&ImGui.menuItem(soloStudio?"独奏时保留 1.0":"独奏时同时屏蔽 1.0")){
            soloStudio=!soloStudio;stageRevision++;
        }
        if(ImGui.beginMenu("行高")){
            for(int h:new int[]{30,42,60}){
                if(ImGui.menuItem("本轨 "+h)){rememberForUndo();track.height=h;cachedTimelineRows=null;modified();}
                if(ImGui.menuItem("全部 "+h)){rememberForUndo();for(var t:layoutModel.tracks())t.height=h;cachedTimelineRows=null;modified();}
            }
            ImGui.endMenu();
        }
        if(!track.locked){
            ImGui.setNextItemWidth(135);
            ImGui.inputText("##track-alias",trackName);ImGui.sameLine();
            if(ImGui.smallButton("重命名")){
                rememberForUndo();track.alias=trackName.get().strip();cachedTimelineRows=null;modified();
            }
        }
        if(ImGui.menuItem(track.expanded?"折叠属性子轨道":"展开属性子轨道")){
            rememberForUndo();track.expanded=!track.expanded;cachedTimelineRows=null;modified();
        }
    }

    private float heightFor(String id,float fallback){
        var track=layoutModel.track(id);
        return track==null||track.height==0?fallback:Math.clamp(track.height,30,60);
    }
    private int fadeEdge;
    private double duplicateBeat;

    private boolean studioTool(boolean snap){
        float side=Math.max(23,ImGui.getFrameHeight()),x=ImGui.getCursorScreenPosX()+side*.5f,y=ImGui.getCursorScreenPosY()+side*.5f;
        boolean hit=ImGui.button(snap?"##snap":"##tools",side,side);
        var draw=ImGui.getWindowDrawList();
        int color=snap&&magnet?0xffffcf75:0xffe8e4df;
        if(snap){
            draw.addLine(x-5,y-6,x-5,y+1,color,3);
            draw.addLine(x+5,y-6,x+5,y+1,color,3);
            draw.addLine(x-5,y+1,x-3,y+5,color,3);
            draw.addLine(x+5,y+1,x+3,y+5,color,3);
            draw.addLine(x-3,y+5,x+3,y+5,color,3);
        }else{
            for(int i:new int[]{-1,1}){
                draw.addCircle(x-5,y+i*4,2.5f,color,12,1.5f);
                draw.addLine(x-3,y+i*3,x+7,y-i*5,color,1.5f);
            }
        }
        if(ImGui.isItemHovered())ImGui.setTooltip(snap?(magnet?"磁吸已开启":"磁吸已关闭")+" · Shift + M 切换 / Alt 自由裁边":"剪辑与更多 · 时间轴导航与吸附");
        return hit;
    }

    private void seekAdjacentStart(boolean next){
        double best=next?Double.POSITIVE_INFINITY:Double.NEGATIVE_INFINITY;
        for(var event:workingEffects){
            double at=StudioEdit.start(event);
            if(next?at>playhead[0]+1e-5 && at<best:at<playhead[0]-1e-5 && at>best)best=at;
        }
        if(Double.isFinite(best))seekExact(best,timelineMaxBeat());
    }

    private void studioToolbar(String position){
        float width=ImGui.getContentRegionAvailX();
        float button=Math.max(26,ImGui.getFrameHeight())+ImGui.getStyle().getItemSpacingX();
        boolean steps=width>=6*button+10;
        boolean time=width>=(steps?6:4)*button+toolbarTextWidth(position)+18;
        boolean pitch=width>6*button+toolbarTextWidth(position+"音高%")+140;
        if(width>6*button+toolbarTextWidth("特效时间轴"+position+"音高%")+168){
            ImGui.textColored(0xFF66CCFF,"特效时间轴");ImGui.sameLine();
        }
        drawTimelineControl("timeline-play-pause","",TimelineControl.PLAY_PAUSE);
        ImGui.sameLine();drawTimelineControl("timeline-return-to-start","回到开头",TimelineControl.RETURN_TO_START);
        if(steps){
            ImGui.sameLine();drawTimelineControl("timeline-previous","前移（←）",TimelineControl.PREVIOUS);
            ImGui.sameLine();drawTimelineControl("timeline-next","后移（→）",TimelineControl.NEXT);
        }
        ImGui.sameLine();if(studioTool(true))magnet=!magnet;
        ImGui.sameLine();if(studioTool(false))ImGui.openPopup("剪辑工具");
        if(time){ImGui.sameLine();ImGui.textUnformatted(position);}
        if(pitch){ImGui.sameLine();pitchControl();}
        if(ImGui.beginPopup("剪辑工具")){
            if(dismissEditPopup)ImGui.closeCurrentPopup();
            if(!time)ImGui.textUnformatted(position);
            if(!steps){
                if(ImGui.menuItem("前移（←）"))activateTimelineControl(TimelineControl.PREVIOUS);
                if(ImGui.menuItem("后移（→）"))activateTimelineControl(TimelineControl.NEXT);
            }
            if(!pitch)pitchControl();
            if(ImGui.menuItem(quantize?"关闭分拍吸附":"开启分拍吸附"))quantize=!quantize;
            ImGui.separator();
            if(ImGui.menuItem("居中显示播放头")){
                double span=timelineZoomMax-timelineZoomMin;
                timelineZoomMin=Math.clamp(playhead[0]/Math.max(1e-6,timelineMaxBeat())-.5*span,0,Math.max(0,1-span));
                timelineZoomMax=timelineZoomMin+span;
            }
            if(ImGui.menuItem("显示完整时间轴")){timelineZoomMin=0;timelineZoomMax=1;}
            if(ImGui.menuItem("上一个事件起点"))seekAdjacentStart(false);
            if(ImGui.menuItem("下一个事件起点"))seekAdjacentStart(true);
            ImGui.endPopup();
        }
        durationDialog();
        studioLibrary.saveDialog(savePresetRequest,dismissEditPopup,chart,workingEffects,layoutModel,selectedIndices);
        savePresetRequest=false;
        if(rippleRequest){rippleRequest=false;ImGui.openPopup("波纹删除");}
        if(ImGui.beginPopupModal("波纹删除",ImGuiWindowFlags.AlwaysAutoResize)){
            if(dismissEditPopup)ImGui.closeCurrentPopup();
            var d=selectedEvent();
            if(selectedIndices.size()!=1||d==null||EffectClips.span(d)<=0)ImGui.textDisabled("请选择一个长条");
            else{
                double last=StudioEdit.end(d);int count=0;
                for(int j=0;j<workingEffects.size();j++)if(layoutModel.position(j).trackId.equals(layoutModel.position(selectedIndex).trackId)
                        &&eventBeat(workingEffects.get(j))>=StudioEdit.end(d)){
                    last=Math.max(last,StudioEdit.end(workingEffects.get(j)));count++;
                }
                ImGui.text(String.format(Locale.ROOT,"仅本行：%.4f – %.4f Beat，%d 个后续事件前移 %.4f Beat",StudioEdit.end(d),last,count,EffectClips.span(d)));
                if(ImGui.button("确认前移")){ripple();ImGui.closeCurrentPopup();}
                ImGui.sameLine();
            }
            if(ImGui.button("取消"))ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }
    }

    private void ripple(){
        if(protectedSelection())return;
        var d=selectedEvent();
        String row=layoutModel.position(selectedIndex).trackId;
        List<Integer> later=new ArrayList<>();
        for(int i=0;i<workingEffects.size();i++){
            if(i==selectedIndex||!row.equals(layoutModel.position(i).trackId))continue;
            var other=workingEffects.get(i);
            if(StudioEdit.intersects(eventBeat(d),StudioEdit.end(d),other)||eventBeat(other)>eventBeat(d)&&other.has("editGroup")){
                showDeletionNotice("该范围有重叠或组合，请先解除");return;
            }
            if(eventBeat(other)>=StudioEdit.end(d))later.add(i);
        }
        try{
            for(int i:later){
                var test=workingEffects.get(i).deepCopy();
                test.addProperty("beat",eventBeat(test)-EffectClips.span(d));
                EffectClips.compile(chart,test);
            }
        }catch(RuntimeException invalid){showDeletionNotice("前移无效："+invalid.getMessage());return;}
        rememberForUndo();
        for(int i:later){
            var other=workingEffects.get(i);
            double at=eventBeat(other)-EffectClips.span(d);
            other.addProperty("beat",at);
            layoutModel.previewMove(i,eventType(other),at,row,layoutModel.position(i).denominator);
        }
        removeStudioIndex(selectedIndex);
        clearEffectSelection();modified();cachedTimelineRows=null;
    }

    private void removeStudioIndex(int i){
        workingEffects.remove(i);layoutModel.removeEvent(i);removeKeyframePositions(i);
    }

    private final ImDouble targetBeats=new ImDouble();
    private boolean durationRequest,savePresetRequest;
    private boolean editPopupOpen,dismissEditPopup,durationOpen,submitDuration;
    private String durationError="";
    private static final String DURATION="等比调整时长";

    private void durationDialog(){
        if(durationRequest){
            durationRequest=false;
            targetBeats.set(StudioEdit.range(workingEffects,selectedIndices).length());
            durationError="";
            ImGui.openPopup(DURATION);
        }
        if(!ImGui.beginPopupModal(DURATION,ImGuiWindowFlags.AlwaysAutoResize))return;
        if(dismissEditPopup){ImGui.closeCurrentPopup();ImGui.endPopup();return;}
        double original=StudioEdit.range(workingEffects,selectedIndices).length();
        ImGui.text(String.format(Locale.ROOT,"%d 个事件   ·   原时长 %.4f 拍",selectedIndices.size(),original));
        ImGui.textDisabled("固定选区起点，同步缩放间隔、关键帧、动画和淡化。");
        if(ImGui.isWindowAppearing())ImGui.setKeyboardFocusHere();
        ImGui.setNextItemWidth(166);
        ImGui.inputDouble("目标拍长",targetBeats,0,0,"%.4f",imgui.flag.ImGuiInputTextFlags.AutoSelectAll);
        if(ImGui.isItemEdited())durationError="";
        for(int percent:new int[]{50,75,100,150,200}){
            if(percent!=50)ImGui.sameLine();
            if(ImGui.button(percent+"%")){
                targetBeats.set(original*percent/100);
                durationError="";
            }
        }
        if(!durationError.isEmpty())ImGui.textWrapped(durationError);
        ImGui.separator();
        if(ImGui.button("应用")||submitDuration){
            try{
                if(protectedSelection())throw new IllegalArgumentException("选区包含锁定轨道");
                if(Math.abs(targetBeats.get()-original)>1e-8||!Double.isFinite(targetBeats.get())){
                    var plan=StudioEdit.scaleSelection(chart,workingEffects,layoutModel,selectedIndices,targetBeats.get());
                    rememberForUndo();
                    plan.forEach((i,d)->{
                        var pos=layoutModel.position(i);
                        layoutModel.previewMove(i,eventType(d),eventBeat(d),pos.trackId,pos.denominator);
                        workingEffects.set(i,d);
                    });
                    clipInspector.blur();cachedTimelineRows=null;modified();bufferIndex=-1;syncBuffers();
                }
                ImGui.closeCurrentPopup();
            }catch(IllegalArgumentException invalid){durationError=invalid.getMessage();}
        }
        ImGui.sameLine();
        if(ImGui.button("取消"))ImGui.closeCurrentPopup();
        ImGui.endPopup();
    }

    private void group(boolean clear){
        if(protectedSelection())return;
        if(clear){
            if(!hasGroup()){showDeletionNotice("所选事件未组合");return;}
            includeGroups();
        }else if(selectedIndices.size()<2){showDeletionNotice("请选择要组合的多个事件");return;}
        rememberForUndo();
        String id=java.util.UUID.randomUUID().toString();
        for(int i:selectedIndices){
            if(clear)workingEffects.get(i).remove("editGroup");
            else workingEffects.get(i).addProperty("editGroup",id);
        }
        modified();
    }

    private boolean hasGroup(){
        return selectedIndices.stream().anyMatch(i->workingEffects.get(i).has("editGroup"));
    }

    private void includeGroups(){
        if(!second||selectedIndices.isEmpty())return;
        Set<String> groups=new HashSet<>();
        for(int i:selectedIndices)groups.add(StudioEdit.group(workingEffects.get(i)));
        groups.remove("");
        if(!groups.isEmpty())for(int j=0;j<workingEffects.size();j++)
            if(groups.contains(StudioEdit.group(workingEffects.get(j))))selectedIndices.add(j);
    }

    private void duplicate(double target){
        if(protectedSelection()){showDeletionNotice("选区包含锁定轨道，未复制");return;}
        if(selectedIndices.isEmpty())return;
        var temp=new EffectClipboard(true);
        temp.copy(chart,workingEffects,layoutModel,selectedIndices,keyframePositions);
        if(!Double.isFinite(target))target=selectedIndices.stream().map(workingEffects::get)
                .mapToDouble(d->eventBeat(d)+Math.max(EffectClips.span(d),1d/chart.divisionsPerBeat)).max().orElseThrow();
        pasteEvents(temp,Math.max(0,target),null);
    }

    private void split(boolean all){
        if(protectedSelection())return;
        if(selectedIndices.isEmpty())return;
        var cuts=new java.util.LinkedHashMap<Integer,StudioEdit.Cut>();
        var used=new ArrayList<>(workingEffects);
        try{
            for(int i:all?selectedIndices:List.of(selectedIndex)){
                var d=workingEffects.get(i);
                if(all&&(!EffectClipFrames.canAuthorKeys(eventType(d))||playhead[0]<=eventBeat(d)||playhead[0]>=StudioEdit.end(d)))continue;
                var cut=StudioEdit.split(chart,d,playhead[0],used,eventType(d).equals("TIME")?incomingTime(d):0);
                cuts.put(i,cut);used.add(cut.right());
            }
            if(cuts.isEmpty())throw new IllegalArgumentException("播放头未落在所选片段内");
        }catch(RuntimeException invalid){showDeletionNotice(invalid.getMessage());return;}
        rememberForUndo();
        for(var entry:cuts.entrySet()){
            int i=entry.getKey();var cut=entry.getValue();
            workingEffects.set(i,cut.left());workingEffects.add(cut.right());
            layoutModel.addEvent(eventType(cut.right()),playhead[0],chart.divisionsPerBeat,layoutModel.position(i).trackId);
        }
        select(workingEffects.size()-1);modified();cachedTimelineRows=null;
    }

    private void join(){
        if(protectedSelection())return;
        var d=selectedEvent();
        if(d==null||!d.has("cutId")){showDeletionNotice("请选择原切分片段");return;}
        for(int j=0;j<workingEffects.size();j++){
            if(j==selectedIndex||!d.get("cutId").equals(workingEffects.get(j).get("cutId")))continue;
            int left=d.has("cutSource")?selectedIndex:j,right=left==j?selectedIndex:j;
            if(!layoutModel.position(left).trackId.equals(layoutModel.position(right).trackId))break;
            try{
                var source=StudioEdit.join(workingEffects.get(left),workingEffects.get(right));
                rememberForUndo();workingEffects.set(left,source);removeStudioIndex(right);
                select(left-(right<left?1:0));modified();cachedTimelineRows=null;
            }catch(IllegalArgumentException e){showDeletionNotice(e.getMessage());}
            return;
        }
        showDeletionNotice("找不到同轨切分对");
    }

    private String propertyAt(TimelineRow row){
        if(!second||row.eventIndex()!=-2||row.markers().isEmpty())return null;
        var m=row.markers().getFirst();
        return workingEffects.get(m.eventIndex()).getAsJsonArray("frames").get(m.keyframeIndex()).getAsJsonObject().get("channel").getAsString();
    }

    private String contextProperty;
    private void addChildren(List<TimelineRow> rows,String id,List<TimelineMarker> parents){
        var children=new java.util.LinkedHashMap<String,List<TimelineMarker>>();
        for(var parent:parents){
            int index=parent.eventIndex();
            var frames=workingEffects.get(index).getAsJsonArray("frames");
            if(frames==null)continue;
            for(int i=0;i<frames.size();i++){
                var k=frames.get(i).getAsJsonObject();
                String channel=k.get("channel").getAsString();
                children.computeIfAbsent(channel,ignored->new ArrayList<>()).add(
                    new TimelineMarker(index,1,i,parent.beat()+EffectClips.number(k,"at",0),TimelineMarkerKind.KEYFRAME));
            }
        }
        var track=layoutModel.track(id);
        var sorted=new ArrayList<>(children.keySet());
        sorted.sort(Comparator.naturalOrder());
        String previous="";
        for(String ch:sorted){
            var keys=children.get(ch);
            keys.sort(Comparator.comparingDouble(TimelineMarker::beat));
            if(EffectClipFrames.axis(ch)>=0){
                String base=EffectClipFrames.base(ch);
                if(!previous.equals(base))rows.add(new TimelineRow(id,base,-3,List.of(),false));
                previous=base;
                if((track.foldedVectors&vectorBit(base))!=0)continue;
            }
            String name=EffectClipFrames.axis(ch)<0?"    · "+EffectClipFrames.label(ch):"        "+ch.charAt(ch.length()-1);
            rows.add(new TimelineRow(id,name,-2,keys,false));
        }
    }

    private void resizeClip(double cursor,int grid){
        int i=timelineDraggedEvent;
        boolean scale=isShiftPressed();
        if(previousResize==cursor&&previousScale==scale)return;
        previousResize=cursor;previousScale=scale;
        var original=timelineDragSnapshot.effects().get(i);
        double start=eventBeat(original),end=StudioEdit.end(original);
        if(fadeEdge!=0){
            var d=workingEffects.get(i);
            var p=d.getAsJsonObject("properties");
            cursor=Math.clamp(cursor,start,end);
            long duration=EffectClips.millis(chart,start,end-start);
            long a=cursor<=start?0:EffectClips.millis(chart,start,cursor-start);
            p.addProperty(fadeEdge<0?"fadeIn":"fadeOut",Math.max(0,Math.min(fadeEdge<0?a:duration-a,
                    duration-(long)EffectClips.number(p,fadeEdge<0?"fadeOut":"fadeIn",0))));
            modified();return;
        }
        var row=layoutModel.position(i).trackId;
        double lo=0,hi=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart);
        for(int j=0;j<workingEffects.size();j++)if(i!=j&&layoutModel.position(j).trackId.equals(row)){
            var other=workingEffects.get(j);
            if(StudioEdit.end(other)<=start)lo=Math.max(lo,StudioEdit.end(other));
            if(eventBeat(other)>=end)hi=Math.min(hi,eventBeat(other));
        }
        double from=resizeEdge<0?Math.max(lo,Math.min(end-1d/grid,cursor)):start;
        double until=resizeEdge>0?Math.min(hi,Math.max(start+1d/grid,cursor)):end;
        if(until-from<1e-8)return;
        try{
            var d=StudioEdit.resizeEvent(chart,original,from,until,scale,eventType(original).equals("TIME")?incomingTime(original):0);
            workingEffects.set(i,d);layoutModel.previewMove(i,eventType(d),from,row,grid);
            beatField.set(from);modified();cachedTimelineRows=null;
        }catch(RuntimeException invalid){showDeletionNotice(invalid.getMessage());}
    }

    private double autoScroll(float x,float y,float left,float width,float top,float bottom){
        double span=timelineZoomMax-timelineZoomMin;
        double dx=Math.clamp(x-left-width+30,0,30)-Math.clamp(left+30-x,0,30);
        double old=timelineZoomMin;
        timelineZoomMin=Math.clamp(old+dx*span*ImGui.getIO().getDeltaTime()*.025,0,Math.max(0,1-span));
        timelineZoomMax=timelineZoomMin+span;
        if(ImGui.getFrameCount()%6==0){
            if(y<top+16)timelineRowOffset=Math.max(0,timelineRowOffset-1);
            if(y>bottom-16)timelineRowOffset=Math.min(maxTimelineRowOffset(),timelineRowOffset+1);
        }
        return (timelineZoomMin-old)*timelineDragMaximumBeat;
    }

    private boolean compoundShortcut(KeyInput input){
        boolean control=(input.modifiers()&GLFW.GLFW_MOD_CONTROL)!=0;
        boolean shift=(input.modifiers()&GLFW.GLFW_MOD_SHIFT)!=0;
        boolean alt=(input.modifiers()&GLFW.GLFW_MOD_ALT)!=0;
        boolean superKey=(input.modifiers()&GLFW.GLFW_MOD_SUPER)!=0;
        if(alt&&input.key()==GLFW.GLFW_KEY_G){
            if(!control&&!shift&&!superKey&&!compoundHeld&&!clipInspector.focused(selectedEvent()))changeCompound(true,false);
            compoundHeld=true;
            return true;
        }
        if(alt&&input.key()==GLFW.GLFW_KEY_LEFT){
            if(!control&&!shift&&!superKey&&!backHeld&&!parents.isEmpty())leaveCompound(parents.size()-1,false);
            backHeld=true;
            return true;
        }
        if(input.key()==GLFW.GLFW_KEY_F2&&!control&&!shift&&!alt&&!superKey){
            if(selectedIndices.size()==1&&TextCompound.is(selectedEvent())&&!protectedSelection())
                compoundPanel.requestRename(selectedEvent());
            return true;
        }
        return false;
    }

    public boolean handlePlaybackKey(KeyInput input) {
        if (inputLocked || spatial.active()) return true;
        if (!ImGuiRuntime.isInitialized()) return false;
        ImGuiIO io = ImGui.getIO();
        boolean control = (input.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
        if(durationOpen&&(input.key()==GLFW.GLFW_KEY_ENTER||input.key()==GLFW.GLFW_KEY_KP_ENTER)){
            submitDuration=true;return true;
        }
        if (io.getWantTextInput() || ImGui.isMouseDown(0) || blocksStageShortcut()
                || timelineDragSnapshot!=null || studioLibrary.dragging()) return false;
        if(cn.qingtianxiaoyu.rhythmcmaker.client.QuickTools.saveKey(input)){
            if(!timelineGestureActive())saveAction.run();
            return true;
        }
        if(input.key()==GLFW.GLFW_KEY_M){
            int mods=input.modifiers()&(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_ALT|GLFW.GLFW_MOD_SHIFT|GLFW.GLFW_MOD_SUPER);
            if(second&&mods==GLFW.GLFW_MOD_SHIFT){magnet=!magnet;return true;}
            if(mods==0&&chart!=null){
                double at=RhythmcMakerClient.isEffectEditorPlaybackRequested()
                        ?RhythmcMakerClient.effectEditorCurrentBeat():playhead[0]+offset();
                cn.qingtianxiaoyu.rhythmcmaker.client.Workstation.mark(chart,at);
                return true;
            }
        }
        if (input.key() == GLFW.GLFW_KEY_R && (input.modifiers() & (GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) == 0) {
            if (!createHeld) createRequested = true;
            createHeld = true;
            return true;
        }
        if(second){
            if(compoundShortcut(input))return true;
            boolean shift=(input.modifiers()&GLFW.GLFW_MOD_SHIFT)!=0;
            if(control&&input.key()==GLFW.GLFW_KEY_B){split(shift);return true;}
            if(control&&input.key()==GLFW.GLFW_KEY_D){duplicate(Double.NaN);return true;}
            if(control&&input.key()==GLFW.GLFW_KEY_X&&isTimelineKeyboardTarget()){
                cutSelection();return true;
            }
            if(control&&input.key()==GLFW.GLFW_KEY_G){group(shift);return true;}

            if(shift&&input.key()==GLFW.GLFW_KEY_DELETE){rippleRequest=true;return true;}
        }
        if (control && input.key() == GLFW.GLFW_KEY_C) { copySelectedEffects(); return true; }
        if (control && input.key() == GLFW.GLFW_KEY_V) {
            double target = RhythmcMakerClient.isEffectEditorPlaybackRequested()
                    ? (RhythmcMakerClient.effectEditorCurrentBeat()-offset()) : playhead[0];
            if (second && clipboard.hasFrame() && (clipInspector.focused(selectedEvent())
                    || clipboard.prefersFrame(selectedEvent(), target)))
                pasteFrame(selectedIndex,target);
            else pasteEvents(target,null);
            return true;
        }
        if (control && input.key() == GLFW.GLFW_KEY_Z) {
            if ((input.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0) redo();
            else undo();
            return true;
        }
        if (control && input.key() == GLFW.GLFW_KEY_Y) {
            redo();
            return true;
        }
        if (control && input.key() == GLFW.GLFW_KEY_A && isTimelineKeyboardTarget()) {
            selectAllEffects();
            return true;
        }
        if (isTimelineKeyboardTarget()
                && (input.key() == GLFW.GLFW_KEY_BACKSPACE || input.key() == GLFW.GLFW_KEY_DELETE)
                && (!selectedIndices.isEmpty() || clipInspector.focused(selectedEvent()))) {
            if(protectedSelection()){showDeletionNotice("选区包含锁定轨道，未删除");return true;}
            if (second && clipInspector.removeFrame(selectedEvent(), this::rememberForUndo)) {
                modified();
                cachedTimelineRows = null;
                select(selectedIndex);
                return true;
            }
            deleteSelectedEffects();
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_SPACE) {
            if (!spaceKeyDown) {
                spaceKeyDown = true;
                togglePlaybackAction.run();
            }
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_LEFT || input.key() == GLFW.GLFW_KEY_RIGHT) {
            boolean fast = (input.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
            moveTimelinePlayhead(input.key() == GLFW.GLFW_KEY_LEFT ? -1 : 1, fast);
            return true;
        }
        return false;
    }

    public void handlePlaybackKeyRelease(KeyInput input) {
        if(drawingPicture())picture.release(input.key());
        if(input.key()==GLFW.GLFW_KEY_G)compoundHeld=false;
        if(input.key()==GLFW.GLFW_KEY_LEFT)backHeld=false;
        if(input.isEscape())escapeHeld=false;
        if (input.key() == GLFW.GLFW_KEY_R) createHeld = false;
        if (input.key() == GLFW.GLFW_KEY_SPACE) spaceKeyDown = false;
    }

    private void moveTimelinePlayhead(int direction, boolean fast) {
        double currentBeat = RhythmcMakerClient.isEffectEditorPlaybackRequested()
                ? (RhythmcMakerClient.effectEditorCurrentBeat()-offset()) : playhead[0];
        double normalStep = 1.0 / Math.max(1, chart == null ? 1 : chart.divisionsPerBeat);
        double beatStep = 1.0;
        seekTimelineBeat(currentBeat + direction * (fast ? beatStep : normalStep), timelineMaxBeat());
    }

    private void moveTimelinePlayhead(int direction, double beatStep) {
        double currentBeat = RhythmcMakerClient.isEffectEditorPlaybackRequested()
                ? (RhythmcMakerClient.effectEditorCurrentBeat()-offset()) : playhead[0];
        seekTimelineBeat(currentBeat + direction * beatStep, timelineMaxBeat());
    }

    /** Returns the current ImGui preview window rectangle used for mouse camera controls. */
    private void drawTimelineCanvas(float left, float top, float width, float height, double maxBeat) {
        float rulerHeight = 34.0f;
        float footerHeight = 20.0f;
        float availableRowsHeight = Math.max(24.0f, height - rulerHeight - footerHeight);
        timelineAvailableRowsHeight = availableRowsHeight;
        int visibleRowCapacity = Math.max(1, (int) Math.floor(availableRowsHeight / 24.0f));
        List<TimelineRow> allRows = buildTimelineRows();
        int rowStart = Math.min(Math.max(0, timelineRowOffset), maxTimelineRowOffset());
        timelineRowOffset = rowStart;
        int rowEnd = rowStart;
        float rowsHeight = 0.0f;
        while (rowEnd < allRows.size()) {
            float nextHeight = timelineRowHeight(allRows.get(rowEnd));
            if (rowEnd > rowStart && rowsHeight + nextHeight > availableRowsHeight) break;
            rowsHeight += nextHeight;
            rowEnd++;
        }
        List<TimelineRow> rows = allRows.subList(rowStart, rowEnd);
        if (rows.isEmpty()) rows = List.of(new TimelineRow("事件", "暂无事件", -1, List.of(), false));
        float trackWidth = Math.min(240.0f, Math.max(96.0f, width * 0.26f));
        float inset = second ? TimelineDot.HIT : 0;
        float timelineLeft = left + trackWidth;
        float timelineRight = left + width;
        float rowsTop = top + rulerHeight;
        float rowsBottom = Math.max(rowsTop + 24.0f, top + height - footerHeight);
        timelineFocused=ImGui.isWindowFocused();
        if(ImGuiRuntime.isInitialized()){
            var mc=MinecraftClient.getInstance();
            if(mc!=null&&mc.getWindow()!=null){
                long h=mc.getWindow().getHandle();
                if(!mc.isWindowFocused()||GLFW.glfwGetKey(h,GLFW.GLFW_KEY_R)==0)createHeld=false;
                if(!mc.isWindowFocused())compoundHeld=backHeld=escapeHeld=false;
                if(!mc.isWindowFocused()||GLFW.glfwGetKey(h,GLFW.GLFW_KEY_SPACE)==0)spaceKeyDown=false;
            }
        }
        timelineBoundsLeft = left;
        timelineBoundsTop = top;
        timelineBoundsRight = timelineRight;
        timelineBoundsBottom = top + height;
        timelineVisibleRowCapacity = visibleRowCapacity;
        float timelineWidth = Math.max(1.0f, timelineRight - timelineLeft);
        double zoomSpan = Math.max(minimumZoomSpan(), Math.min(1.0, timelineZoomMax - timelineZoomMin));
        timelineZoomMin = clamp01(timelineZoomMin);
        timelineZoomMax = Math.min(1.0, timelineZoomMin + zoomSpan);
        timelineZoomMin = Math.max(0.0, timelineZoomMax - zoomSpan);
        double minBeat = timelineZoomMin * maxBeat;
        double visibleBeatSpan = Math.max(1.0e-6, (timelineZoomMax - timelineZoomMin) * maxBeat);
        double maxVisibleBeat = minBeat + visibleBeatSpan;
        ImDrawList drawList = ImGui.getWindowDrawList();
        boolean allowTooltip = !timelinePopupOpen() && !ImGui.isMouseClicked(1);
        drawList.pushClipRect(left, top, timelineRight + inset, top + height, true);
        EditorTimelineControls.canvas(drawList, left, top, timelineLeft, rowsTop, timelineRight, rowsBottom);
        double songEnd=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart);
        if(songEnd<maxVisibleBeat) drawList.addRectFilled(Math.max(timelineLeft,timelineBeatToX(songEnd,minBeat,maxVisibleBeat,timelineLeft,timelineWidth)),top,timelineRight,rowsBottom,0x85070707);

        double gridStep = 1.0 / chart.divisionsPerBeat;
        double majorStep = Math.max(gridStep, Math.ceil(EditorTimelineControls.majorStep(visibleBeatSpan, timelineWidth) / gridStep) * gridStep);
        double minorStep = Math.max(gridStep, Math.ceil(majorStep / 4.0 / gridStep) * gridStep);
        double firstMinor = Math.ceil(minBeat / minorStep) * minorStep;
        drawList.pushClipRect(timelineLeft, top, timelineRight, rowsBottom, true);
        for (double beat = firstMinor; beat <= maxVisibleBeat; beat += minorStep) {
            float markerX = timelineBeatToX(beat, minBeat, maxVisibleBeat, timelineLeft, timelineWidth);
            drawList.addLine(markerX, rowsTop, markerX, rowsBottom, EditorTimelineControls.GRID);
        }
        float labelWidth = (float) (majorStep * timelineWidth / visibleBeatSpan);
        for (double beat = Math.ceil(minBeat / majorStep) * majorStep; beat <= maxVisibleBeat; beat += majorStep) {
            float markerX = timelineBeatToX(beat, minBeat, maxVisibleBeat, timelineLeft, timelineWidth);
            drawList.addLine(markerX, top, markerX, rowsBottom, EditorTimelineControls.RULE);
            if (labelWidth < 10) continue;
            drawList.pushClipRect(markerX + 2, top, markerX + labelWidth - 2, rowsTop, true);
            drawList.addText(markerX + 4, top + 7, 0xFFF5E5D5, formatBeatPosition(beat));
            drawList.popClipRect();
        }
        drawList.popClipRect();

        List<TimelineHit> hits = new ArrayList<>();
        float rowY = rowsTop;
        for (TimelineRow row : rows) {
            if (row.groupHeader()) {
                EditorTimelineControls.group(drawList, left, rowY, timelineLeft, timelineRight, 21,
                        displayText(row.groupLabel()), EditorTimelineControls.ACCENT);
                if(second){
                    var first=category(row.groupLabel());
                    if(first!=null)disclosure(drawList,timelineLeft-16,rowY+11,!first.categoryClosed);
                }
                rowY += 21.0f;
                continue;
            }
            float rowBottom = rowY + timelineRowHeight(row);
            drawList.addLine(left, rowBottom, timelineRight, rowBottom, EditorTimelineControls.RULE, 1.0f);
            int labelColour = row.eventIndex() == selectedIndex ? 0xFFFFFFFF : 0xFFB5BFCC;
            if (second) {
                var track=layoutModel.track(row.groupLabel());
                float middle=(rowY+rowBottom)/2;
                boolean parent=track!=null&&row.eventIndex()>=-1;
                boolean hot=parent&&ImGui.isMouseHoveringRect(left+15,rowY,timelineLeft-inset,rowBottom,true);
                float right=timelineLeft-inset;
                if(parent)disclosure(drawList,left+24,middle,track.expanded);
                if(row.eventIndex()==-3&&track!=null)disclosure(drawList,left+37,middle,(track.foldedVectors&vectorBit(row.label()))==0);
                if(hot){
                    rowButtons(drawList,right,middle,track.locked,muted.contains(track.id),solo.contains(track.id));
                    float dx=right-ImGui.getMousePosX();
                    if(allowTooltip&&dx<=55)ImGui.setTooltip(dx>37?"锁定 / 解锁":dx>19?"隐藏 / 恢复预览":"独奏 / 取消独奏");
                }
                drawList.pushClipRect(left,rowY,Math.max(left+1,right-(hot?57:4)),rowBottom,true);
                drawList.addText(left+(row.eventIndex()==-3?49:34),middle-ImGui.getTextLineHeight()*.5f,labelColour,
                        displayText(row.eventIndex()==-3?EffectClipFrames.label(row.label()):row.label()));
                drawList.popClipRect();
            } else
                drawList.addText(left + 20.0f, rowY + 5.0f, labelColour, displayText(row.label()));
            float markerY = (rowY + rowBottom) * 0.5f;
            List<TimelineMarker> rowMarkers = row.markers();
            EffectIntervalIndex spans = row.spans();
            for (int markerIndex =
                            spans == null
                                    ? firstMarkerAtOrAfter(rowMarkers, minBeat)
                                    : spans.nextCandidate(0, minBeat);
                    markerIndex < rowMarkers.size();
                    markerIndex =
                            spans == null
                                    ? markerIndex + 1
                                    : spans.nextCandidate(markerIndex + 1, minBeat)) {
                TimelineMarker marker = rowMarkers.get(markerIndex);
                if (marker.beat() > maxVisibleBeat) break;
                if (marker.kind() == TimelineMarkerKind.EVENT && timelineDraggedEventIndices.contains(marker.eventIndex())) continue;
                float markerX = timelineBeatToX(marker.beat(), minBeat, maxVisibleBeat, timelineLeft, timelineWidth);
                JsonObject d = workingEffects.get(marker.eventIndex());
                double len = second && marker.kind()==TimelineMarkerKind.EVENT ? EffectClips.span(d) : 0;
                if (marker.beat()+len < minBeat) continue;
                if (len>0) {
                    float endX=timelineBeatToX(marker.beat()+len,minBeat,maxVisibleBeat,timelineLeft,timelineWidth);
                    drawClip(drawList,d,(rowBottom-rowY)*.5f-4,markerX,endX,markerY,marker.beat(),minBeat,maxVisibleBeat,timelineLeft,timelineWidth,selectedIndices.contains(marker.eventIndex()));
                    hits.add(new TimelineHit(marker.beat()<minBeat?timelineLeft-24:markerX, markerY, marker,
                            marker.beat()+len>maxVisibleBeat?timelineRight+24:endX));
                    drawClipKeys(
                            drawList,
                            hits,
                            marker,
                            d,
                            markerY,
                            minBeat,
                            maxVisibleBeat,
                            timelineLeft,
                            timelineWidth);
                } else {
                    if (!second || marker.kind() != TimelineMarkerKind.EVENT || !selectedIndices.contains(marker.eventIndex()))
                        drawTimelineMarker(drawList, marker, markerX, markerY);
                    hits.add(new TimelineHit(markerX, markerY, marker));
                    if (second && marker.kind() == TimelineMarkerKind.EVENT) {
                        float next =
                                markerIndex + 1 < rowMarkers.size()
                                        ? timelineBeatToX(
                                                rowMarkers.get(markerIndex + 1).beat(),
                                                minBeat,
                                                maxVisibleBeat,
                                                timelineLeft,
                                                timelineWidth)
                                        : timelineRight;
                        float available=Math.min(next,timelineRight+inset);
                        float shift=0;String t=eventType(d);
                        if(available-markerX>48){
                            int color=StudioEdit.swatch(d);
                            if(color!=0){
                                drawList.addRectFilled(markerX+15,markerY-6,markerX+27,markerY+6,color,3);
                                drawList.addRect(markerX+15,markerY-6,markerX+27,markerY+6,0xffe0dfda,3);
                                shift=16;
                            }
                            if(t.equals("FIREWORK")){
                                EffectLibraryTile.symbol(drawList,t,markerX+14+shift,markerY-9,18,ClipStyle.accent(t));
                                shift+=20;
                            }
                        }
                        TimelineDot.label(drawList,markerX+shift,markerY,available,clipLabel(d));
                    }
                }
                boolean dot = second && marker.kind() == TimelineMarkerKind.EVENT && len == 0;
                if (allowTooltip && !dot && Math.abs(ImGui.getMousePosX() - markerX) < 9 && Math.abs(ImGui.getMousePosY() - markerY) < 9) {
                    int denominator = marker.kind() == TimelineMarkerKind.EVENT
                            ? layoutModel.position(marker.eventIndex()).denominator : second ? chart.divisionsPerBeat : keyframePosition(marker).denominator;
                    ImGui.setTooltip(parents.isEmpty()?new EffectEditorLayout.Position("",marker.beat(),denominator).label():formatBeatPosition(marker.beat()));
                }
            }
            for (DragOrigin origin : timelineDragOrigins) {
                EffectEditorLayout.Position position = layoutModel.position(origin.eventIndex());
                if (row.eventIndex()<=-2 || !row.groupLabel().equals(position.trackId) || position.beat + EffectClips.span(workingEffects.get(origin.eventIndex())) < minBeat || position.beat > maxVisibleBeat) continue;
                TimelineMarker marker = new TimelineMarker(origin.eventIndex(), -1, -1, position.beat, TimelineMarkerKind.EVENT);
                float markerX = timelineBeatToX(position.beat, minBeat, maxVisibleBeat, timelineLeft, timelineWidth);
                var d=workingEffects.get(origin.eventIndex());
                if (second && EffectClips.span(d) > 0) {
                    float end =
                            timelineBeatToX(
                                    position.beat + EffectClips.span(d),
                                    minBeat,
                                    maxVisibleBeat,
                                    timelineLeft,
                                    timelineWidth);
                    drawClip(
                            drawList,
                            d,
                            (rowBottom-rowY)*.5f-4,
                            markerX,
                            end,
                            markerY,
                            position.beat,
                            minBeat,
                            maxVisibleBeat,
                            timelineLeft,
                            timelineWidth,
                            true);
                    hits.add(new TimelineHit(markerX, markerY, marker, end));
                    drawClipKeys(
                            drawList,
                            hits,
                            marker,
                            d,
                            markerY,
                            minBeat,
                            maxVisibleBeat,
                            timelineLeft,
                            timelineWidth);
                } else {
                    drawTimelineMarker(drawList,marker,markerX,markerY);hits.add(new TimelineHit(markerX,markerY,marker));}
            }
            if(second&&row.eventIndex()!=-2&&studioLibrary.preview()!=null){
                var plan=studioLibrary.preview();
                for(int j=0;j<plan.events().size();j++){
                    var dest=plan.layout().positions.get(workingEffects.size()+j);
                    if(!row.groupLabel().equals(dest.trackId))continue;
                    float begin=timelineBeatToX(dest.beat,minBeat,maxVisibleBeat,timelineLeft,timelineWidth);
                    float finish=timelineBeatToX(dest.beat+EffectClips.span(plan.events().get(j)),minBeat,maxVisibleBeat,timelineLeft,timelineWidth);
                    if(begin>timelineRight||finish<timelineLeft)continue;
                    begin=Math.max(begin,timelineLeft);
                    finish=Math.min(timelineRight,Math.max(begin+6,finish));
                    drawList.addRectFilled(begin,rowY+3,finish,rowBottom-3,0x88ee9d41,4);
                    drawList.addRect(begin,rowY+3,finish,rowBottom-3,0xffffd997,4);
                }
            }
            rowY = rowBottom;
        }

        if (second) {
            for (var h : hits) if (h.dot() && selectedIndices.contains(h.marker().eventIndex()))
                drawTimelineMarker(drawList, h.marker(), h.x(), h.y());
            var hover = findTimelineHit(ImGui.getMousePosX(), ImGui.getMousePosY(), hits);
            if(allowTooltip&&hover!=null&&!hover.dot()){
                var d=workingEffects.get(hover.marker().eventIndex());
                if(CanvasPicture.is(d))ImGui.setTooltip(String.format(Locale.ROOT,"%s · %d 个展示实体 · %.2f beat%n双击编辑画面",TextCompound.name(d),CanvasPicture.count(d),EffectClips.span(d)));
                else if(TextCompound.is(d))ImGui.setTooltip(String.format(Locale.ROOT,"%s · %d 层 · %.2f beat%n双击进入片段",TextCompound.name(d),TextCompound.children(d).size(),EffectClips.span(d)));
            }
            if (allowTooltip && hover != null && hover.dot()) {
                var m = hover.marker();
                ImGui.setTooltip(clipLabel(workingEffects.get(m.eventIndex())) + "\n"
                        + (parents.isEmpty()?new EffectEditorLayout.Position("",m.beat(),layoutModel.position(m.eventIndex()).denominator).label():formatBeatPosition(m.beat())));
            }
        }
        if(!parents.isEmpty()){
            var window=visibleWindow();
            double start=window.start(),end=start+window.length();
            float a=Math.clamp(timelineBeatToX(start,minBeat,maxVisibleBeat,timelineLeft,timelineWidth),timelineLeft,timelineRight);
            float b=Math.clamp(timelineBeatToX(end,minBeat,maxVisibleBeat,timelineLeft,timelineWidth),timelineLeft,timelineRight);
            if(a>timelineLeft)drawList.addRectFilled(timelineLeft,rowsTop,a,rowsBottom,0x8c100d12);
            if(b<timelineRight)drawList.addRectFilled(b,rowsTop,timelineRight,rowsBottom,0x8c100d12);
            if(b>a)drawList.addLine(a,rowsTop,b,rowsTop,CompoundInspector.ACCENT,2);
        }
        double origin=offset();
        audioWave.ruler(chart,timelineLeft,top,timelineWidth,rulerHeight,rowsBottom,minBeat,maxVisibleBeat,
                b->b+origin,b->b-origin,!inputLocked&&!help.active()&&!timelineGestureActive());
        float playheadX = timelineBeatToX(playhead[0], minBeat, maxVisibleBeat, timelineLeft, timelineWidth);
        playheadX = Math.max(timelineLeft, Math.min(timelineRight, playheadX));
        EditorTimelineControls.playhead(drawList, playheadX, top, rowsBottom);
        if(second&&guide!=null&&!guide.label().isEmpty()){
            float gx=timelineBeatToX(guide.beat(),minBeat,maxVisibleBeat,timelineLeft,timelineWidth);
            drawList.addLine(gx,top,gx,rowsBottom,0xffffb54f,1.5f);
            String label=guide.label()+" · Beat "+java.math.BigDecimal.valueOf(guide.beat()).setScale(6,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
            ImGui.calcTextSize(toolbarTextSize,label);
            float tx=Math.max(timelineLeft,Math.min(gx+5,timelineRight-toolbarTextSize.x-8));
            drawList.addRectFilled(tx-3,top+1,tx+toolbarTextSize.x+4,top+ImGui.getTextLineHeight()+6,0xff503220,4);
            drawList.addText(tx,top+3,0xffffcd89,label);
        }
        if (selectionDragging) {
            float selectionLeft = Math.min(selectionStartX, selectionEndX);
            float selectionTop = Math.min(selectionStartY, selectionEndY);
            float selectionRight = Math.max(selectionStartX, selectionEndX);
            float selectionBottom = Math.max(selectionStartY, selectionEndY);
            drawList.addRectFilled(selectionLeft, selectionTop, selectionRight, selectionBottom, 0x303D8CC7);
            drawList.addRect(selectionLeft, selectionTop, selectionRight, selectionBottom, 0xFF69B8FF, 1.0f);
        }

        float footerTop = top + height - footerHeight;
        float rangeLeft = (float) (timelineLeft + timelineWidth * timelineZoomMin);
        float rangeRight = (float) (timelineLeft + timelineWidth * timelineZoomMax);
        EditorTimelineControls.rangeBar(drawList, left, timelineLeft, timelineRight, footerTop, top + height, rangeLeft, rangeRight);
        drawList.addText(left + 8.0f, footerTop + 4.0f, 0xFF9CA9B8,
                String.format(Locale.ROOT, "%.0f%%", (1.0 / zoomSpan) * 100.0));
        drawList.popClipRect();

        handleTimelineInteraction(left, top, width, height, timelineLeft, timelineWidth, footerTop,
                maxBeat, minBeat, maxVisibleBeat, hits);
    }

    private void handleTimelineInteraction(float left, float top, float width, float height, float timelineLeft,
                                            float timelineWidth, float footerTop, double maxBeat,
                                            double minBeat, double maxVisibleBeat, List<TimelineHit> hits) {
        // A gesture belongs to the surface where it began, including the release frame.
        if (inputLocked || audioWave.bookmarkActive() || (viewport.pointerClaimed() && !timelineGestureActive())
                || ImGui.isPopupOpen("关闭特效编辑器")) return;
        float mouseX = ImGui.getMousePosX();
        float mouseY = ImGui.getMousePosY();
        float right = left + width;
        boolean hovered = !help.active() && ImGui.isMouseHoveringRect(left, top, right, top + height, true);
        float contentLeft = timelineLeft;
        if (second && mouseX < timelineLeft && mouseX >= timelineLeft - TimelineDot.HIT) {
            var edge = findTimelineHit(mouseX, mouseY, hits);
            if (edge != null && edge.dot()) contentLeft -= TimelineDot.HIT;
        }
        boolean contentHovered = hovered && mouseX >= contentLeft && mouseY >= top && mouseY < footerTop;
        ImGuiIO io = ImGui.getIO();
        boolean popupWasOpen = timelinePopupOpen();
        float rowsTop = top + 34.0f;
        if(second&&studioLibrary.dragging()){
            var rows=buildTimelineRows();
            int row=timelineRowAt(rows,timelineRowOffset,rowsTop,mouseY);
            boolean valid=contentHovered&&mouseY>=rowsTop&&mouseY<footerTop;
            String lane=row>=0&&row<rows.size()&&!rows.get(row).groupHeader()?rows.get(row).groupLabel():null;
            studioLibrary.drop(chart,workingEffects,layoutModel,valid?Math.max(0,snapPosition(timelineXToBeat(mouseX,timelineLeft,timelineWidth,minBeat,maxVisibleBeat))):-1,lane,this::applyPaste);
            if(valid)studioLibrary.previewOverlay(timelineLeft,timelineWidth,rowsTop,footerTop,minBeat,maxVisibleBeat,workingEffects.size(),layoutModel);
            return;
        }
        if(second && contentHovered){TimelineHit h=findTimelineHit(mouseX,mouseY,hits);if(h!=null&&h.endX()>h.x()&&(Math.abs(h.x()-mouseX)<=5||Math.abs(h.endX()-mouseX)<=5))ImGui.setMouseCursor(imgui.flag.ImGuiMouseCursor.ResizeEW);}
        drawTimelineMenus();
        if (timelinePopupOpen() || popupWasOpen && (timelineMenuHovered
                || !ImGui.isMouseClicked(0) && !ImGui.isMouseClicked(1))) return;
        if(second&&hovered&&mouseY>=rowsTop&&mouseY<footerTop&&mouseX>left+14&&mouseX<timelineLeft-TimelineDot.HIT&&ImGui.isMouseClicked(0)){
            var rows=buildTimelineRows();int index=timelineRowAt(rows,timelineRowOffset,rowsTop,mouseY);
            if(index>=0&&rowAction(rows.get(index),mouseX,left,timelineLeft-TimelineDot.HIT))return;
        }
        if (createRequested && contentHovered && mouseY >= rowsTop && !ImGui.isMouseDown(0)
                && !ImGui.isAnyItemActive() && !io.getWantTextInput()) {
            var rows = buildTimelineRows();
            int row = timelineRowAt(rows, timelineRowOffset, rowsTop, mouseY);
            if (row >= 0 && row < rows.size() && !rows.get(row).groupHeader()&&rows.get(row).eventIndex()!=-3) {
                contextTrackId = rows.get(row).groupLabel();
                contextProperty=propertyAt(rows.get(row));
                contextBeat = Math.max(0, snapPosition(timelineXToBeat(mouseX,timelineLeft,timelineWidth,minBeat,maxVisibleBeat)));
                createAtCursor(findTimelineHit(mouseX,mouseY,hits));
            }
            return;
        }
        // A ruler seek chooses the paste/split time, not a different clip.
        if (hovered && mouseY < footerTop && (!second || mouseY >= rowsTop)
                && (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1))
                && (!contentHovered || findTimelineHit(mouseX, mouseY, hits) == null)) clearEffectSelection();
        if (hovered && ImGui.isMouseClicked(1)) {
            contextKeyEvent = -1;
            overlappingContext.clear();
            List<TimelineRow> rows = buildTimelineRows();
            int rowIndex = timelineRowAt(rows, timelineRowOffset, rowsTop, mouseY);
            if (mouseY >= rowsTop && mouseY < footerTop && rowIndex >= 0 && rowIndex < rows.size()
                    && !rows.get(rowIndex).groupHeader()) {
                contextTrackId = rows.get(rowIndex).groupLabel();
                contextProperty=propertyAt(rows.get(rowIndex));
                if(rows.get(rowIndex).eventIndex()==-3)return;
                contextBeat=snapPosition(timelineXToBeat(mouseX,timelineLeft,timelineWidth,minBeat,maxVisibleBeat));
                if (mouseX < contentLeft) {
                    if(second)trackName.set(java.util.Objects.toString(layoutModel.track(contextTrackId).alias,""));
                    ImGui.openPopup("轨道操作##track-context");
                } else {
                    TimelineHit hit = findTimelineHit(mouseX, mouseY, hits);
                    if (hit != null) {
                        if (second)
                            for (var candidate : hits)
                                if (candidate.marker().kind() == TimelineMarkerKind.EVENT
                                        && mouseX >= candidate.x() - 2
                                        && mouseX <= candidate.endX() + 2
                                        && Math.abs(mouseY - candidate.y()) <= 14)
                                    overlappingContext.add(candidate.marker().eventIndex());
                        if (second
                                && hit.marker().kind() == TimelineMarkerKind.EVENT
                                && hit.endX() > hit.x()) {
                            contextKeyEvent = hit.marker().eventIndex();
                            contextKeyBeat =
                                    timelineXToBeat(
                                            mouseX,
                                            timelineLeft,
                                            timelineWidth,
                                            minBeat,
                                            maxVisibleBeat);
                        }
                        int owner=hit.marker().eventIndex();
                        if(second&&hit.marker().kind()==TimelineMarkerKind.KEYFRAME){
                            var d=workingEffects.get(owner);
                            var key=d.getAsJsonArray("frames").get(hit.marker().keyframeIndex()).getAsJsonObject();
                            if(!clipInspector.picked(d,key)){
                                select(owner);
                                clipInspector.pick(d,key,hit.marker().channelIndex()>0,false);
                            }
                            selectedIndices.clear();
                        }else if(!selectedIndices.contains(owner))select(owner);
                        else if(second&&owner!=selectedIndex){
                            // Keep a multi-selection, but act on the member under the mouse.
                            selectedIndex=owner;clipInspector.blur();cachedTimelineRows=null;syncBuffers();
                        }
                        ImGui.openPopup("特效操作##event-context");
                    } else {
                        ImGui.openPopup("新增特效##create-context");
                    }
                }
            }
        }
        if (timelinePopupOpen()) return;
        if(hovered&&ImGui.isMouseDragging(2)){
            double span=timelineZoomMax-timelineZoomMin;
            timelineZoomMin=Math.clamp(timelineZoomMin-io.getMouseDeltaX()*span/timelineWidth,0,Math.max(0,1-span));
            timelineZoomMax=timelineZoomMin+span;
        }
        if(hovered&&mouseY>=footerTop&&ImGui.isMouseDoubleClicked(0)){timelineZoomMin=0;timelineZoomMax=1;return;}
        if (hovered && Math.abs(io.getMouseWheel()) > 0.001f) {
            float wheel = io.getMouseWheel();
            if (isAltPressed()) {
                moveTimelinePlayhead(wheel > 0.0f ? -1 : 1, 10.0);
                keepPlayheadVisible(timelineMaxBeat());
            } else if (isShiftPressed()) {
                moveTimelinePlayhead(wheel > 0.0f ? -1 : 1, 1.0);
                keepPlayheadVisible(timelineMaxBeat());
            } else if (isControlPressed()) {
                if (contentHovered) zoomTimelineAt(mouseX, timelineLeft, timelineWidth, wheel);
            } else {
                int direction = wheel > 0.0f ? -1 : 1;
                timelineRowOffset = Math.max(0, Math.min(maxTimelineRowOffset(), timelineRowOffset + direction * 3));
            }
            io.setMouseWheel(0.0f);
        }
        if (ImGui.isMouseClicked(0) && hovered) {
            if (mouseX <= left + 14.0f && mouseY >= rowsTop && mouseY < footerTop) {
                timelineDraggingScrollBar = true;
                timelineScrollBarDragOffset = 0.0f;
                moveTimelineScrollBar(mouseY, rowsTop, footerTop);
            } else if (mouseY >= footerTop) {
                timelineDraggingRange = true;
                moveTimelineRange(mouseX, timelineLeft, timelineWidth);
            } else if (mouseY >= top && mouseY < rowsTop) {
                if(second)RhythmcMakerClient.beginStageScrub();
                timelineDraggingPlayhead = true;
                seekRuler(timelineXToBeat(mouseX, timelineLeft, timelineWidth, minBeat, maxVisibleBeat), maxBeat, timelineWidth/(maxVisibleBeat-minBeat));
            } else if (contentHovered) {
                TimelineHit hit = findTimelineHit(mouseX, mouseY, hits);
                if (hit != null) {
                    TimelineMarker marker = hit.marker();
                    if(second&&groupLocked(marker.eventIndex())){
                        if(isControlPressed()&&marker.kind()==TimelineMarkerKind.EVENT)toggleSelection(marker.eventIndex());
                        else{select(marker.eventIndex());selectedIndices.clear();
                            if(marker.kind()==TimelineMarkerKind.KEYFRAME){
                                var d=selectedEvent();
                                clipInspector.pick(d,d.getAsJsonArray("frames").get(marker.keyframeIndex()).getAsJsonObject(),marker.channelIndex()>0,false);
                            }else selectedIndices.add(selectedIndex);
                        }
                        showDeletionNotice("锁定轨道或组合，仅可查看");return;
                    }
                    if(second&&marker.kind()==TimelineMarkerKind.KEYFRAME&&isControlPressed()){
                        var d=workingEffects.get(marker.eventIndex());
                        selectedIndex=marker.eventIndex();selectedIndices.clear();
                        clipInspector.pick(d,d.getAsJsonArray("frames").get(marker.keyframeIndex()).getAsJsonObject(),marker.channelIndex()>0,true);
                        return;
                    }
                    if(second&&marker.kind()==TimelineMarkerKind.EVENT&&!isControlPressed()&&!isAltPressed()&&ImGui.isMouseDoubleClicked(0)){
                        select(marker.eventIndex());selectedIndices.clear();selectedIndices.add(selectedIndex);
                        if(TextCompound.is(selectedEvent())){pendingScope=this::enterCompound;return;}
                        seekExact(marker.beat(),maxBeat);ImGui.setWindowFocus("特效参数设置##effect-inspector");return;
                    }
                    timelineControlSelection =
                            isControlPressed()
                                    && !(second && marker.kind() == TimelineMarkerKind.KEYFRAME);
                    if (timelineControlSelection) {
                        toggleSelection(marker.eventIndex());
                    } else if (marker.kind() != TimelineMarkerKind.KEYFRAME && !selectedIndices.contains(marker.eventIndex())
                            || marker.kind()==TimelineMarkerKind.KEYFRAME&&(!second||selectedIndex!=marker.eventIndex())) {
                        select(marker.eventIndex());
                    }
                    if (protectedSelection()){showDeletionNotice("组合包含锁定轨道");return;}
                    if (!timelineControlSelection
                            && registry.find(eventType(workingEffects.get(marker.eventIndex()))) != null) {
                        resizeEdge = hit.endX()>hit.x() && selectedIndices.size()==1 ? (Math.abs(mouseX-hit.endX())<=5?1:Math.abs(mouseX-hit.x())<=5?-1:0) : 0;
                        if (second && marker.kind() == TimelineMarkerKind.KEYFRAME) {
                            var d = workingEffects.get(marker.eventIndex());
                            selectedIndices.clear();
                            var k=d.getAsJsonArray("frames").get(marker.keyframeIndex()).getAsJsonObject();
                            if(!clipInspector.picked(d,k)||clipInspector.selection().size()==1)
                                clipInspector.pick(d,k,marker.channelIndex()>0,false);
                        }
                        copyDrag=second&&resizeEdge==0&&marker.kind()==TimelineMarkerKind.EVENT&&isAltPressed();
                        fadeEdge=0;
                        if(second&&hit.endX()>hit.x()&&selectedIndices.size()==1&&mouseY<hit.y()-7&&eventType(workingEffects.get(marker.eventIndex())).equals("TITLE")){
                            var d=workingEffects.get(marker.eventIndex());
                            var timing=cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(chart);
                            var p=d.getAsJsonObject("properties");
                            double a=timing.secondsToBeat(timing.beatToSeconds(marker.beat())+EffectClips.number(p,"fadeIn",0)/1000);
                            double b=timing.secondsToBeat(timing.beatToSeconds(StudioEdit.end(d))-EffectClips.number(p,"fadeOut",0)/1000);
                            if(a>=minBeat&&a<=maxVisibleBeat&&Math.abs(mouseX-timelineBeatToX(a,minBeat,maxVisibleBeat,timelineLeft,timelineWidth))<6)fadeEdge=-1;
                            else if(b>=minBeat&&b<=maxVisibleBeat&&Math.abs(mouseX-timelineBeatToX(b,minBeat,maxVisibleBeat,timelineLeft,timelineWidth))<6)fadeEdge=1;
                            if(fadeEdge!=0){resizeEdge=fadeEdge;copyDrag=false;}
                        }
                        timelineDraggedEvent = marker.eventIndex();
                        timelineDraggedChannel = marker.channelIndex();
                        timelineDraggedKeyframe = marker.keyframeIndex();
                        timelinePressX = mouseX;
                        timelinePressY = mouseY;
                        timelineTrackAnchorY = mouseY;
                        timelineDragStartBeat = marker.beat();
                        timelineDragMaximumBeat = maxBeat;
                        timelineDragBeatOffset = marker.beat() - timelineXToBeat(mouseX, timelineLeft, timelineWidth,
                                minBeat, maxVisibleBeat);
                    }
                } else {
                    selectedIndex = -1;
                    selectedIndices.clear();
                    bufferIndex = Integer.MIN_VALUE;
                    syncBuffers();
                    selectionDragging = true;
                    timelineDragMaximumBeat=maxBeat;
                    selectionStartX = selectionEndX = mouseX;
                    selectionStartY = selectionEndY = mouseY;
                }
            }
        }
        if (timelineDraggingScrollBar && ImGui.isMouseDown(0)) moveTimelineScrollBar(mouseY, rowsTop, footerTop);
        if (timelineDraggingRange && ImGui.isMouseDown(0)) moveTimelineRange(mouseX, timelineLeft, timelineWidth);
        if (timelineDraggingPlayhead && ImGui.isMouseDown(0)) {
            seekRuler(timelineXToBeat(mouseX, timelineLeft, timelineWidth, minBeat, maxVisibleBeat), maxBeat, timelineWidth/(maxVisibleBeat-minBeat));
        }
        if (selectionDragging && ImGui.isMouseDown(0)) {
            if(second){
                int old=timelineRowOffset;
                selectionStartX-=autoScroll(mouseX,mouseY,timelineLeft,timelineWidth,rowsTop,footerTop)*timelineWidth/(maxVisibleBeat-minBeat);
                selectionStartY+=old<timelineRowOffset?-timelineRowsHeight(old,timelineRowOffset):timelineRowsHeight(timelineRowOffset,old);
            }
            selectionEndX = mouseX;
            selectionEndY = mouseY;
        }
        if (timelineDraggedEvent >= 0 && (ImGui.isMouseDown(0) || ImGui.isMouseReleased(0))
                && (timelineDragSnapshot != null || Math.hypot(mouseX - timelinePressX, mouseY - timelinePressY) > 3.0)) {
            if (timelineDragSnapshot == null) beginTimelineDrag();
            double target = minBeat + (mouseX - timelineLeft) / Math.max(1.0f, timelineWidth)
                    * (maxVisibleBeat - minBeat) + timelineDragBeatOffset;
            int denominator = Math.max(1, Math.min(32, chart.divisionsPerBeat));
            if(second){
                if(resizeEdge!=0)target-=timelineDragBeatOffset;
                target+=autoScroll(mouseX,mouseY,timelineLeft,timelineWidth,rowsTop,footerTop);
                guide=(!isAltPressed()||copyDrag)?StudioEdit.snap(target,7*(maxVisibleBeat-minBeat)/timelineWidth,
                        playhead[0],denominator,workingEffects,layoutModel,timelineDraggedEvent,selectedIndices,
                        timelineDraggedChannel>=0?clipInspector.selection():Set.of(),magnet,quantize,resizeEdge!=0):null;
                double bookmark=magnet?bookSnap(target,Double.NaN,timelineWidth/(maxVisibleBeat-minBeat)):Double.NaN;
                if(Double.isFinite(bookmark))guide=new StudioEdit.Snap(bookmark,"书签");
                if(guide!=null)target=guide.beat();
            }else target=bookSnap(target,Math.round(target*denominator)/(double)denominator,timelineWidth/(maxVisibleBeat-minBeat));
            if(copyDrag){
                double first=timelineDragOrigins.stream().mapToDouble(DragOrigin::beat).min().orElseThrow();
                duplicateBeat=Math.max(0,first+target-timelineDragStartBeat);
                guide=new StudioEdit.Snap(duplicateBeat,"复制");
            }else if (resizeEdge!=0) {
                resizeClip(target,denominator);
            } else if (timelineDraggedChannel < 0) {
                previewEventDrag(target, denominator, mouseY, rowsTop, footerTop);
            } else {
                target = Math.max(0.0, target);
                updateTimelineMarkerBeat(new TimelineMarker(timelineDraggedEvent, timelineDraggedChannel,
                        timelineDraggedKeyframe, target, TimelineMarkerKind.KEYFRAME), target);
            }
            if (!second&&!RhythmcMakerClient.isEditorStageView()) seekTimelineBeat(target, maxBeat);
        }
        if (ImGui.isMouseReleased(0)) {
            if (timelineDragSnapshot != null) finishTimelineDrag();
            else if (!timelineControlSelection
                    && timelineDraggedEvent >= 0
                    && hovered
                    && !(second && timelineDraggedChannel >= 0)) select(timelineDraggedEvent);
            if (selectionDragging) {
                selectionDragging = false;
                selectMarkersInRectangle(second?rectangleHits(rowsTop,timelineLeft,timelineWidth,minBeat,maxVisibleBeat):hits);
            }
            clearGesture();
            RhythmcMakerClient.flushEffectEditorPreviewSeek();
        }
    }

    private static String hideScope(JsonObject d){
        var p = d.getAsJsonObject("properties");
        var types = p.getAsJsonArray("noteTypes");
        var tracks = p.getAsJsonArray("tracks");
        boolean allTypes=types==null||types.isEmpty(),allTracks=tracks==null||tracks.isEmpty();
        return allTypes && allTracks
                ? "显示全部音符"
                : (allTracks ? "全部轨道" : "轨道 " + tracks)
                        + " · "
                        + (allTypes ? "全部音符" : types.toString().replace("\"", ""));
    }
    private void drawClip(ImDrawList draw,JsonObject d,float h,float x,float end,float y,double beat,double lo,double hi,float left,float width,boolean selected){
        float w = end - x;
        if (w < 1) return;
        String type = eventType(d);
        int accent = CanvasPicture.is(d)?PictureEditor.ACCENT:TextCompound.is(d)?CompoundInspector.ACCENT:ClipStyle.accent(type);
        h=Math.max(10,Math.min(26,h));
        boolean hover=ImGui.getMousePosX()>=x&&ImGui.getMousePosX()<=end&&Math.abs(ImGui.getMousePosY()-y)<=h;
        draw.addRectFilled(x, y - h, end, y + h, ClipStyle.surface(accent), 5);
        draw.addRect(
                x, y - h, end, y + h, selected ? 0xffffffff : accent, 5, 0, selected ? 2 : 1);
        draw.pushClipRect(x + 1, y - h + 1, end - 1, y + h - 1, true);
        try {
            draw.addRectFilled(x + 1, y - h + 2, x + 3, y + h - 2, accent, 1);
            if (type.equals("TITLE")) {
                var timing = cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.prepare(chart);
                var p = d.getAsJsonObject("properties");
                float a =
                        timelineBeatToX(
                                timing.secondsToBeat(
                                        timing.beatToSeconds(beat)
                                                + EffectClips.number(p, "fadeIn", 0) / 1000),
                                lo,
                                hi,
                                left,
                                width);
                float b =
                        timelineBeatToX(
                                timing.secondsToBeat(
                                        timing.beatToSeconds(beat + EffectClips.span(d))
                                                - EffectClips.number(p, "fadeOut", 0) / 1000),
                                lo,
                                hi,
                                left,
                                width);
                if(selected||hover){
                    draw.addCircleFilled(a,y-h+5,3.5f,0xffffffff,12);
                    draw.addCircleFilled(b,y-h+5,3.5f,0xffffffff,12);
                }
                draw.addLine(x + 2, y + h - 2, Math.min(end - 2, a), y + h - 6, accent, 1.5f);
                draw.addLine(Math.max(x + 2, b), y + h - 6, end - 2, y + h - 2, accent, 1.5f);
            }
            if(type.equals("TEXT_DISPLAY")&&d.has("motions")){
                for(var e:d.getAsJsonArray("motions")){
                    var f=e.getAsJsonObject();
                    if(!f.get("enabled").getAsBoolean())continue;
                    int lane=cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset
                            .valueOf(f.get("preset").getAsString()).group().ordinal();
                    float a=timelineBeatToX(beat+EffectClips.number(f,"start",0),lo,hi,left,width);
                    float z=timelineBeatToX(beat+EffectClips.number(f,"end",0),lo,hi,left,width);
                    float y0=y+h-3-lane*2.5f;
                    draw.addLine(a,y0,z,y0,InspectorPanel.tint(lane),2);
                }
            }
            if (w > 32) {
                float reserve=7;
                if(w>158){
                    String duration=TextCompound.is(d)&&!CanvasPicture.is(d)?TextCompound.info(d).getAsJsonArray("layers").size()+" 层":String.format(Locale.ROOT,"%.2f b",EffectClips.span(d));
                    ImGui.calcTextSize(toolbarTextSize,duration);
                    reserve=toolbarTextSize.x+14;
                    draw.addText(end-reserve+5,y-ImGui.getTextLineHeight()*.5f-4,0xffdad6ce,duration);
                }
                float indent=8;
                if(w>reserve+75){
                    if(CanvasPicture.is(d))EffectLibraryTile.symbol(draw,"MAKER_PICTURE",x+6,y-12,17,accent);
                    else if(TextCompound.is(d)){
                        draw.addRect(x+7,y-11,x+19,y-2,accent,2);
                        draw.addRectFilled(x+10,y-8,x+22,y+1,accent,2);
                    }else EffectLibraryTile.symbol(draw,type,x+6,y-12,17,accent);
                    indent=26;
                }
                draw.pushClipRect(x + 6, y - h + 1, end - reserve, y + h - 2, true);
                draw.addText(
                        x + indent, y - ImGui.getTextLineHeight() * .5f - 4, 0xfffaf7f4, (d.has("editGroup")?"[组] ":"")+clipLabel(d));
                draw.popClipRect();
            }
            if ((selected||hover) && w > 18) {
                if(beat>=lo)draw.addLine(x + 4, y - 4, x + 4, y + 4, 0xfff3efe8, 1.5f);
                if(beat+EffectClips.span(d)<=hi)draw.addLine(end - 4, y - 4, end - 4, y + 4, 0xfff3efe8, 1.5f);
            }
        } finally {
            draw.popClipRect();
        }
    }

    private void drawClipKeys(
            ImDrawList draw,
            List<TimelineHit> hits,
            TimelineMarker parent,
            JsonObject d,
            float y,
            double lo,
            double hi,
            float left,
            float width) {
        if (!EffectClipFrames.canAuthorKeys(eventType(d))) return;
        var times=indexedKeys(d).times();
        for(var entry:times.subMap(lo-parent.beat(),true,hi-parent.beat(),true).entrySet()){
            int i=entry.getValue();
            double at=entry.getKey(),absolute=parent.beat()+at;
            float x = timelineBeatToX(absolute, lo, hi, left, width), cy = y + 6;
            boolean focus = clipInspector.focused(d) && clipInspector.selection().stream().anyMatch(key->ClipInspector.same(at,EffectClips.number(key,"at",0)));
            ClipStyle.diamond(draw, x, cy, focus ? 7 : 5.7f, focus ? 0xffffffff : 0xff272726);
            ClipStyle.diamond(draw, x, cy, focus ? 4.7f : 4.1f, ClipStyle.accent(eventType(d)));
            hits.add(
                    new TimelineHit(
                            x,
                            cy,
                            new TimelineMarker(
                                    parent.eventIndex(),
                                    0,
                                    i,
                                    absolute,
                                    TimelineMarkerKind.KEYFRAME)));
        }
    }

    private String clipLabel(JsonObject d) {
        if(TextCompound.is(d))return TextCompound.name(d);
        String t = eventType(d);
        var p = d.getAsJsonObject("properties");
        if (t.equals("HIDE_NOTES")) return hideScope(d);
        var def = registry.find(t);
        String name = def == null ? t : def.displayName();
        String key =
                switch (t) {
                    case "TITLE" -> "title";
                    case "HOLOGRAM", "MESSAGE" -> "contents";
                    case "TEXT_DISPLAY" -> "text";
                    case "TIME" -> "time";
                    case "WEATHER" -> "weather";
                    case "ARENA" -> "arena";
                    case "GLOW_COLOR", "JUDGE_FRAME_COLOR" -> "color";
                    default -> "";
                };
        var v = p == null ? null : p.get(key);
        if (v != null && v.isJsonArray())
            v = v.getAsJsonArray().isEmpty() ? null : v.getAsJsonArray().get(0);
        String summary =
                v != null && v.isJsonPrimitive()
                        ? v.getAsString().lines().findFirst().orElse("")
                        : "";
        if(Set.of("TEXT_DISPLAY","TITLE","HOLOGRAM","MESSAGE").contains(t))
            summary=cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectGradient.strip(summary);
        var labels=EffectParameterLabels.getInstance();
        if(t.equals("GLOW_COLOR")||t.equals("WEATHER"))summary=labels.choice(summary);
        if(t.equals("TIME"))summary=(d.has("startTime")?d.get("startTime").getAsString():"继承")+" → "+summary;
        if(t.equals("TEXT_DISPLAY")&&d.has("frames")&&!d.getAsJsonArray("frames").isEmpty()){
            summary+=" · "+indexedKeys(d).labels();
        }
        if (t.equals("EFFECT"))
            summary = (p.has("effectId")?labels.potionName(p.get("effectId").getAsInt())+" ":"")+(1+(int)EffectClips.number(p,"amplifier",0))+" 级 · "+(d.has("clearEnd") && d.get("clearEnd").getAsBoolean() ? "结束时清除" : "自然结束");
        return summary.isBlank() || summary.equals(name) ? name : name + " · " + summary;
    }

    private void drawTimelineMarker(ImDrawList drawList, TimelineMarker marker, float markerX, float markerY) {
        boolean selected = selectedIndices.contains(marker.eventIndex());
        if (marker.kind() == TimelineMarkerKind.EVENT) {
            if (second) {
                int accent = ClipStyle.accent(eventType(workingEffects.get(marker.eventIndex())));
                TimelineDot.draw(drawList, markerX, markerY, accent, selected, false);
                return;
            } else drawList.addCircleFilled(markerX, markerY, 6.0f, 0xFF4DB7FF, 16);
            if (selected) drawList.addCircle(markerX, markerY, 8.0f, 0xFFFFFFFF, 16, 2.0f);
        } else {
            if (second) {
                var d=workingEffects.get(marker.eventIndex());
                if(clipInspector.picked(d,d.getAsJsonArray("frames").get(marker.keyframeIndex()).getAsJsonObject()))
                    ClipStyle.diamond(drawList,markerX,markerY,8,0xffffffff);
                ClipStyle.diamond(drawList,markerX,markerY,5.5f,ClipStyle.accent(eventType(d)));
            }
            else drawList.addCircleFilled(markerX, markerY, 4.5f, 0xFFE9B96E, 12);
        }
    }

    private void clearEffectSelection() {
        clipInspector.blur();
        if (selectedIndex < 0 && selectedIndices.isEmpty()) return;
        selectedIndex = -1;
        selectedIndices.clear();
        bufferIndex = Integer.MIN_VALUE;
        syncBuffers();
    }

    private void beginTimelineDrag() {
        previousResize=Double.NaN;
        timelineDragSnapshot = snapshot();
        timelineDragWasDirty = dirty;
        timelineDragOrigins.clear();
        timelineDraggedEventIndices.clear();
        if (timelineDraggedChannel >= 0 || resizeEdge!=0) return;
        for (int index : selectedIndices) {
            EffectEditorLayout.Position position = layoutModel.position(index);
            timelineDragOrigins.add(new DragOrigin(index, eventBeat(workingEffects.get(index)), position.trackId));
            timelineDraggedEventIndices.add(index);
        }
    }

    private void previewEventDrag(double target, int denominator, float mouseY, float rowsTop, float footerTop) {
        String targetTrack = layoutModel.position(timelineDraggedEvent).trackId;
        if (timelineDragOrigins.size() == 1 && Math.abs(mouseY - timelineTrackAnchorY) >= 24.0f
                && mouseY >= rowsTop && mouseY < footerTop) {
            List<TimelineRow> rows = buildTimelineRows();
            int rowIndex = timelineRowAt(rows, timelineRowOffset, rowsTop, mouseY);
            if (rowIndex >= 0 && rowIndex < rows.size() && !rows.get(rowIndex).groupHeader()) {
                String candidate = rows.get(rowIndex).groupLabel();
                String type = eventType(workingEffects.get(timelineDraggedEvent));
                if (layoutModel.hasTrack(candidate, type)&&!layoutModel.locked(candidate)
                        && (!second || layoutModel.track(candidate).drawing()==CanvasPicture.is(workingEffects.get(timelineDraggedEvent)))) {
                    targetTrack = candidate;
                    timelineTrackAnchorY = mouseY;
                }
            }
        }
        double minimumOriginBeat = Double.POSITIVE_INFINITY;
        double maximumOriginBeat = Double.NEGATIVE_INFINITY;
        for (DragOrigin origin : timelineDragOrigins) {
            minimumOriginBeat = Math.min(minimumOriginBeat, origin.beat());
            maximumOriginBeat = Math.max(maximumOriginBeat, origin.beat());
        }
        double delta = Math.max(-minimumOriginBeat, Math.min(timelineDragMaximumBeat - maximumOriginBeat,
                target - timelineDragStartBeat));
        if(second){
            double lower=-minimumOriginBeat,upper=Double.POSITIVE_INFINITY;
            double limit=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart);
            for(var o:timelineDragOrigins){
                var d=workingEffects.get(o.eventIndex());
                double end=o.beat()+EffectClips.span(d);
                upper=Math.min(upper,limit-end);
                if(EffectClips.span(d)<=0||timelineDragOrigins.size()==1&&!targetTrack.equals(o.trackId()))continue;
                for(int j=0;j<workingEffects.size();j++){
                    if(timelineDraggedEventIndices.contains(j)||!layoutModel.position(j).trackId.equals(o.trackId()))continue;
                    var other=workingEffects.get(j);
                    if(StudioEdit.end(other)<=o.beat())lower=Math.max(lower,StudioEdit.end(other)-o.beat());
                    if(eventBeat(other)>=end)upper=Math.min(upper,eventBeat(other)-end);
                }
            }
            if(upper<lower)return;
            delta=Math.clamp(delta,lower,upper);
        }
        if(second&&guide!=null&&Math.abs(guide.beat()-timelineDragStartBeat-delta)>1e-7)guide=null;
        if(second&&targetTrack.equals(layoutModel.position(timelineDraggedEvent).trackId)
                &&Math.abs(eventBeat(workingEffects.get(timelineDraggedEvent))-timelineDragStartBeat-delta)<1e-9)return;
        boolean trackAssignmentChanged = false;
        for (DragOrigin origin : timelineDragOrigins) {
            double beat = origin.beat() + delta;
            JsonObject event = workingEffects.get(origin.eventIndex());
            event.addProperty("beat", beat);
            String previousTrack = layoutModel.position(origin.eventIndex()).trackId;
            String nextTrack = timelineDragOrigins.size() == 1 ? targetTrack : origin.trackId();
            layoutModel.previewMove(origin.eventIndex(), eventType(event), beat,
                    nextTrack, denominator);
            trackAssignmentChanged |= !previousTrack.equals(nextTrack);
            if (origin.eventIndex() == selectedIndex) beatField.set(beat);
        }
        modified();
        if (trackAssignmentChanged) cachedTimelineRows = null;
    }

    private void finishTimelineDrag() {
        keyIndex.clear();
        if(copyDrag){
            timelineDragSnapshot=null;timelineDragOrigins.clear();timelineDraggedEventIndices.clear();
            duplicate(duplicateBeat);return;
        }
        if(second&&timelineDraggedChannel>=0)workingEffects.get(timelineDraggedEvent).getAsJsonArray("frames")
                .asList().sort(Comparator.comparingDouble(k->EffectClips.number(k.getAsJsonObject(),"at",0)));
        String failure = eventDragFailure();
        if (failure != null) {
            restoreSnapshot(timelineDragSnapshot);
            dirty = timelineDragWasDirty;
            stageRevision++;
            status = failure;
            if (!RhythmcMakerClient.isEditorStageView()) seekAction.accept(playheadBeat());
        } else {
            while(undoHistory.size()>=80)undoHistory.removeLast();
            undoHistory.push(timelineDragSnapshot);
            redoHistory.clear();
            status = "已移动特效";
        }
        cachedTimelineRows = null;
        timelineDragSnapshot = null;
        timelineDragOrigins.clear();
        timelineDraggedEventIndices.clear();
    }

    private String eventDragFailure() {
        if(second && resizeEdge!=0 && timelineDraggedEvent>=0){try{EffectClips.compile(chart,workingEffects.get(timelineDraggedEvent));}catch(RuntimeException invalid){return invalid.getMessage();}}
        for (DragOrigin origin : timelineDragOrigins) {
            EffectEditorLayout.Position position = layoutModel.position(origin.eventIndex());
            if (position.beat < 0.0 || position.beat > timelineDragMaximumBeat)
                return "特效不能移出时间轴范围";
            if (layoutModel.hasOverlappingEventsAtPosition(origin.eventIndex())) return "特效不能重叠";
            if(second){
                var d=workingEffects.get(origin.eventIndex());
                try{EffectClips.compile(chart,d);}catch(RuntimeException invalid){return invalid.getMessage();}
                for(int j=0;j<workingEffects.size();j++)if(j!=origin.eventIndex()&&layoutModel.position(j).trackId.equals(position.trackId)
                        &&StudioEdit.intersects(position.beat,StudioEdit.end(d),workingEffects.get(j)))return "同轨片段不能重叠";
            }
        }
        return null;
    }

    private void createCompoundItem(){
        String why=protectedSelection()?"所选轨道或组合已锁定":CompoundTimeline.reason(workingEffects,selectedIndices,parents.size());
        if(ImGui.menuItem("创建复合片段","Alt+G",false,why.isEmpty()))pendingScope=()->changeCompound(true,false);
        if(!why.isEmpty()&&ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled))ImGui.setTooltip(why);
    }
    private void unwrapItem(JsonObject d,boolean preserve){
        String why=CompoundTimeline.unwrapReason(d,preserve);
        String label=preserve?"解除复合片段 · 保留画面":"解除复合片段 · 还原内部";
        if(ImGui.menuItem(label,"",false,why.isEmpty()))pendingScope=()->changeCompound(false,preserve);
        if(ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled))
            ImGui.setTooltip(!why.isEmpty()?why:preserve?"保留当前可见画面，有整体变换或裁剪时展开为可见文字图层。"
                    :"还原一层内部片段，保留被裁剪的内容，去掉本层整体变换与动画。");
    }
    private void studioContextMenu(){
        var d=selectedEvent();
        if(d==null)return;
        if(clipInspector.focused(d)){
            boolean many=clipInspector.selection().size()>1;
            if(ImGui.menuItem(many?"剪切所选关键帧":"剪切关键帧","Ctrl+X")){cutSelection();return;}
            if(ImGui.menuItem(many?"复制所选关键帧":"复制关键帧","Ctrl+C"))copySelectedEffects();
            if(clipboard.available()&&ImGui.menuItem("粘贴事件到此处")){pasteEvents(contextBeat,contextTrackId);return;}
            if(ImGui.menuItem(many?"删除所选关键帧":"删除此关键帧","Del")
                    &&clipInspector.removeFrame(d,this::rememberForUndo)){
                modified();cachedTimelineRows=null;select(selectedIndex);
            }
            return;
        }
        if(selectedIndices.isEmpty())return;
        boolean single=selectedIndices.size()==1;
        boolean grouped=hasGroup();
        if(ImGui.menuItem("剪切","Ctrl+X")){cutSelection();return;}
        if(ImGui.menuItem("复制","Ctrl+C"))copySelectedEffects();
        if(ImGui.menuItem("粘贴到此处","",false,clipboard.available())){pasteEvents(contextBeat,contextTrackId);return;}
        if(clipboard.hasFrame()&&contextKeyEvent>=0&&ImGui.menuItem("粘贴关键帧")){
            pasteFrame(contextKeyEvent,snapPosition(contextKeyBeat));return;
        }
        if(ImGui.menuItem("快速复制","Ctrl+D")){duplicate(Double.NaN);return;}
        ImGui.separator();
        boolean sameGroup=grouped&&selectedIndices.stream().allMatch(i->
                StudioEdit.group(d).equals(StudioEdit.group(workingEffects.get(i))));
        if(!sameGroup&&ImGui.menuItem("组合","Ctrl+G",false,!single))group(false);
        if(!single||!CanvasPicture.is(d))createCompoundItem();
        if(single&&TextCompound.is(d)){
            boolean drawing=CanvasPicture.is(d);
            if(ImGui.menuItem(drawing?"编辑画面":"进入复合片段"))pendingScope=this::enterCompound;
            if(ImGui.menuItem("重命名","F2"))compoundPanel.requestRename(d);
            if(!drawing){unwrapItem(d,true);unwrapItem(d,false);}
            if(ImGui.menuItem("重置整体变换与动画")){
                rememberForUndo();TextCompound.reset(d);
                if(drawing)d.getAsJsonObject("properties").getAsJsonArray("position").set(1,new com.google.gson.JsonPrimitive(chart.trackHeight*.5));
                modified();cachedTimelineRows=null;
            }
        }
        if(grouped&&ImGui.menuItem("取消组合","Ctrl+Shift+G"))group(true);
        if(d.has("editGroup")){
            if(single){
                if(ImGui.menuItem("选中整个组合"))select(selectedIndex);
            }else if(ImGui.menuItem("进入组内编辑")){
                selectedIndices.clear();selectedIndices.add(selectedIndex);clipInspector.blur();
            }
        }
        if(ImGui.menuItem("保存为预设…","",false,selectedIndices.size()<=128))savePresetRequest=true;
        ImGui.separator();
        if(ImGui.menuItem(DURATION+"…","",false,StudioEdit.range(workingEffects,selectedIndices).length()>0))
            durationRequest=true;
        boolean canSplit=selectedIndices.stream().map(workingEffects::get).anyMatch(e->
                EffectClipFrames.canAuthorKeys(eventType(e))&&playhead[0]>eventBeat(e)&&playhead[0]<StudioEdit.end(e));
        if(ImGui.menuItem(single?"在播放头分割":"在播放头分割所选",single?"Ctrl+B":"Ctrl+Shift+B",false,canSplit)){
            split(!single);return;
        }
        if(single&&d.has("cutId")){
            if(ImGui.menuItem("合并相邻片段")){join();return;}
            if(ImGui.menuItem("解除切分关联")){
                rememberForUndo();var id=d.get("cutId");
                for(var other:workingEffects)if(id.equals(other.get("cutId")))StudioEdit.detach(other);
                modified();
            }
        }
        if(single&&(d.has("trimKeys")||d.has("trimTimeEnd")||d.has("trimOrigin")||d.has("trimTimeStart"))
                &&ImGui.menuItem(TextCompound.is(d)?"永久删除本层裁剪区外的整体关键帧":"永久删除裁剪区域内容")){
            rememberForUndo();
            for(String name:List.of("trimKeys","trimBase","trimTimeEnd","trimTimeValue","trimTimeStart","trimTimeOrigin","trimOrigin"))d.remove(name);
            modified();
        }
        ImGui.separator();
        if(single&&EffectClips.span(d)>0&&ImGui.menuItem("波纹删除…","Shift+Del"))rippleRequest=true;
        if(ImGui.menuItem(single?"删除事件":"删除所选事件","Del"))deleteSelectedEffects();
    }

    private void drawTimelineMenus() {
        timelineMenuHovered = false;
        if (ImGui.beginPopup("新增特效##create-context")) {
            if(dismissEditPopup){ImGui.closeCurrentPopup();ImGui.endPopup();return;}
            timelineMenuHovered = ImGui.isWindowHovered();
            for (EffectEditorLayout.Track track : layoutModel.tracks()) {
                if (!track.id.equals(contextTrackId)) continue;
                if (second && !EffectClips.libraryEntry(track.type)) {
                    ImGui.textDisabled("请在药水效果属性中设置结束方式");
                } else if (ImGui.menuItem(contextProperty==null?(second&&track.drawing()?"新建画面":"新增特效"):"新增属性关键帧")) {
                    EffectTypeDefinition definition = registry.find(track.type);
                    if (definition != null) {
                        addEffect(definition);
                    }
                }
                break;
            }
            if(second&&clipboard.matchesProperty(contextProperty)){
                for(int j=0;j<workingEffects.size();j++){
                    var owner=workingEffects.get(j);
                    if(!layoutModel.position(j).trackId.equals(contextTrackId)||contextBeat<=eventBeat(owner)
                            ||contextBeat>=StudioEdit.end(owner)||groupLocked(j))continue;
                    if(ImGui.menuItem("粘贴关键帧"))pasteFrame(j,contextBeat);
                    break;
                }
            }
            if(contextProperty==null&&clipboard.available()&&ImGui.menuItem("粘贴事件"))pasteEvents(contextBeat,contextTrackId);
            ImGui.endPopup();
        }
        if (ImGui.beginPopup("特效操作##event-context")) {
            if(dismissEditPopup){ImGui.closeCurrentPopup();ImGui.endPopup();return;}
            timelineMenuHovered = ImGui.isWindowHovered();
            if(protectedSelection()){
                ImGui.textDisabled("锁定轨道或组合 · 只读");ImGui.endPopup();return;
            }
            if (second && overlappingContext.size() > 1 && ImGui.beginMenu("选择重叠事件")) {
                for (int i : overlappingContext)
                    if (i < workingEffects.size()
                            && ImGui.menuItem(
                                    clipLabel(workingEffects.get(i))
                                            + " · "
                                            + formatBeatPosition(eventBeat(workingEffects.get(i)))
                                            + "##pick-"
                                            + i)) select(i);
                ImGui.endMenu();
            }
            if (second
                    && contextKeyEvent >= 0
                    && contextKeyEvent < workingEffects.size()
                    && EffectClipFrames.canAuthorKeys(
                            eventType(workingEffects.get(contextKeyEvent)))) {
                var d = workingEffects.get(contextKeyEvent);
                double start = eventBeat(d);
                boolean ok =
                        contextKeyBeat > start + 1e-8
                                && contextKeyBeat < start + EffectClips.span(d) - 1e-8
                                && ClipInspector.atBeat(d, contextKeyBeat - start, null) == null;
                ImGui.beginDisabled(!ok);
                if (ImGui.menuItem("在此处新增关键帧")) {
                    select(contextKeyEvent);
                    if (clipInspector.create(d, contextKeyBeat, this::rememberForUndo)) {
                        selectedIndices.clear();
                        cachedTimelineRows = null;
                        modified();
                    }
                }
                ImGui.endDisabled();
                ImGui.separator();
            }
            if(second)studioContextMenu();
            else{
                if (clipboard.available() && ImGui.menuItem("粘贴事件")) pasteEvents(contextBeat,contextTrackId);
                if (selectedIndices.size() > 1) {
                    if (ImGui.menuItem("复制选中特效")) copySelectedEffects();
                    if (ImGui.menuItem("删除选中特效")) deleteSelectedEffects();
                } else {
                    if (ImGui.menuItem("复制特效")) copySelectedEffects();
                    if (ImGui.menuItem("删除特效")) deleteSelected();
                }
            }
            ImGui.endPopup();
        }
        if (ImGui.beginPopup("轨道操作##track-context")) {
            if(dismissEditPopup){ImGui.closeCurrentPopup();ImGui.endPopup();return;}
            timelineMenuHovered = ImGui.isWindowHovered();
            if(second&&layoutModel.track(contextTrackId)!=null)trackTools(layoutModel.track(contextTrackId));
            ImGui.beginDisabled(rowProtected(contextTrackId));
            if (layoutModel.canCopyTrack(contextTrackId) && ImGui.menuItem("复制轨道"))
                copyTrack(contextTrackId);
            if (ImGui.menuItem("清空轨道")) {
                clearTrack(contextTrackId);
                showDeletionNotice("已清空轨道特效");
            }
            if (ImGui.menuItem("删除轨道")) pendingDeleteTrack = contextTrackId;
            ImGui.endDisabled();
            ImGui.endPopup();
        }
        if (pendingDeleteTrack != null && !ImGui.isPopupOpen("删除轨道确认")) ImGui.openPopup("删除轨道确认");
        if (ImGui.beginPopupModal("删除轨道确认", ImGuiWindowFlags.AlwaysAutoResize)) {
            if(dismissEditPopup){pendingDeleteTrack=null;ImGui.closeCurrentPopup();ImGui.endPopup();return;}
            timelineMenuHovered = ImGui.isWindowHovered();
            ImGui.text("是否删除轨道及其全部特效？");
            if (ImGui.button("删除")) {
                clearTrack(pendingDeleteTrack);
                layoutModel.removeTrack(pendingDeleteTrack);
                showDeletionNotice("已删除轨道及其特效");
                pendingDeleteTrack = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("取消")) {
                pendingDeleteTrack = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    private boolean timelinePopupOpen() {
        return ImGui.isPopupOpen(DURATION) || ImGui.isPopupOpen(StudioLibrary.SAVE_SELECTION) || ImGui.isPopupOpen("剪辑工具") || ImGui.isPopupOpen("波纹删除") || ImGui.isPopupOpen("新增特效##create-context") || ImGui.isPopupOpen("特效操作##event-context")
                || ImGui.isPopupOpen("轨道操作##track-context") || ImGui.isPopupOpen("删除轨道确认");
    }

    private void copyTrack(String trackId) {
        if (!layoutModel.canCopyTrack(trackId)) return;
        rememberForUndo();
        var groups=new HashMap<String,String>();
        for (EffectEditorLayout.Track track : layoutModel.tracks()) {
            if (!track.id.equals(trackId)) continue;
            EffectEditorLayout.Track copy = second&&track.drawing()?layoutModel.addPictureTrack():layoutModel.addTrack(track.type);
            int count = workingEffects.size();
            for (int index = 0; index < count; index++) {
                EffectEditorLayout.Position source = layoutModel.position(index);
                if (!source.trackId.equals(trackId)) continue;
                var cloned=second ? EffectClips.copy(workingEffects.get(index), chart, workingEffects) : workingEffects.get(index).deepCopy();
                if(second){
                    if(!parents.isEmpty())TextCompound.freshIds(cloned);
                    StudioEdit.detach(cloned);
                    if(cloned.has("editGroup"))cloned.addProperty("editGroup",groups.computeIfAbsent(StudioEdit.group(cloned),k->java.util.UUID.randomUUID().toString()));
                }
                EffectClips.detachCopy(cloned);workingEffects.add(cloned);
                layoutModel.addEvent(track.type, source.beat, source.denominator, copy.id);
                copyKeyframePositions(index, workingEffects.size() - 1);
            }
            modified();
            cachedTimelineRows = null;
            return;
        }
    }

    private void clearTrack(String trackId) {
        rememberForUndo();
        for (int index = workingEffects.size() - 1; index >= 0; index--) {
            if (!layoutModel.position(index).trackId.equals(trackId)) continue;
            workingEffects.remove(index);
            layoutModel.removeEvent(index);
            removeKeyframePositions(index);
        }
        selectedIndices.clear();clipInspector.blur();
        selectedIndex = -1;
        bufferIndex = Integer.MIN_VALUE;
        syncBuffers();
        modified();
        cachedTimelineRows = null;
    }

    public void requestClose(Runnable action) {
        confirmedCloseAction = action;
        closeRequested = true;
    }

    public void acceptSaveAndClose() { ImGui.closeCurrentPopup(); }

    private void drawCloseConfirmation() {
        if (closeRequested) {
            ImGui.openPopup("关闭特效编辑器");
            closeRequested = false;
        }
        boolean dismiss=dismissClose;
        dismissClose=false;
        if (ImGui.beginPopupModal("关闭特效编辑器", ImGuiWindowFlags.AlwaysAutoResize)) {
            if(dismiss){ImGui.closeCurrentPopup();ImGui.endPopup();return;}
            ImGui.text("存在未保存的修改。退出前要如何处理？");
            if (ImGui.button("保存并退出")) saveAndCloseAction.run();
            ImGui.sameLine();
            if (ImGui.button("丢弃并退出")) {
                ImGui.closeCurrentPopup();
                discardChanges();
                confirmedCloseAction.run();
            }
            ImGui.sameLine();
            if (ImGui.button("继续编辑")) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }
    }

    private double minimumZoomSpan() {
        return Math.min(1.0, 1.0 / (Math.max(1, chart.divisionsPerBeat) * timelineMaxBeat()));
    }

    private List<TimelineRow> buildTimelineRows() {
        if (cachedTimelineRows != null && cachedTimelineRevision == layoutModel.revision() && cachedSongDuration==chart.durationSeconds) return cachedTimelineRows;
        cachedSongDuration=chart.durationSeconds;
        List<TimelineRow> rows = new ArrayList<>();
        cachedTimelineMaxBeat = parents.isEmpty()?cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.canvas(chart,1):
                Math.max(1,EffectClips.span(parents.peek().clip())+EffectClips.number(TextCompound.info(parents.peek().clip()),"in",0));
        List<EffectEditorLayout.Track> orderedTracks = new ArrayList<>(layoutModel.tracks());
        orderedTracks.sort((left, right) -> {
            int order = Integer.compare(registry.orderOf(left.type),registry.orderOf(right.type));
            return second && order==0 ? Boolean.compare(left.drawing(),right.drawing()) : order;
        });
        Map<String, List<TimelineMarker>> markersByTrack = new HashMap<>();
        Map<String, Integer> firstEventByTrack = new HashMap<>();
        for (int eventIndex = 0; eventIndex < workingEffects.size(); eventIndex++) {
            String trackId = layoutModel.position(eventIndex).trackId;
            firstEventByTrack.putIfAbsent(trackId, eventIndex);
            appendTimelineMarkers(markersByTrack.computeIfAbsent(trackId, ignored -> new ArrayList<>()),
                    eventIndex, workingEffects.get(eventIndex));
        }
        int trackNumber = 0;
        String previousType = "";
        for (EffectEditorLayout.Track track : orderedTracks) {
            EffectTypeDefinition definition = registry.find(track.type);
            String groupLabel = second&&track.drawing()?CanvasPicture.NAME:definition == null ? track.type : definition.displayName();
            if (!groupLabel.equals(previousType)) {
                rows.add(new TimelineRow(groupLabel, groupLabel, -1, List.of(), true));
                previousType = groupLabel;
            }
            if(second&&track.categoryClosed)continue;
            List<TimelineMarker> markers = markersByTrack.get(track.id);
            if (markers == null) markers = List.of();
            else markers.sort(Comparator.comparingDouble(TimelineMarker::beat));
            int firstEvent = firstEventByTrack.getOrDefault(track.id, -1);
            String label =
                    ++trackNumber
                            + " · "
                            + groupLabel;
            if(second){
                if(track.alias!=null&&!track.alias.isBlank())label=trackNumber+" · "+track.alias;
                label=(track.locked?"[锁] ":"")+(muted.contains(track.id)?"[静] ":"")+(solo.contains(track.id)?"[独] ":"")+label;
            }
            var sortedMarkers = List.copyOf(markers);
            var spans =
                    second && !sortedMarkers.isEmpty() && EffectClips.SPANS.contains(track.type)
                            ? new EffectIntervalIndex(
                                    sortedMarkers.size(),
                                    i -> {
                                        var m = sortedMarkers.get(i);
                                        return m.beat()
                                                + EffectClips.span(
                                                        workingEffects.get(m.eventIndex()));
                                    })
                            : null;
            rows.add(new TimelineRow(track.id, label, firstEvent, sortedMarkers, false, spans));
            if(second&&track.expanded)addChildren(rows,track.id,sortedMarkers);
            for (TimelineMarker marker : markers) cachedTimelineMaxBeat = Math.max(cachedTimelineMaxBeat, marker.beat());
        }
        if(second)for(JsonObject event:workingEffects)cachedTimelineMaxBeat=Math.max(cachedTimelineMaxBeat,eventBeat(event)+EffectClips.span(event));
        if (timelineDragSnapshot != null) cachedTimelineMaxBeat = timelineDragMaximumBeat;
        cachedTimelineRows = List.copyOf(rows);
        cachedTimelineRevision = layoutModel.revision();
        return cachedTimelineRows;
    }

    private int timelineRowAt(List<TimelineRow> rows, int offset, float rowsTop, float mouseY) {
        float rowY = rowsTop;
        for (int index = offset; index < rows.size(); index++) {
            float rowHeight = timelineRowHeight(rows.get(index));
            if (mouseY >= rowY && mouseY < rowY + rowHeight) return index;
            rowY += rowHeight;
        }
        return -1;
    }
    private void appendTimelineMarkers(List<TimelineMarker> markers, int eventIndex, JsonObject event) {
        double alignedBeat = layoutModel.position(eventIndex).beat;
        markers.add(new TimelineMarker(eventIndex, -1, -1, alignedBeat, TimelineMarkerKind.EVENT));
        if (second || !event.has("animation") || !event.get("animation").isJsonObject()) return;
        JsonObject animation = event.getAsJsonObject("animation");
        if (!animation.has("channels") || !animation.get("channels").isJsonArray()) return;
        JsonArray channels = animation.getAsJsonArray("channels");
        for (int channelIndex = 0; channelIndex < channels.size(); channelIndex++) {
            JsonElement channelElement = channels.get(channelIndex);
            if (!channelElement.isJsonObject()) continue;
            JsonObject channel = channelElement.getAsJsonObject();
            if (!channel.has("keyframes") || !channel.get("keyframes").isJsonArray()) continue;
            JsonArray keyframes = channel.getAsJsonArray("keyframes");
            for (int keyframeIndex = 0; keyframeIndex < keyframes.size(); keyframeIndex++) {
                JsonElement keyframeElement = keyframes.get(keyframeIndex);
                if (!keyframeElement.isJsonObject()) continue;
                JsonObject keyframe = keyframeElement.getAsJsonObject();
                double beat = readJsonDouble(keyframe, "beat", eventBeat(event));
                markers.add(new TimelineMarker(eventIndex, channelIndex, keyframeIndex, Math.max(0.0, beat),
                        TimelineMarkerKind.KEYFRAME));
                keyframePosition(markers.get(markers.size() - 1));
            }
        }
    }

    private double timelineMaxBeat() {
        buildTimelineRows();
        return cachedTimelineMaxBeat;
    }

    private void updateTimelineMarkerBeat(TimelineMarker marker, double beat) {
        if (marker.eventIndex() < 0 || marker.eventIndex() >= workingEffects.size()) return;
        JsonObject event = workingEffects.get(marker.eventIndex());
        if (marker.kind() == TimelineMarkerKind.EVENT) {
            event.addProperty("beat", beat);
            layoutModel.move(marker.eventIndex(), eventType(event), beat);
            layoutModel.position(marker.eventIndex()).denominator = Math.max(1, Math.min(32, chart.divisionsPerBeat));
            if (marker.eventIndex() == selectedIndex) beatField.set(beat);
        } else if(second && event.has("frames")) {
            if(!clipInspector.shift(event,event.getAsJsonArray("frames").get(marker.keyframeIndex()).getAsJsonObject(),beat,()->{}))return;
        } else if (event.has("animation") && event.get("animation").isJsonObject()) {
            JsonObject animation = event.getAsJsonObject("animation");
            if (!animation.has("channels") || !animation.get("channels").isJsonArray()) return;
            JsonArray channels = animation.getAsJsonArray("channels");
            if (marker.channelIndex() < 0 || marker.channelIndex() >= channels.size()) return;
            JsonElement channelElement = channels.get(marker.channelIndex());
            if (!channelElement.isJsonObject()) return;
            JsonObject channel = channelElement.getAsJsonObject();
            if (!channel.has("keyframes") || !channel.get("keyframes").isJsonArray()) return;
            JsonArray keyframes = channel.getAsJsonArray("keyframes");
            if (marker.keyframeIndex() < 0 || marker.keyframeIndex() >= keyframes.size()) return;
            JsonElement keyframeElement = keyframes.get(marker.keyframeIndex());
            if (!keyframeElement.isJsonObject()) return;
            keyframeElement.getAsJsonObject().addProperty("beat", beat);
            keyframePosition(marker).beat = beat;
            keyframePosition(marker).denominator = Math.max(1, Math.min(32, chart.divisionsPerBeat));
        }
        modified();
        cachedTimelineRows = null;
    }

    private double snapPosition(double beat) {
        int denominator = Math.max(1, Math.min(32, chart.divisionsPerBeat));
        if(second&&!quantize)return Math.max(0,beat);
        return Math.max(0.0, Math.round(beat * denominator) / (double) denominator);
    }

    private double bookSnap(double raw,double fallback,double unit){
        double origin=offset();
        return audioWave.snapMark(chart,raw,fallback,unit,b->b+origin,b->b-origin);
    }
    private void seekRuler(double beat,double maxBeat,double unit){
        seekExact(bookSnap(beat,beat>=maxBeat?maxBeat:snapPosition(beat),unit),maxBeat);
    }

    private void seekTimelineBeat(double beat, double maxBeat) {
        maxBeat=Math.min(maxBeat,cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart));
        seekExact(beat>=maxBeat?maxBeat:snapPosition(Math.max(0.0,beat)),maxBeat);
    }
    private void seekExact(double beat,double maxBeat){
        maxBeat=Math.min(maxBeat,cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart));
        double target=Math.max(0,Math.min(maxBeat,beat));
        playhead[0] = (float) target;
        if (Double.isNaN(timelineLastSeekBeat) || Math.abs(timelineLastSeekBeat - target) > 0.0001) {
            seekAction.accept(Math.max(0,target+offset()));
            timelineLastSeekBeat = target;
        }
        status = "播放头已跳转到 " + formatBeatPosition(target);
    }

    private boolean isTimelineKeyboardTarget() {
        float mouseX = ImGui.getMousePosX();
        float mouseY = ImGui.getMousePosY();
        return timelineFocused || mouseX >= timelineBoundsLeft && mouseX <= timelineBoundsRight
                && mouseY >= timelineBoundsTop && mouseY <= timelineBoundsBottom;
    }

    private void selectAllEffects() {
        clipInspector.blur();
        selectedIndices.clear();
        for (int index = 0; index < workingEffects.size(); index++)selectedIndices.add(index);
        selectedIndex=selectedIndices.isEmpty()?-1:selectedIndices.iterator().next();
        syncBuffers();
        status = workingEffects.isEmpty() ? "没有可选中的特效事件" : "已全选特效事件";
    }

    private void keepPlayheadVisible(double maxBeat) {
        double span = Math.max(minimumZoomSpan(), timelineZoomMax - timelineZoomMin);
        double normalizedBeat = maxBeat <= 0.0 ? 0.0 : playhead[0] / maxBeat;
        if (normalizedBeat < timelineZoomMin) {
            timelineZoomMin = Math.max(0.0, normalizedBeat - span * 0.5);
            timelineZoomMax = timelineZoomMin + span;
        } else if (normalizedBeat > timelineZoomMax) {
            timelineZoomMax = Math.min(1.0, normalizedBeat + span * 0.5);
            timelineZoomMin = Math.max(0.0, timelineZoomMax - span);
        }
    }

    // Reconstruct world-space hits once on release: the visible pixel hit list omits scrolled-out rows.
    private List<TimelineHit> rectangleHits(float top,float left,float width,double lo,double hi){
        var hits=new ArrayList<TimelineHit>();
        double unit=width/(hi-lo);
        double from=lo+(Math.min(selectionStartX,selectionEndX)-left)/unit;
        double to=lo+(Math.max(selectionStartX,selectionEndX)-left)/unit;
        float y=top-timelineRowsHeight(0,timelineRowOffset);
        for(var row:buildTimelineRows()){
            float height=timelineRowHeight(row),mid=y+height*.5f;
            if(y>Math.max(selectionStartY,selectionEndY))break;
            y+=height;
            if(row.groupHeader()||y<Math.min(selectionStartY,selectionEndY))continue;
            for(var marker:row.markers()){
                if(marker.beat()>to)break;
                var d=workingEffects.get(marker.eventIndex());
                double end=marker.beat()+(marker.kind()==TimelineMarkerKind.EVENT?EffectClips.span(d):0);
                if(end<from)continue;
                hits.add(new TimelineHit(left+(float)((marker.beat()-lo)*unit),mid,marker,left+(float)((end-lo)*unit)));
                if(end==marker.beat()||!EffectClipFrames.canAuthorKeys(eventType(d)))continue;
                for(var e:indexedKeys(d).times().subMap(from-marker.beat(),true,to-marker.beat(),true).entrySet()){
                    double at=marker.beat()+e.getKey();
                    hits.add(new TimelineHit(left+(float)((at-lo)*unit),mid+6,
                            new TimelineMarker(marker.eventIndex(),0,e.getValue(),at,TimelineMarkerKind.KEYFRAME)));
                }
            }
        }
        return hits;
    }

    private void selectMarkersInRectangle(List<TimelineHit> hits) {
        clipInspector.blur();
        float selectionLeft = Math.min(selectionStartX, selectionEndX);
        float selectionTop = Math.min(selectionStartY, selectionEndY);
        float selectionRight = Math.max(selectionStartX, selectionEndX);
        float selectionBottom = Math.max(selectionStartY, selectionEndY);
        selectedIndices.clear();
        if(second&&hits.stream().filter(h->h.y()>=selectionTop&&h.y()<=selectionBottom)
                .map(h->h.marker().eventIndex()).distinct().limit(2).count()==1){
            for(var h:hits)if(h.marker().kind()==TimelineMarkerKind.KEYFRAME&&h.x()>=selectionLeft&&h.x()<=selectionRight&&h.y()>=selectionTop&&h.y()<=selectionBottom){
                if(clipInspector.focused(selectedEvent())&&selectedIndex!=h.marker().eventIndex())continue;
                selectedIndex=h.marker().eventIndex();
                var d=workingEffects.get(selectedIndex);
                var key=d.getAsJsonArray("frames").get(h.marker().keyframeIndex()).getAsJsonObject();
                if(!clipInspector.picked(d,key))clipInspector.pick(d,key,h.marker().channelIndex()>0,true);
            }
            if(clipInspector.focused(selectedEvent()))return;
        }
        for (TimelineHit hit : hits) {
            if (hit.endX() >= selectionLeft && hit.x() <= selectionRight
                    && hit.y() >= selectionTop && hit.y() <= selectionBottom) {
                selectedIndices.add(hit.marker().eventIndex());
            }
        }
        includeGroups();
        if (selectedIndices.isEmpty()) {
            selectedIndex = -1;
        } else {
            selectedIndex = selectedIndices.iterator().next();
        }
        bufferIndex = Integer.MIN_VALUE;
        syncBuffers();
    }

    private void handleCameraWheelOutsideTimeline() {
        if (inputLocked || RhythmcMakerClient.isEditorStageView() || ImGui.getIO().getWantCaptureMouse()) return;
        ImGuiIO io = ImGui.getIO();
        float wheel = io.getMouseWheel();
        if (Math.abs(wheel) <= 0.001f) return;
        float mouseX = ImGui.getMousePosX();
        float mouseY = ImGui.getMousePosY();
        boolean overTimeline = mouseX >= timelineBoundsLeft && mouseX <= timelineBoundsRight
                && mouseY >= timelineBoundsTop && mouseY <= timelineBoundsBottom;
        if (!overTimeline && viewport.contains(mouseX, mouseY)) {
            RhythmcMakerClient.adjustEffectEditorCameraHeight(-wheel);
            io.setMouseWheel(0.0f);
        }
    }

    private boolean isControlPressed() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) return false;
        long handle = client.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
    }

    private boolean isAltPressed() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) return false;
        long handle = client.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS;
    }

    private boolean isShiftPressed() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) return false;
        long handle = client.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }

    private int totalTimelineRows() {
        return cachedTimelineRows == null ? buildTimelineRows().size() : cachedTimelineRows.size();
    }

    private float timelineRowHeight(TimelineRow row) {
        return row.groupHeader()
                ? 21.0f
                : second ? row.eventIndex()==-2?26:heightFor(row.groupLabel(),row.spans()!=null?42:Math.max(TimelineDot.ROW, ImGui.getTextLineHeight() + 15)) : 24.0f;
    }

    private float timelineRowsHeight(int start, int end) {
        if (cachedTimelineRows == null) buildTimelineRows();
        float height = 0.0f;
        for (int index = Math.max(0, start); index < Math.min(end, cachedTimelineRows.size()); index++) {
            height += timelineRowHeight(cachedTimelineRows.get(index));
        }
        return height;
    }

    private int maxTimelineRowOffset() {
        int totalRows = totalTimelineRows();
        if (totalRows == 0 || timelineRowHeight(cachedTimelineRows.get(totalRows - 1)) > timelineAvailableRowsHeight + 0.01f) return 0;
        return totalRows - 1;
    }

    private float timelineScrollBarTop(float top, float bottom) {
        float contentHeight = Math.max(1.0f, timelineRowsHeight(0, totalTimelineRows()));
        float trackHeight = Math.max(1.0f, bottom - top);
        float thumbHeight = Math.max(24.0f, trackHeight * Math.min(1.0f, timelineAvailableRowsHeight / contentHeight));
        float travel = Math.max(0.0f, trackHeight - thumbHeight);
        float progress = maxTimelineRowOffset() == 0 ? 0.0f : timelineRowOffset / (float) maxTimelineRowOffset();
        return top + travel * progress;
    }

    private void moveTimelineScrollBar(float mouseY, float top, float bottom) {
        float contentHeight = Math.max(1.0f, timelineRowsHeight(0, totalTimelineRows()));
        float trackHeight = Math.max(1.0f, bottom - top);
        float thumbHeight = Math.max(24.0f, trackHeight * Math.min(1.0f, timelineAvailableRowsHeight / contentHeight));
        float travel = Math.max(1.0f, trackHeight - thumbHeight);
        float target = Math.max(0.0f, Math.min(travel, mouseY - timelineScrollBarDragOffset - top));
        timelineRowOffset = (int) Math.round(target / travel * maxTimelineRowOffset());
    }

    private float timelineRight(float timelineLeft, float timelineWidth) {
        return timelineLeft + timelineWidth;
    }

    private void zoomTimelineAt(float mouseX, float timelineLeft, float timelineWidth, float wheel) {
        double focus = clamp01((mouseX - timelineLeft) / Math.max(1.0f, timelineWidth));
        double currentSpan = Math.max(minimumZoomSpan(), timelineZoomMax - timelineZoomMin);
        double nextSpan = Math.max(minimumZoomSpan(), Math.min(1.0, currentSpan * (wheel > 0.0f ? 0.8 : 1.25)));
        double focusBeat = timelineZoomMin + focus * currentSpan;
        timelineZoomMin = Math.max(0.0, Math.min(1.0 - nextSpan, focusBeat - focus * nextSpan));
        timelineZoomMax = timelineZoomMin + nextSpan;
    }

    private void moveTimelineRange(float mouseX, float timelineLeft, float timelineWidth) {
        double centre = clamp01((mouseX - timelineLeft) / Math.max(1.0f, timelineWidth));
        double span = Math.max(minimumZoomSpan(), timelineZoomMax - timelineZoomMin);
        timelineZoomMin = Math.max(0.0, Math.min(1.0 - span, centre - span * 0.5));
        timelineZoomMax = timelineZoomMin + span;
    }

    private TimelineHit findTimelineHit(float mouseX, float mouseY, List<TimelineHit> hits) {
        TimelineHit key = null;
        float nearest = 7.5f;
        for (var h : hits)
            if (second && h.marker().kind() == TimelineMarkerKind.KEYFRAME) {
                float delta = (float) Math.hypot(mouseX - h.x(), mouseY - h.y());
                if (delta < nearest) {
                    nearest = delta;
                    key = h;
                }
            }
        if (key != null) return key;
        TimelineHit closest = null;
        float closestDistance = Float.POSITIVE_INFINITY;
        for (TimelineHit hit : hits) {
            float dx = Math.max(hit.x()-mouseX, Math.max(0,mouseX-hit.endX()));
            float dy = hit.y() - mouseY;
            float distance = (float) Math.sqrt(dx * dx + dy * dy);
            if (distance > (second && hit.dot() ? TimelineDot.HIT : hit.endX()>hit.x()?17:11)) continue;
            if (distance < closestDistance || second && distance == closestDistance && hit.dot()
                    && selectedIndices.contains(hit.marker().eventIndex())) {
                closest = hit;
                closestDistance = distance;
            }
        }
        return closest;
    }

    private static float timelineBeatToX(double beat, double minBeat, double maxBeat, float left, float width) {
        if (maxBeat <= minBeat) return left;
        double amount = (beat - minBeat) / (maxBeat - minBeat);
        return left + (float) (Math.max(0.0, Math.min(1.0, amount)) * width);
    }

    private static double timelineXToBeat(float x, float left, float width, double minBeat, double maxBeat) {
        double amount = clamp01((x - left) / Math.max(1.0f, width));
        return minBeat + amount * (maxBeat - minBeat);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static double readJsonDouble(JsonObject object, String name, double fallback) {
        try {
            if (!object.has(name) || !object.get(name).isJsonPrimitive()) return fallback;
            double value = object.get(name).getAsDouble();
            return Double.isFinite(value) ? value : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private record TimelineHit(float x, float y, TimelineMarker marker,float endX) {
        TimelineHit(float x,float y,TimelineMarker marker){this(x,y,marker,x);}
        boolean dot() { return x == endX && marker.kind() == TimelineMarkerKind.EVENT; }

    }

    private void createAtCursor(TimelineHit hit) {
        if (hit != null) {
            var marker = hit.marker();
            int index = marker.eventIndex();
            if(groupLocked(index)){showDeletionNotice("轨道或组合已锁定");return;}
            select(index);
            if (!second) return;
            var d = workingEffects.get(index);
            if (marker.kind() == TimelineMarkerKind.KEYFRAME) {
                clipInspector.focus(d, d.getAsJsonArray("frames").get(marker.keyframeIndex()).getAsJsonObject());
                selectedIndices.clear();
            } else if (!hit.dot()) createFrame(index,contextBeat);
            return;
        }
        for (var track : layoutModel.tracks()) if (track.id.equals(contextTrackId)) {
            var definition = registry.find(track.type);
            if (definition != null && (!second || EffectClips.libraryEntry(track.type))) addEffect(definition);
            break;
        }
    }

    // Only evaluated when inserting a time key. Replay the same official time segments as the stage.
    private long incomingTime(JsonObject clip) {
        var times = new ArrayList<JsonObject>();
        for (var d : EffectClips.read(chart,false))
            if ("TIME".equals(eventType(d)) && eventBeat(d) < eventBeat(clip)) times.add(d);
        for (var d : workingEffects)
            if ("TIME".equals(eventType(d)) && eventBeat(d) < eventBeat(clip)) times.addAll(EffectClips.compile(chart,d));
        times.sort(java.util.Comparator.comparingDouble(d -> eventBeat(d)));
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        long origin = switch (java.util.Objects.toString(chart.initialTime,"").trim()) {
            case "日出" -> 0;
            case "正午" -> 6000;
            case "日落" -> 12000;
            case "午夜" -> 18000;
            default -> {
                try { yield Long.parseLong(chart.initialTime); }
                catch (NumberFormatException ignored) { yield mc == null || mc.world == null ? 6000 : mc.world.getTimeOfDay(); }
            }
        };
        for (int i=0;i<times.size();i++) {
            var d = times.get(i);
            var p = d.getAsJsonObject("properties");
            double duration = readJsonDouble(p,"durationBeats",0);
            double elapsed = eventBeat(i+1<times.size()?times.get(i+1):clip)-eventBeat(d);
            long target = (long)readJsonDouble(p,"time",origin);
            origin = duration<=0 ? target : cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TimeFade.at(origin,target,
                    cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TimeFade.Direction.parse(
                            p.has("direction") ? p.get("direction").getAsString() : "CLOCKWISE"),elapsed/duration);
        }
        return cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TimeFade.wrap(origin);
    }

    private void createFrame(int index, double beat) {
        if(groupLocked(index))return;
        var d = workingEffects.get(index);
        double at = beat - eventBeat(d);
        if (at <= 1e-8 || at >= EffectClips.span(d) - 1e-8) return;
        if (!EffectClipFrames.canAuthorKeys(eventType(d))) { showDeletionNotice("此特效不支持关键帧"); return; }
        var existing = ClipInspector.atBeat(d,at,null);
        if (existing != null) clipInspector.focus(d,existing);
        else if (clipInspector.create(d,beat,this::rememberForUndo)) modified();
        else return;
        selectedIndices.clear(); cachedTimelineRows = null;
    }

    private void addEffect(EffectTypeDefinition definition) {
        if(!parents.isEmpty()&&!TextCompound.TEXT.equals(definition.eventType()))return;
        if(layoutModel.locked(contextTrackId)){showDeletionNotice("轨道已锁定");return;}
        if(second&&contextProperty!=null){
            for(int i=0;i<workingEffects.size();i++){
                var d=workingEffects.get(i);
                if(!contextTrackId.equals(layoutModel.position(i).trackId)||eventBeat(d)>=contextBeat||StudioEdit.end(d)<=contextBeat)continue;
                select(i);
                if(protectedSelection())return;
                var here=ClipInspector.atBeat(d,contextBeat-eventBeat(d),contextProperty);
                if(here==null){
                    if(!clipInspector.insert(d,contextProperty,contextBeat,this::rememberForUndo))return;
                    here=ClipInspector.atBeat(d,contextBeat-eventBeat(d),contextProperty);
                    modified();cachedTimelineRows=null;
                }
                clipInspector.pick(d,here,true,false);selectedIndices.clear();return;
            }
            showDeletionNotice("属性关键帧必须落在长条内部");return;
        }
        double length = Math.min(2,cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart)-contextBeat);
        if(length< -1e-7){showDeletionNotice("超出歌曲末尾");return;}
        for (int i = 0; i < workingEffects.size(); i++) {
            var pos = layoutModel.position(i);
            if (!pos.trackId.equals(contextTrackId)) continue;
            var d = workingEffects.get(i);
            if (Math.abs(pos.beat - contextBeat) < 1e-8) { select(i); return; }
            if (second && pos.beat < contextBeat && contextBeat < pos.beat + EffectClips.span(d)) {
                select(i); createFrame(i, contextBeat); return;
            }
            if (pos.beat > contextBeat) length = Math.min(length, pos.beat-contextBeat);
        }
        if (second && EffectClips.SPANS.contains(definition.eventType()) && length + 1e-8 < 1d / chart.divisionsPerBeat) {
            showDeletionNotice("间距不足一个分拍"); return;
        }
        if (!layoutModel.canPlaceNew(definition.eventType(), Math.max(0, contextBeat))) {
            status = "此类型只有一条轨道，当前拍点已有事件或轨道尚未创建";
            return;
        }
        if(second&&parents.isEmpty()&&layoutModel.track(contextTrackId)!=null&&layoutModel.track(contextTrackId).drawing()){
            double at=contextBeat;String target=contextTrackId;
            pendingScope=()->openPicture(-1,at,target);
            return;
        }
        rememberForUndo();
        JsonObject event = new JsonObject();
        event.addProperty("eventType", definition.eventType());
        event.addProperty("beat", Math.max(0.0, contextBeat));
        List<JsonObject> idContext = new ArrayList<>(workingEffects); if(chart.effects!=null) idContext.addAll(chart.effects);
        JsonObject properties = cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec.getInstance()
                .createDefaults(definition.eventType(), idContext);
        event.add("properties", properties);
        if (second) {
            EffectClips.initialize(event, chart, workingEffects);
            if (event.has("span")) event.addProperty("span",length);
            if ("TITLE".equals(definition.eventType())) StudioEdit.fitFade(chart,event);
            if ("HIDE_NOTES".equals(definition.eventType()))
                properties.add("noteTypes",com.google.gson.JsonParser.parseString("[\"TAP\",\"LOOK\",\"HOLD\",\"DODGE\"]"));
        }
        if(!parents.isEmpty())TextCompound.freshIds(event);
        EffectClips.detachCopy(event);
        workingEffects.add(event);
        layoutModel.addEvent(definition.eventType(), eventBeat(event), chart.divisionsPerBeat, contextTrackId);
        modified();
        cachedTimelineRows = null;
        select(workingEffects.size() - 1);
        status = "已新增 " + definition.displayName();
    }

    private void showDeletionNotice(String message) {
        deletionNotice = message;
        deletionNoticeUntil = System.nanoTime() + 2_600_000_000L;
    }

    private void drawDeletionNotice(float width) {
        if (deletionNotice == null || System.nanoTime() >= deletionNoticeUntil) return;
        ImGui.calcTextSize(toolbarTextSize, deletionNotice);
        float left = Math.max(8, timelineBoundsRight - toolbarTextSize.x - 30);
        float top = timelineBoundsTop + 4;
        var foreground = ImGui.getForegroundDrawList();
        foreground.addRectFilled(left, top, left + toolbarTextSize.x + 22, top + 30, 0xff443323, 7);
        foreground.addText(left + 10, top + 6, 0xfff9e5bb, deletionNotice);
    }

    private void deleteSelected() {
        if(protectedSelection())return;
        JsonObject event = selectedEvent();
        if (event == null || registry.find(eventType(event)) == null) return;
        rememberForUndo();
        int deletedIndex = selectedIndex;
        workingEffects.remove(deletedIndex);
        layoutModel.removeEvent(deletedIndex);
        removeKeyframePositions(deletedIndex);
        List<Integer> remainingSelection = new ArrayList<>();
        for (int index : selectedIndices) {
            if (index != deletedIndex) remainingSelection.add(index > deletedIndex ? index - 1 : index);
        }
        selectedIndices.clear();
        selectedIndices.addAll(remainingSelection);
        bufferIndex = Integer.MIN_VALUE;
        selectedIndex = selectedIndices.isEmpty() ? -1 : selectedIndices.iterator().next();
        modified();
        cachedTimelineRows = null;
        syncBuffers();
        showDeletionNotice("已删除特效：" + registry.find(eventType(event)).displayName());
    }

    private void cutSelection(){
        if(protectedSelection()){showDeletionNotice("选区包含锁定轨道，未剪切");return;}
        if(clipInspector.focused(selectedEvent())){
            copySelectedEffects();
            if(clipInspector.removeFrame(selectedEvent(),this::rememberForUndo)){
                modified();cachedTimelineRows=null;select(selectedIndex);showDeletionNotice("已剪切关键帧");
            }
        }else if(!selectedIndices.isEmpty()){
            int count=selectedIndices.size();
            copySelectedEffects();
            deleteSelectedEffects();
            showDeletionNotice("已剪切 "+count+" 个事件");
        }
    }

    private void copySelectedEffects() {
        if (second && clipInspector.focused(selectedEvent())) {
            clipboard.copyKeys(selectedEvent(),clipInspector.selection());
            showDeletionNotice("已复制关键帧");
        } else if (!selectedIndices.isEmpty()) {
            clipboard.copy(chart,workingEffects,layoutModel,selectedIndices,keyframePositions);
            showDeletionNotice("已复制 " + selectedIndices.size() + " 个事件");
        }
    }

    private void pasteFrame(int index, double beat) {
        if(groupLocked(index))return;
        if (index < 0 || index >= workingEffects.size()) return;
        var d = workingEffects.get(index);
        try {
            var keys = clipboard.pasteFrame(chart,d,beat,this::rememberForUndo);
            select(index); clipInspector.selectPasted(d,keys);
            selectedIndices.clear(); cachedTimelineRows = null; modified();
            showDeletionNotice("已粘贴关键帧");
        } catch (IllegalArgumentException invalid) { showDeletionNotice(invalid.getMessage()); }
    }

    private void pasteEvents(double target, String row) {pasteEvents(clipboard,target,row);}
    private void pasteEvents(EffectClipboard source,double target,String row){
        try {
            applyPaste(source.plan(chart,workingEffects,layoutModel,target,row));
        }catch(RuntimeException invalid){showDeletionNotice("未粘贴："+invalid.getMessage());}
    }
    private void applyPaste(EffectClipboard.Paste plan){
            if(!parents.isEmpty())try{
                for(var d:plan.events()){
                    TextCompound.validate(d,parents.size());TextCompound.freshIds(d);
                }
            }catch(RuntimeException invalid){showDeletionNotice(invalid.getMessage());return;}
            rememberForUndo();
            int first = workingEffects.size();
            workingEffects.addAll(plan.events());
            layoutModel.restore(plan.layout());
            keyframePositions.addAll(plan.keys());
            select(first);
            for (int i = first+1; i < workingEffects.size(); i++) selectedIndices.add(i);
            cachedTimelineRows = null; modified();
            showDeletionNotice("已粘贴 " + plan.events().size() + " 个事件");
    }

    private void deleteSelectedEffects() {
        if(protectedSelection())return;
        if (selectedIndices.isEmpty()) return;
        rememberForUndo();
        List<Integer> indices = new ArrayList<>(selectedIndices);
        indices.sort(java.util.Collections.reverseOrder());
        int before = workingEffects.size();
        for (int index : indices) {
            if (index < 0 || index >= workingEffects.size()) continue;
            workingEffects.remove(index);
            layoutModel.removeEvent(index);
            removeKeyframePositions(index);
        }
        selectedIndices.clear();
        selectedIndex = -1;
        modified();
        cachedTimelineRows = null;
        syncBuffers();
        int removed = before - workingEffects.size();
        if (removed > 0) showDeletionNotice("已删除 " + removed + " 个选中特效");
    }

    private void select(int index) {
        clipInspector.blur();
        if (chart == null || index < 0 || index >= workingEffects.size()) return;
        if(second && selectedIndex!=index)cachedTimelineRows=null;
        selectedIndex = index;
        selectedIndices.clear();
        selectedIndices.add(index);
        includeGroups();
        syncBuffers();
    }

    private static int firstMarkerAtOrAfter(List<TimelineMarker> markers, double beat) {
        int low = 0;
        int high = markers.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (markers.get(middle).beat() < beat) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private void toggleSelection(int index) {
        clipInspector.blur();
        if (chart == null || index < 0 || index >= workingEffects.size()) return;
        if (selectedIndices.contains(index)) {
            String group=second?StudioEdit.group(workingEffects.get(index)):"";
            if(group.isEmpty())selectedIndices.remove(index);
            else selectedIndices.removeIf(i->group.equals(StudioEdit.group(workingEffects.get(i))));
            if (!selectedIndices.contains(selectedIndex)) {
                selectedIndex = selectedIndices.isEmpty() ? -1 : selectedIndices.iterator().next();
            }
        } else {
            selectedIndices.add(index);
            includeGroups();
            selectedIndex = index;
        }
        bufferIndex = Integer.MIN_VALUE;
        syncBuffers();
    }

    private void syncBuffers() {
        JsonObject event = selectedEvent();
        String type = event == null ? "" : eventType(event);
        if (selectedIndex == bufferIndex && type.equals(bufferType)) return;
        bufferIndex = selectedIndex;
        bufferType = type;
        beatField.set(event == null ? 0.0 : eventBeat(event));
    }

    private void syncEventFromBuffers() {
        JsonObject event = selectedEvent();
        if (event == null || registry.find(eventType(event)) == null) return;
        event.addProperty("beat", Math.max(0.0, beatField.get()));
    }

    private JsonObject selectedEvent() {
        return chart == null || selectedIndex < 0 || selectedIndex >= workingEffects.size() ? null : workingEffects.get(selectedIndex);
    }

    private double selectedBeat() {
        JsonObject event = selectedEvent();
        return event == null ? 0.0 : eventBeat(event);
    }

    private static String eventType(JsonObject event) {
        return event == null
                ? ""
                : cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec
                        .getInstance()
                        .type(event);
    }

    private static double eventBeat(JsonObject event) {
        try {
            double value =
                    event != null && event.has("beat") ? event.get("beat").getAsDouble() : 0.0;
            return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
        }
        catch (RuntimeException ignored) { return 0.0; }
    }

    private static JsonElement readElement(JsonObject event, String name) {
        if (event == null) return null;
        if (event.has(name)) return event.get(name);
        if (event.has("properties") && event.get("properties").isJsonObject())
            return event.getAsJsonObject("properties").get(name);
        return null;
    }

    private static String readString(JsonObject event, String name, String fallback) {
        try { JsonElement element = readElement(event, name); return element != null && element.isJsonPrimitive() ? displayText(element.getAsString()) : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static String displayText(JsonElement element) {
        return element == null ? "" : displayText(element.toString());
    }

    private static String displayText(String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder result = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == '\0' || Character.isISOControl(character) && character != '\n' && character != '\t') {
                result.append('\uFFFD');
            } else if (Character.isHighSurrogate(character)) {
                if (index + 1 < value.length() && Character.isLowSurrogate(value.charAt(index + 1))) {
                    result.append(character).append(value.charAt(++index));
                } else {
                    result.append('\uFFFD');
                }
            } else if (Character.isLowSurrogate(character)) {
                result.append('\uFFFD');
            } else {
                result.append(character);
            }
        }
        return result.toString();
    }

    private static double readDouble(JsonObject event, String name, double fallback) {
        try { JsonElement element = readElement(event, name); return element != null && element.isJsonPrimitive() ? element.getAsDouble() : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static boolean readBoolean(JsonObject event, String name, boolean fallback) {
        try { JsonElement element = readElement(event, name); return element != null && element.isJsonPrimitive() ? element.getAsBoolean() : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static String readIntegerArrayText(JsonObject event, String name) {
        JsonElement element = readElement(event, name);
        if (element == null || !element.isJsonArray()) return "";
        StringBuilder result = new StringBuilder();
        for (JsonElement value : element.getAsJsonArray()) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) continue;
            if (result.length() > 0) result.append(", ");
            result.append(value.getAsInt());
        }
        return result.toString();
    }

    private static JsonArray parseIntegerArray(String value) {
        JsonArray result = new JsonArray();
        if (value == null || value.isBlank()) return result;
        for (String trackValue : value.split("[,\\s]+")) {
            if (trackValue.isBlank()) continue;
            try { result.add(Integer.parseInt(trackValue)); }
            catch (NumberFormatException ignored) { }
        }
        return result;
    }

    private static float[] readColor(JsonObject event, String name) {
        int packed = readColorValue(readElement(event, name), 0x66CCFF);
        return new float[] { ((packed >> 16) & 255) / 255.0f, ((packed >> 8) & 255) / 255.0f, (packed & 255) / 255.0f, 1.0f };
    }

    private static int readColorValue(JsonElement element, int fallback) {
        try {
            if (element == null || !element.isJsonPrimitive()) return fallback;
            if (element.getAsJsonPrimitive().isNumber()) return element.getAsInt();
            String value = element.getAsString().trim();
            if (value.isBlank()) return fallback;
            String normalized = value.toUpperCase(Locale.ROOT);
            return switch (normalized) {
                case "RED" -> 0xFF0000;
                case "GREEN" -> 0x00FF00;
                case "BLUE" -> 0x0000FF;
                case "YELLOW" -> 0xFFFF00;
                case "WHITE" -> 0xFFFFFF;
                case "BLACK" -> 0x000000;
                case "PURPLE" -> 0x800080;
                case "CYAN" -> 0x00FFFF;
                case "ORANGE" -> 0xFFA500;
                default ->
                        Integer.decode(value.startsWith("#") ? "0x" + value.substring(1) : value);
            };
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int packColor(float[] value) {
        int red = Math.max(0, Math.min(255, Math.round(value[0] * 255.0f)));
        int green = Math.max(0, Math.min(255, Math.round(value[1] * 255.0f)));
        int blue = Math.max(0, Math.min(255, Math.round(value[2] * 255.0f)));
        return red << 16 | green << 8 | blue;
    }

    private static void writeProperty(JsonObject event, String name, String value) { propertyTarget(event, name).addProperty(name, value); }
    private static void writeProperty(JsonObject event, String name, int value) { propertyTarget(event, name).addProperty(name, value); }
    private static void writeProperty(JsonObject event, String name, double value) { propertyTarget(event, name).addProperty(name, value); }
    private static void writeProperty(JsonObject event, String name, boolean value) { propertyTarget(event, name).addProperty(name, value); }
    private static void writeProperty(JsonObject event, String name, JsonArray value) { propertyTarget(event, name).add(name, value); }
    private static JsonObject propertyTarget(JsonObject event, String name) {
        if (event.has(name)) return event;
        if (event.has("properties") && event.get("properties").isJsonObject())
            return event.getAsJsonObject("properties");
        return event;
    }

    private String chartTitle() {
        return chart.title == null || chart.title.isBlank() ? "未命名谱面" : chart.title;
    }
    private static String format(double value) { return String.format(Locale.ROOT, "%.2f", value); }

    private String formatBeatPosition(double beat) {
        if(!parents.isEmpty())return String.format(Locale.ROOT,"片段 %.3f beat",beat);
        return new EffectEditorLayout.Position(
                        "", Math.max(0.0, beat), chart == null ? 1 : chart.divisionsPerBeat)
                .label();
    }

    private int inferDenominator(double beat) {
        int preferred = Math.max(1, Math.min(32, chart.divisionsPerBeat));
        if (Math.abs(beat * preferred - Math.rint(beat * preferred)) < 1.0e-8) return preferred;
        for (int denominator = 1; denominator <= 32; denominator++) {
            if (Math.abs(beat * denominator - Math.rint(beat * denominator)) < 1.0e-8) return denominator;
        }
        return preferred;
    }

    private EffectEditorLayout.KeyframePosition keyframePosition(TimelineMarker marker) {
        for (EffectEditorLayout.KeyframePosition position : keyframePositions) {
            if (position.eventIndex == marker.eventIndex() && position.channelIndex == marker.channelIndex()
                    && position.keyframeIndex == marker.keyframeIndex()) return position;
        }
        EffectEditorLayout.KeyframePosition position = new EffectEditorLayout.KeyframePosition(marker.eventIndex(),
                marker.channelIndex(), marker.keyframeIndex(), marker.beat(), inferDenominator(marker.beat()));
        keyframePositions.add(position);
        return position;
    }

    private void copyKeyframePositions(int sourceIndex, int targetIndex) {
        for (EffectEditorLayout.KeyframePosition position : List.copyOf(keyframePositions)) {
            if (position.eventIndex != sourceIndex) continue;
            keyframePositions.add(new EffectEditorLayout.KeyframePosition(targetIndex, position.channelIndex,
                    position.keyframeIndex, position.beat, position.denominator));
        }
    }

    private void removeKeyframePositions(int eventIndex) {
        keyframePositions.removeIf(position -> position.eventIndex == eventIndex);
        for (EffectEditorLayout.KeyframePosition position : keyframePositions) {
            if (position.eventIndex > eventIndex) position.eventIndex--;
        }
    }

    private static String fractionText(double value) {
        int bestNumerator = 0;
        int bestDenominator = 1;
        double bestError = Math.abs(value);
        for (int denominator = 1; denominator <= 32; denominator++) {
            int numerator = (int) Math.round(value * denominator);
            double error = Math.abs(value - numerator / (double) denominator);
            if (error < bestError - 1.0e-9 || (Math.abs(error - bestError) <= 1.0e-9 && denominator < bestDenominator)) {
                bestNumerator = numerator;
                bestDenominator = denominator;
                bestError = error;
            }
        }
        if (bestDenominator == 1) return Integer.toString(bestNumerator);
        return bestNumerator + "/" + bestDenominator;
    }

    private Double parseBeatPosition(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.trim().toLowerCase(Locale.ROOT).replace("beat", "").replace(" ", "");
        int suffix = value.indexOf('(');
        if (suffix >= 0) value = value.substring(0, suffix);
        double divisions = Math.max(1.0, Math.min(32.0, chart == null ? 1.0 : chart.divisionsPerBeat));
        try {
            int plus = value.indexOf('+');
            if (plus >= 0) {
                int beatIndex = Integer.parseInt(value.substring(0, plus));
                double position = beatIndex - 1 + parseFraction(value.substring(plus + 1));
                return beatIndex >= 1 && Double.isFinite(position) && position >= 0.0 ? position : null;
            }
            return null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Integer parsePositionDenominator(String raw) {
        int slash = raw.lastIndexOf('/');
        if (slash < 0) return null;
        try {
            int denominator = Integer.parseInt(raw.substring(slash + 1).trim());
            return denominator >= 1 && denominator <= 32 ? denominator : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static double parseFraction(String value) {
        int slash = value.indexOf('/');
        if (slash < 1 || slash == value.length() - 1) return Double.parseDouble(value);
        double numerator = Double.parseDouble(value.substring(0, slash));
        double denominator = Double.parseDouble(value.substring(slash + 1));
        if (!Double.isFinite(numerator) || !Double.isFinite(denominator) || denominator == 0.0)
            throw new NumberFormatException("invalid fraction");
        return numerator / denominator;
    }
}
