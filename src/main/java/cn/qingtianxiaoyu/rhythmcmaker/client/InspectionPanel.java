package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackProfile;
import imgui.ImGui;
import imgui.type.ImInt;
import net.minecraft.client.MinecraftClient;
import java.util.*;

final class InspectionPanel {
    private static final String[] CATEGORY={"全部分类","音符","轨道","特效","场景","游玩","性能","BPM"};
    private static final String[] LEVEL={"全部级别","错误","警告","建议"};
    private static final int[] COLORS={0xff8b83ff,0xff75c9ff,0xffcce7a6};
    private static final int PAGE=32;
    private final WaveStrip wave=new WaveStrip();
    private final ImInt type=new ImInt(),level=new ImInt();
    private boolean busy,loaded,confirm,ignored;
    private String status="";
    private ChartInspection.Report report;
    private List<PlaybackProfile.Sample> trace=List.of(),worst=List.of();
    private List<ChartInspection.Issue> filtered=List.of();
    private int page,tab;
    private double beat;
    private long revision=-1;
    private void run(ChartManifest c,boolean repair){
        var mc=MinecraftClient.getInstance();var server=mc.getServer();
        if(busy||mc.player==null||server==null)return;
        var id=c.id;var uuid=mc.player.getUuid();
        busy=loaded=true;confirm=false;page=0;status=repair?"正在保存快照并清理…":"正在检查完整谱面…";
        if(repair){
            int track=report.active(),count=report.duplicates();
            server.execute(()->RhythmcMaker.removeDuplicates(server,uuid,id,track,count,msg->mc.execute(()->{
                if(mc.getServer()!=server)return;
                busy=false;Workstation.toast("谱面检查",msg);
                if(msg.startsWith("已移除"))run(c,false);
                else status=msg;
            })));
            return;
        }
        server.execute(()->{
            try{
                RhythmcMaker.inspect(server,id).whenComplete((r,f)->mc.execute(()->{
                    if(mc.getServer()!=server)return;
                    if(f!=null){failed();return;}
                    report=r;busy=false;revision=-1;status="";
                    trace=PlaybackProfile.report(id);
                    worst=trace.stream().sorted(Comparator.comparingDouble(InspectionPanel::weight).reversed()).limit(24).toList();
                }));
            }catch(Exception e){mc.execute(this::failed);}
        });
    }
    private void failed(){busy=false;report=null;status="本次检查未完成，请确认谱面已经就绪并重试。";}
    private static double weight(PlaybackProfile.Sample v){return Math.max(v.slowestFrame(),v.updateMs())+Math.max(0,20-v.tps())*2;}
    private void jump(ChartManifest c,double value){
        beat=Authoring.finite(value,Authoring.last(c));
        SongNavigator.teleport(c,beat);MinecraftClient.getInstance().setScreen(null);
    }
    void draw(ChartManifest c){
        if(c==null)return;
        if(!loaded)run(c,false);
        ImGui.beginDisabled(busy);
        if(ImGui.button("重新检查"))run(c,false);
        ImGui.sameLine();var n=new ImInt(tab);ImGui.setNextItemWidth(128);
        if(ImGui.combo("##report",n,new String[]{"检查结果","性能分析"})){tab=n.get();confirm=false;}
        if(!status.isEmpty())ImGui.textWrapped(status);
        if(report!=null){
            if(ImGui.getContentRegionAvailX()>560)ImGui.sameLine();
            ImGui.textDisabled(report.notes()+" 个音符    "+report.effects()+" 个特效    "+report.total()+" 条提示");
            ImGui.separator();
            if(tab==0)problems(c);else performance(c);
        }
        ImGui.endDisabled();
    }
    private void problems(ChartManifest c){
        boolean changed=false;
        ImGui.setNextItemWidth(118);changed|=ImGui.combo("##category",type,CATEGORY);
        ImGui.sameLine();ImGui.setNextItemWidth(100);changed|=ImGui.combo("##severity",level,LEVEL);
        if(ImGui.getContentRegionAvailX()>348)ImGui.sameLine();
        if(ImGui.checkbox("已忽略",ignored)){ignored=!ignored;changed=true;}
        var data=Workstation.data(c);
        if(changed||revision!=Workstation.generation){
            filtered=report.issues().stream().filter(i->data.ignored.contains(i.token())==ignored
                    &&(level.get()==0||level.get()==i.severity()+1)&&(type.get()==0||type.get()==i.category()+1)).toList();
            revision=Workstation.generation;page=0;
        }
        if(report.duplicates()>0){
            if(!confirm){
                if(ImGui.button("清理当前轨道的完全重复音符  ("+report.duplicates()+")"))confirm=true;
            }else{
                ImGui.textWrapped("仅移除轨道 "+report.active()+" 上属性、位置和拍点完全相同的重复音符，保留一份。跳过 HOLD，自动保存快照。");
                if(ImGui.button("确认清理"))run(c,true);
                ImGui.sameLine();if(ImGui.button("取消##fix"))confirm=false;
            }
        }
        if(report.total()>report.issues().size())ImGui.textWrapped("提示较多，仅列出前 10 000 条。");
        int pages=(filtered.size()+PAGE-1)/PAGE;
        if(pages>1){
            if(ImGui.smallButton("上一页")&&page>0)page--;
            ImGui.sameLine();ImGui.text((page+1)+" / "+pages);
            ImGui.sameLine();if(ImGui.smallButton("下一页")&&page+1<pages)page++;
        }
        if(filtered.isEmpty())ImGui.textWrapped(report.total()==0?"本轮未发现已知问题。建议再进行实机测试。":"当前条件下没有匹配的提示。");
        for(int i=page*PAGE;i<Math.min(filtered.size(),(page+1)*PAGE);i++){
            var row=filtered.get(i);ImGui.pushID(i);
            ImGui.separator();
            ImGui.textColored(COLORS[row.severity()],LEVEL[row.severity()+1]+" · "+ChartInspection.GROUPS[row.category()]);
            ImGui.sameLine();ImGui.textDisabled(Workstation.number(row.beat()+1)+" Beat"+(row.track()<0?"":"    轨道 "+row.track()));
            if(ImGui.getContentRegionAvailX()>335)ImGui.sameLine();
            if(ImGui.smallButton("定位")){
                if(row.hit()!=null&&row.track()>=0&&row.category()!=1)PlayTestClient.locateIssue(c.id,row.hit());
                else jump(c,row.beat());
            }
            ImGui.sameLine();
            if(ImGui.smallButton(ignored?"恢复提示":"忽略")){
                if(ignored)data.ignored.remove(row.token());else data.ignored.add(row.token());
                Workstation.save(c);
            }
            ImGui.textWrapped(row.reason());
            ImGui.popID();
        }
    }
    private void performance(ChartManifest c){
        wave.modes();ImGui.sameLine();ImGui.textDisabled("双击波形或点击列表定位");
        wave.overview(c,beat,64,false);
        if(wave.changed)beat=wave.pick;
        if(wave.doubleClicked)jump(c,wave.pick);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),width=Math.max(1,ImGui.getContentRegionAvailX());
        var draw=ImGui.getWindowDrawList();var a=report.heat();float step=width/a.length;
        int max=Arrays.stream(a).max().orElse(1);
        for(int i=0;i<a.length;i++){
            float intensity=(float)Math.sqrt(a[i]/(double)Math.max(1,max));
            draw.addRectFilled(x+i*step,y,x+(i+1)*step,y+14,intensity>.8?0xff7871e9:intensity>.5?0xff66bbe6:intensity>.18?0xff9fc792:0xff443b30);
        }
        if(ImGui.invisibleButton("##heat",width,14))jump(c,(ImGui.getMousePosX()-x)/width*report.end());
        if(ImGui.isItemHovered())ImGui.setTooltip("全曲事件密度 · "+Workstation.number(1+(ImGui.getMousePosX()-x)/width*report.end())+" Beat");
        ImGui.textWrapped("上方色条按整首歌曲统计。颜色越暖，每拍音符、轨道变化、特效起点与估计同时可见的文本越密集。");
        if(!trace.isEmpty()){
            ImGui.separator();ImGui.text("上次播放实测  ·  "+trace.size()+" 次采样");
            var last=trace.getLast().diagnostics();
            long total=last.poolHits()+last.poolMisses();
            ImGui.textWrapped("实体池命中 "+(total==0?"暂无":String.format(Locale.ROOT,"%.1f%%",100d*last.poolHits()/total))
                    +"    创建 "+last.generatedEntities()+"    回收 "+last.recycledEntities()+"    跳转重建 "+last.seekRebuilds()+" 次");
            ImGui.textWrapped("下方按慢帧与服务端耗时排序。音画偏差为采样时钟差，含帧间隔。");
            for(int i=0;i<Math.min(8,worst.size());i++){
                var s=worst.get(i);
                if(ImGui.selectable(String.format(Locale.ROOT,"%.2f Beat    %.0f FPS    %.1f TPS    慢帧 %.1f ms##p%d",1+s.beat(),s.fps(),s.tps(),s.slowestFrame(),i)))jump(c,s.beat());
                ImGui.textDisabled(String.format(Locale.ROOT,"音符 %d   文本 %d   池内 %d   更新 %.1f ms   偏差 %s",s.notes(),s.texts(),s.pool(),s.updateMs(),
                        Double.isFinite(s.drift())?String.format(Locale.ROOT,"%+.1f ms",s.drift()):"—"));
            }
        }else ImGui.textWrapped("进行正式播放或实机测试后，这里会列出慢帧、TPS、音画偏差和实体池统计。");
        ImGui.separator();ImGui.text("静态估计 · 高密度拍点");
        for(var h:report.hot()){
            if(ImGui.selectable(Workstation.number(h.beat()+1)+" Beat     音符 "+h.notes()+"    特效起点 "+h.starts()+"    文本约 "+h.captions()+"    轨道变化 "+h.tracks()))
                jump(c,h.beat());
        }
    }
}
