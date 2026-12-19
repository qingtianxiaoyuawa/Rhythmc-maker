package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.NoteWorkspacePackets;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import com.google.gson.Gson;
import imgui.ImGui;
import imgui.flag.*;
import imgui.type.*;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.Perspective;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

final class NoteWorkspaceScreen extends Screen implements TrackPreviewScreen {
    private static final Gson JSON=new Gson();
    private static final String TRACKS="轨道列表##notes-tracks", INSPECTOR="音符属性##notes-inspector", TIMELINE="音符时间轴##notes-timeline";
    private final EffectPreviewViewport viewport=new EffectPreviewViewport();
    private final NoteLaneTimeline lane=new NoteLaneTimeline();
    private final Set<String> selected=new LinkedHashSet<>();
    private final List<Note> incoming=new ArrayList<>();
    private Map<String,Item> byId=Map.of(); private List<Item> items=List.of();
    private final Map<String,Form> forms=new HashMap<>();
    private final ImDouble[] offsets=values(0,0,0), factors=values(0,0,0,0,0,0);
    private final ImDouble pitch=new ImDouble(RhythmcMakerClient.getPlaybackPitchPercent());
    private Perspective perspective; private float fov; private double cameraX,cameraZ,height=79,beat,total=1;
    private String chartId, message="正在读取当前轨道…"; private int track=-1; private long revision=-1;
    private final NoteSelectionView selectionView=new NoteSelectionView();
    private final NoteWorkspaceView view=new NoteWorkspaceView();
    private record Pending(UUID token,Action action,String body,Edit edit,Plan plan,NoteGestureHistory historyBefore) {}
    private final ArrayDeque<Pending> pending=new ArrayDeque<>(), replay=new ArrayDeque<>();
    private final Map<Integer,NoteGestureHistory> histories=new HashMap<>();
    private record Draft(Action action, Edit edit) {}
    private Plan gesture;
    private Draft gestureDraft;
    private boolean confirmClose, closeDialogThisFrame;
    private boolean fetching, closeAfter;
    private String rejection="";
    private long gestureVersion, sentAt;
    private double lastLocalMs, lastAckMs;
    private final ImString batchDelay = new ImString(48);
    private String batchEntranceState = "混合";
    private long selectionGeneration=-1; private Set<String> boundsIds=Set.of();private double[][] bounds;
    private NoteGestureHistory history(){return histories.computeIfAbsent(track,k->new NoteGestureHistory());}
    private UUID request; private long deadline; private boolean cameraDrag, spaceDown, timelineFocused;

    NoteWorkspaceScreen(){super(Text.literal("音符编辑器"));}
    private static ImDouble[] values(double... defaults){return Arrays.stream(defaults).mapToObj(ImDouble::new).toArray(ImDouble[]::new);}
    private static double[] read(ImDouble[] fields){return Arrays.stream(fields).mapToDouble(ImDouble::get).toArray();}
    private static Edit operation(Collection<String> ids,double shift){return new Edit(List.copyOf(ids),0,0,0,0,shift,null,null,0,false);}
    private boolean waiting(){return fetching || revision<0 || (TrackEditorClient.busy() && pending.isEmpty());}
    private int divisions(){return TrackEditorClient.state==null?1:Math.max(1,TrackEditorClient.state.divisions());}
    @Override protected void init(){if(perspective==null){perspective=client.options.getPerspective();fov=client.options.getFov().getValue();}client.options.setPerspective(Perspective.FIRST_PERSON);}
    @Override public double idleCameraBeat(){return beat;}
    @Override public Vec3d cameraPosition(double b){var pos=new Vec3d(cameraX,height,PlaybackCoordinates.editorWorldZAtBeat(ClientChartAccess.activeChart(),b)+cameraZ);
        if(revision>=0 && chartId!=null)selectionView.sync(client,chartId,view,selected,gesture,gestureVersion,lane.dragOffset(),pos,fov);
        return pos;}
    @Override public float previewFov(){return fov;}
    @Override public void presentPreview(MinecraftClient client){viewport.present(client);}

