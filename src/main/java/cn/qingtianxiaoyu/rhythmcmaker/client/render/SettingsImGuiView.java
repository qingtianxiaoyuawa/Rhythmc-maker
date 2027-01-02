package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;
import cn.qingtianxiaoyu.rhythmcmaker.client.ClientChartAccess;
import cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;
import net.minecraft.client.MinecraftClient;

public final class SettingsImGuiView {
    private static final int PAGE_EDITOR = 0;
    private static final int PAGE_SOUND = 2;
    private static final int PAGE_DISPLAY = 1;
    private static final int PAGE_HELP = 5, PAGE_CONTROLS=3, PAGE_STORAGE=4;
    private boolean wheelOpen,snapshotOpen;
    private static final double MIN_AUTOSAVE = 0.05;
    private static final double MAX_AUTOSAVE = 86400.0;
    private static final double MIN_REFRESH = 0.05;
    private static final double MAX_REFRESH = 3600.0;
    private static final double MIN_SPEED = 0.1;
    private static final double MAX_SPEED = 5.0;
    private static final double MIN_MUSIC_VOLUME = 0.1;
    private static final double MAX_MUSIC_VOLUME = 2.0;
    private static final double MIN_NOTE_VOLUME = 0.1;
    private static final double MAX_NOTE_VOLUME = 5.0;
    private static final int MIN_BEAT_SCORE = 1;
    private static final int MAX_BEAT_SCORE = 32;

    private final Runnable closeAction;
    private final ImDouble autosave = new ImDouble();
    private final ImDouble refresh = new ImDouble();
    private final ImDouble speed = new ImDouble();
    private final ImInt beatScore = new ImInt();
    private final ImInt appearDistance = new ImInt();
    private final ImDouble musicVolume = new ImDouble();
    private final ImDouble noteVolume = new ImDouble();
    private final ImString lobbyContent;
    private final SettingsHelpPage help = new SettingsHelpPage();
    private int page = PAGE_EDITOR;

    public SettingsImGuiView(Runnable closeAction) {
        this.closeAction = closeAction;
        this.lobbyContent = new ImString(481);
        syncFields();
    }

