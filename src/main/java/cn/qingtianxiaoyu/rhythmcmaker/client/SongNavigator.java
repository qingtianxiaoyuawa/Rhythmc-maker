package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.Mark;
import imgui.ImGui;
import imgui.type.*;
import java.util.*;
import java.util.function.Consumer;

final class SongNavigator {
    final WaveStrip wave=new WaveStrip();
    private double cursor=-1;
    private final ImString search=new ImString(160),title=new ImString(256),memo=new ImString(1604);
    private final ImInt category=new ImInt(),filter=new ImInt();
    private final ImDouble start=new ImDouble(),end=new ImDouble();
    private final float[] rgba=new float[4];
    private boolean manager,editing,clock,reverse;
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
    static void pickMark(ChartManifest c,Consumer<Mark> select){
        if(ImGui.beginCombo("##bookmarkPicker","选择书签")){
            if(Workstation.data(c).marks.isEmpty())ImGui.textWrapped("关闭菜单后在制谱场景按 Ctrl + M 添加书签，Alt + ← / → 跳转书签。");
            for(var m:Workstation.data(c).marks.stream().sorted(Comparator.comparingDouble(v->v.start(c))).toList()){
                ImGui.pushID(m.id());
                if(ImGui.selectable(Workstation.number(m.start(c)+1)+"    "+m.name()))select.accept(m);
                ImGui.popID();
            }
            ImGui.endCombo();
        }
    }
    void openManager(){manager=true;}
    void quick(ChartManifest c,ChartMenuScreen menu){
        if(cursor<0)cursor=c.playbackStart(c.selectedStartBeat);
        cursor=Authoring.finite(cursor,Authoring.last(c));
        ImGui.textColored(0xfff1cf91,WaveStrip.label(c,cursor));
        if(ImGui.getContentRegionAvailX()>380){ImGui.sameLine();wave.modes();}
        wave.overview(c,cursor,74,false);
        if(wave.changed)cursor=wave.pick;
        if(wave.doubleClicked)teleport(c,cursor);
        float w=ImGui.getContentRegionAvailX();
        boolean wide=w>=355;
        ImGui.text("Beat");ImGui.sameLine();
        cursor=field("##tpBeat",cursor,Authoring.last(c),true,wide?w*.31f:Math.max(60,w-66));
        if(wide)ImGui.sameLine();
        ImGui.text("歌曲时间（秒）");ImGui.sameLine();
        double sec=Authoring.time(c,cursor),actual=field("##tpTime",sec,c.durationSeconds,false,-1);
        if(actual!=sec)cursor=Authoring.fromTime(c,actual);
        float step=column(5);
        for(int b:new int[]{-10,-1,0,1,10}){
            if(b!=-10)ImGui.sameLine();
            if(ImGui.button(b==0?"当前":(b>0?"+":"")+b,step,0))
                cursor=Authoring.finite(b==0?Workstation.playerBeat(c):cursor+b,Authoring.last(c));
        }
        float half=column(2);
        ImGui.setNextItemWidth(half);pickMark(c,m->cursor=m.start(c));ImGui.sameLine();
        if(ImGui.button("传送至此处##teleport-selected",-1,0))teleport(c,cursor);
        if(ImGui.button("传送至制谱器平台##teleport-editor",-1,0))RhythmcMakerClient.sendChartCommand("rhythmc_teleport_editor_platform");
        ImGui.separator();
        if(ImGui.button(manager?"收起书签管理":"书签管理"))manager=!manager;
        ImGui.sameLine();
        if(ImGui.button("添加书签")){manager=true;open(c,null,cursor,cursor);}
        if(Workstation.data(c).valid(c)){
            if(ImGui.getContentRegionAvailX()>350)ImGui.sameLine();
            if(ImGui.button("保存区间为书签")){manager=true;open(c,null,Workstation.data(c).start(c),Workstation.data(c).end(c));}
        }
        if(manager)manage(c,menu);
    }
    private void color(int abgr){
        for(int i=0;i<4;i++)rgba[i]=(abgr>>>(i*8)&255)/255f;
    }
    private void open(ChartManifest c,Mark m,double a,double b){
        editId=m==null?null:m.id();editing=true;
        title.set(m==null?"书签 "+(Workstation.data(c).marks.size()+1):m.name());
        memo.set(m==null?"":m.memo());category.set(m==null?1:m.kind());clock=m!=null&&m.clock();
        color(m==null?COLORS[1]:m.color());
        start.set(clock?Authoring.time(c,a):a+1);end.set(clock?Authoring.time(c,b):b+1);
    }
    private void manage(ChartManifest c,ChartMenuScreen menu){
        var d=Workstation.data(c);
        if(editing){
            ImGui.setNextItemWidth(-1);ImGui.inputText("##name",title);
            ImGui.setNextItemWidth(112);
            if(ImGui.combo("##type",category,KIND))color(COLORS[category.get()]);
            if(ImGui.getContentRegionAvailX()>280)ImGui.sameLine();
            ImGui.setNextItemWidth(-1);ImGui.colorEdit4("##markColor",rgba);
            ImGui.text("备注");ImGui.sameLine();ImGui.setNextItemWidth(-1);ImGui.inputText("##memo",memo);
            if(ImGui.checkbox("绑定歌曲时间（秒）",clock)){
                clock=!clock;
                for(var n:new ImDouble[]{start,end})n.set(clock?Authoring.time(c,n.get()-1):Authoring.fromTime(c,n.get())+1);
            }
            float w=column(2);
            ImGui.textDisabled(clock?"起始与结束秒数相同表示单点":"起始与结束 Beat 相同表示单点");
            ImGui.setNextItemWidth(w);ImGui.inputDouble("##begin",start,0,0,"%.3f");ImGui.sameLine();
            ImGui.setNextItemWidth(w);ImGui.inputDouble("##end",end,0,0,"%.3f");
            boolean invalid=!Double.isFinite(start.get())||!Double.isFinite(end.get())||start.get()<(clock?0:1)||
                    end.get()<start.get()||end.get()>(clock?c.durationSeconds:Authoring.last(c)+1)+1e-6;
            ImGui.beginDisabled(invalid);
            if(ImGui.button("保存书签")){
                int col=0;for(int i=0;i<4;i++)col|=Math.clamp(Math.round(rgba[i]*255),0,255)<<(8*i);
                var mark=new Mark(editId,title.get(),memo.get(),category.get(),col,clock,
                        start.get()-(clock?0:1),end.get()-(clock?0:1));
                d.marks.removeIf(m->m.id().equals(editId));d.marks.add(mark);editing=false;Workstation.save(c);
            }
            ImGui.endDisabled();ImGui.sameLine();
            if(ImGui.button("取消##mark"))editing=false;
            if(invalid)ImGui.textDisabled("检查起止位置，不能超出歌曲时长");
            return;
        }
        ImGui.setNextItemWidth(112);ImGui.combo("##filter",filter,FILTER);ImGui.sameLine();
        if(ImGui.button(reverse?"降序":"升序"))reverse=!reverse;
        ImGui.text("搜索");ImGui.sameLine();ImGui.setNextItemWidth(-1);ImGui.inputText("##find",search);
        String q=search.get().strip().toLowerCase(Locale.ROOT);
        Comparator<Mark> cmp=Comparator.comparingDouble(m->m.start(c));
        for(var m:d.marks.stream().sorted(reverse?cmp.reversed():cmp).toList()){
            if(filter.get()!=0&&filter.get()!=1+m.kind()||!(m.name()+" "+m.memo()).toLowerCase(Locale.ROOT).contains(q))continue;
            ImGui.pushID(m.id());
            double a=m.start(c),b=m.end(c);
            ImGui.textColored(m.color(),(a==b?Workstation.number(a+1)+" Beat":Workstation.rangeName(a,b))+"   "+KIND[m.kind()]);
            ImGui.textWrapped(m.name()+(m.memo().isBlank()?"":"   ·   "+m.memo()));
            if(ImGui.smallButton("传送"))teleport(c,a);ImGui.sameLine();
            if(ImGui.smallButton("编辑"))open(c,m,a,b);ImGui.sameLine();
            if(ImGui.smallButton("删除")){d.marks.remove(m);Workstation.save(c);}
            if(a!=b){
                if(ImGui.getContentRegionAvailX()>310)ImGui.sameLine();
                if(ImGui.smallButton("循环")){Workstation.setRange(c,a,b);Workstation.enable(c,true);}
                ImGui.sameLine();
                if(ImGui.smallButton("测试")){Workstation.setRange(c,a,b);menu.openTrialRange();}
            }
            ImGui.separator();ImGui.popID();
        }
    }
}
