package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.WebSidebarHud;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionGenerator;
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
    private static final String[] TRACK={"多选设置","批量编辑","音符生成","预设管理"};
    private static final String[] SCENE={"选区设置","基础操作","填充","替换","几何生成","建筑预设"};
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
    private final ImString arrangement=new ImString(s.custom,400);
    private boolean changed, refreshDiagram;
    private static RegionScreen panel;
    private boolean detailsOpen=true, precise;
    private int settingsPage=-1;
    private boolean focusSettings;
    private Op op;
    private final RegionDiagram diagram=new RegionDiagram();
    RegionScreen(){
        super(Text.literal("区域编辑器"));
    }
    boolean inSettings(){return settingsPage>=0;}
    static Op trackAction(){
        return tools[0]==1?NOTE_OPS[actions[0]]:s.curveMode?Op.CURVE:Op.GENERATE;
    }
    static boolean preciseMove(){return panel!=null && panel.precise && currentAction()==Op.MOVE;}
    static Op currentAction(){
        if(!scene)return trackAction();
        return tools[1]==1?BLOCK_OPS[actions[1]]:null;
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
        if(panel==null || panel.mode!=(scene?1:0))panel=new RegionScreen();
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
        if(!ImGuiRuntime.beginFrame(mc))return;
        try{
            float w=ImGui.getIO().getDisplaySizeX(),h=ImGui.getIO().getDisplaySizeY();
            if(w<160 || h<140)return;
            int chosen=RegionToolbar.draw(scene,titles,tools[mode],settingsPage,interactive);
            if(chosen==0 || chosen==titles.length-1){
                if(placing())cancelPlacement();
                settingsPage=chosen;
                focusSettings=true;
            }else if(chosen>=0){
                settingsPage=-1;
                if(page!=chosen)toolChanged();
                page=chosen;
                detailsOpen=true;
                refreshDiagram=true;
            }
            rememberPage();
            float margin=RegionToolbar.margin(w);
            float width=Math.min(w-2*margin,Math.clamp(Math.round(w*.28f),362,466));
            float top=Math.max(margin+RegionToolbar.HEIGHT+10,Math.round(h*.16f));
            float height=Math.min(h-top-margin,Math.clamp(Math.round(h*.70f),480,790));
            if(interactive && inSettings()){
                drawSettings(w,h,margin);
                return;
            }
            boolean editable=interactive;
            ImGui.setNextWindowPos(margin,top,ImGuiCond.Always);
            if(!scene && page==1){
                Op active=trackAction();
                int rows=switch(active){case ATTR -> (s.attributes&128)!=0?9:8;case MOVE -> placing()?2:precise?6:2;case DUPLICATE -> placing()?2:3;case TYPE -> 3;default -> 1;};
                if(s.a==null || s.b==null)rows++;
                height=Math.min(h-top-margin,304+rows*ImGui.getFrameHeightWithSpacing());
            }else if(scene && page==1 && (currentAction()==Op.DUPLICATE || currentAction()==Op.MOVE)){
                int rows=placing()?4:currentAction()==Op.DUPLICATE?6:precise?8:5;
                height=Math.min(h-top-margin,157+rows*ImGui.getFrameHeightWithSpacing());
            }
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
            if(tabButton(titles[last],settingsPage==last,tab))settingsPage=last;
            boolean select=settingsPage==0;
            float body=Math.max(72,ImGui.getContentRegionAvailY()-ImGui.getFrameHeightWithSpacing()-10);
            changed=false;
            if(ImGui.beginChild("##region-settings-body-"+mode+"-"+settingsPage,0,body,true)){
                if(select){
                    selection();
                    ImGui.separator();
                    live=toggle("实时预览",live);
                    if(changed)schedule(Op.SELECT);
                }else presets();
            }
            ImGui.endChild();
            if(select){
                if(ImGui.button("预览",78,0))send(Op.SELECT,true);
                ImGui.sameLine();
                if(ImGui.button(scene?"统计":"更新选集",110,0))send(Op.SELECT,false);
                ImGui.sameLine();
            }
            ImGui.setCursorPosX(Math.max(ImGui.getCursorPosX(),ImGui.getWindowWidth()-128));
            if(ImGui.button("返回编辑",108,0))settingsPage=-1;
        }
        ImGui.end();
        ImGui.popStyleVar(3);
    }

    private void rememberPage(){
        pages[mode]=page;
        if(page!=0 && page!=titles.length-1)tools[mode]=page;
    }

    private void detailHeader(){
        var pen=ImGui.getWindowDrawList();
        float x=ImGui.getCursorScreenPosX(), y=ImGui.getCursorScreenPosY(), width=ImGui.getContentRegionAvailX();
        boolean toggle=ImGui.invisibleButton("##toggle-details",width,30);
        boolean hover=ImGui.isItemHovered();
        if(hover)pen.addRectFilled(x,y,x+width,y+30,0xff3d2f21,5);
        pen.addRectFilled(x+3,y+7,x+6,y+23,accent(),2);
        float textY=y+15-ImGui.getFontSize()/2;
        pen.addText(x+15,textY,0xfffdf6ef,!scene && page==1?"编辑工具":"详细参数");
        pen.addText(x+width-60,textY,hover?accent():MUTED,detailsOpen?"收起":"展开");
        RegionToolbar.chevron(pen,x+width-13,y+15,detailsOpen,hover?accent():MUTED);
        if(toggle)detailsOpen=!detailsOpen;
    }
    private static final int CYAN=0xfff2df82, PURPLE=0xffffbbce, MUTED=0xffcfb9a7;
    private static final int WARNING=0xff91adff;
    private int accent(){return scene?PURPLE:CYAN;}
    private void draw(){
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing,8,6);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding,8,5);
        ImGui.pushStyleColor(ImGuiCol.ChildBg,20,30,43,250);
        try{layout();}finally{ImGui.popStyleColor();ImGui.popStyleVar(2);}
    }
    private void layout(){
        changed=false;
        op=null;
        float width=ImGui.getContentRegionAvailX();
        boolean split=width<(scene?590:512);
        rememberPage();
        float space=ImGui.getContentRegionAvailY();
        float footer=ImGui.getFrameHeightWithSpacing()*(split?2:1)+16;
        float body=Math.max(68,space-footer);
        float main=Math.max(1,width);
        if(ImGui.beginChild("##region-body-"+mode+"-"+page,main,body,true)){
            ImGui.pushID(page+100*mode);
            try{
                switch(titles[page]){
                    case "批量编辑","基础操作" -> edit();
                    case "音符生成" -> generator();
                    case "填充","替换","几何生成" -> blocks();
                }
                if(op!=null){
                    if(scene || page!=1){
                        ImGui.separator();
                        live=toggle("实时预览",live);
                    }
                    if(op==Op.GENERATE || op==Op.CURVE || op==Op.SHAPE || op==Op.FILL || op==Op.REPLACE){
                        if(ImGui.getContentRegionAvailX()>=330)ImGui.sameLine(140);
                        s.skip=toggle(scene?"跳过越界方块":"跳过越界或撞位的音符",s.skip);
                    }
                    if(changed && op!=Op.DELETE && op!=Op.STORE && op!=Op.DUPLICATE && (op!=Op.MOVE || preciseMove()))schedule(op);
                }
            }finally{ImGui.popID();}
        }
        ImGui.endChild();
        ImGui.separator();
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
        if(ImGui.button("撤销",54,height))send(Op.UNDO,false);
        ImGui.sameLine();
        if(ImGui.button("恢复",54,height))send(Op.REDO,false);
        ImGui.sameLine();
        if(ImGui.button("清除选区",84,height))clear();
        if(scene){
            ImGui.sameLine();
            if(ImGui.button("取消操作",Math.max(76,width-216),height))send(Op.CANCEL,false);
        }
        if(!split)ImGui.sameLine();
        float primary=Math.max(90,width-136);
        float needed=60+(op==null?0:76+primary);
        ImGui.setCursorPosX(Math.max(ImGui.getCursorPosX(),start+width-needed));
        if(ImGui.button("退出",60,height))close();
        if(op==null)return;
        ImGui.sameLine();
        boolean position=op==Op.DUPLICATE || op==Op.MOVE;
        boolean begin=position && !placing() && !preciseMove();
        if(ImGui.button(placing()?"取消":"预览",60,height)){
            if(placing())cancelPlacement();
            else if(begin)send(Op.SELECT,true);
            else send(op,true);
        }
        ImGui.sameLine();
        String label=begin?"开始定位":placing()?"确认":scene?(op==Op.FLIP?"前后镜像":op.label):op==Op.DELETE?"删除":"应用";
        if(!scene || placing() || position)label+="   ·   "+generateKey();
        ImGui.pushStyleColor(ImGuiCol.Button,op==Op.DELETE?0xff4145aa:scene?0xffab5864:0xff916315);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered,op==Op.DELETE?0xff5051cc:scene?0xffce6978:0xffb67b21);
        boolean submit=ImGui.button(label+"###apply",primary,height);
        ImGui.popStyleColor(2);
        if(submit){if(position)applyCurrent();else send(op,false);}
    }
    private void section(String label){
        ImGui.spacing();ImGui.separator();ImGui.textColored(accent(),label);
    }
    private void labelValue(String label,String value,int color){
        ImGui.textColored(color,label);ImGui.sameLine();ImGui.textWrapped(value);
    }
    private void selection(){
        distance=integer("定位距离（格）",distance,1,128);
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
        if(!ImGui.collapsingHeader(id+" 点坐标"))return p;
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
        ImGui.textColored(MUTED,"只修改勾选的属性");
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
        int entrance=combo("入场动画",(s.attributes&64)==0?0:s.disable?2:1,"保持原样","启用入场","禁用入场");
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
        int denominator=denominators.getOrDefault(label,divisions);
        var n=new ImDouble(beats*denominator);
        var d=new ImInt(denominator);
        String id=field(label);
        float space=ImGui.getContentRegionAvailX();
        float right=Math.clamp(space*.32f,44f,90f);
        ImGui.setNextItemWidth(Math.max(28,space-right-30));
        boolean edited=ImGui.inputDouble(id+"-n",n,0,0,"%.9g");
        if(ImGui.isItemHovered())ImGui.setTooltip("输入分子。例如 "+denominator+" / "+denominator+" = 1 拍");
        ImGui.sameLine();ImGui.alignTextToFramePadding();ImGui.textColored(MUTED,"/");ImGui.sameLine();
        ImGui.setNextItemWidth(Math.max(1,Math.min(right,ImGui.getContentRegionAvailX())));
        edited|=ImGui.inputInt(id+"-m",d,0,0);
        if(ImGui.isItemHovered())ImGui.setTooltip("分母默认使用当前谱面的每 Beat 分数（"+divisions+"）");
        if(!edited || !Double.isFinite(n.get()) || d.get()<1 || d.get()>Math.max(4096,divisions))return beats;
        double value=n.get()/d.get();
        if(value<min || value>max)return beats;
        denominators.put(label,d.get());
        changed=true;
        return value;
    }
    private void division(){s.division=integer("分音（1/n）",s.division,1,192);}
    private final Map<Pattern,List<cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note>> thumbnails=new EnumMap<>(Pattern.class);
    private final ImString filter=new ImString(96);
    private int category;
    private static int fillForm, shapeForm;
    private void cards(){
        if(!ImGui.collapsingHeader("浏览音符排列"))return;
        category=combo("分类",category,"全部","基础","交替","阶梯","混合","HOLD","我的收藏","最近使用");
        ImGui.inputText(field("查找"),filter);
        if(ImGui.beginChild("##patterns",Math.max(1,ImGui.getContentRegionAvailX()),192,true)){
            float available=ImGui.getContentRegionAvailX();
            int columns=Math.max(1,(int)(available/138));
            float width=(available-10*(columns-1))/columns;
            int count=0;
            for(Pattern p:RegionLibrary.order(category==7)){
                int index=p.ordinal(),group=index<7?1:index<15?2:index<19?3:index<23?4:index<29?5:0;
                if(!p.label.contains(filter.get()) || category>0 && category<=5 && group!=category
                    || category==6 && !RegionLibrary.favorite(p))continue;
                if(count++%columns!=0)ImGui.sameLine(0,10);
                float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
                if(ImGui.invisibleButton("##p"+index,width,86)){s.pattern=p;changed=true;}
                boolean favorite=RegionLibrary.favorite(p);
                if(ImGui.isItemHovered() && ImGui.isMouseClicked(1))RegionLibrary.toggleFavorite(p);
                ImGuiRuntime.libraryCard(x,y,width,86,s.pattern==p);
                var draw=ImGui.getWindowDrawList();
                List<cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note> notes=thumbnails.computeIfAbsent(p,key->{
                    var a=new Settings();a.pattern=key;a.length=4;a.target=new Point(0,66,-3);
                    return RegionGenerator.generate(a,
                        new Bounds(new Point(-1,65,-130),new Point(1,68,-3),4,32,0,""),0);
                });
                for(var n:notes){
                    float cx=x+width*.5f+(float)n.x*width*.26f,cy=y+8+(float)n.beat*12;
                    int color=switch(n.type){case 1->0xFFEBA8FE;case 2->0xFFD7D96B;case 3->0xFF6675FF;default->0xFFFFBC72;};
                    if(n.holdRole==cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole.HEAD)draw.addLine(cx,cy,cx,cy+12,color,3);
                    draw.addCircleFilled(cx,cy,2.3f,color,8);
                }
                String label=(favorite?"★ ":"")+p.label;
                var measured=new imgui.ImVec2();ImGui.calcTextSize(measured,label);
                draw.addText(x+Math.max(2,(width-measured.x)/2),y+60,0xFFFFFFFF,label);
            }
        }
        ImGui.endChild();
        ImGui.textWrapped("单击选用排列，右键收藏或取消收藏。");
    }
    private void grid(){
        String[] icons={"·","T","L","H","D"};
        StringBuilder grid=new StringBuilder(s.custom);
        if(grid.length()%3!=0 || !s.custom.matches("[0-4]{3,384}"))return;
        ImGui.text("分音     左       中       右");
        if(ImGui.beginChild("##arrangement",Math.max(1,ImGui.getContentRegionAvailX()),170,true)){
            for(int i=0;i<grid.length();i++){
                if(i%3==0)ImGui.text(String.format("%3d",1+i/3));
                ImGui.sameLine();int code=grid.charAt(i)-48;
                if(ImGui.button(icons[code]+"##cell"+i,48,24)){grid.setCharAt(i,(char)(48+(code+1)%5));changed=true;}
            }
        }
        ImGui.endChild();
        if(ImGui.button("增加一行") && grid.length()<384){grid.append("000");changed=true;}
        ImGui.sameLine();if(ImGui.button("移除末行") && grid.length()>3){grid.setLength(grid.length()-3);changed=true;}
        if(changed){s.custom=grid.toString();arrangement.set(s.custom);}
    }
    private void generator(){
        boolean curve=combo("生成方式",s.curveMode?1:0,"音符排列","曲线插值")==1;
        op=curve?Op.CURVE:Op.GENERATE;
        s.curveMode=curve;
        if(curve){
            s.curve=Curve.values()[combo("插值曲线",s.curve.ordinal(),Arrays.stream(Curve.values()).map(c->c.label).toArray(String[]::new))];
        }else{
            s.pattern=Pattern.values()[combo("音符排列",s.pattern.ordinal(),Arrays.stream(Pattern.values()).map(p->p.label).toArray(String[]::new))];
            cards();
        }
        boolean both=s.a!=null && s.b!=null;
        var p=s.pattern;
        var path=s.curve;
        boolean ownsType=!curve && p.fixedType();
        if(!ownsType)s.type=combo("音符类型",s.type,TYPES);
        else ImGui.textColored(MUTED,p==Pattern.CUSTOM?"音符类型由下方网格指定":"音符类型由排列固定");
        boolean holdOnly=!ownsType && s.type==2;
        if(curve || !p.fixedRhythm())division();
        else ImGui.textColored(MUTED,p==Pattern.TRIPLETS?"固定节奏   每拍 3 次":p==Pattern.UP?"固定节奏   从半拍开始，每拍 1 次":"固定节奏   每拍 1 次");
        diagram.show(s,bounds,op,changed || refreshDiagram);
        if(curve)ImGui.textWrapped(holdOnly?"HOLD 固定在专用高度，只应用曲线的 X 坐标。":path.centered()?"围绕中心生成。周期决定绕行一圈所需拍数。":
            path.wave()?"沿 X 方向前进，Y 围绕中心上下变化。":
            both?"沿 A 到 B 的方向排列，缓动决定沿途的疏密。":"沿 X 范围排列。设置 A、B 两点可指定起止高度。");
        if(!curve && p==Pattern.CUSTOM){
            ImGui.textWrapped("单击网格切换类型。每行从左到右依次为左、中、右。");
            grid();
            if(ImGui.collapsingHeader("编辑排列代码")){
                ImGui.textWrapped("0 空，1 TAP，2 LOOK，3 HOLD，4 DODGE。");
                if(ImGui.inputText(field("排列"),arrangement)){s.custom=arrangement.get();changed=true;}
            }
        }
        if(!curve && p.holdPairs())s.hold=beatInput("HOLD 拍长",s.hold,.01,4096);
        if(!curve && p==Pattern.GAP){
            int spacing=integer("每几个分音放置一次",Math.max(2,s.every),2,128);
            if(spacing!=Math.max(2,s.every))s.every=spacing;
        }else if(!curve && p.usesEvery())s.every=integer("每组重复次数",s.every,1,128);
        if(!both || s.a.z()==s.b.z())s.length=beatInput("生成拍长",s.length,.01,100000);
        section(curve?"曲线参数":"位置与方向");
        if(curve){
            if(path.periodic() && (!holdOnly || path.centered()))s.period=beatInput("曲线周期（拍）",s.period,.01,4096);
            if(path!=Curve.LINE && path!=Curve.STAIRS && (!holdOnly || path.centered()))
                s.amplitude=num(path.centered()?"半径（格）":"振幅（格）",s.amplitude,0,64);
            if(path.centered())s.centerX=num("中心 X",s.centerX,-64,64);
            if(!holdOnly && (path.centered() || path.wave()))s.centerY=num("中心 Y",s.centerY,-64,64);
            if(!path.centered())s.easingX=combo("X 缓动",s.easingX,EASE);
            if(!holdOnly && !path.centered() && !path.wave() && (both || path==Curve.PARABOLA || path==Curve.BEZIER))
                s.easingY=combo("Y 缓动",s.easingY,EASE);
        }
        boolean usesY=curve?!both && !path.centered() && !path.wave():
                p==Pattern.CUSTOM?s.custom.matches(".*[124].*"):!p.holdPairs() || p==Pattern.HOLD_TAP || p==Pattern.HOLD_LOOK;
        if(usesY && !holdOnly)s.y=num("Y 相对坐标",s.y,0,4);
        if(!curve || !both && !path.centered()){
            s.auto=toggle(both && s.range<2?"跟随选区宽度":"使用轨道全宽",s.auto);
            if(!s.auto){s.low=num("左侧 X",s.low,-64,64);s.high=num("右侧 X",s.high,-64,64);}
        }
        s.alternate=toggle("左右镜像",s.alternate);
        if(curve || switch(p){case RUN,GAP,DOUBLE,TRIPLE,DOWN,UP,TRIPLETS,HOLD,TWIN,HOLD_TAP,HOLD_LOOK,CROSS -> false;default -> true;})
            s.reverse=toggle("时间反转",s.reverse);
        refreshDiagram=changed;
        if(both && ImGui.button("替换选区内上次生成的音符"))send(Op.REGENERATE,false);
        saveRule();
    }
    private void blocks(){
        op=page==2?Op.FILL:page==3?Op.REPLACE:Op.SHAPE;
        if(op==Op.REPLACE)blockPicker("原始方块",s.from,true);
        blockPicker("目标方块",s.block,false);
        if(op==Op.FILL)s.form=fillForm=combo("填充方式",fillForm,"实心","空心","外壳","墙壁","底部","顶部","边框","仅空气");
        if(op==Op.SHAPE)s.form=shapeForm=combo("形状",shapeForm,"球体","圆柱","圆环","直线","曲线");
        if(op==Op.SHAPE && s.form==2 || op==Op.FILL && s.form>0 && s.form<7)
            s.thickness=integer("厚度（格）",s.thickness,1,128);
        ImGui.textWrapped("仅限已加载的搭建区域，单次最多 65536 格。涉及方块实体的操作会停止。");
    }
    private void blockPicker(String label,String id,boolean from){
        field(label);
        if(ImGui.button(id+"###"+label,Math.max(1,ImGui.getContentRegionAvailX()),ImGui.getFrameHeight()))pick(from);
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
    private void titleInput(){if(ImGui.inputText(field("预设名称"),name))s.name=name.get();}
    private void saveRule(){
        ImGui.separator();
        if(!ImGui.collapsingHeader("保存为本地预设"))return;
        titleInput();
        if(ImGui.button("保存为"+(op==Op.CURVE?"插值":"音符生成")+"预设")){
            var copy=s.copy();copy.op=op;RegionLibrary.save(copy);
        }
    }
    private void presets(){
        titleInput();
        if(ImGui.button(scene?"保存建筑预设":"保存选区预设"))send(Op.STORE,false);
        ImGui.sameLine();if(ImGui.button("载入并粘贴"))send(Op.LOAD,false);
        ImGui.textWrapped("按名称载入当前玩家的预设，粘贴到目标位置。同名保存将更新原预设。");
        if(scene)return;
        ImGui.separator();ImGui.text("本地生成与插值预设");ImGui.inputText(field("搜索"),query);
        if(ImGui.button("导入"))RegionLibrary.open();
        for(var rule:RegionLibrary.list()){
            if(!rule.name.contains(query.get()))continue;
            ImGui.pushID(rule.name);
            if(ImGui.button(rule.name+" · "+rule.op.label+"###load",Math.max(1,ImGui.getContentRegionAvailX()),ImGui.getFrameHeight())){
                RegionClient.load(rule);name.set(s.name);arrangement.set(s.custom);
                denominators.clear();
                settingsPage=-1;
                detailsOpen=refreshDiagram=true;
                page=2;
                toolChanged();
                rememberPage();
                schedule(rule.op);
            }
            if(ImGui.button("导出"))RegionLibrary.exportRule(rule);ImGui.sameLine();
            if(ImGui.button("重命名"))RegionLibrary.rename(rule,name.get());ImGui.sameLine();
            if(ImGui.button("删除"))ImGui.openPopup("确认删除");
            if(ImGui.beginPopup("确认删除")){
                if(ImGui.button("删除此预设")){RegionLibrary.remove(rule);ImGui.closeCurrentPopup();}
                ImGui.endPopup();
            }
            ImGui.popID();
        }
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
        ImGui.textColored(MUTED,label);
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
    @Override public void removed(){settingsPage=-1;focusSettings=false;ImGuiRuntime.discardPendingDrawData();ImGuiRuntime.saveWindowSettings();}
}
