package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackSpeedPresets;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

final class PlaybackMenuScreen extends Screen {
    private static final String[] MODES = {"滚动播放", "正式播放", "轨道播放"};
    private final ImInt mode = new ImInt();
    private final WaveStrip wave=new WaveStrip();
    private boolean clock,pendingRange,more;
    private static final double[] RATES={25,50,75,100,150,200};
    private final ImDouble speed = new ImDouble();

    PlaybackMenuScreen() {
        super(Text.literal("播放"));
        syncFields();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client,wave::captureWheel)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.min(Math.max(580,displayWidth*.58f),displayWidth-24);
            float height = Math.min((width<570?514:484)+WaveStrip.menuHeight()-86+(more?40:0),displayHeight-24);
            ImGui.setNextWindowPos((displayWidth-width)*.5f,(displayHeight-height)*.5f,ImGuiCond.Always);
            ImGui.setNextWindowSize(width,height,ImGuiCond.Always);
            if(ImGui.begin("播放设置##playback-menu",ImGuiWindowFlags.NoCollapse|ImGuiWindowFlags.NoResize)){
                var chart=ClientChartAccess.resolveActiveChart();
                if(chart==null)ImGui.textDisabled("当前未加载谱面");
                else{
                    if(ImGui.beginChild("player-content",0,Math.max(40,ImGui.getContentRegionAvailY()-51),false)){
                        ImGui.pushStyleVar(imgui.flag.ImGuiStyleVar.ItemSpacing,10,8);
                        ImGui.text("播放方式");
                        float third=SongNavigator.column(3);
                        for(int i=0;i<3;i++){
                            if(i>0)ImGui.sameLine();
                            if(pill(MODES[i],mode.get()==i,third)){mode.set(i);saveMode();}
                        }
                        ImGui.separator();
                        var d=Workstation.data(chart);
                        ImGui.alignTextToFramePadding();ImGui.textColored(0xfff5cf8c,"播放区间");
                        ImGui.sameLine();wave.modes();ImGui.sameLine();
                        if(ImGui.smallButton("恢复全曲")){d.in=0.;d.out=null;wave.resetView();Workstation.save(chart);}
                        wave.practice(chart,d.start(chart),d.end(chart));
                        if(wave.changed){
                            d.in=wave.practiceIn;d.out=wave.practiceOut;pendingRange=true;
                        }
                        if(pendingRange&&!ImGui.isMouseDown(0)&&!ImGui.isMouseDown(1)){Workstation.save(chart);pendingRange=false;}
                        ImGui.textDisabled(Workstation.clock(cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,d.start(chart)))+
                                "   –   "+Workstation.clock(cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,d.end(chart))));
                        ImGui.sameLine();
                        if(ImGui.smallButton(clock?"按 Beat 输入":"按秒输入"))clock=!clock;
                        double max=clock?chart.durationSeconds:cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.last(chart);
                        double a=clock?cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,d.start(chart)):d.start(chart);
                        double b=clock?cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,d.end(chart)):d.end(chart);
                        float half=SongNavigator.column(2);
                        ImGui.text("入点");ImGui.sameLine();
                        double begin=SongNavigator.field("##begin",a,max,!clock,Math.max(40,half-45));
                        ImGui.sameLine();ImGui.text("出点");ImGui.sameLine();
                        double end=SongNavigator.field("##end",b,max,!clock,-1);
                        if(begin!=a||end!=b){
                            d.in=clock?cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.fromTime(chart,begin):begin;
                            d.out=clock?cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.fromTime(chart,end):end;
                            Workstation.save(chart);
                        }
                        if(!d.valid(chart))ImGui.textColored(0xff797aff,"出点需晚于入点至少 25 毫秒");
                        ImGui.separator();
                        ImGui.text("播放倍速");ImGui.sameLine();
                        ImGui.setNextItemWidth(-85);
                        double previousSpeed=speed.get();
                        if(ImGui.sliderScalar("##rate",imgui.flag.ImGuiDataType.Double,speed,PlaybackSpeedPresets.MINIMUM,PlaybackSpeedPresets.MAXIMUM,"%.0f%%"))
                            setSpeed(speed.get(),previousSpeed);
                        ImGui.sameLine();ImGui.setNextItemWidth(-1);
                        ImGui.inputDouble("##speed-percent",speed,0,0,"%.0f%%");
                        if(ImGui.isItemDeactivatedAfterEdit())setSpeed(speed.get(),RhythmcMakerClient.getPlaybackPitchPercent());
                        renderSpeedShortcuts();
                        ImGui.spacing();
                        if(WaveStrip.header("更多设置",more))more=!more;
                        if(more){
                            if(ImGui.button("从当前位置开始")){d.in=Workstation.playerBeat(chart);if(!d.valid(chart))d.out=null;Workstation.save(chart);}
                            ImGui.sameLine();
                            var range=Workstation.selection(chart);
                            ImGui.beginDisabled(range==null);
                            if(ImGui.button("使用选中范围")&&range!=null)Workstation.setRange(chart,range[0],range[1]);
                            ImGui.endDisabled();
                        }
                        ImGui.popStyleVar();
                    }
                    ImGui.endChild();
                    ImGui.separator();
                    var region=Workstation.data(chart);
                    double duration=cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,region.end(chart))-
                            cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.time(chart,region.start(chart));
                    ImGui.textDisabled("时长  "+Workstation.clock(duration*100/Math.max(1,speed.get())));
                    ImGui.sameLine();
                    float w=SongNavigator.column(3);
                    if(ImGui.button("重置",w,32)){
                        var d=Workstation.data(chart);d.in=d.out=null;d.gap=d.lead=0;
                        Workstation.save(chart);mode.set(1);saveMode();setSpeed(100,speed.get());
                    }
                    ImGui.sameLine();
                    if(ImGui.button("关闭##playback-close",w,32))client.setScreen(null);
                    ImGui.sameLine();
                    ImGui.beginDisabled(!Workstation.data(chart).valid(chart));
                    if(ImGui.button("开始播放",-1,32))RhythmcMakerClient.startConfiguredPlayback();
                    ImGui.endDisabled();
                }
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
            if(client.currentScreen!=this)ImGuiRuntime.discardPendingDrawData();
        }
    }

    private static boolean pill(String label,boolean selected,float w){
        if(selected)ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button,0xff91602c);
        boolean hit=ImGui.button(label,w,29);
        if(selected)ImGui.popStyleColor();
        return hit;
    }

    private void syncFields() {
        var config = ClientChartAccess.config();
        mode.set("scroll".equals(config.playbackMode) ? 0 : "track".equals(config.playbackMode) ? 2 : 1);
        speed.set(PlaybackSpeedPresets.normalize(config.playbackPitchPercent));
    }

    private void saveMode() {
        String value = mode.get() == 0 ? "scroll" : mode.get() == 2 ? "track" : "formal";
        var config = ClientChartAccess.config();
        if (value.equals(config.playbackMode)) return;
        try {
            ClientChartAccess.editConfig(next -> next.playbackMode = value);
            ClientChartAccess.status("播放方式已保存");
        } catch (java.io.IOException exception) {
            syncFields();
            ClientChartAccess.status("播放方式保存失败");
        }
    }

    private void renderSpeedShortcuts() {
        float width=SongNavigator.column(RATES.length);
        for(int index=0;index<RATES.length;index++){
            if(index>0)ImGui.sameLine();
            double preset=RATES[index];
            if(pill((int)preset+"%",speed.get()==preset,width))setSpeed(preset,speed.get());
        }
    }

    private void setSpeed(double requested, double previous) {
        double normalized = PlaybackSpeedPresets.normalize(requested);
        speed.set(normalized);
        if (Double.compare(previous, normalized) != 0) {
            RhythmcMakerClient.setPlaybackPitchPercent(normalized);
            speed.set(RhythmcMakerClient.getPlaybackPitchPercent());
        }
    }

    @Override
    public void removed() {
        var c=ClientChartAccess.activeChart();
        if(pendingRange&&c!=null)Workstation.save(c);
        pendingRange=false;
        super.removed();
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
    }
}
