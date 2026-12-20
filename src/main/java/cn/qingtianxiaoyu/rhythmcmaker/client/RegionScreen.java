package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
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
    private static final String[] TRACK={"多选","批量编辑","堆叠","插值","音符生成","预设"};
    private static final String[] SCENE={"选区","基础操作","填充","替换","堆叠","几何生成","建筑预设"};
    private static final String[] TYPES={"TAP 音符","LOOK 音符","HOLD 音符","DODGE 音符"};
    private static final String[] EASE={"线性","缓入","缓出","缓入缓出"};
    private static final Op[] NOTE_OPS={Op.MOVE,Op.MIRROR,Op.FLIP,Op.SWAP,Op.REVERSE,Op.SCALE,Op.SNAP,Op.TYPE,Op.ATTR,Op.DELETE};
    private static final Op[] BLOCK_OPS={Op.MOVE,Op.ROTATE,Op.MIRROR,Op.FLIP,Op.DELETE};
    private static final int[] pages=new int[2], actions=new int[2];
    private final String[] titles=scene?SCENE:TRACK;
    private final int mode=scene?1:0;
    private int page=pages[mode], action=actions[mode];
    private final ImString name=new ImString(s.name,256), query=new ImString(100);
    private final ImString arrangement=new ImString(s.custom,400);
    private boolean changed;
    private Op op;
    RegionScreen(){super(Text.literal("区域编辑器"));}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext context,int x,int y,float delta){}
    @Override public void render(DrawContext context,int x,int y,float delta){
        var mc=MinecraftClient.getInstance();
        if(!held() || mode!=(scene?1:0)){close();return;}
        if(!ImGuiRuntime.beginFrame(mc))return;
        try{
            float w=ImGui.getIO().getDisplaySizeX(),h=ImGui.getIO().getDisplaySizeY();
            float width=Math.min(w-16,Math.max(540,w*.76f)),height=Math.min(h-16,Math.max(375,h*.82f));
            ImGui.setNextWindowPos((w-width)/2,(h-height)/2,ImGuiCond.FirstUseEver);
            ImGui.setNextWindowSize(width,height,ImGuiCond.FirstUseEver);
            ImGui.setNextWindowSizeConstraints(Math.min(355,w-16),Math.min(320,h-16),w-16,h-16);
            ImGui.setNextWindowBgAlpha(.94f);
            if(ImGui.begin("区域编辑器 · "+(scene?"场景":"制谱器轨道")+"###region-tool",ImGuiWindowFlags.NoCollapse|ImGuiWindowFlags.NoDocking)){
                ImGuiRuntime.keepFloatingWindowVisible(w,h);
                draw();
            }
            ImGui.end();
        }finally{
            ImGuiRuntime.endFrame();
            if(mc.currentScreen!=this)ImGuiRuntime.discardPendingDrawData();
        }
    }
    private void draw(){
        changed=false;
        float width=ImGui.getContentRegionAvailX();
        boolean narrow=width<520;
        if(narrow)page=combo("功能",page,titles);
        else ImGui.text((scene?"场景编辑":"当前轨道  "+(bounds==null?"…":bounds.track()))+"     ·     "+titles[page]);
        ImGui.separator();
        float body=Math.max(90,ImGui.getContentRegionAvailY()-ImGui.getFrameHeightWithSpacing()*(width>680?3:4)-10);
        if(!narrow){
            if(ImGui.beginChild("##region-nav",Math.min(165,width*.23f),body,true)){
                for(int i=0;i<titles.length;i++)if(ImGuiRuntime.sidebarItem(titles[i],page==i)){page=i;changed=true;}
                ImGui.separator();
                ImGui.textWrapped("左键 A 点\n右键 B 点\n潜行 + 滚轮 调距");
                if(!scene)ImGui.textWrapped(generateKey()+"  生成当前预设");
                ImGui.textWrapped("撤销 Ctrl+Z\n恢复 Ctrl+Y");
            }
            ImGui.endChild();ImGui.sameLine();
        }
        pages[mode]=page;
        boolean wide=width>790;
        if(ImGui.beginChild("##region-body",Math.max(1,ImGui.getContentRegionAvailX()-(wide?218:0)),body,true)){
            ImGui.pushID(page+100*mode);
            if(!wide)summary();
            op=null;
            switch(titles[page]){
                case "多选","选区" -> selection();
                case "批量编辑","基础操作" -> edit();
                case "堆叠" -> stack();
                case "音符生成" -> generator(false);
                case "插值" -> generator(true);
                case "填充","替换","几何生成" -> blocks();
                default -> presets();
            }
            if(op!=null){
                ImGui.separator();
                s.skip=toggle("跳过越界或撞位（仅新增或填充）",s.skip);
                live=toggle("实时预览",live);
                if(changed && op!=Op.DELETE && op!=Op.STORE)schedule(op);
            }
            ImGui.popID();
        }
        ImGui.endChild();
        if(wide){
            ImGui.sameLine();
            if(ImGui.beginChild("##region-stats",0,body,true)){
                ImGui.text("选区信息");ImGui.separator();summary();
                ImGui.textWrapped("目标  "+describe(s.target));
                if(bounds!=null)ImGui.textWrapped(scene?"仅限当前场景搭建范围":"轨道宽度  "+(bounds.max().x()-bounds.min().x()+1)+"\n轨道高度  "+(bounds.max().y()-65)+"\n每 Beat 分数  "+bounds.divisions());
                ImGui.separator();ImGui.text("越界  "+result.out+"     撞位  "+result.clash);
                ImGui.text("预计修改  "+result.changed);
            }
            ImGui.endChild();
        }
        ImGui.textWrapped(status.isEmpty()?"选择 A / B 点，或直接从目标位置生成":status);
        if(ImGui.button("撤销"))send(Op.UNDO,false);ImGui.sameLine();
        if(ImGui.button("恢复"))send(Op.REDO,false);ImGui.sameLine();
        if(ImGui.button("清除选区"))clear();
        if(width>680)ImGui.sameLine();
        if(op!=null){
            if(ImGui.button("预览"))send(op,true);ImGui.sameLine();
            String label=scene && op==Op.SELECT?"统计":scene && op==Op.FLIP?"前后镜像":op==Op.GENERATE?"一键生成":op==Op.CURVE?"生成":op==Op.SELECT?"更新选集":op.label;
            if(ImGui.button(label+"##apply"))send(op,false);
            ImGui.sameLine();
        }
        if(scene && ImGui.button("取消操作"))send(Op.CANCEL,false);
        if(scene)ImGui.sameLine();
        if(ImGui.button("关闭"))close();
    }
    private void summary(){
        ImGui.textWrapped("A   "+describe(s.a)+"     B   "+describe(s.b));
        if(scene && s.a!=null && s.b!=null){
            long w=1L+Math.abs(s.a.x()-s.b.x()),h=1L+Math.abs(s.a.y()-s.b.y()),d=1L+Math.abs(s.a.z()-s.b.z());
            ImGui.textWrapped(w+" × "+h+" × "+d+"   ·   "+w*h*d+" 格");
        }else if(!scene)ImGui.text("选集  "+result.selected+" 个音符");
        ImGui.separator();
    }
    private void selection(){
        op=Op.SELECT;
        distance=integer("定位距离（格）",distance,1,128);
        if(ImGui.button("交换 A/B")){var a=s.a;s.a=s.b;s.b=a;changed=true;}
        ImGui.sameLine();
        if(ImGui.button("目标设为 A")){s.a=s.target;changed=true;}
        ImGui.sameLine();if(ImGui.button("目标设为 B")){s.b=s.target;changed=true;}
        if(!scene){
            s.range=combo("选区方式",s.range,"自由框选","全高度","全宽度","整段");
            if(ImGui.button("全选当前轨道") && bounds!=null){s.a=bounds.min();s.b=bounds.max();s.range=3;s.start=s.end=-1;changed=true;}
            ImGui.text("音符类型");
            for(int i=0;i<4;i++){
                if(i%2==1)ImGui.sameLine();
                if(toggle(TYPES[i],(s.mask & 1<<i)!=0))s.mask|=1<<i;else s.mask&=~(1<<i);
            }
            s.combine=combo("选集操作",s.combine,"替换选集","追加到选集","从选集移除","选区内反选");
            s.phase=combo("拍点位置",s.phase,"全部","正拍","反拍");
            s.expand=toggle("框到任一成员时选中整个 HOLD 组",s.expand);
            beats();
        }
        if(s.a!=null)s.a=point("A",s.a);
        if(s.b!=null)s.b=point("B",s.b);
        if(changed)s.selected=false;
    }
    private Point point(String id,Point p){
        ImGui.separator();ImGui.text(id+" 点");
        if(!scene && bounds!=null){
            int x=integer(id+" X 相对坐标",p.x(),-30000000,30000000);
            int y=integer(id+" Y 相对坐标（-1 为 HOLD）",p.y()-66,-4000,4000);
            int k=integer(id+" 分拍位置",-3-p.z(),-29999997,29999997);
            return new Point(x,y+66,-3-k);
        }
        return new Point(integer(id+" X",p.x(),-30000000,30000000),integer(id+" Y",p.y(),-4096,4096),integer(id+" Z",p.z(),-30000000,30000000));
    }
    private void edit(){
        if(ImGui.button("复制"))send(Op.COPY,false);ImGui.sameLine();
        if(ImGui.button("剪切"))send(Op.CUT,false);ImGui.sameLine();
        if(ImGui.button("粘贴预览"))startStamp();
        if(scene)s.air=toggle("粘贴空气",s.air);else s.absolute=toggle("粘贴时只平移拍点",s.absolute);
        var ops=scene?BLOCK_OPS:NOTE_OPS;
        actions[mode]=action=combo("操作",action,Arrays.stream(ops).map(o->scene&&o==Op.FLIP?"前后镜像":o.label).toArray(String[]::new));
        op=ops[action];
        if(!scene)s.selected=toggle("使用上次操作的选集",s.selected);
        switch(op){
            case MOVE -> offsets();
            case ROTATE -> s.angle=1+combo("旋转角度",s.angle-1,"90°","180°","270°");
            case SCALE -> s.scale=num("时间倍率",s.scale,.01,16);
            case TYPE -> {s.type=combo("音符类型",s.type,TYPES);s.y=num("Y 相对坐标",s.y,0,4);}
            case SNAP -> division();
            case ATTR -> {
                s.scale=num("缩放",s.scale,.1,3);s.rotation=num("Z 旋转",s.rotation,-180,180);
                s.disable=toggle("禁用入场",s.disable);s.delay=num("入场延迟（拍）",s.delay,0,10000);
            }
            case DELETE -> ImGui.textWrapped(scene?"清空选区内的方块。":"删除选集内音符，HOLD 组整体处理。");
            default -> {}
        }
    }
    private void offsets(){
        if(!scene && op==Op.MOVE)s.moveAbsolute=toggle("设为指定位置",s.moveAbsolute);
        if(scene){
            s.dx=integer("X 位移（格）",(int)s.dx,-256,256);
            s.dy=integer("Y 位移（格）",(int)s.dy,-256,256);
            s.dz=integer("Z 位移（格）",(int)s.dz,-256,256);
        }else{
            s.dx=num("X 相对位移",s.dx,-256,256);s.dy=num("Y 相对位移",s.dy,-256,256);
        }
        if(!scene && op==Op.MOVE)s.shift=num("拍点平移",s.shift,-100000,100000);
    }
    private void stack(){
        op=Op.STACK;
        s.count=integer("份数",s.count,1,128);
        if(!scene){
            s.selected=toggle("使用上次操作的选集",s.selected);
            s.span=toggle("按选区跨度",s.span);if(!s.span)s.step=num("步长（拍）",s.step,-100000,100000);else division();
        }
        s.alternate=toggle("交替镜像",s.alternate);
        ImGui.text("每份偏移");offsets();
        saveRule();
    }
    private void beats(){
        ImGui.textWrapped("拍点取自选区。设为 -1 可恢复自动定位。");
        s.start=num("起始拍点",s.start,-1,1000000);s.end=num("结束拍点",s.end,-1,1000000);
    }
    private void division(){s.division=integer("分音  1/",s.division,1,192);}
    private final Map<Pattern,List<cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note>> thumbnails=new EnumMap<>(Pattern.class);
    private final ImString filter=new ImString(96);
    private int category;
    private static int fillForm, shapeForm;
    private void cards(){
        if(!ImGui.collapsingHeader("浏览音符排列"))return;
        category=combo("分类",category,"全部","基础","交替","阶梯","混合","HOLD","我的收藏","最近使用");
        ImGui.inputText("查找",filter);
        if(ImGui.beginChild("##patterns",0,192,true)){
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
                    return cn.qingtianxiaoyu.rhythmcmaker.chart.RegionGenerator.generate(a,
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
        if(ImGui.beginChild("##arrangement",0,170,true)){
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
    private void generator(boolean curve){
        op=curve?Op.CURVE:Op.GENERATE;
        quick=op;s.curveMode=curve;
        if(curve){
            s.curve=Curve.values()[combo("插值预设",s.curve.ordinal(),Arrays.stream(Curve.values()).map(c->c.label).toArray(String[]::new))];
            s.period=num("周期（拍）",s.period,.01,4096);s.amplitude=num("振幅",s.amplitude,0,64);
            s.centerX=num("中心 X",s.centerX,-64,64);s.centerY=num("中心 Y",s.centerY,-64,64);
            s.easingX=combo("X 缓动",s.easingX,EASE);s.easingY=combo("Y 缓动",s.easingY,EASE);
        }else{
            cards();
            s.pattern=Pattern.values()[combo("音符生成预设",s.pattern.ordinal(),Arrays.stream(Pattern.values()).map(p->p.label).toArray(String[]::new))];
            if(s.pattern==Pattern.CUSTOM){
                ImGui.textWrapped("每三个数字代表一个分音的左、中、右位置。0 空，1 TAP，2 LOOK，3 HOLD，4 DODGE。");
                grid();
                if(ImGui.inputText("排列",arrangement)){s.custom=arrangement.get();changed=true;}
            }
            if(s.pattern.ordinal()>=Pattern.HOLD.ordinal() && s.pattern!=Pattern.CUSTOM)s.hold=num("HOLD 持续拍数",s.hold,.01,4096);
            if(s.pattern==Pattern.GAP){
                int spacing=integer("每几个分音放置一次",Math.max(2,s.every),2,128);
                if(spacing!=Math.max(2,s.every))s.every=spacing;
            }else s.every=integer("间隔 / 交替次数",s.every,1,128);
        }
        s.type=combo("音符类型",s.type,TYPES);division();
        s.length=num("单点生成长度（拍）",s.length,.01,100000);
        s.y=num("Y 相对坐标",s.y,0,4);
        s.auto=toggle("自动适配轨道宽度",s.auto);
        if(!s.auto){s.low=num("起始 X",s.low,-64,64);s.high=num("结束 X",s.high,-64,64);}
        s.alternate=toggle("左右镜像",s.alternate);s.reverse=toggle("时间反转",s.reverse);
        beats();
        if(ImGui.button("重新生成"))send(Op.REGENERATE,false);
        saveRule();
    }
    private void blocks(){
        op=page==2?Op.FILL:page==3?Op.REPLACE:Op.SHAPE;
        if(op==Op.REPLACE && ImGui.button("原始方块  "+s.from))pick(true);
        if(ImGui.button("目标方块  "+s.block))pick(false);
        if(op==Op.FILL)s.form=fillForm=combo("填充方式",fillForm,"实心","空心","外壳","墙壁","底部","顶部","边框","仅空气");
        if(op==Op.SHAPE)s.form=shapeForm=combo("形状",shapeForm,"球体","圆柱","圆环","直线","曲线");
        s.thickness=integer("厚度",s.thickness,1,128);
        ImGui.textWrapped("仅限已加载的搭建区域，单次最多 65536 格。涉及方块实体的操作会停止。");
    }
    private void pick(boolean from){
        MinecraftClient.getInstance().setScreen(new ItemPickerScreen(this,stack->{
            if(stack.getItem() instanceof BlockItem item){
                String id=Registries.BLOCK.getId(item.getBlock()).toString();
                if(from)s.from=id;else s.block=id;schedule(op);
            }
        },item->item instanceof BlockItem b && !b.getBlock().getDefaultState().hasBlockEntity()));
    }
    private void titleInput(){if(ImGui.inputText("预设名称",name))s.name=name.get();}
    private void saveRule(){
        ImGui.separator();titleInput();
        if(ImGui.button("保存为"+(op==Op.STACK?"堆叠":op==Op.CURVE?"插值":"音符生成")+"预设")){
            var copy=s.copy();copy.op=op;RegionLibrary.save(copy);
        }
    }
    private void presets(){
        titleInput();
        if(ImGui.button(scene?"保存建筑预设":"保存选区预设"))send(Op.STORE,false);
        ImGui.sameLine();if(ImGui.button("载入并粘贴"))send(Op.LOAD,false);
        ImGui.textWrapped("按名称载入当前玩家的预设，粘贴到目标位置。同名保存将更新原预设。");
        if(scene)return;
        ImGui.separator();ImGui.text("本地生成、插值与堆叠预设");ImGui.inputText("搜索",query);
        if(ImGui.button("导入"))RegionLibrary.open();
        for(var rule:RegionLibrary.list()){
            if(!rule.name.contains(query.get()))continue;
            ImGui.pushID(rule.name);
            if(ImGui.button(rule.name+" · "+rule.op.label)){
                RegionClient.load(rule);name.set(s.name);arrangement.set(s.custom);
                pages[0]=page=rule.op==Op.STACK?2:rule.op==Op.CURVE?3:4;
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
    private int combo(String label,int value,String... choices){
        var field=new ImInt(Math.clamp(value,0,choices.length-1));ImGui.setNextItemWidth(Math.max(75,ImGui.getContentRegionAvailX()*.54f));
        if(ImGui.combo(label,field,choices))changed=true;return field.get();
    }
    private int integer(String label,int value,int min,int max){
        var field=new ImInt(value);ImGui.setNextItemWidth(Math.max(90,ImGui.getContentRegionAvailX()*.5f));
        if(ImGui.inputInt(label,field))changed=true;return Math.clamp(field.get(),min,max);
    }
    private double num(String label,double value,double min,double max){
        var field=new ImDouble(value);ImGui.setNextItemWidth(Math.max(80,ImGui.getContentRegionAvailX()*.5f));
        if(ImGui.inputDouble(label,field))changed=true;
        return Double.isFinite(field.get())?Math.clamp(field.get(),min,max):value;
    }
    @Override public boolean charTyped(CharInput input){return true;}
    @Override public boolean keyPressed(KeyInput input){if(input.isEscape()){close();return true;}return super.keyPressed(input);}
    @Override public void removed(){ImGuiRuntime.discardPendingDrawData();ImGuiRuntime.saveWindowSettings();}
}