    public void render(MinecraftClient client) {
        float displayWidth = ImGui.getIO().getDisplaySizeX();
        float displayHeight = ImGui.getIO().getDisplaySizeY();
        float width = Math.max(1.0f, Math.min(displayWidth - 24.0f, Math.clamp(displayWidth * 0.86f, 420, 890)));
        float height = Math.max(1.0f, Math.min(displayHeight - 24.0f, Math.clamp(displayHeight * 0.86f, 300, 610)));
        ImGui.setNextWindowPos((displayWidth - width) * 0.5f, (displayHeight - height) * 0.5f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(width, height, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSizeConstraints(Math.min(360.0f, width), Math.min(260.0f, height),
                Math.max(1.0f, displayWidth - 16.0f), Math.max(1.0f, displayHeight - 16.0f));
        if (ImGui.begin("设置##rhythmc-settings", ImGuiWindowFlags.NoCollapse)) {
            ImGuiRuntime.keepFloatingWindowVisible(displayWidth, displayHeight);

            float availableWidth = ImGui.getContentRegionAvailX();
            float sidebarWidth = Math.min(190.0f, Math.max(140.0f, availableWidth * 0.25f));
            boolean narrow = availableWidth < 430.0f;
            if (narrow) {
                ImInt selected = new ImInt(page);
                ImGui.setNextItemWidth(-1.0f);
                if (ImGui.combo("##settings-page", selected, new String[]{"制谱器设置", "显示设置", "声音设置", "操作", "保存与恢复", "帮助"})) page = selected.get();
            }
            float contentHeight = Math.max(1.0f, ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing() - 8.0f);
            if (!narrow) {
                boolean sidebarVisible = ImGui.beginChild("settings-sidebar", sidebarWidth, contentHeight, true);
                if (sidebarVisible) {
                    sidebarButton("制谱器设置", PAGE_EDITOR);
                    sidebarButton("显示设置", PAGE_DISPLAY);
                    sidebarButton("声音设置", PAGE_SOUND);
                    sidebarButton("操作", PAGE_CONTROLS);
                    sidebarButton("保存与恢复", PAGE_STORAGE);
                    sidebarButton("帮助", PAGE_HELP);
                }
                ImGui.endChild();
                ImGui.sameLine();
            }
            boolean contentVisible = ImGui.beginChild("settings-content"+page, 0.0f, contentHeight, true);
            if (contentVisible) {
                ImGui.pushStyleVar(imgui.flag.ImGuiStyleVar.ItemSpacing,10,8);
                renderPage();
                ImGui.popStyleVar();
            }
            ImGui.endChild();
            ImGui.separator();
            if (ImGui.button("关闭##settings-close")) closeAction.run();
        }
        ImGui.end();
    }

    private void sidebarButton(String label, int targetPage) {
        if (ImGuiRuntime.sidebarItem(label, page == targetPage)) page = targetPage;
    }

    private void renderPage() {
        if(page!=PAGE_STORAGE)snapshotOpen=false;
        if(page!=PAGE_CONTROLS)wheelOpen=false;
        if(page!=PAGE_DISPLAY){waveOpen=false;waveProgress=0;}
        if (page == PAGE_EDITOR) renderEditorPage();
        else if (page == PAGE_SOUND) renderSoundPage();
        else if (page == PAGE_DISPLAY) renderDisplayPage();
        else if(page==PAGE_CONTROLS||page==PAGE_STORAGE)workspaceOptions();
        else renderHelpPage();
    }

    private void renderEditorPage() {
        ImGui.text("制谱器设置");
        ImGui.separator();
        renderDouble("制谱器流速倍率", speed, MIN_SPEED, MAX_SPEED, 0.1, "%.2f");
        ImGui.textWrapped("1.00 为原速。倍率只改变音符流速，不影响音乐和判定时间。");
        renderInteger("音符出现距离（格）", appearDistance, PlaybackScore.MIN_APPEAR_DISTANCE,
                PlaybackScore.MAX_APPEAR_DISTANCE, this::saveDistance);
        ImGui.textWrapped("10～50 格，默认 25 格。下次播放生效。");
        renderInteger("默认每 beat 分数", beatScore, MIN_BEAT_SCORE, MAX_BEAT_SCORE,
                value -> save(config -> config.defaultDivisionsPerBeat = value));

    }

    private void workspaceOptions(){
        var cfg=ClientChartAccess.config();
        if(page==PAGE_CONTROLS){
            ImGui.text("操作");ImGui.separator();
            if(ImGui.checkbox("吸附当前每 Beat 分数",cfg.snapGrid))save(c->c.snapGrid=!cfg.snapGrid);
            if(ImGui.checkbox("吸附书签",cfg.snapBookmarks))save(c->c.snapBookmarks=!cfg.snapBookmarks);
            ImGui.textWrapped("波形定位时按住 Alt 可临时关闭吸附。");
            ImGui.separator();
            if(cn.qingtianxiaoyu.rhythmcmaker.client.WaveStrip.header("快捷工具",wheelOpen))wheelOpen=!wheelOpen;
            if(!wheelOpen)return;
            int[] keys={258,75,59,96,92,299};
            String[] labels={"Tab","K","分号 ;","反引号 `","反斜杠","F10"};
            var index=new imgui.type.ImInt();
            for(int i=0;i<keys.length;i++)if(cfg.wheelKey==keys[i])index.set(i);
            fieldLabel("轮盘快捷键",186,0);
            if(ImGui.combo("##轮盘快捷键",index,labels))save(c->c.wheelKey=keys[index.get()]);
            ImGui.textWrapped("轻按打开上次使用的工具，按住选择，松开确认。移回中心松开取消。");
            int[] order=cn.qingtianxiaoyu.rhythmcmaker.client.QuickTools.order(cfg.wheelOrder);
            String[] names={"上","右上","右","右下","下","左下","左","左上"};
            boolean wide=ImGui.getContentRegionAvailX()>418;
            float cell=(ImGui.getContentRegionAvailX()-2*ImGui.getStyle().getItemSpacingX())/3;
            int[] slots=wide?new int[]{7,0,1,6,-1,2,5,4,3}:new int[]{0,1,2,3,4,5,6,7};
            for(int pos=0;pos<slots.length;pos++){
                int i=slots[pos];
                if(wide&&pos%3!=0)ImGui.sameLine();
                if(i<0){ImGui.dummy(cell,ImGui.getFrameHeight());continue;}
                index.set(order[i]);
                if(wide)ImGui.setNextItemWidth(cell);
                else fieldLabel(names[i],264,0);
                if(ImGui.combo("##wheel"+i,index,cn.qingtianxiaoyu.rhythmcmaker.client.QuickTools.LABELS)){
                    for(int j=0;j<8;j++)if(order[j]==index.get())order[j]=order[i];
                    order[i]=index.get();
                    String data=java.util.Arrays.toString(order).replaceAll("[^0-9,]","");
                    save(c->c.wheelOrder=data);
                }
            }
            if(ImGui.button("恢复默认轮盘"))save(c->{c.wheelKey=258;c.wheelOrder="0,1,2,3,4,5,6,7";});
        }
        if(page!=PAGE_STORAGE)return;
        ImGui.text("保存与恢复");ImGui.separator();
        renderDouble("自动保存间隔 (s)", autosave, MIN_AUTOSAVE, MAX_AUTOSAVE, 10.0, "%.2f");
        ImGui.textWrapped("在谱面菜单的工程管理中查看或恢复快照。");
        if(cn.qingtianxiaoyu.rhythmcmaker.client.WaveStrip.header("工程快照",snapshotOpen))snapshotOpen=!snapshotOpen;
        if(snapshotOpen){
            ImGui.textWrapped("仅在修改后定时创建。间隔设为 0 可关闭定时快照。始终保留最新和已固定的快照。");
            renderInteger("间隔（分钟）",new imgui.type.ImInt(cfg.snapshotMinutes),0,120,v->save(c->c.snapshotMinutes=v));
            renderInteger("最近保留（份）",new imgui.type.ImInt(cfg.snapshotCount),1,200,v->save(c->c.snapshotCount=v));
            renderInteger("每日保留（天）",new imgui.type.ImInt(cfg.snapshotDaily),0,90,v->save(c->c.snapshotDaily=v));
            renderInteger("每张谱面（MiB）",new imgui.type.ImInt(cfg.snapshotMiB),64,16384,v->save(c->c.snapshotMiB=v));
        }
    }

    private void renderSoundPage() {
        ImGui.text("声音设置");
        ImGui.separator();
        renderDouble("音乐音量", musicVolume, MIN_MUSIC_VOLUME, MAX_MUSIC_VOLUME, 0.1, "%.2f");
        renderDouble("音符判定音量", noteVolume, MIN_NOTE_VOLUME, MAX_NOTE_VOLUME, 0.1, "%.2f");
        cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.soundControls(noteVolume.get());
    }

    private boolean waveOpen;
    private float waveProgress;
    private void waveform(){
        var w=ClientChartAccess.config().waveform.copy();
        ImGui.separator();
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        float titleWidth=Math.max(40,Math.min(labelWidth()-10,ImGui.getContentRegionAvailX()-78));
        if(ImGui.invisibleButton("##drawer-wave",titleWidth,ImGui.getFrameHeight())&&w.enabled)waveOpen=!waveOpen;
        var draw=ImGui.getWindowDrawList();
        float mid=y+ImGui.getFrameHeight()/2;
        if(w.enabled){
            if(waveOpen)draw.addTriangleFilled(x+1,mid-3,x+11,mid-3,x+6,mid+3,0xffefc888);
            else draw.addTriangleFilled(x+3,mid-5,x+3,mid+5,x+9,mid,0xffefc888);
        }
        draw.addText(x+(w.enabled?17:0),mid-ImGui.getTextLineHeight()*.5f,0xfff7eee2,"制谱器轨道波形");
        ImGui.sameLine();
        boolean dirty=false;
        if(ImGui.checkbox(w.enabled?"开启##waveOn":"关闭##waveOn",w.enabled)){
            dirty=true;w.enabled=!w.enabled;waveOpen=false;
        }
        if(!w.enabled)waveOpen=false;
        waveProgress=Math.clamp(waveProgress+(waveOpen?1:-1)*ImGui.getIO().getDeltaTime()*7,0,1);
        if(waveProgress>0){
            float full=ImGui.getFrameHeightWithSpacing()*(ImGui.getContentRegionAvailX()<labelWidth()+154?15:8)+8;
            if(ImGui.beginChild("##waveOptions",0,Math.max(1,full*waveProgress*(2-waveProgress)),false,
                    ImGuiWindowFlags.NoScrollWithMouse|ImGuiWindowFlags.NoScrollbar)){
                ImGui.beginDisabled(!waveOpen);
                var n=new ImInt(w.side);
                fieldLabel("显示位置",264,0);
                if(ImGui.combo("##显示位置",n,new String[]{"左侧","右侧","双侧"})){w.side=n.get();dirty=true;}
                n.set(w.bands?1:0);
                fieldLabel("波形样式",264,0);
                if(ImGui.combo("##波形样式",n,new String[]{"普通波形","分频波形"})){w.bands=n.get()==1;dirty=true;}
                float[] v={w.height};
                fieldLabel("波形高度",264,0);
                if(ImGui.sliderFloat("##波形高度",v,.1f,3,"%.2f 格")){w.height=v[0];dirty=true;}
                v[0]=w.alpha*100;
                fieldLabel("不透明度",264,0);
                if(ImGui.sliderFloat("##不透明度",v,10,100,"%.0f%%")){w.alpha=v[0]/100;dirty=true;}
                v[0]=w.gap;
                fieldLabel("外侧间距",264,0);
                if(ImGui.sliderFloat("##外侧间距",v,0,3,"%.2f 格")){w.gap=v[0];dirty=true;}
                n.set(w.distance);
                fieldLabel("显示距离",264,0);
                if(ImGui.sliderInt("##显示距离",n.getData(),16,128,"%d 格")){w.distance=n.get();dirty=true;}
                float[] rgba=new float[4];
                for(int i=0;i<4;i++)rgba[i]=((w.color>>>(8*i))&255)/255f;
                ImGui.beginDisabled(w.bands);
                fieldLabel("波形颜色",264,0);
                if(ImGui.colorEdit4("##波形颜色",rgba)){
                    w.color=0;for(int i=0;i<4;i++)w.color|=Math.round(255*rgba[i])<<(i*8);
                    dirty=true;
                }
                ImGui.endDisabled();
                if(ImGui.button("恢复默认设置##wave")){w=new RhythmcMakerConfig.WaveOptions();w.enabled=true;dirty=true;}
                ImGui.endDisabled();
            }
            ImGui.endChild();
        }
        if(dirty){var next=w.copy();save(config->config.waveform=next);}
        ImGui.separator();
    }

    private void renderDisplayPage() {
        ImGui.text("显示设置");ImGui.separator();
        var path=new imgui.type.ImInt(Integer.numberOfTrailingZeros(Integer.highestOneBit(Math.clamp(ClientChartAccess.config().pathBeats,1,8))));
        fieldLabel("判定路径预览 · Alt + X",186,0);
        if(ImGui.combo("##判定路径预览 · Alt + X",path,new String[]{"1 Beat","2 Beat","4 Beat","8 Beat"}))
            save(c->c.pathBeats=1<<path.get());
        renderDouble("谱面信息刷新间隔 (s)", refresh, MIN_REFRESH, MAX_REFRESH, 0.05, "%.2f");
        ImGui.separator();
        cn.qingtianxiaoyu.rhythmcmaker.client.StyleClient.styleControls();
        waveform();
        ImGui.text("制谱器大厅正文内容");
        ImGui.setNextItemWidth(-1.0f);
        if (ImGui.inputTextMultiline("##lobby-content", lobbyContent, -1.0f, 120.0f, ImGuiInputTextFlags.CallbackResize)) {
            String value = RhythmcMakerConfig.limitSidebar(lobbyContent.get().replace("\r\n", "\n"));
            lobbyContent.set(value);
            save(config -> config.lobbySidebarContent = value);
        }
        ImGui.textWrapped("输入框支持换行，HUD 会按换行显示；文本不会自动折行。");
    }

    private void renderHelpPage() {
        help.render();
    }

    private static float labelWidth() {
        var size = new imgui.ImVec2();
        ImGui.calcTextSize(size, "判定路径预览 · Alt + X");
        return size.x + 14;
    }

    public static void fieldLabel(String label, float width, float trailing) {
        float column = labelWidth();
        float left = ImGui.getCursorPosX();
        boolean inline = ImGui.getContentRegionAvailX() >= column + 154;
        ImGui.alignTextToFramePadding();
        ImGui.textUnformatted(label);
        if (inline) ImGui.sameLine(left + column);
        ImGui.setNextItemWidth(Math.max(1, Math.min(width, ImGui.getContentRegionAvailX() - trailing)));
    }

    private void renderDouble(String label, ImDouble field, double minimum, double maximum, double step, String format) {
        fieldLabel(label, 186, 78);
        double previous = field.get();
        boolean changed = ImGui.inputDouble("##" + label, field, 0.0, 0.0, format);
        double value = Double.isNaN(field.get()) ? previous : Math.max(minimum, Math.min(maximum, field.get()));
        if (value != field.get()) {
            field.set(value);
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("-##minus-" + label)) {
            field.set(clamp(field.get() - step, minimum, maximum));
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("+##plus-" + label)) {
            field.set(clamp(field.get() + step, minimum, maximum));
            changed = true;
        }
        if (changed) applyDouble(label, field.get());
    }

    private void renderInteger(String label, ImInt field, int minimum, int maximum, java.util.function.IntConsumer apply) {
        fieldLabel(label, 186, 78);
        boolean changed = ImGui.inputInt("##" + label, field, 0, 0);
        int value = Math.max(minimum, Math.min(maximum, field.get()));
        if (value != field.get()) {
            field.set(value);
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("-##minus-" + label)) {
            field.set(Math.max(minimum, field.get() - 1));
            changed = true;
        }
        ImGui.sameLine();
        if (ImGui.button("+##plus-" + label)) {
            field.set(Math.min(maximum, field.get() + 1));
            changed = true;
        }
        if (changed) apply.accept(field.get());
    }

    private void saveDistance(int value) {
        var client = MinecraftClient.getInstance();
        ClientChartAccess.saveNoteDistance(value).whenCompleteAsync((ignored, error) -> {
            if (error != null && appearDistance.get() == value) appearDistance.set(ClientChartAccess.config().noteAppearDistance);
            ClientChartAccess.status(error == null ? "设置已保存" : "设置保存失败");
        }, client);
    }

    private void applyDouble(String label, double value) {
        save(config -> {
            if (label.startsWith("自动保存")) config.autosaveIntervalSeconds = value;
            else if (label.startsWith("谱面信息")) config.sidebarRefreshIntervalSeconds = value;
            else if (label.equals("制谱器流速倍率")) config.playerSpeed = value;
            else if (label.startsWith("音乐音量")) config.musicVolumeMultiplier = value;
            else if (label.startsWith("音符判定")) config.noteJudgementVolumeMultiplier = value;
        });
    }

    private void syncFields() {
        var config = ClientChartAccess.config();
        autosave.set(config.autosaveIntervalSeconds);
        refresh.set(config.sidebarRefreshIntervalSeconds);
        speed.set(config.playerSpeed);
        appearDistance.set(config.noteAppearDistance);
        beatScore.set(config.defaultDivisionsPerBeat);
        musicVolume.set(config.musicVolumeMultiplier);
        noteVolume.set(config.noteJudgementVolumeMultiplier);
        lobbyContent.set(config.lobbySidebarContent);
    }

    private void save(java.util.function.Consumer<RhythmcMakerConfig> change) {
        try {
            ClientChartAccess.editConfig(change);
            ClientChartAccess.status("设置已保存");
        } catch (Exception exception) {
            syncFields();
            ClientChartAccess.status("设置保存失败");
        }
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Double.isFinite(value) ? Math.max(minimum, Math.min(maximum, value)) : minimum;
    }
}
