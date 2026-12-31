package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImGui;
import imgui.flag.*;
import imgui.type.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.*;
import net.minecraft.text.Text;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import static cn.qingtianxiaoyu.rhythmcmaker.TrackStyle.*;

final class StyleScreen extends Screen {
    enum Page { LIBRARY, EDIT, CREATE, RENAME, COPY, DELETE, IMPORT, DISCARD, RESTORE, STRETCH, RECOVERY }
    private static final String[] SIZE_NAMES=SIZES.stream().map(Size::toString).toArray(String[]::new);
    private static final String FILTER="轨道外观|*.rmstyle";
    private final StylePreview preview=new StylePreview();
    private final ImString name=new ImString(160);
    private final EnumSet<Part> parts=EnumSet.copyOf(EDITABLE);
    private final Set<Size> targets=new LinkedHashSet<>();
    private final ImBoolean protect=new ImBoolean(true);
    private String selected=Personalization.current().id(),message="";
    private TrackStyle imported;
    private Size size=DEFAULT;
    private boolean busy,closing;
    private Page page;
    private Stretch plan;
    private Workshop.View source;

    StyleScreen(Page page) {
        super(Text.literal("轨道外观"));
        this.page=page;
        var v=Workshop.view();
        if(v!=null) {size=v.size();selected=v.draft().id();}
    }
    @Override public void renderBackground(DrawContext ctx,int x,int y,float d) {}
    @Override public void blur(){}
    @Override protected void applyBlur(DrawContext ctx){}
    @Override public boolean shouldPause(){return false;}
    @Override public void removed(){ImGuiRuntime.discardPendingDrawData();}
    @Override public boolean charTyped(CharInput c){return true;}
    @Override public boolean keyPressed(KeyInput key){if(key.isEscape()&&!busy)back();return true;}
    private void back(){
        if(page==Page.LIBRARY || page==Page.EDIT || page==Page.RECOVERY)closing=true;
        else show(Workshop.view()==null?Page.LIBRARY:Page.EDIT);
    }
    private void show(Page next){page=next;message="";}
    private void send(StyleClient.Action task,Runnable success) {
        if(busy)return;
        busy=true;message="";
        StyleClient.dispatch(task,()->{busy=false;success.run();},e->{busy=false;message=e;});
    }
    private void quit(StyleClient.Action task) {send(task,()->closing=true);}
    private String heading(){
        return switch(page) {
            case LIBRARY -> "轨道外观"; case EDIT -> "外观工坊"; case CREATE -> "新建外观";
            case COPY -> "复制外观"; case RENAME -> "重命名"; case DELETE -> "删除外观";
            case IMPORT -> "导入外观"; case DISCARD -> "放弃本次编辑？"; case RESTORE -> "恢复经典材质";
            case STRETCH -> "自动拉伸"; case RECOVERY -> "发现未完成的外观草稿";
        };
    }
    @Override public void render(DrawContext context,int x,int y,float delta){
        if(closing || !StyleClient.inHub(client) || page==Page.EDIT && Workshop.view()==null){close();return;}
        context.applyBlur();
        context.fill(0,0,width,height,0x66060f1e);
        if(!ImGuiRuntime.beginFrame(client))return;
        try {
            float dw=ImGui.getIO().getDisplaySizeX(),dh=ImGui.getIO().getDisplaySizeY();
            boolean wide=page==Page.LIBRARY || page==Page.STRETCH || page==Page.IMPORT;
            float w=Math.max(1,Math.min(dw-24,page==Page.STRETCH?752:wide?692:535));
            float preferredHeight=switch(page){
                case STRETCH -> 478;
                case LIBRARY,IMPORT -> 414;
                case EDIT -> 328;
                case RESTORE -> 222;
                case DELETE,DISCARD,RECOVERY -> 166;
                default -> 186;
            };
            float h=Math.max(1,Math.min(dh-28,preferredHeight));
            ImGui.setNextWindowPos((dw-w)/2,(dh-h)/2,ImGuiCond.Always);
            ImGui.setNextWindowSize(w,h,ImGuiCond.Always);
            if(ImGui.begin("##appearance",ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoSavedSettings|ImGuiWindowFlags.NoMove)){
                ImGui.textColored(.40f,.87f,1f,1f,heading());
                ImGui.sameLine(Math.max(1,w-70));
                if(ImGui.smallButton(page==Page.EDIT || page==Page.LIBRARY || page==Page.RECOVERY?"关闭":"返回")&&!busy)back();
                ImGui.separator();
                ImGui.beginDisabled(busy);
                try {
                    if(ImGui.beginChild("##content-"+page,Math.max(1,ImGui.getContentRegionAvailX()),Math.max(1,ImGui.getContentRegionAvailY()-30),false)){
                        var style=Personalization.find(selected);
                        switch(page){
                            case LIBRARY -> library(style);
                            case EDIT -> editor();
                            case STRETCH -> stretch();
                            case IMPORT -> importPage();
                            case RESTORE -> restore();
                            default -> dialog(style);
                        }
                    }
                    ImGui.endChild();
                }finally{ImGui.endDisabled();}
                if(busy)ImGui.textDisabled("正在处理…");
                else if(!message.isBlank())ImGui.textColored(1,.77f,.4f,1,message);
                else if(wide)ImGui.textDisabled(w<440?"左键旋转  ·  滚轮缩放  ·  双击复位":"左键拖动旋转    ·    滚轮缩放    ·    双击复位    ·    Esc 返回");
                else if(page==Page.EDIT)ImGui.textDisabled("左键挖掘    右键放置    中键取材    播放平台自动同步");
            }
            ImGui.end();
        } finally {ImGuiRuntime.endFrame();}
    }
    private static boolean button(String label,boolean enabled){
        ImGui.beginDisabled(!enabled);
        boolean result=ImGui.button(label);
        ImGui.endDisabled();
        return enabled && result;
    }
    private boolean action(String label,boolean enabled,float width){
        ImGui.beginDisabled(!enabled);
        boolean clicked=ImGui.button(label,Math.max(1,width),26);
        ImGui.endDisabled();
        return enabled && clicked;
    }
    private void form(Page next,String initial){name.set(initial);show(next);}
    private void library(TrackStyle style){
        float width=ImGui.getContentRegionAvailX(),height=ImGui.getContentRegionAvailY();
        boolean wide=width>515;
        float left=wide?Math.min(194,width*.30f):width;
        if(ImGui.beginChild("##styles",left,wide?height:134,true)){
            float half=(ImGui.getContentRegionAvailX()-10)*.5f;
            if(action("新建外观",true,half))form(Page.CREATE,unique("自定义"));
            ImGui.sameLine();
            if(action("导入",true,half))GenericFileChooser.choose(FILTER,this::importFile);
            ImGui.separator();
            for(var item:Personalization.library()) {
                boolean active=Personalization.current()==item;
                if(ImGui.selectable((active?"●  ":"    ")+item.name()+"##"+item.id(),style==item)){
                    selected=item.id();message="";
                }
                if(ImGui.isItemHovered())ImGui.setTooltip(item.name()+(active?"  ·  使用中":""));
            }
        }
        ImGui.endChild();
        if(wide)ImGui.sameLine();
        ImGui.beginGroup();
        float space=ImGui.getContentRegionAvailX();
        String title=style.name();
        if(title.codePointCount(0,title.length())>12)title=title.substring(0,title.offsetByCodePoints(0,11))+"…";
        ImGui.textColored(.55f,.87f,1,1,title);
        if(ImGui.isItemHovered())ImGui.setTooltip(style.name());
        String status=style.builtin()?"只读":style==Personalization.current()?"使用中":"";
        if(!status.isEmpty()){ImGui.sameLine();ImGui.textDisabled(status);}
        if(space>=400)ImGui.sameLine(space-172);
        ImGui.setNextItemWidth(Math.min(96,Math.max(40,space-86)));
        var index=new ImInt(SIZES.indexOf(size));
        if(ImGui.combo("预览尺寸",index,SIZE_NAMES))size=SIZES.get(index.get());
        preview.draw(style,size,Math.max(155,Math.min(280,ImGui.getContentRegionAvailY()-66)));
        ImGui.spacing();
        float quarter=(space-27)/4;
        if(action("复制",true,quarter))form(Page.COPY,unique(style.name()+" 副本"));
        ImGui.sameLine();
        if(action("重命名",!style.builtin(),quarter))form(Page.RENAME,style.name());
        ImGui.sameLine();
        if(action("导出",!style.builtin(),quarter))GenericFileChooser.chooseSave(FILTER,style.name()+".rmstyle",p->exportFile(style,p));
        ImGui.sameLine();
        if(action("删除",!style.builtin(),quarter))show(Page.DELETE);
        float half=(space-9)*.5f;
        if(action(style.builtin()?"复制并编辑":"编辑外观",true,half)){
            if(style.builtin())form(Page.CREATE,unique("自定义"));
            else quit(p->Workshop.open(p,style.id(),false));
        }
        ImGui.sameLine();
        if(action(style==Personalization.current()?"正在使用":"使用外观",style!=Personalization.current(),half))
            send(p->Personalization.use(p,style.id()),()->message="已应用 "+style.name());
        ImGui.endGroup();
    }
    private static String unique(String text) {
        String base=text.substring(0,Math.min(25,text.length()));
        String proposal=base;
        for(int i=2;Personalization.byName(proposal)!=null;i++)proposal=base+" "+i;
        return proposal;
    }
    private void dialog(TrackStyle style) {
        ImGui.spacing();
        switch(page) {
            case CREATE,COPY,RENAME -> {
                ImGui.text(page==Page.RENAME?"新的外观名称":page==Page.COPY?"复制自  "+style.name():"以经典外观初始化全部 15 种尺寸");
                ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-10));
                ImGui.inputText("##name",name);
                ImGui.spacing();
                if(ImGui.button(page==Page.RENAME?"确认重命名":"创建"))saveName(style,false);
                if(page!=Page.RENAME){
                    ImGui.sameLine();
                    if(ImGui.button("创建并编辑"))saveName(style,true);
                }
            }
            case DELETE -> {
                ImGui.textWrapped("确定删除「"+style.name()+"」？"+(style==Personalization.current()?"删除后将切换为经典外观。":"此操作无法撤销。"));
                if(ImGui.button("确认删除"))send(p->Personalization.delete(p,style.id()),()->{selected=Personalization.current().id();show(Page.LIBRARY);});
            }
            case DISCARD -> {
                ImGui.textWrapped("本次未保存的修改将丢失，随后返回大厅。");
                if(ImGui.button("放弃并返回大厅"))quit(p->Workshop.finish(p,false,false));
            }
            case RECOVERY -> {
                ImGui.textWrapped("上次编辑被中断。继续编辑将重新生成工坊并载入草稿。");
                if(ImGui.button("继续编辑"))quit(p->Workshop.recovery(p,true));
                ImGui.sameLine();
                if(ImGui.button("丢弃草稿"))quit(p->Workshop.recovery(p,false));
            }
            default -> {}
        }
    }
    private void saveName(TrackStyle style,boolean edit) {
        try {
            String id=page==Page.RENAME?style.id():UUID.randomUUID().toString();
            var next=(page==Page.CREATE?TrackStyle.classic():style).named(id,name.get());
            send(p->{Personalization.save(p,next);if(edit)Workshop.open(p,id,false);},
                    ()->{selected=id;show(Page.LIBRARY);closing=edit;});
        } catch(IllegalArgumentException e){message=e.getMessage();}
    }
    private void fileTask(java.util.concurrent.Callable<TrackStyle> operation,java.util.function.Consumer<TrackStyle> done){
        var mc=MinecraftClient.getInstance();
        busy=true;
        Thread.ofPlatform().daemon().name("maker-style-io").start(()->{
            try {
                var result=operation.call();
                mc.execute(()->{busy=false;if(mc.currentScreen==this)done.accept(result);});
            } catch(Exception e){mc.execute(()->{busy=false;message="文件操作失败，请检查格式与权限";});}
        });
    }
    private void exportFile(TrackStyle style,Path path) {
        Path dest=path.toString().toLowerCase(Locale.ROOT).endsWith(".rmstyle")?path:Path.of(path+".rmstyle");
        fileTask(()->{StyleArchive.export(dest,style);return style;},ignored->message="已导出 "+dest.getFileName());
    }
    private void importFile(Path path){
        fileTask(()->StyleArchive.read(path,UUID.randomUUID().toString()),result->{imported=result;show(Page.IMPORT);});
    }
    private void importPage() {
        var conflict=Personalization.byName(imported.name());
        ImGui.text(imported.name()+"    ·    15 种尺寸 · 播放平台同步起点平台");
        chooseSize();
        preview.draw(imported,size,Math.max(100,ImGui.getContentRegionAvailY()-75));
        if(conflict!=null)ImGui.textWrapped("已有同名外观。覆盖将替换全部尺寸。");
        if(ImGui.button(conflict==null?"确认导入":"保留两者"))storeImport(imported.named(imported.id(),uniqueIfTaken(imported.name())));
        if(conflict!=null && !conflict.builtin()){
            ImGui.sameLine();
            if(ImGui.button("确认覆盖同名外观"))storeImport(imported.named(conflict.id(),conflict.name()));
        }
        ImGui.sameLine();
        if(ImGui.button("取消"))back();
    }
    private String uniqueIfTaken(String n){return Personalization.byName(n)==null?n:unique(n);}
    private void storeImport(TrackStyle next) {
        send(p->Personalization.save(p,next),()->{selected=next.id();show(Page.LIBRARY);message="已导入 "+next.name();});
    }
    private boolean chooseSize(){
        var index=new ImInt(SIZES.indexOf(size));
        ImGui.setNextItemWidth(Math.min(165,Math.max(40,ImGui.getContentRegionAvailX()-95)));
        if(ImGui.combo("预览尺寸",index,SIZE_NAMES)){size=SIZES.get(index.get());return true;}
        return false;
    }
    private void editor() {
        var v=Workshop.view();if(v==null)return;
        ImGui.text(v.draft().name());
        ImGui.sameLine();ImGui.textDisabled(v.dirty()?"未保存":"已保存");
        var idx=new ImInt(SIZES.indexOf(v.size()));
        ImGui.setNextItemWidth(150);
        if(ImGui.combo("轨道尺寸",idx,SIZE_NAMES)){
            var next=SIZES.get(idx.get());
            send(p->Workshop.resize(p,next),()->size=next);
        }
        ImGui.separator();
        for(Part part:EDITABLE){
            ImGui.text(part==Part.BEAT?"整拍与起始 Beat 框":part.label);
            ImGui.sameLine(Math.min(235,ImGui.getWindowWidth()*.54f));
            var origin=v.draft().get(new Key(v.size(),part)).origin();
            if(origin==Origin.MANUAL)ImGui.textColored(.42f,.86f,1,1,origin.label);
            else ImGui.textDisabled(origin.label);
        }
        ImGui.separator();
        if(ImGui.button("自动拉伸")){
            targets.clear();targets.addAll(SIZES);targets.remove(v.size());
            parts.clear();parts.addAll(EDITABLE);protect.set(true);plan=null;source=v;
            size=targets.iterator().next();show(Page.STRETCH);
        }
        ImGui.sameLine();
        if(ImGui.button("恢复经典")){parts.clear();parts.addAll(EDITABLE);show(Page.RESTORE);}
        ImGui.sameLine();
        if(button("撤销",v.undo()))send(p->Workshop.history(p,false),()->{});
        ImGui.sameLine();
        if(button("重做",v.redo()))send(p->Workshop.history(p,true),()->{});
        ImGui.spacing();ImGui.separator();ImGui.spacing();
        if(ImGui.button("放弃编辑"))show(Page.DISCARD);
        ImGui.sameLine();
        if(ImGui.button("保存"))quit(p->Workshop.finish(p,true,false));
        ImGui.sameLine();
        if(ImGui.button("保存并使用"))quit(p->Workshop.finish(p,true,true));
    }
    private void parts(){
        for(Part part:EDITABLE) {
            if((part==Part.A || part==Part.B) && ImGui.getContentRegionAvailX()>=222)ImGui.sameLine();
            if(ImGui.checkbox(part==Part.BEAT?"整拍与起始 Beat 框":part.label,parts.contains(part))) {
                if(!parts.remove(part))parts.add(part);
                plan=null;
            }
        }
    }
    private void restore(){
        ImGui.textWrapped("选择当前尺寸中要恢复的结构，恢复后可撤销。");
        parts();
        if(button("确认恢复",!parts.isEmpty())){
            var copy=Set.copyOf(parts);
            send(p->Workshop.restore(p,copy),()->show(Page.EDIT));
        }
    }
    private void stretch(){
        if(source==null)return;
        float w=ImGui.getContentRegionAvailX(),h=ImGui.getContentRegionAvailY();
        float gap=ImGui.getStyle().getItemSpacingX();
        boolean wide=w>=565;
        float controls=wide ? Math.clamp(w*.395f,258f,288f) : w;
        float row=ImGui.getFrameHeightWithSpacing();
        float panelH=wide ? h : Math.clamp(row*14,185f,400f);
        if(ImGui.beginChild("##stretch-options",controls,Math.max(1,panelH),false)){
            stretchOptions();
        }
        ImGui.endChild();
        if(wide)ImGui.sameLine(0,gap);
        else ImGui.separator();
        float pw=Math.max(1,ImGui.getContentRegionAvailX());
        float ph=wide ? h : Math.max(236,ImGui.getContentRegionAvailY());
        if(ImGui.beginChild("##stretch-result",pw,Math.max(1,ph),false)){
            if(plan!=null){
                ImGui.setNextItemWidth(Math.min(110,pw*.36f));
                if(ImGui.beginCombo("##target",size.toString())){
                    for(var entry:targets)if(ImGui.selectable(entry.toString(),entry.equals(size)))size=entry;
                    ImGui.endCombo();
                }
                if(pw>=300)ImGui.sameLine();
                ImGui.textColored(.55f,.88f,.79f,1,"更新 "+plan.updated()+" 份  ·  跳过 "+plan.skipped()+" 份");
            }else ImGui.textWrapped("当前样板  ·  预览后可切换目标尺寸");
            ImGui.spacing();
            preview.draw(plan==null?source.draft():plan.result(),plan==null?source.size():size,
                    Math.max(1,ImGui.getContentRegionAvailY()));
        }
        ImGui.endChild();
    }
    private void stretchOptions(){
        float w=ImGui.getContentRegionAvailX();
        ImGui.textColored(.56f,.86f,1f,1,"来源  "+source.size()+"   ·   选择结构");
        ImGui.separator();
        parts();
        ImGui.textDisabled("播放平台自动同步起点平台");
        ImGui.separator();
        ImGui.spacing();
        ImGui.textColored(.56f,.86f,1f,1,"目标尺寸  "+targets.size()+"/14");
        if(w>=210)ImGui.sameLine();
        if(ImGui.smallButton("全选")){targets.addAll(SIZES);targets.remove(source.size());plan=null;}
        ImGui.sameLine();
        if(ImGui.smallButton("清空")){targets.clear();plan=null;}
        int cols=w>=204?3:w>=136?2:1;
        for(int i=0;i<SIZES.size();i++){
            Size s=SIZES.get(i);
            if(i%cols!=0)ImGui.sameLine(w/cols*(i%cols));
            ImGui.beginDisabled(s.equals(source.size()));
            if(ImGui.checkbox(s.toString(),targets.contains(s))){
                if(!targets.remove(s))targets.add(s);
                plan=null;
            }
            ImGui.endDisabled();
        }
        if(ImGui.checkbox("跳过已手动修改的结构",protect))plan=null;
        ImGui.spacing();
        float half=(w-ImGui.getStyle().getItemSpacingX())*.5f;
        if(action("预览拉伸",!parts.isEmpty()&&!targets.isEmpty(),half)){
            plan=source.draft().stretch(source.size(),targets,parts,protect.get());
            if(!targets.contains(size))size=targets.iterator().next();
        }
        ImGui.sameLine();
        if(action("确认拉伸",plan!=null && plan.updated()>0,half)){
            var dims=Set.copyOf(targets);var selectedParts=Set.copyOf(parts);boolean safe=protect.get();
            send(p->Workshop.stretch(p,source,dims,selectedParts,safe),()->show(Page.EDIT));
        }
    }
}
