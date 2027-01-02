package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestRecords.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import imgui.ImGui;
import imgui.flag.*;
import imgui.type.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestHud.*;

final class PlayTestPanel extends Screen {
    private enum Page { SETTINGS,HISTORY,RESULT,DETAIL,PAUSE }
    private static final String[] MODES={"手动游玩","Auto Play"};
    private static final String[] ROWS={"留空","连击","准度","判定统计","完成进度"};
    private static final String[] SOUND={"经典","底鼓＋低音","竖琴","木琴","钟","官方默认"};
    private static final String[] TABS={"游玩设置","显示与反馈","判定音","单人计分板"};
    private final Screen parent;
    private final PlayTestRecords book;
    private Page page,previous;
    private Result selected;
    private float resumeScroll=-1;
    private int resumeRow=-1;
    private final ImInt filter=new ImInt(),scope=new ImInt(),sort=new ImInt();
    private int tab;
    private Options draft;
    private CompletableFuture<Void> writing;
    private final long opened=System.nanoTime();

    static final class Entry {
        private CompletableFuture<PlayTestRecords> future;
        void invalidate(){future=null;}
        private final ImInt mode=new ImInt(),origin=new ImInt(),beat=new ImInt(1),speed=new ImInt(2);
        private final WaveStrip audioWave=new WaveStrip();
        private final ImInt attempts=new ImInt(3),goalRuns=new ImInt(1);
        private final ImDouble gap=new ImDouble(1),lead=new ImDouble(2),goal=new ImDouble(0);
        private boolean repeat,miss,results=true;
        private int lastSource=-1,intervalNotes;
        private double countedFrom=Double.NaN,countedUntil=Double.NaN;
        private ChartManifest countedChart;
        private double from,until;
        private static final double[] RATES={.5,.75,1,1.25,1.5,2};
        void draw(ChartMenuScreen parent,ChartManifest menu,boolean saving){
            var mc=MinecraftClient.getInstance();
            if(menu==null || mc.getServer()==null || mc.player==null){ImGui.textDisabled("请在本机谱面中使用实机测试");return;}
            if(saving){future=null;ImGui.textDisabled("正在保存谱面…");return;}
            if(future==null)try{
                var chart=RhythmcMaker.activeChartSnapshot(mc.getServer(),menu.id);
                if(chart==null){ImGui.textDisabled("正在同步谱面…");return;}
                var root=FabricLoader.getInstance().getConfigDir().resolve("rhythmc_maker/playtest").resolve(mc.player.getUuid().toString());
                var options=cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths.root().resolve("playtest").resolve(mc.player.getUuid()+".json");
                future=new PlayTestRecords(chart,root,ClientChartAccess.activeAudioPath(),options).load(SceneEditStorage.sceneRoot(mc.getServer(),chart.id));
                beat.set(Math.max(1,chart.selectedStartBeat));
            }catch(Exception failure){future=CompletableFuture.failedFuture(failure);}
            if(future.isCompletedExceptionally()){
                ImGui.textWrapped("无法读取歌曲或成绩，请检查当前谱面的音频与本机存储。");
                if(ImGui.button("重试"))future=null;return;
            }
            var data=future.getNow(null);
            if(data==null){ImGui.textDisabled("正在核对谱面版本与历史成绩…");return;}
            var chart=data.chart;
            action("实机测试","游玩端设置",()->mc.setScreen(new PlayTestPanel(parent,data,Page.SETTINGS)));
            int count=data.noteCount();
            float width=ImGui.getContentRegionAvailX();
            String chartName=chart.title+"   ·   "+chart.difficulty+"  Lv."+chart.level;
            String songInfo=time(chart.durationSeconds)+"    "+count+" 个音符    "+Math.max(1,chart.tracks.size())+" 条轨道";
            title(chartName);
            var size=new imgui.ImVec2();
            ImGui.calcTextSize(size,chartName+"    "+songInfo);
            if(size.x+8<width)ImGui.sameLine();
            ImGui.textDisabled(songInfo);
            ImGui.spacing();ImGui.separator();
            action("个人最佳","查看历史成绩",()->mc.setScreen(new PlayTestPanel(parent,data,Page.HISTORY)));
            var best=data.best();
            if(best==null)ImGui.textDisabled("当前版本暂无正式成绩");
            else{
                accent(percent(best.acc())+"    "+PlayTest.rank(best.acc())+"    "+best.clear());
                ImGui.textWrapped(best.date()+"    最高连击 "+data.bestCombo());
            }
            ImGui.spacing();ImGui.separator();ImGui.spacing();
            float second=ImGui.getCursorPosX()+width*.5f;
            boolean wide=width>=580;
            if(wide){ImGui.setNextItemWidth(width*.5f-96);ImGui.combo("游玩模式",mode,MODES);ImGui.sameLine(second);}
            else combo("游玩模式",mode,MODES);
            combo("播放倍率",speed,new String[]{"0.50×","0.75×","1.00×","1.25×","1.50×","2.00×"});
            if(Workstation.testMark==1){origin.set(4);lastSource=-1;Workstation.testMark=-1;}
            combo("测试范围",origin,new String[]{"从头开始","当前起始 Beat  ·  "+chart.selectedStartBeat,"指定 Beat","指定区间","当前循环区间","书签区间","选中范围"});
            PlayTest.Practice practice=null;
            boolean valid=true;
            if(origin.get()>=3){
                var d=Workstation.data(chart);
                double limit=Authoring.last(chart);
                if(lastSource!=origin.get()){
                    from=origin.get()==3?chart.playbackStart(chart.selectedStartBeat):d.start(chart);
                    until=origin.get()==3?Math.min(limit,from+8):d.end(chart);
                    if(origin.get()==4)lead.set(d.lead);
                    if(origin.get()==5)until=from;
                    if(origin.get()==6){
                        var box=Workstation.selection(chart);
                        if(box==null)until=from;
                        else{from=box[0];until=Math.min(limit,box[1]);}
                    }
                }
                if(origin.get()==5){
                    ImGui.setNextItemWidth(-1);
                    SongNavigator.pickMark(chart,m->{from=m.start(chart);until=m.end(chart);});
                }
                if(origin.get()==6&&Workstation.selection(chart)==null)ImGui.textDisabled("没有选中范围，可在下方拖动设置");
                audioWave.practice(chart,from,until);
                if(audioWave.changed){from=audioWave.practiceIn;until=audioWave.practiceOut;}
                float w=SongNavigator.column(2);
                ImGui.text("入点");ImGui.sameLine();from=SongNavigator.field("##testIn",from,limit,true,Math.max(45,w-48));
                ImGui.sameLine();ImGui.text("出点");ImGui.sameLine();until=SongNavigator.field("##testOut",until,limit,true,-1);
                ImGui.text("提前播放（Beat）");ImGui.sameLine();ImGui.setNextItemWidth(105);
                if(ImGui.inputDouble("##lead",lead,1,4,"%.2f"))lead.set(Authoring.finite(lead.get(),128));
                if(wide)ImGui.sameLine(second);
                valid=until>from&&Authoring.time(chart,until)-Authoring.time(chart,from)>=.025;
                if(valid){
                    if(countedChart!=chart||countedFrom!=from||countedUntil!=until){
                        countedChart=chart;countedFrom=from;countedUntil=until;intervalNotes=0;
                        for(var n:chart.notes)if(n!=null&&!n.visualOnly&&n.type>=0&&n.type<=3&&n.beat>=from&&n.beat<until)intervalNotes++;
                    }
                    count=intervalNotes;
                    ImGui.textDisabled(count+" 个音符   ·   "+time((Authoring.time(chart,until)-Authoring.time(chart,from))/RATES[speed.get()])+"   ·   不含出点");
                }else ImGui.textDisabled("请拖动波形选择有效的测试区间");
                if(ImGui.checkbox("显示成绩",results))results=!results;
                ImGui.sameLine();
                if(ImGui.checkbox("连续练习",repeat))repeat=!repeat;
                if(repeat){
                    if(width>=360)ImGui.sameLine();
                    if(ImGui.checkbox("MISS 时重开",miss))miss=!miss;
                    ImGui.setNextItemWidth(112);ImGui.inputInt("最多测试次数",attempts);attempts.set(Math.clamp(attempts.get(),1,1000));
                    if(wide)ImGui.sameLine(second);
                    ImGui.setNextItemWidth(112);if(ImGui.inputDouble("间隔（秒）",gap,.5,1,"%.1f"))gap.set(Authoring.finite(gap.get(),60));
                    ImGui.setNextItemWidth(112);if(ImGui.inputDouble("目标准确率（0 关闭）",goal,1,5,"%.1f%%"))goal.set(Authoring.finite(goal.get(),100));
                    if(goal.get()>0){
                        if(wide)ImGui.sameLine(second);
                        ImGui.setNextItemWidth(112);ImGui.inputInt("连续达标次数",goalRuns);goalRuns.set(Math.clamp(goalRuns.get(),1,attempts.get()));}
                }
                if(valid)practice=new PlayTest.Practice(from,until,lead.get(),gap.get(),repeat&&miss,repeat?attempts.get():1,
                        repeat?goal.get():0,goalRuns.get(),results);
            }
            lastSource=origin.get();
            if(origin.get()==2){
                ImGui.setNextItemWidth(-90);ImGui.inputInt("起始 Beat",beat);
                beat.set(Math.clamp(beat.get(),1,Math.max(1,chart.beatCount)));
            }
            var opt=data.options;
            var config=new PlayTest.Setup(mode.get()==1,origin.get(),origin.get()==0?1:origin.get()==1?chart.selectedStartBeat:practice==null?beat.get():(int)from+1,
                    RATES[speed.get()],opt.basic,opt.speed/10f,opt.skin==1,practice);
            if(config.auto()){
                ImGui.textWrapped("自动瞄准和点击，请自行移动完成 HOLD 和 DODGE。");
                if(width>=645)ImGui.sameLine();
            }
            if(!PlayTestRecords.eligible(config,false))ImGui.textDisabled("保留历史记录，不计入个人最佳");
            ImGui.spacing();
            ImGui.beginDisabled(!valid||count==0||TrackEditorClient.busy());
            if(ImGui.button(!valid?"请选择有效范围":count==0?"当前范围暂无音符":"开始测试",-1,34))PlayTestClient.start(data,config);
            ImGui.endDisabled();
            ImGui.textWrapped("右键使用快捷栏物品   ·   第 5 格重开   ·   第 9 格退出");
            if(data.skipped>0)ImGui.textWrapped("部分本机记录无法读取，已保留原文件。");
        }
    }
    private PlayTestPanel(Screen parent,PlayTestRecords book,Page page){
        super(Text.literal("实机测试"));this.parent=parent;this.book=book;this.page=page;
        if(page==Page.SETTINGS)draft=PlayTestRecords.JSON.fromJson(PlayTestRecords.JSON.toJson(book.options),Options.class);
    }
    static PlayTestPanel result(PlayTestRecords book,Result result,CompletableFuture<Void> write){
        var panel=new PlayTestPanel(null,book,Page.RESULT);panel.selected=result;panel.writing=write;return panel;
    }
    static PlayTestPanel pause(){return new PlayTestPanel(null,null,Page.PAUSE);}
    @Override public boolean shouldPause(){return page==Page.PAUSE;}
    @Override public void removed(){ImGuiRuntime.discardPendingDrawData();}
    @Override public void renderBackground(DrawContext c,int x,int y,float delta){}
    @Override public boolean keyPressed(KeyInput key){if(key.isEscape())back();return true;}
    private void back(){
        if(page==Page.PAUSE)PlayTestClient.resume();
        else if(page==Page.DETAIL)page=previous;
        else client.setScreen(parent);
    }
    // ImGui's formatted labels consume '%' in scores and song titles.
    static void accent(String s){
        ImGui.pushStyleColor(ImGuiCol.Text,0xffffdb63);
        ImGui.textUnformatted(s);
        ImGui.popStyleColor();
    }
    private static void title(String text){
        ImGui.pushTextWrapPos(0);
        ImGui.textUnformatted(text);
        ImGui.popTextWrapPos();
    }
    private static void action(String title,String button,Runnable onClick){
        ImGui.alignTextToFramePadding();accent(title);
        if(ImGui.getContentRegionAvailX()>205)ImGui.sameLine(ImGui.getWindowContentRegionMaxX()-116);
        if(ImGui.button(button,112,0))onClick.run();
    }
    private static void combo(String key,ImInt value,String[] choices){
        ImGui.setNextItemWidth(Math.max(64,ImGui.getContentRegionAvailX()-96));ImGui.combo(key,value,choices);
    }
    private static int select(String key,int value,String... choices){
        var v=new ImInt(value);combo(key,v,choices);return v.get();
    }
    private static int slider(String key,int value,int min,int max,String format){
        var v=new int[]{value};ImGui.setNextItemWidth(Math.max(64,ImGui.getContentRegionAvailX()-96));
        ImGui.sliderInt(key,v,min,max,format);return Math.clamp(v[0],min,max);
    }
    @Override public void render(DrawContext ctx,int mx,int my,float delta){
        if(client.player==null || !RhythmcMakerClient.isEditorDimension(client)){client.setScreen(null);return;}
        ctx.applyBlur();ctx.fill(0,0,width,height,0x66071121);
        if(!ImGuiRuntime.beginFrame(client))return;
        try{
            float dw=ImGui.getIO().getDisplaySizeX(),dh=ImGui.getIO().getDisplaySizeY();
            float w=Math.max(1,Math.min(dw-18,page==Page.PAUSE?318:page==Page.RESULT?492:745));
            float h=Math.max(1,Math.min(dh-18,page==Page.PAUSE?220:page==Page.RESULT?376:page==Page.SETTINGS?408:472));
            ImGui.setNextWindowPos((dw-w)/2,(dh-h)/2,ImGuiCond.Always);ImGui.setNextWindowSize(w,h,ImGuiCond.Always);
            if(ImGui.begin("##trial-"+page,ImGuiWindowFlags.NoTitleBar|ImGuiWindowFlags.NoResize|ImGuiWindowFlags.NoCollapse|ImGuiWindowFlags.NoBackground|ImGuiWindowFlags.NoMove|ImGuiWindowFlags.NoSavedSettings)){
                PanelBackdrop.window(ctx,false);
                switch(page){
                    case PAUSE->{
                        accent("实机测试已暂停");ImGui.textDisabled("继续后将计为练习成绩");ImGui.spacing();
                        if(ImGui.button("继续游玩",-1,36))PlayTestClient.resume();
                        if(ImGui.button("重新开始",-1,36))PlayTestClient.leave(true);
                        if(ImGui.button("返回制谱",-1,36))PlayTestClient.leave(false);
                    }
                    case SETTINGS->settings(ctx);
                    case HISTORY->history();
                    case RESULT->resultPage(ctx);
                    case DETAIL->detail();
                }
            }
            ImGui.end();
        }finally{ImGuiRuntime.endFrame();if(client.currentScreen!=this)ImGuiRuntime.discardPendingDrawData();}
    }
    private void settings(DrawContext ctx){
        action("游玩端设置","取消",this::back);
        ImGui.separator();
        float available=ImGui.getContentRegionAvailX();
        float h=Math.max(1,ImGui.getContentRegionAvailY()-42);
        boolean wide=available>=620;
        float nav=available<480?0:124;
        if(nav>0){
            if(ImGui.beginChild("sections",nav,h,false)){
                for(int i=0;i<TABS.length;i++)if(ImGuiRuntime.sidebarItem(TABS[i],tab==i))tab=i;
            }
            ImGui.endChild();ImGui.sameLine();
        }
        if(ImGui.beginChild("options",wide?Math.max(260,ImGui.getContentRegionAvailX()-224):0,h,false,ImGuiWindowFlags.NoBackground)){
            if(nav==0)tab=select("分类",tab,TABS);
            var o=draft;
            switch(tab){
                case 0->{
                    o.basic=select("游玩场地",o.basic?1:0,"谱面场景","仅基础平台 · 练习")==1;
                    int[] speed={o.speed};
                    ImGui.setNextItemWidth(-96);ImGui.sliderInt("谱面流速",speed,1,50,String.format(Locale.ROOT,"%.1f×",o.speed*.1));
                    var input=new ImFloat(speed[0]/10f);ImGui.setNextItemWidth(-96);
                    ImGui.inputFloat("流速倍率",input,.1f,.5f,"%.1f");
                    o.speed=Math.clamp(Math.round(input.get()*10),1,50);
                    ImGui.textWrapped("只改变音符移动速度。歌曲速度、判定时窗和制谱器预览保持不变。");
                    ImGui.spacing();o.skin=select("音符皮肤",o.skin,"默认","透明");
                }
                case 1->{
                    o.indicator=select("判定提示",o.indicator,"悬浮文本","ActionBar","关闭");
                    if(ImGui.checkbox("显示判定位置指示",o.pointer))o.pointer=!o.pointer;
                    o.particles=select("打击粒子",o.particles,"关闭","低","中","高");
                    o.bar=select("BossBar",o.bar,"关闭","游戏时长","判定进度","完成度","完成度-","FC / AP 指示器");
                    ImGui.textWrapped("位置指示标记视线与判定平面的交点。判定提示显示本次击打结果。");
                }
                case 2->{
                    o.sound=select("判定音",o.sound,SOUND);
                    o.volume=slider("反馈音量",o.volume,0,10,o.volume*10+"%%");
                    ImGui.textWrapped("TAP、LOOK 使用所选判定音。HOLD 组首按下，三颗及以上的组尾松开。");
                    if(ImGui.button("试听判定音",-1,30))PlayTestClient.sound(o);
                }
                case 3->{
                    for(int i=0;i<5;i++)o.lines[i]=select("第 "+(i+1)+" 行",o.lines[i],ROWS);
                    ImGui.textWrapped("选择留空可在计分板中分隔不同内容。");
                }
            }
            if(!wide)preview(ctx);
        }
        ImGui.endChild();
        if(wide){
            ImGui.sameLine();
            if(ImGui.beginChild("preview",0,h,true,ImGuiWindowFlags.NoBackground))preview(ctx);
            ImGui.endChild();
        }
        ImGui.separator();
        if(ImGui.button("恢复默认",104,30))draft=new Options();
        if(writing!=null && writing.isCompletedExceptionally()){ImGui.sameLine();ImGui.textColored(1,.5f,.35f,1,"保存失败");}
        else if(writing!=null && writing.isDone()){book.options=draft;back();}
        if(writing==null||writing.isCompletedExceptionally()){
            ImGui.sameLine(Math.max(120,available-120));
            if(ImGui.button("保存并返回",120,30)){
                draft.validate();var original=book.options;book.options=draft;writing=book.saveOptions();book.options=original;
            }
        }
    }
    private void preview(DrawContext ctx){
        ImGui.spacing();accent("实时预览");ImGui.separator();
        if(tab==3){
            ImGui.text("RhythMC    Lv."+book.chart.level);ImGui.textDisabled("01:24 / 03:24");ImGui.spacing();
            for(int i:draft.lines)ImGui.textUnformatted(line(i,null).replaceAll("§.","")+" ");
        }else if(tab==2){
            accent(SOUND[draft.sound]);ImGui.textUnformatted("反馈音量   "+draft.volume*10+"%");
            ImGui.textWrapped("试听会使用当前面板的设置。");
        }else{
            String[] ids=draft.skin==0?new String[]{"tnt","observer","diamond_block","redstone_block"}:
                    new String[]{"light_gray_stained_glass","glass","light_blue_stained_glass","red_stained_glass"};
            for(int i=0;i<4;i++){
                model(ctx,"minecraft:"+ids[i],30);ImGui.sameLine();ImGui.text(PlayTest.TYPES[i]);
            }
            if(draft.indicator!=2)ImGui.textColored(1,.55f,.2f,1,"CRIT    128 COMBO");
            if(draft.pointer)accent("＋");
            if(draft.particles>0){
                float x=ImGui.getCursorScreenPosX()+62,y=ImGui.getCursorScreenPosY()+20;
                double phase=(System.nanoTime()%750000000L)/750000000d;
                for(int i=0;i<draft.particles*5;i++)ImGui.getWindowDrawList().addCircleFilled(
                        (float)(x+phase*42*Math.cos(i*2.4)),(float)(y+phase*18*Math.sin(i*2.4)),2,0xffdbefff);
                ImGui.dummy(1,40);
            }
        }
    }
    private void model(DrawContext ctx,String id,float size){
        float scale=(float)client.getWindow().getScaleFactor();
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        ImGui.dummy(size,size);
        if(y<ImGui.getWindowPosY() || y+size>ImGui.getWindowPosY()+ImGui.getWindowHeight())return;
        var mat=ctx.getMatrices();mat.pushMatrix();
        try{mat.translate(x/scale,y/scale);mat.scale(size/scale/16,size/scale/16);ctx.drawItem(ClientChartAccess.coverStack(id),0,0);}
        finally{mat.popMatrix();}
    }

