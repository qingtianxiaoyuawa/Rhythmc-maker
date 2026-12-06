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
    private final ImDouble[] offsets=values(0,0,0), factors=values(1,1,1,0,0,0);
    private final ImDouble pitch=new ImDouble(RhythmcMakerClient.getPlaybackPitchPercent());
    private Perspective perspective; private float fov; private double cameraX,cameraZ,height=79,beat,total=1;
    private String chartId, message="正在读取当前轨道…"; private int track=-1; private long revision=-1;
    private UUID request; private long deadline; private boolean cameraDrag, spaceDown, timelineFocused;

    NoteWorkspaceScreen(){super(Text.literal("音符编辑器"));}
    private static ImDouble[] values(double... defaults){return Arrays.stream(defaults).mapToObj(ImDouble::new).toArray(ImDouble[]::new);}
    private static double[] read(ImDouble[] fields){return Arrays.stream(fields).mapToDouble(ImDouble::get).toArray();}
    private static Edit operation(Collection<String> ids,double shift){return new Edit(List.copyOf(ids),0,0,0,0,shift,null,null,0,false);}
    private boolean waiting(){return request!=null || TrackEditorClient.busy();}
    private int divisions(){return TrackEditorClient.state==null?1:Math.max(1,TrackEditorClient.state.divisions());}
    @Override protected void init(){if(perspective==null){perspective=client.options.getPerspective();fov=client.options.getFov().getValue();}client.options.setPerspective(Perspective.FIRST_PERSON);}
    @Override public double idleCameraBeat(){return beat;}
    @Override public Vec3d cameraPosition(double b){return new Vec3d(cameraX,height,PlaybackCoordinates.editorWorldZAtBeat(ClientChartAccess.activeChart(),b)+cameraZ);}
    @Override public float previewFov(){return fov;}
    @Override public void presentPreview(MinecraftClient client){viewport.present(client);}
    @Override public void tick(){
        if(client==null||!RhythmcMakerClient.canEditTracks(client)||chartId!=null&&!TrackEditorClient.matches(client,chartId)){close();return;}
        var state=TrackEditorClient.state; if(state==null||TrackEditorClient.busy())return;
        if(track!=state.active() || !state.chart().equals(chartId)){
            chartId=state.chart();track=state.active();revision=-1;request=null;selected.clear();forms.clear();items=List.of();byId=Map.of();lane.reset(items);
            send(Action.FETCH,null); return;
        }
        if(request!=null&&System.nanoTime()>deadline){request=null;revision=-1;message="响应超时，请刷新轨道";}
        if(!waiting() && revision>=0 && !RhythmcMakerClient.isEffectEditorPreviewPrepared()){
            RhythmcMakerClient.seekEffectEditorPreview(beat);RhythmcMakerClient.prepareEffectEditorPreview();
        }
    }
    private void send(Action op,Edit edit){
        if(waiting()||chartId==null)return;
        if(!ClientPlayNetworking.canSend(NoteWorkspacePackets.Request.ID)){message="服务端不支持音符编辑器，请同步升级";return;}
        if(op!=Action.FETCH && (revision<0 || edit==null || edit.ids().size()>4096)){message="请刷新数据，且每次不超过 4096 项";return;}
        String body=edit==null?"":JSON.toJson(edit);if(body.length()>200000){message="选区过大，请分批操作";return;}
        if(op!=Action.FETCH)RhythmcMakerClient.stopEffectEditorPreview();
        request=UUID.randomUUID();incoming.clear();deadline=System.nanoTime()+45_000_000_000L;
        message=op==Action.FETCH?"正在读取音符…":"正在保存修改…";
        ClientPlayNetworking.send(new NoteWorkspacePackets.Request(request,chartId,track,revision,op,body));
    }
    void receive(NoteWorkspacePackets.Page page){
        if(!page.token().equals(request)||page.track()!=track)return;
        deadline=System.nanoTime()+45_000_000_000L;
        if(page.revision()<0){request=null;incoming.clear();message=page.message();return;}
        for(var row:JSON.fromJson(page.notes(),NoteWorkspacePackets.Row[].class)){row.note().editorBeat=row.fraction();incoming.add(row.note());}
        if(!page.last())return;
        items=NoteWorkspace.items(incoming,track);incoming.clear();lane.reset(items);var index=new HashMap<String,Item>();
        var chart=ClientChartAccess.activeChart(); if(chart!=null&&chart.id.equals(chartId))chart.totalBeats=page.totalBeats(); total=Math.max(1,page.totalBeats());
        for(var it:items){index.put(it.id(),it);total=Math.max(total,it.end());} total=Math.min(1_000_000,Math.ceil(total)+4);
        byId=index;selected.retainAll(byId.keySet());
        var endpoints=new HashMap<String,Note>();for(var it:items){endpoints.put(it.head().id,it.head());endpoints.put(it.tail().id,it.tail());}
        forms.entrySet().removeIf(e->{var n=endpoints.get(e.getKey());return n==null || !e.getValue().matches(n);});
        revision=page.revision();request=null;message=page.message();
    }
    @Override public void render(DrawContext context,int mouseX,int mouseY,float delta){
        if(!ImGuiRuntime.beginFrame(client))return;
        try{
            if(RhythmcMakerClient.isEffectEditorPlaybackRequested()){beat=RhythmcMakerClient.editorPreviewFrameBeat();if(!lane.interacting())lane.range.reveal(beat,total);}
            var io=ImGui.getIO();float w=io.getDisplaySizeX(),h=io.getDisplaySizeY();
            ImGui.pushStyleColor(ImGuiCol.WindowBg,0xFF171D26);ImGui.pushStyleColor(ImGuiCol.ChildBg,0xFF171D26);
            try{
                ImGui.setNextWindowPos(0,0);ImGui.setNextWindowSize(w,42);
                if(ImGui.begin("##note-editor-bar",ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoDocking|ImGuiWindowFlags.NoSavedSettings)){
                    ImGui.textColored(0xFF66CCFF,"音符编辑器");ImGui.sameLine();ImGui.beginDisabled(waiting()||track<0);
                    if(ImGui.button("刷新"))send(Action.FETCH,null);ImGui.endDisabled();ImGui.sameLine();if(ImGui.button("关闭"))close();
                    ImGui.sameLine();ImGui.textUnformatted(message.isBlank()?"已选 "+selected.size()+" 项":message);
                } ImGui.end();dock(w,h);
                if(ImGui.begin(TRACKS)){trackList();}ImGui.end();
                if(ImGui.begin(INSPECTOR)){ImGui.beginDisabled(waiting()||revision<0);inspector();ImGui.endDisabled();}ImGui.end();
                if(ImGui.begin(TIMELINE)){timelineFocused=ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);transport();
                    if(ImGui.beginChild("##notes-grid-scroll",0,0,false))lane.draw(total,divisions(),beat,selected,!waiting()&&revision>=0,this::seek,d->send(Action.SHIFT,operation(selected,d)));
                    ImGui.endChild();
                }else timelineFocused=false;ImGui.end();
            }finally{ImGui.popStyleColor(2);}
        }finally{ImGuiRuntime.endFrame();if(client.currentScreen!=this)ImGuiRuntime.discardPendingDrawData();}
    }
    private void dock(float w,float h){
        ImGui.setNextWindowPos(0,42);ImGui.setNextWindowSize(w,Math.max(1,h-42));ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,0,0);
        if(ImGui.begin("##notes-dock-host",ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoMove|ImGuiWindowFlags.NoDocking|ImGuiWindowFlags.NoSavedSettings|ImGuiWindowFlags.NoBackground|ImGuiWindowFlags.NoBringToFrontOnFocus|ImGuiWindowFlags.NoNavFocus)){
            int id=ImGui.getID("notes-dock-v1");var access=ImGuiDockNodeAccess.getInstance();
            if(!access.hasCentralDockspace(id)){
                if(access.exists(id))imgui.internal.ImGui.dockBuilderRemoveNode(id);access.addDockSpaceNode(id);
                imgui.internal.ImGui.dockBuilderSetNodeSize(id,w,Math.max(1,h-42));ImInt panel=new ImInt(),rest=new ImInt();
                imgui.internal.ImGui.dockBuilderSplitNode(id,ImGuiDir.Down,.35f,panel,rest);imgui.internal.ImGui.dockBuilderDockWindow(TIMELINE,panel.get());
                imgui.internal.ImGui.dockBuilderSplitNode(rest.get(),ImGuiDir.Right,.31f,panel,rest);int side=panel.get();
                imgui.internal.ImGui.dockBuilderSplitNode(side,ImGuiDir.Up,.26f,panel,rest);imgui.internal.ImGui.dockBuilderDockWindow(TRACKS,panel.get());
                imgui.internal.ImGui.dockBuilderDockWindow(INSPECTOR,rest.get());imgui.internal.ImGui.dockBuilderFinish(id);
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
    private void trackList(){ImGui.beginDisabled(waiting());for(var t:TrackEditorClient.tracks){
        if(ImGui.selectable(ChartTrackRules.label(t)+"##note-track-"+t.id,t.id==track)&&t.id!=track){
            RhythmcMakerClient.stopEffectEditorPreview();if(TrackEditorClient.send(TrackEditorPackets.Action.SELECT,t.id,null))message="正在切换轨道…";
        }
    } ImGui.endDisabled(); if(TrackEditorClient.state!=null && TrackEditorClient.state.progress()<0)ImGui.textWrapped(TrackEditorClient.state.message());}
    private void transport(){ImGui.beginDisabled(waiting()||revision<0);
        if(EditorTimelineControls.button("note-play","播放 / 暂停（空格）",RhythmcMakerClient.isEffectEditorPlaybackRequested()?EditorTimelineControls.PAUSE:EditorTimelineControls.PLAY))RhythmcMakerClient.toggleEffectEditorPlayback();ImGui.sameLine();
        if(EditorTimelineControls.button("note-stop","停止并回到开头",EditorTimelineControls.STOP)){RhythmcMakerClient.replayEffectEditorPlayback();seek(0);}ImGui.sameLine();
        if(EditorTimelineControls.button("note-prev","上一分拍",EditorTimelineControls.PREVIOUS))seek(beat-1d/divisions());ImGui.sameLine();
        if(EditorTimelineControls.button("note-next","下一分拍",EditorTimelineControls.NEXT))seek(beat+1d/divisions());ImGui.sameLine();
        ImGui.setNextItemWidth(75);ImGui.inputDouble("音高 %##note-pitch",pitch,0,0,"%.1f");if(ImGui.isItemDeactivatedAfterEdit()){RhythmcMakerClient.setPlaybackPitchPercent(pitch.get());pitch.set(RhythmcMakerClient.getPlaybackPitchPercent());}
        ImGui.sameLine();ImGui.text(NoteLaneTimeline.label(beat,divisions()));ImGui.endDisabled();}
    private void seek(double value){beat=Math.clamp(value,0,total);lane.range.reveal(beat,total);RhythmcMakerClient.seekEffectEditorPreview(beat);}
    private static final String[] AXES={"X","Y","Z"};
    private static final class Form {
        final String baseline; final EditorBeat baselineFraction; final ImInt type,whole,num,den; final EditorBeat originalBeat; final ImDouble x,y,delay;final ImBoolean disabled;final ImDouble[] transform;
        boolean matches(Note n){return baseline.equals(JSON.toJson(n))&&Objects.equals(baselineFraction,n.editorBeat);}
        Form(Note n,int div){baseline=JSON.toJson(n);baselineFraction=n.editorBeat;type=new ImInt(n.type);x=new ImDouble(n.x);y=new ImDouble(n.type==2?0:NoteEditRules.editorRelativeY(n.y,n.type));
            originalBeat=n.editorBeat!=null&&n.editorBeat.represents(n.beat)?n.editorBeat:EditorBeat.fromValue(n.beat,div);
            whole=new ImInt(originalBeat.whole());num=new ImInt(originalBeat.numerator());den=new ImInt(originalBeat.denominator());
            transform=values(n.scaleX,n.scaleY,n.scaleZ,n.rotationX,n.rotationY,n.rotationZ);delay=new ImDouble(n.animationDelayBeats);disabled=new ImBoolean(n.animationDisabled);}
        Edit edit(String id){var b=new EditorBeat(whole.get(),num.get(),den.get());return new Edit(List.of(id),type.get(),x.get(),y.get(),0,0,
                originalBeat.equals(b)?null:b,read(transform),delay.get(),disabled.get());}
    }
    private void inspector(){
        if(selected.isEmpty()){forms.clear();ImGui.textWrapped("点击音符查看属性。Ctrl 加减选；拖动空白框选；拖动选区修改拍点。");return;}
        if(selected.size()>1){forms.clear();ImGui.text("已选 "+selected.size()+" 项");
            ImGui.textColored(0xFF66CCFF,"相对位移（格）"); for(int i=0;i<3;i++)number(i==2?"Z（播放深度）":AXES[i],offsets[i]);
            ImGui.textColored(0xFF66CCFF,"缩放（乘数）");for(int i=0;i<3;i++)number(AXES[i]+"##factor",factors[i]);
            ImGui.textColored(0xFF66CCFF,"旋转（增加角度）");for(int i=0;i<3;i++)number(AXES[i]+"##angle",factors[i+3]);
            if(ImGui.button("应用到选区"))send(Action.TRANSFORM,new Edit(List.copyOf(selected),0,offsets[0].get(),offsets[1].get(),offsets[2].get(),0,null,read(factors),0,false));return;
        }
        Item item=byId.get(selected.iterator().next());if(item==null)return;
        forms.keySet().removeIf(k->!k.equals(item.head().id)&&!k.equals(item.tail().id));
        if(item.kind()==NoteKind.HOLD_GROUP){ImGui.textWrapped("HOLD 组 · 首尾分别应用，整组拖动保持时长");ImGui.textUnformatted("首："+NoteLaneTimeline.label(item.start(),divisions())+"    尾："+NoteLaneTimeline.label(item.end(),divisions()));
            form(item.head(),"首音符");if(item.tail()!=item.head())form(item.tail(),"尾音符");}
        else form(item.head(),"音符属性");
        ImGui.separator(); if(ImGui.button(item.kind()==NoteKind.HOLD_GROUP?"删除整个 HOLD 组":"删除音符"))ImGui.openPopup("确认删除音符");
        if(ImGui.beginPopup("确认删除音符")){if(ImGui.menuItem("确认删除"))send(Action.DELETE,operation(selected,0));ImGui.endPopup();}
    }
    private static void number(String label,ImDouble v){ImGui.setNextItemWidth(Math.max(40,ImGui.getContentRegionAvailX()*.52f));ImGui.inputDouble(label,v,0,0,"%.6g");}
    private void form(Note n,String title){
        ImGui.pushID(title+n.id);try{var f=forms.computeIfAbsent(n.id,k->new Form(n,divisions()));ImGui.separator();ImGui.textColored(0xFF66CCFF,title);
            ImGui.beginDisabled(n.holdGroup>=0); if(ImGui.combo("类型",f.type,new String[]{"TAP","LOOK","HOLD","DODGE"})&&f.type.get()==2)f.y.set(0);ImGui.endDisabled();
            number("X 相对坐标",f.x);ImGui.beginDisabled(f.type.get()==2);number("Y 相对坐标",f.y);ImGui.endDisabled();
            ImGui.text("时机：n + a / b Beat");ImGui.inputInt("整数 n",f.whole);ImGui.inputInt("分子 a",f.num);ImGui.inputInt("分母 b",f.den);
            for(var field:NoteTransformField.values()){int i=field.ordinal();if(ImGui.sliderScalar((i<3?"缩放 ":"旋转 ")+AXES[i%3],ImGuiDataType.Double,f.transform[i],field.minimum(),field.maximum(),i<3?"%.1f":"%.1f°",ImGuiSliderFlags.AlwaysClamp))
                f.transform[i].set(NoteGeometry.stepped(f.transform[i].get(),field.minimum(),field.maximum(),field.step()));}
            ImGui.checkbox("禁用此音符入场",f.disabled);number("入场延迟（拍）",f.delay);
            if(ImGui.button("应用"+title))send(Action.SET,f.edit(n.id));
        }finally{ImGui.popID();}
    }
    @Override public boolean keyPressed(KeyInput input){if(input.isEscape()){close();return true;}if(waiting()||revision<0||!ImGuiRuntime.isInitialized()||ImGui.getIO().getWantTextInput()||ImGui.isAnyItemActive())return true;
        if(input.key()==GLFW.GLFW_KEY_A && (input.modifiers()&GLFW.GLFW_MOD_CONTROL)!=0 && timelineFocused)selected.addAll(byId.keySet());
        if(input.key()==GLFW.GLFW_KEY_SPACE&&!spaceDown){spaceDown=true;RhythmcMakerClient.toggleEffectEditorPlayback();}
        if(input.key()==GLFW.GLFW_KEY_LEFT||input.key()==GLFW.GLFW_KEY_RIGHT)seek(beat+(input.key()==GLFW.GLFW_KEY_LEFT?-1:1)*((input.modifiers()&GLFW.GLFW_MOD_SHIFT)!=0?1:1d/divisions()));return true;}
    @Override public boolean keyReleased(KeyInput input){if(input.key()==GLFW.GLFW_KEY_SPACE)spaceDown=false;return true;}
    @Override public boolean charTyped(net.minecraft.client.input.CharInput input){return true;}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){return true;}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext ctx,int x,int y,float delta){}
    @Override public void blur(){} @Override protected void applyBlur(DrawContext ctx){}
    @Override public void removed(){request=null;incoming.clear();RhythmcMakerClient.stopEffectEditorPreview();viewport.close();if(client!=null&&perspective!=null)client.options.setPerspective(perspective);perspective=null;ImGuiRuntime.saveWindowSettings();ImGuiRuntime.discardPendingDrawData();super.removed();}
}
