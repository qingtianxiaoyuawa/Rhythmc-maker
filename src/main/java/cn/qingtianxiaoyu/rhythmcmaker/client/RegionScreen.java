package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.WebSidebarHud;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NotePhrases;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionRandom;
import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionComposer.*;
import imgui.ImGui;
import imgui.flag.*;
import imgui.type.*;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.BlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

final class RegionScreen extends Screen {
    private static final String[] GENERATORS={"曲线插值","音符配置","随机生成"};
    private static final String[] NOTE_TYPES={"TAP","LOOK","HOLD","DODGE"};
    private static final String[] TRACK={"多选设置","批量编辑","音符生成","预设管理"};
    private static final String[] SCENE={"选区设置","基础操作","填充","替换","几何生成","结构生成","预设生成","建筑预设"};
    private static final String[] TYPES={"TAP 音符","LOOK 音符","HOLD 音符","DODGE 音符"};
    private static final String[] EASE={"线性","缓入","缓出","缓入缓出"};
    private static final Op[] NOTE_OPS={Op.DUPLICATE,Op.MOVE,Op.DELETE,Op.MIRROR,Op.FLIP,Op.SWAP,Op.TYPE,Op.ATTR,
            Op.REVERSE,Op.SCALE,Op.SNAP};
    private static final String[] TOOL_NAMES={"复制粘贴","移动","删除","左右镜像","上下镜像","XY 互换","音符类型","音符属性"};
    private static final Op[] BLOCK_OPS={Op.DUPLICATE,Op.MOVE,Op.DELETE,Op.ROTATE,Op.MIRROR,Op.FLIP};
    private static final int[] pages={1,1}, tools={1,1}, actions=new int[2];
    private final String[] titles=scene?SCENE:TRACK;
    private final int mode=scene?1:0;
    private int page=pages[mode], action=actions[mode];
    private final ImString name=new ImString(s.name,256), query=new ImString(100);
    private final ImString seedText=new ImString(seed,40),presetName=new ImString(256),renameText=new ImString(256);
    private final PhraseView view=new PhraseView(),libraryView=new PhraseView();
    private Phrase selectedPreset;
    private boolean drawing,exclude;
    private Point priorA,priorB,priorTarget;
    private boolean changed, refreshDiagram;
    private static RegionScreen panel;
    private boolean detailsOpen=true, precise;
    private int settingsPage=-1;
    private boolean focusSettings;
    private Op op;
    private float desiredHeight,maxPanelHeight,measuredWidth,bodyLimit;
    private int measuredPage=-1;
    void refreshPresets(){buildings.open(true);}
    private final BuildingGallery buildings=new BuildingGallery();
    private final RegionDiagram diagram=new RegionDiagram();
    RegionScreen(){
        super(Text.literal("区域编辑器"));
    }
    private Feedback deleting;
    private String deleteSelection;
    void confirmDelete(Feedback preview){
        deleting=preview;
        deleteSelection=JSON.toJson(s);
    }
    boolean inSettings(){return settingsPage>=0 || deleting!=null;}
    private void deleteDialog(float w,float h){
        float width=Math.min(360,w-20);
        ImGui.setNextWindowPos(w*.5f,h*.5f,ImGuiCond.Always,.5f,.5f);
        ImGui.setNextWindowSize(width,0,ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,16,14);
        if(ImGui.begin("##region-delete",RegionToolbar.FLAGS | ImGuiWindowFlags.AlwaysAutoResize)){
            ImGui.textColored(WARNING,"确认删除 "+deleting.changed+" 个音符？");
            ImGui.separator();
            ImGui.textWrapped("仅删除当前选区内匹配的音符。删除后可撤销。");
            ImGui.spacing();
            float half=Math.max(1,(ImGui.getContentRegionAvailX()-8)/2);
            boolean cancel=ImGui.button("取消",half,30);
            ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.Button,0xff4145aa);
            boolean ok=ImGui.button("确认删除",half,30);
            ImGui.popStyleColor();
            if(ok || cancel){
                var request=deleting;
                deleting=null;
                if(ok && Objects.equals(bounds,request.bounds) && deleteSelection.equals(JSON.toJson(s)))
                    transmit(Op.DELETE,false,request.deleteRevision);
                else status=cancel?"已取消删除":"选区已变化，请重新确认";
            }
        }
        ImGui.end();
        ImGui.popStyleVar();
    }
    static Op trackAction(){
        return tools[0]==1?NOTE_OPS[actions[0]]:MODES[RegionComposer.mode];
    }
    static boolean preciseMove(){return panel!=null && panel.precise && currentAction()==Op.MOVE;}
    static Op currentAction(){
        if(!scene)return trackAction();
        return switch(tools[1]){
            case 2 -> Op.FILL;
            case 3 -> Op.REPLACE;
            case 4 -> Op.SHAPE;
            case 5 -> Op.STRUCTURE;
            case 6 -> Op.LOAD;
            default -> BLOCK_OPS[actions[1]];
        };
    }
    static void selectDuplicate(){
        var p=currentPanel();
        tools[p.mode]=pages[p.mode]=p.page=1;
        actions[p.mode]=p.action=0;
        toolChanged();
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext context,int x,int y,float delta){}
    static RegionScreen currentPanel(){
        if(panel==null || panel.mode!=(scene?1:0)){
            panel=new RegionScreen();
            if(scene && singlePoint())panel.buildings.open(panel.page==6);
        }
        return panel;
    }
    static void releasePanel(){panel=null;}
    static void renderToolbar(MinecraftClient mc){
        if(mc.currentScreen==null)currentPanel().renderPanels(mc,false);
    }
    @Override public void render(DrawContext context,int x,int y,float delta){
        var mc=MinecraftClient.getInstance();
        if(!held() || mode!=(scene?1:0)){close();return;}
        if(inSettings()){
            context.applyBlur();
            context.fill(0,0,width,height,0x84101b2b);
        }
        renderPanels(mc,true);
    }
    private void renderPanels(MinecraftClient mc,boolean interactive){
        if(!ImGuiRuntime.beginFrame(mc,()->{
            if(!interactive || scene || deleting!=null)return;
            if(settingsPage==3)libraryView.routeWheel();
            else if(!inSettings() && detailsOpen && singlePoint())view.routeWheel();
        }))return;
        try{
            float w=ImGui.getIO().getDisplaySizeX(),h=ImGui.getIO().getDisplaySizeY();
            if(w<160 || h<140)return;
            if(interactive && deleting!=null){deleteDialog(w,h);return;}
            int chosen=RegionToolbar.draw(scene,titles,tools[mode],settingsPage,interactive);
            if(chosen==0 || chosen==titles.length-1){
                if(placing())cancelPlacement();
                settingsPage=chosen;
                if(scene && chosen==7)buildings.open(true);
                focusSettings=true;
            }else if(chosen>=0){
                settingsPage=-1;
                if(page!=chosen)toolChanged();
                page=chosen;
                if(scene){
                    rememberPage();
                    if(page==5 || page==6)buildings.open(page==6);
                    if(page==2)s.form=fillForm;
                    if(page==4)s.form=shapeForm;
                }
                if(!scene && page==2)schedule(MODES[RegionComposer.mode]);
                else if(!scene && s.a!=null && s.b!=null)schedule(trackAction()==Op.ATTR?Op.ATTR:Op.SELECT);
                detailsOpen=true;
                refreshDiagram=true;
            }
            rememberPage();
            float margin=RegionToolbar.margin(w);
            float width=Math.min(w-2*margin,Math.clamp(Math.round(w*.28f),362,466));
            float top=margin+RegionToolbar.HEIGHT+10;
            if(interactive && inSettings()){
                drawSettings(w,h,margin);
                return;
            }
            if(scene)width=Math.min(w-2*margin,Math.clamp(w*.32f,370,486));
            boolean editable=interactive;
            ImGui.setNextWindowPos(margin,top,ImGuiCond.Always);
            // Measure the body in its own scroll coordinates. Reserve the header and actions outside it.
            maxPanelHeight=Math.max(46,h-top-margin);
            int key=page+mode*100+(!scene && page==2?RegionComposer.mode*10:0);
            if(key!=measuredPage || width!=measuredWidth){
                measuredPage=key;measuredWidth=width;
                desiredHeight=scene && singlePoint()?maxPanelHeight:!scene && page==2?660:390;
            }
            float height=Math.min(maxPanelHeight,Math.max(210,desiredHeight));
            ImGui.setNextWindowSize(width,detailsOpen?height:46,ImGuiCond.Always);
            ImGui.setNextWindowBgAlpha(.96f);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,10,8);
            if(ImGui.begin("##region-detail",RegionToolbar.FLAGS | (editable?0:ImGuiWindowFlags.NoInputs))){
                detailHeader();
                if(detailsOpen && ImGui.getWindowHeight()>46)draw();
            }
            ImGui.end();
            ImGui.popStyleVar();
        }finally{
            ImGuiRuntime.endFrame();
            if(interactive && mc.currentScreen!=this)ImGuiRuntime.discardPendingDrawData();
        }
    }

    private void drawSettings(float w,float h,float margin){
        float right=WebSidebarHud.regionLeft(w);
        if(right<368)right=w;
        float width=Math.min(right-margin*2,Math.clamp(w*.86f,806f,1160f));
        float top=margin+RegionToolbar.HEIGHT+10;
        float height=Math.min(h-top-margin,Math.clamp(h*.88f,440f,816f));
        ImGui.setNextWindowPos(Math.min((w-width)*.5f,right-margin-width),Math.max(top,(h-height)*.5f),ImGuiCond.Always);
        ImGui.setNextWindowSize(width,height,ImGuiCond.Always);
        if(focusSettings){ImGui.setNextWindowFocus();focusSettings=false;}
        ImGui.setNextWindowBgAlpha(.99f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,16,14);
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing,8,7);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding,8,5);
        if(ImGui.begin("##region-settings",RegionToolbar.FLAGS)){
            int last=titles.length-1;
            float tab=(ImGui.getContentRegionAvailX()-8)/2;
            if(tabButton(titles[0],settingsPage==0,tab))settingsPage=0;
            ImGui.sameLine();
            if(tabButton(titles[last],settingsPage==last,tab)){
                settingsPage=last;if(scene)buildings.open(true);
            }
            boolean select=settingsPage==0;
            float body=Math.max(72,ImGui.getContentRegionAvailY()-ImGui.getFrameHeightWithSpacing()-10);
            changed=false;
            if(ImGui.beginChild("##region-settings-body-"+mode+"-"+settingsPage,0,body,true)){
                if(select){
                    selection();
                    ImGui.separator();
                    live=toggle("实时预览",live);
                    if(changed)schedule(singlePoint()?currentAction():Op.SELECT);
                }else presets();
            }
            ImGui.endChild();
            if(select && !singlePoint()){
                if(ImGui.button("预览",78,0))send(Op.SELECT,true);
                ImGui.sameLine();
                if(ImGui.button(scene?"统计":"更新选集",110,0))send(Op.SELECT,false);
                ImGui.sameLine();
            }
            ImGui.setCursorPosX(Math.max(ImGui.getCursorPosX(),ImGui.getWindowWidth()-128));
            if(ImGui.button("返回编辑",108,0)){
                settingsPage=-1;
                if(scene && singlePoint())buildings.open(page==6);
            }
        }
        ImGui.end();
        ImGui.popStyleVar(3);
    }

    private void rememberPage(){
        pages[mode]=page;
        if(page!=0 && page!=titles.length-1)tools[mode]=page;
    }

    private void generatorHeader(){
        float w=Math.max(1,(ImGui.getContentRegionAvailX()-44)/3);
        var pen=ImGui.getWindowDrawList();
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing,4,6);
        for(int i=0;i<GENERATORS.length;i++){
            if(i>0)ImGui.sameLine();
            float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
            if(ImGui.invisibleButton("##generator-"+i,w,30)){
                if(RegionComposer.mode!=i){RegionComposer.mode=i;toolChanged();refreshDiagram=true;schedule(MODES[i]);}
                detailsOpen=true;
            }
            boolean current=RegionComposer.mode==i;
            if(current || ImGui.isItemHovered())pen.addRectFilled(x,y,x+w,y+30,current?0xff51371c:0xff352619,5);
            var textSize=new imgui.ImVec2();
            ImGui.calcTextSize(textSize,GENERATORS[i]);
            pen.addText(x+(w-textSize.x)/2,y+(30-textSize.y)/2,current?CYAN:MUTED,GENERATORS[i]);
            if(current)pen.addRectFilled(x+8,y+28,x+w-8,y+30,CYAN,1);
        }
        ImGui.sameLine();
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        if(ImGui.invisibleButton("##toggle-details",32,30))detailsOpen=!detailsOpen;
        boolean hover=ImGui.isItemHovered();
        if(hover)ImGui.setTooltip(detailsOpen?"收起参数":"展开参数");
        RegionToolbar.chevron(pen,x+16,y+15,detailsOpen,hover?CYAN:MUTED);
        ImGui.popStyleVar();
    }
    private void detailHeader(){
        if(!scene && page==2){generatorHeader();return;}
        var pen=ImGui.getWindowDrawList();
        float x=ImGui.getCursorScreenPosX(), y=ImGui.getCursorScreenPosY(), width=ImGui.getContentRegionAvailX();
        boolean toggle=ImGui.invisibleButton("##toggle-details",width,30);
        boolean hover=ImGui.isItemHovered();
        if(hover)pen.addRectFilled(x,y,x+width,y+30,0xff3d2f21,5);
        pen.addRectFilled(x+3,y+7,x+6,y+23,accent(),2);
        float textY=y+15-ImGui.getFontSize()/2;
        pen.addText(x+15,textY,0xfffdf6ef,scene?titles[page]:page==1?"编辑工具":"详细参数");
        pen.addText(x+width-60,textY,hover?accent():MUTED,detailsOpen?"收起":"展开");
        RegionToolbar.chevron(pen,x+width-13,y+15,detailsOpen,hover?accent():MUTED);
        if(toggle)detailsOpen=!detailsOpen;
    }
    private static final int CYAN=0xfff2df82, PURPLE=0xffffbbce, MUTED=0xffcfb9a7;
    private static final int WARNING=0xff91adff;
    private int accent(){return scene?PURPLE:CYAN;}
    private void draw(){
        boolean compact=scene && singlePoint() && maxPanelHeight<460;
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing,8,compact?4:6);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding,8,compact?3:5);
        ImGui.pushStyleColor(ImGuiCol.ChildBg,20,30,43,250);
        try{layout();}finally{ImGui.popStyleColor();ImGui.popStyleVar(2);}
    }
    private void layout(){
        changed=false;
        op=scene?currentAction():null;
        float width=ImGui.getContentRegionAvailX();
        boolean split=width<(scene?590:512);
        rememberPage();
        float space=ImGui.getContentRegionAvailY();
        float footer=ImGui.getFrameHeightWithSpacing()*(split?2:1)+16;
        boolean composing=!scene && page==2;
        boolean wrapOptions=width<ImGui.getFontSize()*18+3*ImGui.getFrameHeight()+40;
        if(composing)footer+=ImGui.getFrameHeightWithSpacing()*(wrapOptions?2:1);
        float body=Math.max(48,space-footer);
        bodyLimit=body+maxPanelHeight-ImGui.getWindowHeight();
        float fixed=ImGui.getWindowHeight()-body;
        float main=Math.max(1,width);
        if(ImGui.beginChild("##region-body-"+mode+"-"+page+(composing?"-"+RegionComposer.mode:""),main,body,true)){
            ImGui.pushID(page+100*mode);
            try{
                if(scene){
                    if(singlePoint()){
                        ImGui.textColored(PURPLE,buildingPoint==null?"左键设置 A 点":"A  ·  "+describe(buildingPoint));
                        ImGui.sameLine();
                        ImGui.textDisabled(page==5?"底面中心":"最小坐标角");
                    }else if(s.a==null || s.b==null)ImGui.textDisabled("左键选择 A 点，右键选择 B 点");
                    else ImGui.textColored(PURPLE,"选区   "+(Math.abs(s.a.x()-s.b.x())+1)+" × "+(Math.abs(s.a.y()-s.b.y())+1)+" × "+(Math.abs(s.a.z()-s.b.z())+1));
                    ImGui.separator();
                }
                switch(titles[page]){
                    case "批量编辑","基础操作" -> edit();
                    case "音符生成" -> generator();
                    case "填充","替换","几何生成" -> blocks();
                    case "结构生成","预设生成" -> buildingBrowser();
                }
                if(op!=null){
                    if(scene || page!=1 && !composing){
                        ImGui.separator();
                        live=toggle("实时预览",live);
                    }
                    if(op==Op.SHAPE || op==Op.FILL || op==Op.REPLACE || op==Op.LOAD || op==Op.STRUCTURE){
                        if(ImGui.getContentRegionAvailX()>=Math.max(300,180+7*ImGui.getFontSize()))ImGui.sameLine(140);
                        s.skip=toggle(scene?"跳过越界方块":"跳过越界或撞位的音符",s.skip);
                    }
                    if(changed && op!=Op.DELETE && op!=Op.STORE && op!=Op.DUPLICATE && (op!=Op.MOVE || preciseMove()))schedule(op);
                }
                float measured=(float)Math.ceil(fixed+ImGui.getCursorPosY()+12);
                if(Math.abs(measured-desiredHeight)>1)desiredHeight=measured;
            }finally{ImGui.popID();}
        }
        ImGui.endChild();
        ImGui.separator();
        if(composing){
            boolean old=live,was=replace,oldSkip=skip;
            live=toggle("实时预览",live);
            if(!wrapOptions)ImGui.sameLine();
            replace=toggle("替换上次生成",replace);
            if(ImGui.isItemHovered())ImGui.setTooltip("仅替换本次范围内上次生成且未修改的音符。没有可用结果时保留原音符。");
            ImGui.sameLine();
            skip=toggle("跳过越界或撞位",skip);
            if(ImGui.isItemHovered())ImGui.setTooltip("只放置合法音符，HOLD 整组跳过。关闭时有任意冲突就取消本次生成。");
            if(old!=live && !live)toolChanged();
            if(old!=live || was!=replace || oldSkip!=skip)schedule(op);
        }
        footer(width,split);
    }

    private boolean tabButton(String label,boolean selected,float width){
        ImGui.pushStyleColor(ImGuiCol.Button,selected?0xff66492a:0xff332819);
        ImGui.pushStyleColor(ImGuiCol.Text,selected?CYAN:MUTED);
        boolean click=ImGui.button(label,width,ImGui.getFrameHeight());
        ImGui.popStyleColor(2);
        return click;
    }

    private void footer(float width,boolean split){
        float height=ImGui.getFrameHeight();
        float start=ImGui.getCursorPosX();
        float unit=scene?(width-64)/4:Math.max(48,(width-44)/4);
        if(ImGui.button("撤销",unit,height))send(Op.UNDO,false);
        if(ImGui.isItemHovered())ImGui.setTooltip(scene?"Ctrl + Z 撤销场景方块操作":"Ctrl + Z 撤销当前轨道的音符操作，包含手工和区域编辑");
        ImGui.sameLine();
        if(ImGui.button("恢复",unit,height))send(Op.REDO,false);
        if(ImGui.isItemHovered())ImGui.setTooltip("Ctrl + Y 或 Ctrl + Shift + Z 重做");
        ImGui.sameLine();
        if(ImGui.button(singlePoint()?(scene?"清除 A 点":"清除起点"):"清除选区",unit+20,height))clear();
        if(scene){
            ImGui.sameLine();
            if(ImGui.button("取消操作",unit+20,height)){
                if(placing() && !writing())cancelPlacement();else send(Op.CANCEL,false);
            }
        }
        if(!scene || !split)ImGui.sameLine();
        float previewWidth=scene?60:Math.round((width-8)*.32f);
        float primary=Math.max(90,scene?width-136:width-previewWidth-8);
        if(scene){
            float needed=60+(op==null?0:76+primary);
            ImGui.setCursorPosX(Math.max(ImGui.getCursorPosX(),start+width-needed));
        }
        if(ImGui.button("退出",scene?60:unit,height))close();
        if(ImGui.isItemHovered())ImGui.setTooltip("R 开关面板，Esc 退出。关闭面板后按 Ctrl + 滚轮调距，Alt + 滚轮推拉。");
        if(op==null)return;
        if(scene)ImGui.sameLine();
        boolean position=op==Op.DUPLICATE || op==Op.MOVE;
        boolean begin=position && !placing() && !preciseMove();
        boolean picking=op==Op.CONFIG&&RegionComposer.picking();
        if(ImGui.button(placing()?"取消":"预览",previewWidth,height)){
            if(picking)send(Op.SELECT,true);
            else if(placing())cancelPlacement();
            else if(begin)send(Op.SELECT,true);
            else send(op,true);
        }
        ImGui.sameLine();
        String label=begin?"开始定位":placing()?"确认":scene?(op==Op.FLIP?"前后镜像":op.label):op==Op.DELETE?"删除":"应用";
        if(!scene && generation(op))label=picking?"读取选区":"生成音符";
        label+="   ·   "+generateKey();
        ImGui.pushStyleColor(ImGuiCol.Button,op==Op.DELETE?0xff4145aa:scene?0xffab5864:0xff916315);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered,op==Op.DELETE?0xff5051cc:scene?0xffce6978:0xffb67b21);
        boolean submit=ImGui.button(label+"###apply",primary,height);
        ImGui.popStyleColor(2);
        if(submit){if(picking)captureSelection(false);else if(scene || position)applyCurrent();else send(op,false);}
    }
    private void section(String label){
        ImGui.spacing();ImGui.separator();ImGui.textColored(accent(),label);
    }
    private void labelValue(String label,String value,int color){
        ImGui.textColored(color,label);ImGui.sameLine();ImGui.textWrapped(value);
    }
    private void selection(){
        distance=integer("定位距离（格）",distance,1,128);
        if(singlePoint()){
            if(scene){
                if(ImGui.button("准星设为 A 点"))setAnchor(s.target);
                if(buildingPoint!=null){
                    Point next=point("A 点",buildingPoint);
                    if(!next.equals(buildingPoint))setAnchor(next);
                }
                ImGui.textWrapped("生成只使用 A 点，原有的双点选区会保留。");
                return;
            }
            if(ImGui.button("准星设为起点"))setAnchor(s.target);
            if(anchor!=null){
                Point next=point("起点",anchor);
                if(!next.equals(anchor))setAnchor(next);
            }
            ImGui.textWrapped("起点决定拍点。自定义配置可用「清除选择」返回双点选区。");
            return;
        }
        float available=ImGui.getContentRegionAvailX();
        boolean wrap=available<(scene?304:420);
        float cell=(available-(wrap?8:scene?16:24))/(wrap?2:scene?3:4);
        if(ImGui.button("交换 A/B",cell,0)){var a=s.a;s.a=s.b;s.b=a;changed=true;}
        ImGui.sameLine();
        if(ImGui.button("准星设为 A",cell,0)){s.a=s.target;changed=true;}
        if(!wrap)ImGui.sameLine();
        if(ImGui.button("准星设为 B",cell,0)){s.b=s.target;changed=true;}
        if(!scene){
            ImGui.sameLine();
            if(ImGui.button("全选当前轨道",cell,0) && bounds!=null){s.a=bounds.min();s.b=bounds.max();s.range=3;s.start=s.end=-1;changed=true;}
            s.range=combo("选区方式",s.range,"自由框选","全高度","全宽度","整段");
            section("音符类型");
            for(int i=0;i<4;i++){
                if(i%2==1)ImGui.sameLine(146);
                if(toggle(TYPES[i],(s.mask & 1<<i)!=0))s.mask|=1<<i;else s.mask&=~(1<<i);
            }
            s.expand=toggle("选中任一成员时，选中整组 HOLD",s.expand);
        }
        if(s.a!=null)s.a=point("A",s.a);
        if(s.b!=null)s.b=point("B",s.b);
    }
    private Point point(String id,Point p){
        if(!ImGui.collapsingHeader(id+(id.equals("起点")?"坐标":" 点坐标")))return p;
        if(!scene && bounds!=null){
            int x=integer(id+" X 相对坐标",p.x(),-30000000,30000000);
            int y=integer(id+" Y 相对坐标（-1 为 HOLD）",p.y()-66,-4000,4000);
            int k=integer(id+" 分拍位置",-3-p.z(),-29999997,29999997);
            return new Point(x,y+66,-3-k);
        }
        return new Point(integer(id+" X",p.x(),-30000000,30000000),integer(id+" Y",p.y(),-4096,4096),integer(id+" Z",p.z(),-30000000,30000000));
    }
    private void edit(){
        if(!scene){noteTools();return;}
        int index=combo("操作",action,Arrays.stream(BLOCK_OPS).map(o->o==Op.FLIP?"前后镜像":o.label).toArray(String[]::new));
        if(index!=action)choose(index);
        op=BLOCK_OPS[action];
        switch(op){
            case MOVE,DUPLICATE -> placementOptions();
            case ROTATE -> s.angle=1+combo("旋转角度",s.angle-1,"90°","180°","270°");
            case DELETE -> ImGui.textWrapped("清空选区内的方块。");
            default -> {}
        }
    }
    private void choose(int index){
        if(action==index)return;
        precise=false;
        action=actions[mode]=index;
        toolChanged();
        changed=true;
    }
    private void noteTools(){
        float cell=(ImGui.getContentRegionAvailX()-16)/3;
        for(int i=0;i<TOOL_NAMES.length;i++){
            if(i%3!=0)ImGui.sameLine();
            if(tabButton(TOOL_NAMES[i],action==i,cell))choose(i);
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(cell);
        if(ImGui.beginCombo("##more",action<TOOL_NAMES.length?"时间":NOTE_OPS[action].label)){
            for(int i=TOOL_NAMES.length;i<NOTE_OPS.length;i++)if(ImGui.selectable(NOTE_OPS[i].label,action==i))choose(i);
            ImGui.endCombo();
        }
        ImGui.separator();
        op=NOTE_OPS[action];
        if(op==Op.MOVE || op==Op.DUPLICATE){
            placementOptions();
            return;
        }
        live=toggle("实时预览",live);
        if(s.a==null || s.b==null){
            ImGui.textColored(WARNING,"请用左、右键设置 A、B 两点");
        }
        switch(op){
            case MIRROR -> ImGui.textWrapped("以轨道中心为轴，交换左右位置。");
            case FLIP -> ImGui.textWrapped("以轨道中间高度为轴，交换上下位置。HOLD 保持原位。");
            case SWAP -> ImGui.textWrapped("以轨道中心为原点，交换 X、Y 坐标。HOLD 保持原位。");
            case REVERSE -> ImGui.textWrapped("反转首尾音符之间的拍点顺序。");
            case SCALE -> s.scale=num("时间倍率",s.scale,.01,16);
            case TYPE -> {
                convertType=combo("改为",convertType,TYPES);
                if(convertType==2)ImGui.textColored(MUTED,"HOLD 固定在专用高度 Y = -1");
                else if((s.mask&4)!=0)convertHeight=num("单个 HOLD 转出后的 Y",convertHeight,0,bounds==null?4:bounds.max().y()-66);
            }
            case SNAP -> division();
            case ATTR -> attributes();
            case DELETE -> ImGui.textColored(WARNING,"删除当前选区内符合筛选条件的音符。");
            default -> {}
        }
    }
    private boolean attribute(int bit,String label){
        if(toggle(label,(s.attributes&bit)!=0))s.attributes|=bit;else s.attributes&=~bit;
        return (s.attributes&bit)!=0;
    }
    private void attributes(){
        int count=result.selected, off=result.disabled;
        if(count>0 && (s.op==Op.SELECT || s.op==Op.ATTR)){
            ImGui.textColored(MUTED,"当前出入场");
            ImGui.sameLine();
            ImGui.textColored(CYAN,"跟随轨道 "+(count-off));
            ImGui.sameLine();
            ImGui.textColored(off>0?0xff8bc6fb:MUTED,"禁用 "+off);
            float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=ImGui.getContentRegionAvailX();
            float split=x+w*(count-off)/count;
            var d=ImGui.getWindowDrawList();
            if(count>off)d.addRectFilled(x,y,split,y+3,CYAN);
            if(off>0)d.addRectFilled(split,y,x+w,y+3,0xff8bc6fb);
            ImGui.dummy(w,3);
        }else ImGui.textColored(MUTED,"只修改勾选的属性");
        for(int group=0;group<2;group++){
            var values=group==0?s.scales:s.rotations;
            float cell=(ImGui.getContentRegionAvailX()-16)/3;
            for(int axis=0;axis<3;axis++){
                if(axis!=0)ImGui.sameLine();
                ImGui.beginGroup();
                String id=(group==0?"缩放 ":"旋转 ")+"XYZ".charAt(axis);
                boolean enabled=attribute(1<<(group*3+axis),id);
                ImGui.beginDisabled(!enabled);
                ImGui.setNextItemWidth(cell);
                var value=new ImDouble(values[axis]);
                if(ImGui.inputDouble("##"+id,value,0,0,group==0?"%.3g":"%.4g°") && Double.isFinite(value.get())){
                    values[axis]=group==0?Math.clamp(value.get(),.1,3):Math.clamp(value.get(),-180,180);
                    changed=true;
                }
                ImGui.endDisabled();
                ImGui.endGroup();
            }
        }
        int entrance=combo("出入场动画",(s.attributes&64)==0?0:s.disable?2:1,"保持原样","跟随轨道","禁用");
        s.attributes=entrance==0?s.attributes&~64:s.attributes|64;
        s.disable=entrance==2;
        if(attribute(128,"修改入场延迟"))s.delay=beatInput("延迟拍数",s.delay,0,10000);
    }
    private void placementOptions(){
        if(placing()){
            ImGui.textColored(accent(),placement.offset(bounds.divisions()));
            ImGui.textWrapped("Alt＋滚轮推拉，右键确认，左键取消。");
            return;
        }
        if(s.a==null || s.b==null)ImGui.textColored(WARNING,"请用左、右键设置 A、B 两点");
        ImGui.textColored(MUTED,"Alt＋滚轮推拉，转头切换方向");
        if(op==Op.DUPLICATE){
            if(scene)s.air=toggle("同时复制空气",s.air);
            else s.absolute=toggle("仅沿拍点移动",s.absolute);
            s.skip=toggle(scene?"跳过越界方块":"跳过越界或撞位的音符",s.skip);
        }else{
            precise=toggle("输入精确位移",precise);
            if(precise)offsets();
        }
    }
    private void offsets(){
        if(!scene && op==Op.MOVE)s.moveAbsolute=toggle("设为指定位置",s.moveAbsolute);
        if(scene){
            s.dx=integer("X 位移（格）",(int)s.dx,-256,256);
            s.dy=integer("Y 位移（格）",(int)s.dy,-256,256);
            s.dz=integer("Z 位移（格）",(int)s.dz,-256,256);
        }else{
            s.dx=num(s.moveAbsolute?"目标 X":"X 位移",s.dx,-256,256);s.dy=num(s.moveAbsolute?"目标 Y":"Y 位移",s.dy,-256,256);
        }
        if(!scene && op==Op.MOVE)s.shift=beatInput("平移拍数",s.shift,-100000,100000);
    }
    private static String decimal(double v){
        return java.math.BigDecimal.valueOf(v).setScale(4,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    // Keep the wire format and existing presets in beats. Only the editor uses n / m.
    private final Map<String,Integer> denominators=new HashMap<>();
    private int trackDivisions;
    private double beatInput(String label,double beats,double min,double max){
        int divisions=bounds==null?0:bounds.divisions();
        if(divisions<=0){
            labelValue(label,"正在读取每 Beat 分数…",MUTED);
            return beats;
        }
        if(trackDivisions!=divisions){
            denominators.clear();
            trackDivisions=divisions;
        }
        String key=page+"-"+RegionComposer.mode+"-"+label;
        int denominator=denominators.getOrDefault(key,divisions);
        var n=new ImDouble(beats*denominator);
        var d=new ImInt(denominator);
        String id=field(label);
        float space=ImGui.getContentRegionAvailX();
        float right=Math.clamp(space*.32f,44f,90f);
        ImGui.setNextItemWidth(Math.max(28,space-right-30));
        boolean edited=ImGui.inputDouble(id+"-n",n,0,0,"%.9g");
        if(ImGui.isItemHovered())ImGui.setTooltip("输入分子。例如 "+denominator+" / "+denominator+" = 1 拍");
        ImGui.sameLine();ImGui.alignTextToFramePadding();ImGui.textColored(MUTED,"/");ImGui.sameLine();
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()));
        edited|=ImGui.inputInt(id+"-m",d,0,0);
        if(ImGui.isItemHovered())ImGui.setTooltip("分母默认使用当前谱面的每 Beat 分数（"+divisions+"）");
        if(!edited || !Double.isFinite(n.get()) || d.get()<1 || d.get()>Math.max(4096,divisions))return beats;
        double value=n.get()/d.get();
        if(value<min || value>max)return beats;
        denominators.put(key,d.get());
        changed=true;
        return value;
    }
    private void division(){s.division=integer("分音（1/n）",s.division,1,192);}
    private static int fillForm, shapeForm;
    private void generator(){
        int next=RegionComposer.mode;
        op=MODES[next];
        ImGui.pushID(500+next);
        try{
            if(op==Op.CONFIG)configuration();
            else if(op==Op.RANDOM)randomNotes();
            else curveNotes(bind(curve,s));
        }finally{ImGui.popID();}
    }
    private void interval(Settings value){
        value.interval=beatInput("音符间隔 (拍)",value.interval,1.0/4096,100000);
    }
    private int easing(String label,int value,float width){
        ImGui.alignTextToFramePadding();ImGui.textColored(MUTED,label);ImGui.sameLine();
        var size=new imgui.ImVec2();ImGui.calcTextSize(size,label);
        ImGui.setNextItemWidth(Math.max(42,width-size.x-8));
        var selected=new ImInt(value);
        if(ImGui.combo("##ease-"+label,selected,EASE))changed=true;
        return selected.get();
    }
    private void curveNotes(Settings s){
        boolean both=s.a!=null && s.b!=null;
        s.curve=Curve.values()[combo("曲线",s.curve.ordinal(),Arrays.stream(Curve.values()).map(p->p.label).toArray(String[]::new))];
        var path=s.curve;
        s.type=combo("音符类型",s.type,NOTE_TYPES);
        boolean holdOnly=s.type==2;
        interval(s);
        if(!both || s.a.z()==s.b.z())s.length=beatInput("生成拍长",s.length,.01,100000);
        diagram.show(s,bounds,op,changed || refreshDiagram || !Objects.equals(priorA,s.a)
                || !Objects.equals(priorB,s.b) || !both && !Objects.equals(priorTarget,s.target));
        priorA=s.a;priorB=s.b;priorTarget=s.target;
        if(holdOnly)ImGui.textColored(MUTED,"HOLD 固定在底层，只沿 X 轴变化");
        if(path.periodic() && (!holdOnly || path.centered()))s.period=beatInput("曲线周期（拍）",s.period,.01,4096);
        if(path!=Curve.LINE && path!=Curve.STAIRS && (!holdOnly || path.centered()))
            s.amplitude=num(path.centered()?"半径（格）":"振幅（格）",s.amplitude,0,64);
        if(path.centered())s.centerX=num("中心 X",s.centerX,-64,64);
        if(!holdOnly && (path.centered() || path.wave()))s.centerY=num("中心 Y",s.centerY,-64,64);
        if(!path.centered()){
            boolean vertical=!holdOnly && !path.wave() && (both || path==Curve.PARABOLA || path==Curve.BEZIER);
            if(vertical){
                float half=(ImGui.getContentRegionAvailX()-8)/2;
                s.easingX=easing("X 缓动",s.easingX,half);ImGui.sameLine();
                s.easingY=easing("Y 缓动",s.easingY,half);
            }else s.easingX=combo("X 缓动",s.easingX,EASE);
        }
        if(!both && !path.centered() && !path.wave() && !holdOnly)s.y=num("Y 相对坐标",s.y,0,4);
        if(!both && !path.centered()){
            s.auto=toggle("使用轨道全宽",s.auto);
            if(!s.auto){s.low=num("左侧 X",s.low,-64,64);s.high=num("右侧 X",s.high,-64,64);}
        }
        s.alternate=toggle("左右镜像",s.alternate);ImGui.sameLine();
        s.reverse=toggle("时间反转",s.reverse);
        refreshDiagram=changed;
    }
    private void gallery(){
        if(!ImGui.isPopupOpen("##phrase-gallery"))return;
        var io=ImGui.getIO();
        float width=Math.min(612,io.getDisplaySizeX()-24);
        int columns=width>=516?4:width>=394?3:2;
        float height=Math.min(io.getDisplaySizeY()-28,52+76*Math.ceilDiv(NotePhrases.PRESETS.size(),columns));
        float x=Math.min(ImGui.getWindowPosX(),io.getDisplaySizeX()-width-12);
        float y=Math.min(ImGui.getCursorScreenPosY(),io.getDisplaySizeY()-height-14);
        ImGui.setNextWindowPos(Math.max(12,x),Math.max(14,y));
        ImGui.setNextWindowSize(width,height);
        if(ImGui.beginPopup("##phrase-gallery")){
            ImGui.textColored(MUTED,skip?"内置配置    ·    越界音符将跳过":"内置配置    ·    灰色表示轨道尺寸不足");
            ImGui.separator();
            float cell=(ImGui.getContentRegionAvailX()-8*(columns-1))/columns;
            int i=0;
            for(var p:NotePhrases.PRESETS){
                if(i%columns!=0)ImGui.sameLine();
                ImGui.pushID(i++);
                if(PhraseView.card(p,!custom && config.phrase==p,cell,skip || NotePhrases.fits(p,bounds,false))){
                    select(p,false);changed=true;ImGui.closeCurrentPopup();
                }
                ImGui.popID();
            }
            ImGui.endPopup();
        }
    }
    private void configuration(){
        float left=Math.round((ImGui.getContentRegionAvailX()-8)*.65f);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        String source=custom?"内置配置":"内置 · "+config.phrase.name();
        if(tabButton(source+"###phrase-source",!custom,left))ImGui.openPopup("##phrase-gallery");
        RegionToolbar.chevron(ImGui.getWindowDrawList(),x+left-15,y+ImGui.getFrameHeight()/2,false,custom?MUTED:CYAN);
        ImGui.sameLine();
        if(tabButton("自定义###own-phrase",custom,ImGui.getContentRegionAvailX()) && !custom){
            toolChanged();select(loaded,true);changed=loaded!=null;
        }
        gallery();
        if(custom){
            if(config.phrase!=null){
                ImGui.beginDisabled(writing());
                if(ImGui.button("清除选择",ImGui.getContentRegionAvailX(),0)){
                    toolChanged();select(null,true);saving=false;presetName.set("");
                    clear();status="已清除配置，请重新选择 A、B 点";
                }
                ImGui.endDisabled();
            }
            float half=(ImGui.getContentRegionAvailX()-8)/2;
            if(ImGui.button("读取选区",half,0))captureSelection(false);
            if(ImGui.isItemHovered())ImGui.setTooltip("读取 A、B 点之间的音符和空拍，再点击轨道设置放置起点");
            ImGui.sameLine();
            if(ImGui.button("保存选区为预设",half,0))captureSelection(true);
            if(ImGui.isItemHovered())ImGui.setTooltip("保存当前选区中的音符，预览中的配置不会被覆盖");
            if(pendingSave!=null){
                ImGui.textWrapped("当前选区   "+pendingSave.notes().size()+" 个音符 · "+beats(pendingSave.duration())+" Beat");
                ImGui.inputText(field("预设名称"),presetName);
                if(ImGui.button("确认保存") && RegionLibrary.change(null,pendingSave.named(presetName.get().trim())))pendingSave=null;
                ImGui.sameLine();if(ImGui.button("取消"))pendingSave=null;
            }
        }
        var p=config.phrase;
        if(p==null){
            ImGui.textWrapped("关闭面板后左键设置 A 点，右键设置 B 点。返回这里保存选区，或读取后点击轨道设置起点。");
            if(ImGui.button("打开预设管理",ImGui.getContentRegionAvailX(),0)){settingsPage=3;focusSettings=true;}
            return;
        }
        if(custom && !p.name().equals("自定义")){
            ImGui.textWrapped(p.name().replace("%","%%"));
        }
        double ratio=config.interval/p.interval();
        float available=bodyLimit-ImGui.getCursorPosY()-8;
        float graph=Math.clamp(available-2*ImGui.getFrameHeightWithSpacing()-8,124,custom?205:235);
        view.show(p,graph,config.alternate,ratio);
        if(ImGui.isItemHovered() && !ImGui.isMouseDown(0))ImGui.setMouseCursor(ImGuiMouseCursor.Hand);
        interval(config);
        config.alternate=toggle("左右镜像",config.alternate);
        ImGui.sameLine();
        ImGui.textColored(MUTED,anchor==null || bounds==null?"点击轨道设置起点":"起拍 "+beats(bounds.beat(anchor.z()))+" Beat");
        if(ImGui.isItemHovered())ImGui.setTooltip("从所选拍点放置一次，保留配置内的 X、Y 排列");
        if(bounds!=null && (!NotePhrases.fits(p,bounds,config.alternate) || anchor!=null &&
                p.notes().stream().anyMatch(t->bounds.beat(anchor.z())+t.beat()*ratio>bounds.limit()+1e-8)))
            ImGui.textColored(WARNING,skip?"越界音符将跳过":"配置超出轨道范围");
    }
    private void captureSelection(boolean save){
        if(writing()){status="正在处理上一次操作";return;}
        if(s.a==null || s.b==null){status="请先设置 A、B 点框选音符";return;}
        saving=save;pendingSave=null;presetName.set("");
        send(Op.CAPTURE,false);
    }
    private void randomNotes(){
        var p=bind(random,s);
        if(ImGui.collapsingHeader("音符与节奏",ImGuiTreeNodeFlags.DefaultOpen))rhythm(p);
        if(ImGui.collapsingHeader("噪声与概率",ImGuiTreeNodeFlags.DefaultOpen))noise(p);
        if(ImGui.collapsingHeader("可用位置  ·  XY",ImGuiTreeNodeFlags.DefaultOpen))positions(p);
    }
    private void rhythm(Settings p){
        p.type=combo("音符类型",p.type,NOTE_TYPES);
        interval(p);
        String countId=field("同拍数量");
        int current=p.simultaneous;
        var count=new ImInt(current);
        float button=ImGui.getFrameHeight();
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-2*(button+4)));
        boolean typed=ImGui.inputInt(countId,count,0,0);
        if(ImGui.isItemHovered())ImGui.setTooltip("填写 1–54，或填 -1 在指定范围内逐拍随机。输入 0 保留原值。");
        int next=typed && (count.get()==-1 || count.get()>=1 && count.get()<=54)?count.get():current;
        // Only explicit step buttons may cross the gap between -1 and 1.
        int step=ImGui.getIO().getKeyCtrl()?100:1;
        ImGui.pushButtonRepeat(true);
        ImGui.sameLine(0,4);
        if(ImGui.button("-##chord-minus",button,button))next=current<=step?-1:current-step;
        ImGui.sameLine(0,4);
        if(ImGui.button("+##chord-plus",button,button))next=Math.clamp(current+step,1,54);
        ImGui.popButtonRepeat();
        if(next!=current){p.simultaneous=next;changed=true;}
        if(p.simultaneous==-1){
            String id=field("随机范围");
            float half=Math.max(1,(ImGui.getContentRegionAvailX()-32)/2);
            var low=new ImInt(p.minCount);var high=new ImInt(p.maxCount);
            ImGui.setNextItemWidth(half);
            if(ImGui.inputInt(id,low,0,0)){
                p.minCount=Math.clamp(low.get(),1,54);p.maxCount=Math.max(p.maxCount,p.minCount);changed=true;
            }
            ImGui.sameLine();ImGui.textDisabled("至");ImGui.sameLine();
            ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()));
            if(ImGui.inputInt("##chord-upper",high,0,0)){
                p.maxCount=Math.clamp(high.get(),p.minCount,54);changed=true;
            }
        }else ImGui.textDisabled("填 -1 可设置随机数量范围");
        if(p.type==2){
            p.variableHold=combo("HOLD 拍长",p.variableHold?1:0,"固定","随机范围")==1;
            p.hold=beatInput(p.variableHold?"最小拍长":"固定拍长",p.hold,.001,4096);
            if(p.variableHold)p.maxHold=beatInput("最大拍长",p.maxHold,.001,4096);
        }
    }
    private void noise(Settings p){
        p.noise=Noise.values()[combo("噪声类型",p.noise.ordinal(),NOISE)];
        if(p.noise!=Noise.WHITE)p.strength=integer(p.noise==Noise.BLUE?"分散强度 (%)":"连续强度 (%)",p.strength,0,100);
        String seedId=field("随机种子");
        ImGui.setNextItemWidth(Math.max(32,ImGui.getContentRegionAvailX()-80));
        if(ImGui.inputTextWithHint(seedId,"留空随机",seedText)){
            seed=seedText.get();if(seed.isBlank())roll();changed=true;
        }
        ImGui.sameLine();
        if(ImGui.button("换一组",72,0)){roll();seedText.set(seed);changed=true;}
        int[] chance={p.chance};
        if(ImGui.sliderInt(field("出现概率"),chance,0,100,"%d%%")){
            p.chance=Math.clamp(chance[0],0,100);changed=true;
        }
        if(ImGui.isItemHovered())ImGui.setTooltip("每拍先按噪声选出指定数量的位置，再逐个判定是否生成。未命中不补位。");
        if(bounds!=null && s.a!=null && s.b!=null){
            try{
                if(!seed.isBlank())p.seed=Long.parseLong(seed.trim());
                diagram.noise(p,bounds);
            }catch(NumberFormatException invalid){ImGui.textColored(WARNING,"随机种子须为整数");}
        }
    }
    private void positions(Settings p){
        var grid=RegionRandom.grid(p,bounds);
        if(grid.isEmpty()){ImGui.textWrapped(p.type==2?"请框选包含 HOLD 层的区域":"请框选允许放置音符的区域");return;}
        long mask=0;
        for(var cell:grid)mask|=cell.bit();
        long prior=p.excluded;
        float full=ImGui.getContentRegionAvailX(),start=ImGui.getCursorPosX();
        ImGui.alignTextToFramePadding();
        ImGui.textColored(CYAN,"可用位置 "+Long.bitCount(mask & ~p.excluded)+"/"+grid.size());
        ImGui.sameLine();ImGui.setCursorPosX(Math.max(ImGui.getCursorPosX(),start+full-160));
        if(ImGui.button("全选",48,0))p.excluded&=~mask;
        ImGui.sameLine();if(ImGui.button("清空",48,0))p.excluded|=mask;
        ImGui.sameLine();if(ImGui.button("反选",48,0))p.excluded^=mask;

        int columns=grid.stream().mapToInt(RegionRandom.Cell::x).max().orElseThrow()-grid.getFirst().x()+1;
        float pitch=(full-45)/columns;
        float size=Math.min(32,pitch);
        float x=ImGui.getCursorScreenPosX()+45,y=ImGui.getCursorScreenPosY()+22;
        var d=ImGui.getWindowDrawList();
        ImGui.invisibleButton("##xy",full,22+size*(grid.size()/columns));

        d.addText(x-45,y-22,MUTED,"Y / X");
        boolean hovered=ImGui.isItemHovered();
        drawing=ImGui.isItemActive() && ImGui.isMouseDown(0);
        int i=0;
        for(var cell:grid){
            int col=i%columns,row=i/columns;i++;
            float u=x+pitch*col,v=y+size*row;
            if(row==0)d.addText(u+pitch/2-(cell.x()<0?10:6),y-22,MUTED,""+cell.x());
            if(col==0)d.addText(x-45,v+5,MUTED,cell.y()==65?"HOLD":"Y "+(cell.y()-66));
            boolean over=ImGui.getMousePosX()>=u && ImGui.getMousePosX()<u+pitch && ImGui.getMousePosY()>=v && ImGui.getMousePosY()<v+size;
            if(over && drawing){
                if(ImGui.isMouseClicked(0))exclude=(p.excluded&cell.bit())==0;
                if(exclude)p.excluded|=cell.bit();else p.excluded&=~cell.bit();
            }
            boolean off=(p.excluded&cell.bit())!=0;
            int color=off?0xff44372c:0xff876827;
            d.addRectFilled(u,v,u+pitch-3,v+size-3,hovered && over?0xff9b7836:color,4);
            if(hovered && over && !drawing)ImGui.setTooltip(off?"点击启用此位置":"点击或拖动排除此位置");
            if(off)d.addLine(u+pitch/2-8,v+6,u+pitch/2+5,v+size-9,MUTED,1.5f);
        }
        if(prior!=p.excluded)changed=true;
    }
    private void blocks(){
        op=page==2?Op.FILL:page==3?Op.REPLACE:Op.SHAPE;
        if(op==Op.REPLACE)blockPicker("原始方块",s.from,true);
        blockPicker("目标方块",s.block,false);
        if(op==Op.FILL)s.form=fillForm=combo("填充方式",fillForm,"实心","空心","外壳","墙壁","底部","顶部","边框","仅空气");
        if(op==Op.SHAPE)s.form=shapeForm=combo("形状",shapeForm,"球体","圆柱","圆环","直线","曲线");
        if(op==Op.SHAPE && s.form==2 || op==Op.FILL && s.form>0 && s.form<7)
            s.thickness=integer("厚度（格）",s.thickness,1,128);
    }
    private void blockPicker(String label,String id,boolean from){
        field(label);
        var key=net.minecraft.util.Identifier.tryParse(id);
        String text=key==null?id:Registries.BLOCK.getOptionalValue(key).map(b->b.getName().getString()).orElse(id);
        if(ImGui.button(text+"###"+label,Math.max(1,ImGui.getContentRegionAvailX()),ImGui.getFrameHeight()))pick(from);
        if(ImGui.isItemHovered())ImGui.setTooltip(id);
    }
    private void pick(boolean from){
        MinecraftClient.getInstance().setScreen(new ItemPickerScreen(this,stack->{
            if(stack.getItem() instanceof BlockItem item){
                String id=Registries.BLOCK.getId(item.getBlock()).toString();
                if(from)s.from=id;else s.block=id;schedule(op);
            }
        },item->item instanceof BlockItem b && !b.getBlock().getDefaultState().hasBlockEntity()));
    }
    private void useBuilding(){
        toolChanged();settingsPage=-1;detailsOpen=true;page=pages[1]=tools[1]=6;
        status="已选择 "+buildingLabel(s.name)+" · 左键设置 A 点";
        schedule(Op.LOAD);
    }
    private void buildingBrowser(){
        boolean saved=page==6;
        op=saved?Op.LOAD:Op.STRUCTURE;
        if(saved){
            titleInput();
            s.air=toggle("用预设中的空气清空原方块",s.air);
        }else ImGui.textWrapped("当前  "+buildings.selection());
        if(buildings.draw(saved,bodyLimit)){
            if(saved)name.set(s.name);
            changed=true;
        }
    }
    private void titleInput(){
        String label=buildingLabel(s.name);
        if(!name.get().equals(label))name.set(label);
        if(ImGui.inputText(field("预设名称"),name))s.name=name.get();
    }
    private void presets(){
        if(scene){
            ImGui.textWrapped("框选建筑后保存 A/B 选区。同名保存会更新原预设。");
            titleInput();
            ImGui.beginDisabled(s.a==null || s.b==null || writing());
            if(ImGui.button("保存 A/B 选区"))send(Op.STORE,false);
            ImGui.endDisabled();
            ImGui.sameLine();
            if(ImGui.button("按名称生成"))useBuilding();
            ImGui.separator();
            if(buildings.draw(true,0)){name.set(s.name);useBuilding();}
            return;
        }
        ImGui.setNextItemWidth(Math.max(96,ImGui.getContentRegionAvailX()-116));
        ImGui.inputTextWithHint("##find","搜索音符配置",query);
        ImGui.sameLine();if(ImGui.button("导入 JSON",108,0))RegionLibrary.open();
        var entries=RegionLibrary.list().stream().filter(p->p.name().toLowerCase(Locale.ROOT).contains(query.get().toLowerCase(Locale.ROOT))).toList();
        if(entries.isEmpty()){
            ImGui.textWrapped(query.get().isEmpty()?"暂无音符配置。在「音符配置生成」中选择「自定义」，框选轨道上的音符后保存。":"没有匹配的配置");
            return;
        }
        if(selectedPreset==null || !entries.contains(selectedPreset))selectedPreset=entries.getFirst();
        float width=Math.max(1,ImGui.getContentRegionAvailX());
        boolean narrow=width<540;
        float left=narrow?width:Math.min(264,width*.31f);
        float height=Math.max(80,ImGui.getContentRegionAvailY());
        if(ImGui.beginChild("##config-list",left,narrow?84:height,true)){
            for(var p:entries){
                ImGui.pushID(p.name());
                if(ImGuiRuntime.listItem(p.name()+"###preset",p==selectedPreset,32))selectedPreset=p;
                if(ImGui.isItemHovered())ImGui.setTooltip(p.name().replace("%","%%")+"  ·  "+beats(p.duration())+" Beat");
                ImGui.popID();
            }
        }
        ImGui.endChild();
        if(!narrow)ImGui.sameLine();
        if(ImGui.beginChild("##config-detail",narrow?width:width-left-8,narrow?Math.max(248,height-91):height,false)){
            var p=selectedPreset;
            float area=ImGui.getContentRegionAvailX();
            boolean wrap=area<360;
            float rows=ImGui.getFrameHeightWithSpacing()*(wrap?2:1);
            libraryView.show(p,Math.max(132,ImGui.getContentRegionAvailY()-rows-9),false,1,true);
            ImGui.separator();
            if(ImGui.button("重命名",74,0)){
                renameText.set(p.name());ImGui.openPopup("##rename");
            }
            if(ImGui.beginPopup("##rename")){
                ImGui.setNextItemWidth(218);ImGui.inputTextWithHint("##new-title","预设名称",renameText);
                if(ImGui.button("确认",105,0)){
                    var renamed=p.named(renameText.get().trim());
                    if(RegionLibrary.change(p,renamed)){selectedPreset=renamed;ImGui.closeCurrentPopup();}
                }
                ImGui.sameLine();if(ImGui.button("取消",105,0))ImGui.closeCurrentPopup();
                ImGui.endPopup();
            }
            ImGui.sameLine();if(ImGui.button("导出 JSON",102,0))RegionLibrary.exportRule(p);
            ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.Text,WARNING);
            if(ImGui.button("删除",56,0))ImGui.openPopup("确认删除");
            ImGui.popStyleColor();
            if(ImGui.beginPopup("确认删除")){
                ImGui.textWrapped("删除「"+p.name().replace("%","%%")+"」？");
                if(ImGui.button("确认删除")){RegionLibrary.change(p,null);ImGui.closeCurrentPopup();}
                ImGui.sameLine();if(ImGui.button("取消"))ImGui.closeCurrentPopup();
                ImGui.endPopup();
            }
            if(!wrap)ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.Button,0xff916315);
            if(ImGui.button("应用预设",Math.max(82,ImGui.getContentRegionAvailX()),0)){
                toolChanged();select(p,true);RegionComposer.mode=1;
                settingsPage=-1;page=pages[0]=tools[0]=2;detailsOpen=true;
                status=anchor==null?"已载入配置，点击轨道设置起点":"已载入配置，按 "+generateKey()+" 放置";schedule(Op.CONFIG);
            }
            ImGui.popStyleColor();
        }
        ImGui.endChild();
    }
    private boolean toggle(String label,boolean value){
        var field=new ImBoolean(value);if(ImGui.checkbox(label,field))changed=true;return field.get();
    }
    private String field(String label){
        float left=ImGui.getCursorPosX(),width=ImGui.getContentRegionAvailX();
        var size=new imgui.ImVec2();
        ImGui.calcTextSize(size,label);
        float column=Math.clamp(width*.38f,118f,172f);
        boolean stacked=size.x+8>column || width-column<132;
        if(!stacked)ImGui.alignTextToFramePadding();
        ImGui.textColored(MUTED,label.replace("%","%%"));
        if(!stacked)ImGui.sameLine(left+column);
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()));
        return "##"+label;
    }
    private int combo(String label,int value,String... choices){
        var field=new ImInt(Math.clamp(value,0,choices.length-1));
        if(ImGui.combo(field(label),field,choices))changed=true;return field.get();
    }
    private int integer(String label,int value,int min,int max){
        var field=new ImInt(value);
        if(ImGui.inputInt(field(label),field))changed=true;return Math.clamp(field.get(),min,max);
    }
    private double num(String label,double value,double min,double max){
        var field=new ImDouble(value);
        if(ImGui.inputDouble(field(label),field,0,0,"%.6g"))changed=true;
        return Double.isFinite(field.get())?Math.clamp(field.get(),min,max):value;
    }
    boolean editingText(){
        return ImGuiRuntime.isInitialized() && ImGui.getIO().getWantTextInput();
    }
    @Override public boolean charTyped(CharInput input){return true;}
    @Override public boolean keyPressed(KeyInput input){if(input.isEscape()){close();return true;}return super.keyPressed(input);}
    @Override public void removed(){
        if(scene && settingsPage==7 && page==5)buildings.open(false);
        deleting=null;settingsPage=-1;focusSettings=false;
        ImGuiRuntime.discardPendingDrawData();ImGuiRuntime.saveWindowSettings();
    }
}
