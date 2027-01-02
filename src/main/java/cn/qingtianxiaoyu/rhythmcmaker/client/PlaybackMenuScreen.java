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
    private boolean clock,pendingRange;
    private static final double[] RATES={25,50,75,100,150,200};
    private final ImDouble speed = new ImDouble();

    PlaybackMenuScreen() {
        super(Text.literal("播放"));
        syncFields();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.min(Math.max(530,displayWidth*.54f),displayWidth-24);
            float height = Math.min(width<570?514:468,displayHeight-24);
            ImGui.setNextWindowPos((displayWidth-width)*.5f,(displayHeight-height)*.5f,ImGuiCond.Always);
            ImGui.setNextWindowSize(width,height,ImGuiCond.Always);
            if(ImGui.begin("播放设置##playback-menu",ImGuiWindowFlags.NoCollapse|ImGuiWindowFlags.NoResize)){
                var chart=ClientChartAccess.resolveActiveChart();
                if(chart==null)ImGui.textDisabled("当前未加载谱面");
                else{
                    if(ImGui.beginChild("player-content",0,Math.max(40,ImGui.getContentRegionAvailY()-51),false)){
                        float third=SongNavigator.column(3);
                        for(int i=0;i<3;i++){
                            if(i>0)ImGui.sameLine();
                            if(pill(MODES[i],mode.get()==i,third)){mode.set(i);saveMode();}
                        }
                        ImGui.spacing();ImGui.separator();ImGui.spacing();
                        var d=Workstation.data(chart);
                        ImGui.textColored(0xfff5cf8c,"播放区间");
                        if(ImGui.getContentRegionAvailX()>320){ImGui.sameLine();ImGui.textDisabled(Workstation.rangeName(d.start(chart),d.end(chart)));}
                        if(ImGui.getContentRegionAvailX()>435){ImGui.sameLine();wave.modes();}
                        wave.overview(chart,d.start(chart),75,true);
                        if(wave.changed){
                            d.in=wave.pick;
                            if(d.end(chart)<=d.in)d.out=null;
                            pendingRange=true;
                        }
                        if(pendingRange&&!ImGui.isMouseDown(0)){Workstation.save(chart);pendingRange=false;}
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
                        float size=SongNavigator.column(4);
                        if(ImGui.button("当前位置",size,0)){d.in=Workstation.playerBeat(chart);if(!d.valid(chart))d.out=null;Workstation.save(chart);}
                        ImGui.sameLine();
                        var range=Workstation.selection(chart);
                        ImGui.beginDisabled(range==null);
                        if(ImGui.button("选中范围",size,0)&&range!=null)Workstation.setRange(chart,range[0],range[1]);
                        ImGui.endDisabled();
                        ImGui.sameLine();ImGui.setNextItemWidth(size);
                        SongNavigator.pickMark(chart,m->{d.in=m.start(chart);d.out=m.until()>m.at()?Double.valueOf(m.end(chart)):null;Workstation.save(chart);});
                        ImGui.sameLine();
                        if(ImGui.button("全曲",size,0)){d.in=0.;d.out=null;Workstation.save(chart);}
                        boolean repeat=Workstation.looping(chart);
                        ImGui.spacing();
                        if(ImGui.checkbox("循环播放   L",repeat))Workstation.enable(chart,!repeat);
                        if(repeat){
                            if(ImGui.getContentRegionAvailX()>510)ImGui.sameLine();
                            ImGui.text("提前 Beat");ImGui.sameLine();
                            var lead=new ImDouble(d.lead);ImGui.setNextItemWidth(74);
                            if(ImGui.inputDouble("##lead",lead,0,0,"%.2f")&&Double.isFinite(lead.get())){
                                d.lead=Math.clamp(lead.get(),0,128);Workstation.save(chart);
                            }
                            if(ImGui.getContentRegionAvailX()>325)ImGui.sameLine();
                            ImGui.text("间隔（秒）");ImGui.sameLine();
                            var gap=new ImDouble(d.gap);ImGui.setNextItemWidth(74);
                            if(ImGui.inputDouble("##gap",gap,0,0,"%.2f")&&Double.isFinite(gap.get())){
                                d.gap=Math.clamp(gap.get(),0,60);Workstation.save(chart);
                            }
                        }
                        if(!d.valid(chart))ImGui.textColored(0xff797aff,"出点需晚于入点至少 25 毫秒");
                        ImGui.spacing();ImGui.separator();ImGui.spacing();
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
                        ImGui.textWrapped("Shift 拖动设区间，Alt 暂停吸附。右键设书签或端点，滚轮缩放，中键拖动平移，双击中键复位。关闭面板后播放时，I / O 设入点和出点，L 切换循环，Shift + L 清除区间。");
                    }
                    ImGui.endChild();
                    ImGui.separator();
                    float w=SongNavigator.column(3);
                    if(ImGui.button("重置",w,32)){
                        var d=Workstation.data(chart);d.in=d.out=null;d.gap=d.lead=0;
                        Workstation.enable(chart,false);Workstation.save(chart);mode.set(1);saveMode();setSpeed(100,speed.get());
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