    private long tempoSeen;
    @Override public void tick(){
        if(client==null||!RhythmcMakerClient.canEditTracks(client)||chartId!=null&&!TrackEditorClient.matches(client,chartId)){super.close();return;}
        var state=TrackEditorClient.state; if(state==null)return;
        if(track!=state.active() || !state.chart().equals(chartId)){
            if(TrackEditorClient.busy())return;
            if(!pending.isEmpty()) reject("轨道已变化，未确认修改已撤回",false);
            selectionView.close();chartId=state.chart();track=state.active();revision=-1;request=null;selected.clear();forms.clear();items=List.of();byId=Map.of();lane.cancel();lane.reset(items);
            tempoSeen = TrackEditorClient.tempoEpoch;
            fetch();
            return;
        }
        if (tempoSeen != TrackEditorClient.tempoEpoch
                && !TrackEditorClient.busy()
                && request == null
                && pending.isEmpty()) {
            tempoSeen = TrackEditorClient.tempoEpoch;
            revision = -1;
            resetGesture();
            forms.clear();
            selectionView.close();
            fetch();return;
        }
        if(request!=null&&System.nanoTime()>deadline){
            // A paged projection can legitimately take longer; never blindly resubmit an unacknowledged gesture.
            if(!fetching && TrackEditorClient.busy())deadline=System.nanoTime()+45_000_000_000L;
            else {boolean refresh=!fetching;reject("响应超时，请刷新确认状态",refresh);if(!refresh)revision=-1;return;}
        }
        dispatch();
        if(!waiting() && pending.isEmpty() && !RhythmcMakerClient.isEffectEditorPreviewPrepared()){
            RhythmcMakerClient.seekEffectEditorPreview(beat);RhythmcMakerClient.prepareEffectEditorPreview();
        }
    }
    private void fetch(){
        if(request!=null||!pending.isEmpty()||chartId==null)return;
        if(!ClientPlayNetworking.canSend(NoteWorkspacePackets.Request.ID)){message="服务端不支持音符编辑器";return;}
        fetching=true;incoming.clear();request=UUID.randomUUID();deadline=System.nanoTime()+45_000_000_000L;
        ClientPlayNetworking.send(new NoteWorkspacePackets.Request(request,chartId,track,revision,Action.FETCH,""));
    }
    private double authoredEnd=1, indexedDuration=-1;
    private void index(){
        items=view.items();var index=new HashMap<String,Item>();var chart=ClientChartAccess.activeChart();total=1;lane.songEnd=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart);
        for(var it:items){index.put(it.id(),it);total=Math.max(total,it.end());}authoredEnd=total;indexedDuration=chart==null?-1:chart.durationSeconds;total=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.canvas(chart,total);
        byId=index;selected.retainAll(index.keySet());lane.reset(items,EditorTrackLayout.of(chart));bounds=null;
    }
    private void dispatch(){
        if(request!=null||pending.isEmpty()||revision<0||TrackEditorClient.busy())return;
        var p=pending.getFirst();request=p.token;sentAt=System.nanoTime();deadline=sentAt+45_000_000_000L;
        if(RhythmcMakerClient.isEffectEditorPlaybackRequested())RhythmcMakerClient.stopEffectEditorPreview();
        var wire = new NoteWorkspacePackets.Request(request,chartId,track,revision,p.action,p.body);
        if(p.action.entranceTo()) ClientPlayNetworking.send(new NoteWorkspacePackets.EntranceRequest(wire));
        else ClientPlayNetworking.send(new NoteWorkspacePackets.LiveRequest(wire));
    }
    private void resetGesture(){gesture=null;gestureDraft=null;gestureVersion++;lane.overlay=Map.of();for(var v:offsets)v.set(0);for(var v:factors)v.set(0);}
    private void preview(Action action,Edit edit){
        if(confirmClose||closeDialogThisFrame)return;
        try{gesture=view.plan(action,edit);gestureDraft=new Draft(action,edit);gestureVersion++;lane.overlay=gesture.after();message="";}
        catch(IllegalArgumentException ex){resetGesture();message=ex.getMessage();}
    }
    private void submit(Action action,Edit edit){
        if(confirmClose||closeDialogThisFrame)return;
        if(!ClientPlayNetworking.canSend(NoteWorkspacePackets.LiveRequest.ID)){resetGesture();message="即时编辑需要服务端同步升级";return;}
        if(action.entranceTo() && !ClientPlayNetworking.canSend(NoteWorkspacePackets.EntranceRequest.ID)){message="批量入场覆盖需要服务端同步升级";return;}
        if(waiting()||pending.size()>=64){resetGesture();message="待确认操作过多，请稍后重试";return;}
        long started=System.nanoTime();
        try{
            if(edit!=null&&edit.ids().size()>4096)throw new IllegalArgumentException("每次最多编辑 4096 项");
            String body;Plan plan;var h=history();var previous=h.fork();var token=UUID.randomUUID();boolean back=action==Action.UNDO;
            if(back||action==Action.REDO){var id=h.top(back);if(id==null)return;body=id.toString();plan=h.recall(back,id,view.notes.values(),track);h.advance(back);}
            else {body=JSON.toJson(edit);if(body.length()>200000)throw new IllegalArgumentException("选区过大");plan=view.plan(action,edit);if(plan.before().size()==plan.after().size()&&plan.before().entrySet().stream().allMatch(e->NoteWorkspace.same(e.getValue(),plan.after().get(e.getKey())))){resetGesture();return;}h.add(token,plan);}
            selectionView.transition(plan);view.patch(plan);resetGesture();forms.clear();index();pending.addLast(new Pending(token,action,body,edit,plan,previous));lastLocalMs=(System.nanoTime()-started)/1e6;message="";dispatch();
        }catch(IllegalArgumentException ex){resetGesture();forms.clear();message=ex.getMessage();}
    }
    private void reject(String reason,boolean refresh){
        if(!pending.isEmpty()){
            histories.put(track,pending.getFirst().historyBefore);var it=pending.descendingIterator();while(it.hasNext())view.patch(NoteWorkspace.reverse(it.next().plan));
            pending.removeFirst();replay.clear();if(refresh)replay.addAll(pending);pending.clear();
        }
        request=null;fetching=false;closeAfter=false;resetGesture();forms.clear();message=reason;rejection=reason;
        if(ClientChartAccess.activeChart()!=null && revision>=0)index();
        if(refresh){selectionView.close();revision=-1;fetch();}
    }
    void receive(NoteWorkspacePackets.Page page){
        if(page.token().equals(new UUID(0,0))){message=page.message();return;}
        if(!page.token().equals(request)||page.track()!=track)return;
        deadline=System.nanoTime()+45_000_000_000L;
        if(page.revision()<0){boolean retry=!fetching;reject(page.message(),retry);return;}
        if(!fetching){if(!page.last()||!page.notes().isEmpty()){reject("服务端版本不一致，请同步升级",false);revision=-1;return;}
            lastAckMs=(System.nanoTime()-sentAt)/1e6;revision=page.revision();var c=ClientChartAccess.activeChart();if(c!=null&&chartId.equals(c.id))c.totalBeats=page.totalBeats();pending.removeFirst();request=null;
            if(pending.isEmpty()&&closeAfter){super.close();return;}dispatch();return;
        }
        for(var row:JSON.fromJson(page.notes(),NoteWorkspacePackets.Row[].class)){row.note().editorBeat=row.fraction();incoming.add(row.note());}
        if(!page.last())return;
        var chart=ClientChartAccess.activeChart();if(chart==null||!chart.id.equals(chartId))return;chart.totalBeats=page.totalBeats();
        view.load(chart,track,incoming);incoming.clear();revision=page.revision();request=null;fetching=false;resetGesture();forms.clear();index();
        int skipped=0;while(!replay.isEmpty()){
            var p=replay.removeFirst();boolean allowed=NoteGestureHistory.matches(p.plan,view.notes.values(),track);
            if(p.edit==null)allowed &= p.body.equals(String.valueOf(history().top(p.action==Action.UNDO)));
            if(allowed)submit(p.action,p.edit);else skipped++;
        }
        message=(rejection.isBlank()?page.message():rejection)+(skipped==0?"":"；另有 "+skipped+" 项依赖冲突数据，未重放");rejection="";if(closeAfter&&pending.isEmpty())super.close();
    }
    @Override public void close(){
        if(confirmClose)return;
        double shift = lane.dragOffset();
        if(shift!=0)preview(Action.LIVE_SHIFT,operation(selected,shift));
        if(gestureDraft!=null){confirmClose=true;lane.cancel();return;}
        finishClosing();
    }
    private void finishClosing(){
        if(!pending.isEmpty()){closeAfter=true;message="正在确认已提交的修改…";return;}
        super.close();
    }
    private void drawCloseConfirmation(){
        closeDialogThisFrame=confirmClose;
        if(confirmClose&&!ImGui.isPopupOpen("关闭音符编辑器"))ImGui.openPopup("关闭音符编辑器");
        if(!ImGui.beginPopupModal("关闭音符编辑器",ImGuiWindowFlags.AlwaysAutoResize))return;
        ImGui.textUnformatted("有尚未提交的音符修改。退出前要如何处理？");
        if(ImGui.button("保存并退出")){
            Draft draft=gestureDraft;
            confirmClose=false;
            ImGui.closeCurrentPopup();
            closeDialogThisFrame=false;
            if(draft!=null){
                int queued=pending.size();
                submit(draft.action(),draft.edit());
                if(pending.size()>queued)finishClosing();
            }else finishClosing();
            closeDialogThisFrame=true;
        }
        ImGui.sameLine();
        if(ImGui.button("丢弃并退出")){confirmClose=false;resetGesture();ImGui.closeCurrentPopup();finishClosing();}
        ImGui.sameLine();
        if(ImGui.button("继续编辑")){confirmClose=false;ImGui.closeCurrentPopup();}
        ImGui.endPopup();
    }
    @Override public void render(DrawContext context,int mouseX,int mouseY,float delta){
        if(!ImGuiRuntime.beginFrame(client))return;
        try{
            var song=ClientChartAccess.activeChart();
            if(song!=null&&song.durationSeconds!=indexedDuration){
                indexedDuration=song.durationSeconds;
                lane.songEnd=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(song);
                total=cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.canvas(song,authoredEnd);
            }
            if(RhythmcMakerClient.isEffectEditorPlaybackRequested()){beat=RhythmcMakerClient.editorPreviewFrameBeat();if(!lane.interacting())lane.range.reveal(beat,total);}
            var io=ImGui.getIO();float w=io.getDisplaySizeX(),h=io.getDisplaySizeY();
            ImGuiRuntime.pushEditorStyle();
            try{
                ImGui.setNextWindowPos(0,0);ImGui.setNextWindowSize(w,42);
                if(ImGui.begin("##note-editor-bar",ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoDocking|ImGuiWindowFlags.NoSavedSettings)){
                    ImGui.textColored(0xFF66CCFF,"音符编辑器");ImGui.sameLine();ImGui.beginDisabled(request!=null||track<0||!pending.isEmpty());
                    if(ImGui.button("刷新"))fetch();ImGui.endDisabled();ImGui.sameLine();ImGui.beginDisabled(revision<0||history().top(true)==null);if(ImGui.button("撤销"))submit(Action.UNDO,null);ImGui.endDisabled();ImGui.sameLine();
                    ImGui.beginDisabled(revision<0||history().top(false)==null);if(ImGui.button("恢复"))submit(Action.REDO,null);ImGui.endDisabled();ImGui.sameLine();if(ImGui.button("关闭"))close();
                    ImGui.sameLine();ImGui.textUnformatted(message.isBlank()?"已选 "+selected.size()+" 项"+(pending.isEmpty()?"":" · 同步中"):message);
                    if(lastAckMs>0 && ImGui.isItemHovered())ImGui.setTooltip(String.format(Locale.ROOT,"本地更新 %.2f ms · 服务端确认 %.1f ms（不含写盘）",lastLocalMs,lastAckMs));
                    drawCloseConfirmation();
                } ImGui.end();dock(w,h);
                if(ImGui.begin(TRACKS)){trackList();}ImGui.end();
                boolean inspectorVisible=ImGui.begin(INSPECTOR);
                try { if(inspectorVisible){ImGui.beginDisabled(waiting()||revision<0||confirmClose);try{inspector();}finally{ImGui.endDisabled();}} }
                finally { ImGui.end(); }
                boolean timelineVisible=ImGui.begin(TIMELINE,ImGuiWindowFlags.NoScrollbar|ImGuiWindowFlags.NoScrollWithMouse);
                try {
                    timelineFocused=timelineVisible&&ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
                    if(timelineVisible){transport();lane.draw(total,divisions(),beat,selected,!confirmClose&&!waiting()&&revision>=0,this::seek,
                            d->{if(d<=0||selected.stream().allMatch(id->byId.get(id).end()+d<=lane.songEnd+1e-7))
                                submit(Action.LIVE_SHIFT,operation(selected,d));},this::stretchHold);}
                } finally { ImGui.end(); }
            }finally{ImGuiRuntime.popEditorStyle();}
        }finally{closeDialogThisFrame=false;ImGuiRuntime.endFrame();if(client.currentScreen!=this)ImGuiRuntime.discardPendingDrawData();}
    }
    private void dock(float w,float h){
        ImGui.setNextWindowPos(0,42);ImGui.setNextWindowSize(w,Math.max(1,h-42));ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,0,0);
        if(ImGui.begin("##notes-dock-host",ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoMove|ImGuiWindowFlags.NoDocking|ImGuiWindowFlags.NoSavedSettings|ImGuiWindowFlags.NoBackground|ImGuiWindowFlags.NoBringToFrontOnFocus|ImGuiWindowFlags.NoNavFocus)){
            int id=ImGui.getID("notes-dock-v2");var access=ImGuiDockNodeAccess.getInstance();
            if(!access.hasCentralDockspace(id)){
                if(access.exists(id))imgui.internal.ImGui.dockBuilderRemoveNode(id);access.addDockSpaceNode(id);
                imgui.internal.ImGui.dockBuilderSetNodeSize(id,w,Math.max(1,h-42));ImInt panel=new ImInt(),rest=new ImInt();
                imgui.internal.ImGui.dockBuilderSplitNode(id,ImGuiDir.Down,.30f,panel,rest);imgui.internal.ImGui.dockBuilderDockWindow(TIMELINE,panel.get());
                imgui.internal.ImGui.dockBuilderSplitNode(rest.get(),ImGuiDir.Left,.18f,panel,rest);imgui.internal.ImGui.dockBuilderDockWindow(TRACKS,panel.get());
                imgui.internal.ImGui.dockBuilderSplitNode(rest.get(),ImGuiDir.Right,.29f,panel,rest);imgui.internal.ImGui.dockBuilderDockWindow(INSPECTOR,panel.get());imgui.internal.ImGui.dockBuilderFinish(id);
            }
            ImGui.dockSpace(id,0,0,ImGuiDockNodeFlags.PassthruCentralNode|ImGuiDockNodeFlags.NoDockingInCentralNode);
            if(access.hasCentralDockspace(id)){var n=access.centralNode(id);viewport.setBounds(n.getPosX(),n.getPosY(),n.getSizeX(),n.getSizeY());
                if(!ImGui.isMouseDown(2))cameraDrag=false;
                if(viewport.contains(ImGui.getMousePosX(),ImGui.getMousePosY())&&!ImGui.getIO().getWantCaptureMouse()){
                    if(ImGui.isMouseClicked(2))cameraDrag=true;height=Math.clamp(height-ImGui.getIO().getMouseWheel(),72,98);
                }if(cameraDrag&&ImGui.isMouseDragging(2)){cameraZ+=ImGui.getIO().getMouseDeltaX()*.04;cameraX-=ImGui.getIO().getMouseDeltaY()*.04;}
            }else viewport.setBounds(0,0,0,0);
        } ImGui.end();ImGui.popStyleVar();viewport.drawPreview();
    }
    private void trackList(){ImGui.beginDisabled(waiting()||!pending.isEmpty());for(var t:TrackEditorClient.tracks){
        if(ImGuiRuntime.listItem(ChartTrackRules.label(t)+"##note-track-"+t.id,t.id==track,ImGui.getTextLineHeight())&&t.id!=track){
            RhythmcMakerClient.stopEffectEditorPreview();if(TrackEditorClient.send(TrackEditorPackets.Action.SELECT,t.id,null))message="正在切换轨道…";
        }
    } ImGui.endDisabled(); if(TrackEditorClient.state!=null && TrackEditorClient.state.progress()<0)ImGui.textWrapped(TrackEditorClient.state.message());}
    private void transport(){ImGui.textColored(0xFF66CCFF,"音符时间轴");ImGui.sameLine();ImGui.beginDisabled(waiting()||!pending.isEmpty()||revision<0);
        if(EditorTimelineControls.button("note-play","播放 / 暂停（空格）",RhythmcMakerClient.isEffectEditorPlaybackRequested()?EditorTimelineControls.PAUSE:EditorTimelineControls.PLAY))RhythmcMakerClient.toggleEffectEditorPlayback();ImGui.sameLine();
        if(EditorTimelineControls.button("note-stop","停止并回到开头",EditorTimelineControls.STOP)){RhythmcMakerClient.replayEffectEditorPlayback();seek(0);}ImGui.sameLine();
        if(EditorTimelineControls.button("note-prev","上一分拍",EditorTimelineControls.PREVIOUS))seek(beat-1d/divisions());ImGui.sameLine();
        if(EditorTimelineControls.button("note-next","下一分拍",EditorTimelineControls.NEXT))seek(beat+1d/divisions());ImGui.sameLine();
        ImGui.text("音高");ImGui.sameLine();ImGui.setNextItemWidth(78);ImGui.inputDouble("##note-pitch",pitch,0,0,"%.1f");if(ImGui.isItemDeactivatedAfterEdit()){RhythmcMakerClient.setPlaybackPitchPercent(pitch.get());pitch.set(RhythmcMakerClient.getPlaybackPitchPercent());}
        ImGui.sameLine();ImGui.text("%");ImGui.endDisabled();ImGui.text(NoteLaneTimeline.label(beat,divisions()));}
    private void seek(double value){beat=Math.clamp(value,0,Math.min(total,lane.songEnd));lane.range.reveal(beat,total);RhythmcMakerClient.seekEffectEditorPreview(beat);}
    private static final String[] AXES={"X","Y","Z"};
    private static final class Form {
        final ImInt type; final ImDouble x,y,delay;final ImBoolean disabled;final ImDouble[] transform;
        Form(Note n){type=new ImInt(n.type);x=new ImDouble(n.x);y=new ImDouble(n.type==2?0:NoteEditRules.editorRelativeY(n.y,n.type));
            transform=values(n.scaleX,n.scaleY,n.scaleZ,n.rotationX,n.rotationY,n.rotationZ);delay=new ImDouble(n.animationDelayBeats);disabled=new ImBoolean(n.animationDisabled);}
        Edit edit(String id){return new Edit(List.of(id),type.get(),x.get(),y.get(),0,0,null,read(transform),delay.get(),disabled.get());}
    }
    private void stretchHold(Note endpoint,EditorBeat target,boolean commit){
        if(target==null){if(!confirmClose)resetGesture();return;}
        var values=Arrays.stream(NoteTransformField.values()).mapToDouble(f->f.get(endpoint)).toArray();
        var edit=new Edit(List.of(endpoint.id),endpoint.type,endpoint.x,0,0,0,target,values,endpoint.animationDelayBeats,endpoint.animationDisabled);
        if(commit)submit(Action.LIVE_SET,edit);else preview(Action.LIVE_SET,edit);
    }
    private void inspector(){
        if(selected.isEmpty()){forms.clear();ImGui.textWrapped("点击音符查看属性。Ctrl 加减选；拖动空白框选；拖动选区修改拍点。");return;}
        if(selected.size()>1){forms.clear();ImGui.text("已选 "+selected.size()+" 项");
            if(bounds==null||selectionGeneration!=view.generation||!boundsIds.equals(selected)){
                if(!boundsIds.equals(selected))resetGesture();boundsIds=Set.copyOf(selected);selectionGeneration=view.generation;
                bounds=new double[][]{{-10,10},{-10,10},{-10,10},{-2.9,2.9},{-2.9,2.9},{-2.9,2.9},{-180,180},{-180,180},{-180,180}};
                Double commonDelay=null; Boolean commonDisabled=null;boolean mixedDelay=false,mixedDisabled=false;
                var grid=EditorTrackLayout.of(ClientChartAccess.activeChart());for(String id:view.expand(selected)){var n=view.notes.get(id);if(n==null||n.visualOnly)continue;
                    if(commonDelay==null)commonDelay=n.animationDelayBeats;else mixedDelay|=commonDelay!=n.animationDelayBeats;
                    if(commonDisabled==null)commonDisabled=n.animationDisabled;else mixedDisabled|=commonDisabled!=n.animationDisabled;
                    restrict(0,-grid.halfWidth()-n.x,grid.halfWidth()-n.x);double y=NoteEditRules.editorRelativeY(n.y,n.type);restrict(1,n.type==2?0:-y,n.type==2?0:grid.maximumRelativeY()-y);
                    for(var f:NoteTransformField.values()){double v=f.get(n);restrict(3+f.ordinal(),f.minimum()-v,f.maximum()-v);}}
                batchDelay.set(mixedDelay || commonDelay==null?"":Double.toString(commonDelay));
                batchEntranceState=mixedDisabled||commonDisabled==null?"混合":commonDisabled?"禁用入场":"沿用轨道入场";
            }
            NoteBatchSliders.draw(bounds,offsets,factors,()->preview(Action.ADJUST,relative()),i->{
                if(gesture!=null){if((i<3?offsets[i]:factors[i-3]).get()!=0)submit(Action.ADJUST,relative());else resetGesture();}
            });
            batchEntrance();return;
        }
        Item item=byId.get(selected.iterator().next());if(item==null)return;
        forms.keySet().removeIf(k->!k.equals(item.head().id)&&!k.equals(item.tail().id));
        if(item.kind()==NoteKind.HOLD_GROUP){ImGui.textWrapped("HOLD 组 · 拖首尾拉伸，拖中间整体移动");ImGui.textUnformatted("首："+NoteLaneTimeline.label(item.start(),divisions())+"    尾："+NoteLaneTimeline.label(item.end(),divisions()));
            form(item.head(),"首音符");if(item.tail()!=item.head())form(item.tail(),"尾音符");}
        else form(item.head(),"音符属性");
        ImGui.separator(); if(ImGui.button(item.kind()==NoteKind.HOLD_GROUP?"删除整个 HOLD 组":"删除音符"))ImGui.openPopup("确认删除音符");
        if(ImGui.beginPopup("确认删除音符")){if(ImGui.menuItem("确认删除"))submit(Action.LIVE_DELETE,operation(selected,0));ImGui.endPopup();}
    }
    private void batchEntrance(){
        ImGui.separator();ImGui.textColored(0xFF66CCFF,"入场覆盖（To：设为）");
        int set=-1;
        if(ImGui.beginCombo("入场状态##batch-entrance",batchEntranceState)){
            try { if(ImGui.selectable("沿用轨道入场"))set=0;if(ImGui.selectable("禁用入场"))set=1; }
            finally { ImGui.endCombo(); }
        }
        if(set>=0){submit(Action.ENTRANCE_DISABLED_TO,new Edit(List.copyOf(selected),0,0,0,0,0,null,null,0,set==1));return;}
        ImGui.setNextItemWidth(Math.max(60,ImGui.getContentRegionAvailX()*.52f));
        ImGui.inputTextWithHint("延迟设为（拍）","混合",batchDelay);
        if(ImGui.isItemDeactivatedAfterEdit()){
            try {double delay=Double.parseDouble(batchDelay.get().strip());
                if(!Double.isFinite(delay)||delay<0)throw new NumberFormatException();
                submit(Action.ENTRANCE_DELAY_TO,new Edit(List.copyOf(selected),0,0,0,0,0,null,null,delay,false));
            }catch(NumberFormatException e){message="入场延迟须为有限非负数";bounds=null;}
        }
    }
    private Edit relative(){return new Edit(List.copyOf(selected),0,offsets[0].get(),offsets[1].get(),offsets[2].get(),0,null,read(factors),0,false);}
    private void restrict(int i,double lo,double hi){bounds[i][0]=Math.max(bounds[i][0],lo);bounds[i][1]=Math.min(bounds[i][1],hi);}
    private boolean number(String label,ImDouble v){ImGui.setNextItemWidth(Math.max(40,ImGui.getContentRegionAvailX()*.52f));return ImGui.inputDouble(label,v,0,0,"%.6g");}
    private void form(Note n,String title){
        ImGui.pushID(title+n.id);try{var f=forms.computeIfAbsent(n.id,k->new Form(n));ImGui.separator();ImGui.textColored(0xFF66CCFF,title);
            ImGui.beginDisabled(n.holdGroup>=0);boolean typeChanged=ImGui.combo("类型",f.type,new String[]{"TAP","LOOK","HOLD","DODGE"});ImGui.endDisabled();
            if(typeChanged){if(f.type.get()==2)f.y.set(0);submit(Action.LIVE_SET,f.edit(n.id));return;}
            boolean changed=number("X 相对坐标",f.x),finish=ImGui.isItemDeactivatedAfterEdit();
            ImGui.beginDisabled(f.type.get()==2);changed|=number("Y 相对坐标",f.y);finish|=ImGui.isItemDeactivatedAfterEdit();ImGui.endDisabled();
            for(var field:NoteTransformField.values()){int i=field.ordinal();if(ImGui.sliderScalar((i<3?"缩放 ":"旋转 ")+AXES[i%3],ImGuiDataType.Double,f.transform[i],field.minimum(),field.maximum(),i<3?"%.1f":"%.1f°",ImGuiSliderFlags.AlwaysClamp)){
                f.transform[i].set(Math.rint(f.transform[i].get()*10)/10);changed=true;}finish|=ImGui.isItemDeactivatedAfterEdit();}
            if(ImGui.checkbox("禁用此音符入场",f.disabled)){submit(Action.LIVE_SET,f.edit(n.id));return;}
            changed|=number("入场延迟（拍）",f.delay);finish|=ImGui.isItemDeactivatedAfterEdit();
            if(changed)preview(Action.LIVE_SET,f.edit(n.id));if(finish)submit(Action.LIVE_SET,f.edit(n.id));
        }finally{ImGui.popID();}
    }
    @Override public boolean keyPressed(KeyInput input){if(input.isEscape()){close();return true;}if(waiting()||revision<0||!ImGuiRuntime.isInitialized()||ImGui.getIO().getWantTextInput()||ImGui.isMouseDown(0)||confirmClose)return true;
        boolean ctrl=(input.modifiers()&GLFW.GLFW_MOD_CONTROL)!=0,shift=(input.modifiers()&GLFW.GLFW_MOD_SHIFT)!=0;
        if(ctrl&&(input.key()==GLFW.GLFW_KEY_Z||input.key()==GLFW.GLFW_KEY_Y)){
            submit(input.key()==GLFW.GLFW_KEY_Z&&!shift?Action.UNDO:Action.REDO,null);return true;}
        if(input.key()==GLFW.GLFW_KEY_A && (input.modifiers()&GLFW.GLFW_MOD_CONTROL)!=0 && timelineFocused)selected.addAll(byId.keySet());
        if(input.key()==GLFW.GLFW_KEY_SPACE&&!spaceDown&&pending.isEmpty()){spaceDown=true;RhythmcMakerClient.toggleEffectEditorPlayback();}
        if(input.key()==GLFW.GLFW_KEY_LEFT||input.key()==GLFW.GLFW_KEY_RIGHT)seek(beat+(input.key()==GLFW.GLFW_KEY_LEFT?-1:1)*((input.modifiers()&GLFW.GLFW_MOD_SHIFT)!=0?1:1d/divisions()));return true;}
    @Override public boolean keyReleased(KeyInput input){if(input.key()==GLFW.GLFW_KEY_SPACE)spaceDown=false;return true;}
    @Override public boolean charTyped(net.minecraft.client.input.CharInput input){return true;}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){return true;}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext ctx,int x,int y,float delta){}
    @Override public void blur(){} @Override protected void applyBlur(DrawContext ctx){}
    @Override public void removed(){request=null;incoming.clear();pending.clear();replay.clear();selectionView.close();RhythmcMakerClient.stopEffectEditorPreview();viewport.close();if(client!=null&&perspective!=null)client.options.setPerspective(perspective);perspective=null;ImGuiRuntime.saveWindowSettings();ImGuiRuntime.discardPendingDrawData();super.removed();}
}
