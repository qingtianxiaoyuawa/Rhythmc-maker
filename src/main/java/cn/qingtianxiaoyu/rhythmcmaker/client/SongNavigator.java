package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.Mark;
import imgui.ImGui;
import imgui.type.*;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import static org.lwjgl.glfw.GLFW.*;

final class SongNavigator {
    final WaveStrip wave=new WaveStrip();
    private double cursor=-1;
    private final ImString search=new ImString(160),title=new ImString(256),memo=new ImString(1604);
    private final ImInt category=new ImInt(),filter=new ImInt();
    private final ImDouble start=new ImDouble();
    private final float[] rgba=new float[4];
    private boolean editing,clock,reverse,cancelDialog;
    private String selected,remove;
    private int pending;
    private String editId;
    private static final String[] KIND={"音乐段落","普通标记","待完成","问题","已完成","演出节点"};
    private static final int[] COLORS={0xfff1bc6a,0xffede7de,0xff6bddff,0xff7b77ff,0xff91dc72,0xfff298cc};
    private static final String[] FILTER={"全部类型","音乐段落","普通标记","待完成","问题","已完成","演出节点"};
    static float column(int count){
        return Math.max(1,(ImGui.getContentRegionAvailX()-(count-1)*ImGui.getStyle().getItemSpacingX())/count);
    }
    static void teleport(ChartManifest c,double b){
        RhythmcMakerClient.sendChartCommand("rhythmc_teleport_time "+String.format(Locale.ROOT,"%.9f",Authoring.time(c,b)));
    }
    static double field(String name,double value,double max,boolean beat,float w){
        var n=new ImDouble(value+(beat?1:0));
        ImGui.setNextItemWidth(w);
        if(ImGui.inputDouble(name,n,0,0,"%.3f")&&Double.isFinite(n.get()))
            return Authoring.finite(n.get()-(beat?1:0),max);
        return value;
    }
    void captureWheel(){
        if(!editing&&remove==null)wave.captureWheel();
    }
    boolean key(int key){
        if(key==GLFW_KEY_ESCAPE&&(editing||remove!=null)){cancelDialog=true;return true;}
        if(!editing&&remove==null&&selected!=null&&(key==GLFW_KEY_F2||key==GLFW_KEY_DELETE)){
            pending=key;return true;
        }
        return false;
    }
    private void locate(ChartManifest c,double pos){
        teleport(c,pos);MinecraftClient.getInstance().setScreen(null);
    }
    private void overview(ChartManifest c,boolean manager){
        if(cursor<0)cursor=Workstation.playerBeat(c);
        cursor=Authoring.finite(cursor,Authoring.last(c));
        wave.manage(manager);
        wave.overview(c,cursor,WaveStrip.menuHeight(),false);
        if(wave.changed)cursor=wave.pick;
        if(wave.doubleClicked)locate(c,cursor);
        ImGui.textDisabled(WaveStrip.label(c,cursor));
        if(ImGui.getContentRegionAvailX()>348){ImGui.sameLine();ImGui.textDisabled("双击传送");}
        ImGui.spacing();
    }
    void quick(ChartManifest c){
        ImGui.alignTextToFramePadding();
        ImGui.text("谱面定位");ImGui.sameLine();wave.modes();
        overview(c,false);
        if(ImGui.button("传送至制谱器平台##teleport-editor",Math.max(1,ImGui.getContentRegionAvailX()),32)){
            RhythmcMakerClient.sendChartCommand("rhythmc_teleport_editor_platform");
            MinecraftClient.getInstance().setScreen(null);
        }
    }
    void bookmarks(ChartManifest c){
        float width=ImGui.getContentRegionAvailX();
        ImGui.alignTextToFramePadding();
        ImGui.text("书签管理");ImGui.sameLine();wave.modes();
        if(width>=315)ImGui.sameLine();
        if(ImGui.button("添加当前位置"))open(c,null,Workstation.playerBeat(c));
        overview(c,true);
        if(wave.addAt!=null){
            open(c,null,wave.addAt);
            wave.addAt=null;
        }
        manage(c);
        if(editing||remove!=null)dialog(c);
    }
    private void color(int abgr){
        for(int i=0;i<4;i++)rgba[i]=(abgr>>>(i*8)&255)/255f;
    }
    boolean dialogActive(){return editing||remove!=null;}
    void delete(Mark mark){remove=mark.id();}
    void open(ChartManifest c,Mark m,double a){
        editId=m==null?null:m.id();editing=true;
        title.set(m==null?"书签 "+(Workstation.data(c).marks.size()+1):m.name());
        memo.set(m==null?"":m.memo());category.set(m==null?1:m.kind());clock=m!=null&&m.clock();
        color(m==null?COLORS[1]:m.color());
        start.set(clock?Authoring.time(c,a):a+1);
    }
    void dialog(ChartManifest c){
        String id=editing?(editId==null?"添加书签":"编辑书签"):"删除书签";
        if(!ImGui.isPopupOpen(id))ImGui.openPopup(id);
        float w=ImGui.getIO().getDisplaySizeX(),h=ImGui.getIO().getDisplaySizeY();
        float width=Math.max(1,Math.min(editing?482:370,w-28));
        ImGui.setNextWindowPos(w*.5f,h*.5f,imgui.flag.ImGuiCond.Always,.5f,.5f);
        ImGui.setNextWindowSizeConstraints(width,1,width,Math.max(1,h-24));
        if(!ImGui.beginPopupModal(id,imgui.flag.ImGuiWindowFlags.AlwaysAutoResize|imgui.flag.ImGuiWindowFlags.NoMove))return;
        if(!cancelDialog)drawDialog(c);
        if(cancelDialog||(!editing&&remove==null)){
            cancelDialog=false;editing=false;remove=null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }
    private static void label(String name){
        float x=ImGui.getCursorPosX();
        ImGui.alignTextToFramePadding();
        ImGui.textUnformatted(name);
        ImGui.sameLine(x+66);
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()));
    }
    private void drawDialog(ChartManifest c){
        var d=Workstation.data(c);
        if(editing){
            label("名称");ImGui.inputText("##name",title);
            label("类型");
            if(ImGui.combo("##type",category,KIND))color(COLORS[category.get()]);
            label("颜色");ImGui.colorEdit4("##markColor",rgba);
            label("备注");ImGui.inputText("##memo",memo);
            ImGui.separator();
            if(ImGui.checkbox("绑定歌曲时间（秒）",clock)){
                clock=!clock;
                start.set(clock?Authoring.time(c,start.get()-1):Authoring.fromTime(c,start.get())+1);
            }
            label(clock?"秒":"Beat");ImGui.inputDouble("##begin",start,0,0,"%.3f");
            boolean invalid=!Double.isFinite(start.get())||start.get()<(clock?0:1)||
                    start.get()>(clock?c.durationSeconds:Authoring.last(c)+1)+1e-6;
            ImGui.separator();
            float half=column(2);
            ImGui.beginDisabled(invalid);
            if(ImGui.button("保存书签",half,30)){
                int col=0;for(int i=0;i<4;i++)col|=Math.clamp(Math.round(rgba[i]*255),0,255)<<(8*i);
                var mark=new Mark(editId,title.get(),memo.get(),category.get(),col,clock,
                        start.get()-(clock?0:1),start.get()-(clock?0:1));
                d.marks.removeIf(m->m.id().equals(editId));d.marks.add(mark);selected=mark.id();editing=false;Workstation.save(c);
            }
            ImGui.endDisabled();ImGui.sameLine();
            if(ImGui.button("取消##mark",half,30))editing=false;
            if(invalid)ImGui.textDisabled("检查书签位置，不能超出歌曲时长");
            return;
        }
        if(remove!=null){
            String label=d.marks.stream().filter(m->m.id().equals(remove)).map(Mark::name).findFirst().orElse("所选书签");
            ImGui.textWrapped("确认删除「"+label.replace("%","%%")+"」？");
            ImGui.separator();
            float half=column(2);
            if(ImGui.button("删除",half,30)){d.marks.removeIf(m->m.id().equals(remove));Workstation.save(c);remove=selected=null;}
            ImGui.sameLine();if(ImGui.button("取消",half,30))remove=null;
        }
    }
    private void manage(ChartManifest c){
        ImGui.setNextItemWidth(112);ImGui.combo("##filter",filter,FILTER);ImGui.sameLine();
        if(ImGui.button(reverse?"降序":"升序"))reverse=!reverse;
        if(ImGui.getContentRegionAvailX()>385)ImGui.sameLine();
        ImGui.alignTextToFramePadding();ImGui.text("搜索");ImGui.sameLine();ImGui.setNextItemWidth(-1);ImGui.inputText("##find",search);
        String q=search.get().strip().toLowerCase(Locale.ROOT);
        ImGui.separator();
        var items=wave.marks(c);
        if(items.isEmpty())ImGui.textWrapped("在波形上右键添加书签，或在制谱时按 M。");
        for(var m:reverse?items.reversed():items){
            if(filter.get()!=0&&filter.get()!=1+m.kind()||!(m.name()+" "+m.memo()).toLowerCase(Locale.ROOT).contains(q))continue;
            ImGui.pushID(m.id());
            double a=m.start(c);
            boolean active=m.id().equals(selected);
            ImGui.textColored(m.color(),"◆");ImGui.sameLine();
            if(ImGui.selectable(Workstation.number(a+1)+" Beat    "+Workstation.clock(Authoring.time(c,a))+"    "+m.name(),active)){
                selected=m.id();cursor=a;wave.center(c,a);
            }
            if(ImGui.isItemHovered()){
                if(ImGui.isMouseDoubleClicked(0))locate(c,a);
                if(!m.memo().isBlank())ImGui.setTooltip(m.memo().replace("%","%%"));
            }
            if(ImGui.beginPopupContextItem("mark-actions")){
                selected=m.id();
                if(ImGui.menuItem("传送至此处"))locate(c,a);
                if(ImGui.menuItem("编辑名称、位置和颜色"))open(c,m,a);
                if(ImGui.menuItem("删除书签"))remove=m.id();
                ImGui.endPopup();
            }
            if(active&&pending==GLFW_KEY_F2)open(c,m,a);
            if(active&&pending==GLFW_KEY_DELETE)remove=m.id();
            ImGui.popID();
        }
        pending=0;
    }
}