    // The book is immutable while this panel is open, except for a completed
    // retry being prepended. Rebuild ordering only when that or a filter changes.
    private int shownMode=-1,shownScope=-1,shownSort=-1,shownCount=-1;
    private List<Result> historyRows=List.of();
    private void filterHistory(){
        if(shownMode==filter.get() && shownScope==scope.get() && shownSort==sort.get() && shownCount==book.entries.size())return;
        shownMode=filter.get();shownScope=scope.get();shownSort=sort.get();shownCount=book.entries.size();
        Comparator<Result> order=switch(shownSort){
            case 1->Comparator.comparingLong(Result::timestamp);case 2->Comparator.comparingDouble(Result::acc).reversed();
            case 3->Comparator.comparingInt(Result::maxCombo).reversed();default->Comparator.comparingLong(Result::timestamp).reversed();};
        historyRows=book.entries.stream().filter(r->shownScope!=0||r.version().equals(book.version))
                .filter(r->switch(shownMode){case 1->r.ranked();case 2->r.setup().auto();case 3->!r.ranked()&&!r.setup().auto()&&r.setup().practice()==null;case 4->r.setup().practice()!=null;default->true;})
                .sorted(order).toList();
    }
    private final imgui.callback.ImListClipperCallback historyItem=new imgui.callback.ImListClipperCallback(){
        @Override public void accept(int i){
            var r=historyRows.get(i);
            boolean best=r==book.best();
            ImGui.pushID(i);
            try{
                if(ImGui.selectable(r.date()+"     "+percent(r.acc())+"   "+PlayTest.rank(r.acc())+"    "+r.mode()
                        +(best?"    ★ 个人最佳":""),best)){previous=page;selected=r;resumeRow=-1;resumeScroll=0;page=Page.DETAIL;}
                ImGui.textDisabled("最高连击 "+r.maxCombo()+"     "+r.clear()+"    "+r.setup().rate()+"×    "+(r.version().equals(book.version)?"当前版本":"历史版本"));
                ImGui.separator();
            }finally{ImGui.popID();}
        }
    };

    private void history(){
        action("历史成绩","返回",this::back);
        float w=(ImGui.getContentRegionAvailX()-22)/3;
        ImGui.setNextItemWidth(w);ImGui.combo("##mode",filter,new String[]{"全部模式","正式成绩","Auto Play","练习测试","区间测试"});
        ImGui.sameLine();ImGui.setNextItemWidth(w);ImGui.combo("##scope",scope,new String[]{"当前谱面版本","所有版本"});
        ImGui.sameLine();ImGui.setNextItemWidth(w);ImGui.combo("##sort",sort,new String[]{"时间从新到旧","时间从旧到新","ACC 从高到低","最高连击从高到低"});
        filterHistory();
        ImGui.textDisabled("共 "+historyRows.size()+" 条记录   ·   点击成绩查看详情");
        if(ImGui.beginChild("scores",0,0,true)){
            imgui.ImGuiListClipper.forEach(historyRows.size(),historyItem);
        }
        ImGui.endChild();
    }
    private void resultPage(DrawContext ctx){
        var r=selected;
        float age=(System.nanoTime()-opened)/1e9f;
        boolean clear=r.sum(3)==0;
        float shine=clear?(float)Math.exp(-Math.pow((age-.45)*5,2)):0;
        ImGui.textColored(clear?1:.85f,.83f+shine*.15f,clear?.36f+shine*.55f:.85f,
                Math.min(1,.7f+age),r.clear()+"      "+r.mode());
        ImGui.separator();
        model(ctx,book.chart.coverItemId,76);ImGui.sameLine();ImGui.beginGroup();
        title(book.chart.title+"   "+book.chart.difficulty+"   Lv."+book.chart.level);
        accent(percent(r.acc())+"    "+PlayTest.rank(r.acc())+(r.best()?"     NEW BEST":""));
        ImGui.text("MAX COMBO   "+r.maxCombo());
        ImGui.endGroup();ImGui.spacing();ImGui.textDisabled(r.date());practiceLabel(r);
        ImGui.separator();
        for(int i=0;i<4;i++)ImGui.text(PlayTest.LABEL[i]+"    "+r.sum(i));
        if(writing.isCompletedExceptionally()){
            ImGui.textColored(1,.4f,.3f,1,"成绩未写入");ImGui.sameLine();
            if(ImGui.smallButton("重试保存"))writing=book.save(r);
        }else ImGui.textDisabled(writing.isDone()?"已保存至历史成绩":"正在保存…");
        if(ImGui.button("成绩详情",-1,28)){previous=page;page=Page.DETAIL;}
        if(ImGui.button("重新挑战",-1,28))PlayTestClient.start(book,r.setup());
        if(ImGui.button("返回制谱",-1,28))back();
    }
    private void practiceLabel(Result r){
        var p=r.setup().practice();if(p==null)return;
        ImGui.textWrapped(Workstation.rangeName(p.from(),p.until())+"  ·  "+Math.max(1,r.rounds().size())+" 次尝试  ·  本轮成绩");
        if(r.rounds().size()>1)ImGui.textDisabled("最高准确率 "+percent(r.rounds().stream().mapToDouble(Double::doubleValue).max().orElse(0))+
                "    提前重开 "+r.rounds().stream().filter(v->v<0).count()+" 次");
    }
    private void detail(){
        var r=selected;
        action(r.mode()+"   "+percent(r.acc())+"   "+PlayTest.rank(r.acc()),"返回",this::back);
        ImGui.textWrapped(r.date()+"   ·   "+r.clear()+"   ·   最高连击 "+r.maxCombo()+(r.best()?"   ·   当时最佳":""));
        practiceLabel(r);
        ImGui.textDisabled("起始 Beat "+r.setup().beat()+"     播放倍率 "+r.setup().rate()+"×     谱面流速 "+r.setup().speed()+"×");
        ImGui.separator();
        if(ImGui.beginTable("stats",5)){
            ImGui.tableNextRow();ImGui.tableNextColumn();ImGui.text("音符");
            for(String s:PlayTest.LABEL){ImGui.tableNextColumn();accent(s);}
            for(int i=0;i<4;i++){
                ImGui.tableNextRow();ImGui.tableNextColumn();ImGui.text(PlayTest.TYPES[i]);
                for(int v:r.counts()[i]){ImGui.tableNextColumn();ImGui.text(""+v);}
            }
            ImGui.endTable();
        }
        ImGui.separator();accent("判定偏差   ·   点击定位至制谱器");
        if(ImGui.beginChild("issues",0,0,true)){
            if(resumeScroll>=0){ImGui.setScrollY(resumeScroll);resumeScroll=-1;}
            if(r.issues().isEmpty())ImGui.textDisabled("全部命中 CRIT");
            float pitch=ImGui.getTextLineHeightWithSpacing();
            float top=ImGui.getCursorPosY();
            int size=r.issues().size();
            int first=Math.min(size,Math.max(0,(int)(ImGui.getScrollY()/pitch)-1));
            int end=Math.min(size,first+3+(int)(ImGui.getWindowHeight()/pitch));
            ImGui.setCursorPosY(top+first*pitch);
            for(int i=first;i<end;i++){
                var hit=r.issues().get(i);
                String desc=String.format(Locale.ROOT,"Beat %.3f    %s    Track %d    %s    %+d ms   %s",hit.beat()+1,
                        PlayTest.TYPES[hit.type()],hit.track(),PlayTest.LABEL[hit.result()],hit.delta(),hit.reason());
                if(ImGui.selectable(desc+"##row"+i,i==resumeRow) && PlayTestClient.locate(this,book,hit)){
                    resumeScroll=ImGui.getScrollY();
                    resumeRow=i;
                }
            }
            if(end<size)ImGui.dummy(1,(size-end)*pitch);
        }
        ImGui.endChild();
    }
}
