package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import imgui.ImGui;
import imgui.type.ImString;
import net.minecraft.client.MinecraftClient;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker.VersionAction.*;

/** Restoring over the active project always needs a second, explicit action. */
final class ProjectPanel {
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private final EditSessions.Panel history=new EditSessions.Panel();
    private final ImString name=new ImString(120);
    private RevisionStore.Listing listing;
    private String key="",hint="";
    private int notes,effects,tracks,marks;
    private boolean versions,working,confirm,loaded;
    private void load(String id,RhythmcMaker.VersionAction action,String value){
        var mc=MinecraftClient.getInstance();var server=mc.getServer();
        if(mc.player==null||server==null||working)return;
        var uuid=mc.player.getUuid();loaded=working=true;confirm=false;
        hint="正在处理…";
        server.execute(()->{
            try{
                var snapshot=RhythmcMaker.activeChartSnapshot(server,id);
                int nn=snapshot==null?0:(int)snapshot.notes.stream().filter(n->n!=null&&!n.visualOnly).count();
                RhythmcMaker.versions(server,uuid,id,action,value).whenComplete((data,f)->mc.execute(()->{
                    if(mc.getServer()!=server)return;
                    if(f!=null){failed(f);return;}
                    working=false;listing=data;
                    if(snapshot!=null){notes=nn;effects=snapshot.effects.size();tracks=snapshot.tracks.size();marks=Authoring.copy(snapshot.authoring).marks.size();}
                    if(action==CREATE){key="";name.set("");}
                    hint=switch(action){
                        case COPY->"已创建独立副本，可在大厅打开。";
                        case CREATE->"已保存工程快照";
                        case RESTORE->"已恢复，请从大厅重新打开。";
                        default->"";
                    };
                }));
            }catch(Exception ex){mc.execute(()->failed(ex));}
        });
    }
    private void failed(Throwable f){
        working=false;
        while(f.getCause()!=null)f=f.getCause();
        hint=f instanceof java.io.IOException&&!(f instanceof java.nio.file.FileSystemException)?f.getMessage():"操作失败，请检查工程和可用磁盘空间。";
    }
    private static String diff(int n,int current){return n+(n==current?"":n>current?" (+"+(n-current)+")":" ("+(n-current)+")");}
    void draw(ChartManifest c,boolean pending){
        if(c==null)return;
        if(ImGui.button("操作历史")){versions=false;confirm=false;}
        ImGui.sameLine();if(ImGui.button("工程快照")){versions=true;loaded=false;}
        ImGui.separator();
        if(!versions){history.render();return;}
        if(!loaded&&!working)load(c.id,LIST,"");
        if(!hint.isEmpty())ImGui.textWrapped(hint);
        ImGui.beginDisabled(working||pending);
        ImGui.setNextItemWidth(Math.max(100,ImGui.getContentRegionAvailX()-175));
        ImGui.inputTextWithHint("##version","快照名称（可选）",name);
        ImGui.sameLine();if(ImGui.button("创建快照"))load(c.id,CREATE,name.get());
        ImGui.sameLine();if(ImGui.button("刷新"))load(c.id,LIST,"");
        if(listing!=null){
            if(listing.interrupted())ImGui.textWrapped("上次编辑未正常结束，建议先恢复为副本检查。");
            ImGui.textDisabled(String.format(Locale.ROOT,"%d 个快照  ·  去重后 %.1f MiB  ·  固定的快照不会自动清理",listing.items().size(),listing.bytes()/1048576.));
            if(listing.items().isEmpty())ImGui.textWrapped("修改后定时创建，退出编辑及高风险操作前也会保留快照。");
            else{
                var selected=listing.items().stream().filter(e->e.key().equals(key)).findFirst().orElse(listing.items().getFirst());
                float h=Math.clamp(ImGui.getContentRegionAvailY()-121,84,350);
                if(ImGui.beginChild("##versionList",0,h,true)){
                    for(var e:listing.items()){
                        if(ImGui.selectable((e.pinned()?"已固定   ":"")+TIME.format(Instant.ofEpochMilli(e.at()))+"   "+e.name().replace("##","＃＃")+"##"+e.key(),e==selected)){
                            key=e.key();confirm=false;
                        }
                    }
                }
                ImGui.endChild();
                ImGui.textWrapped("与当前工程比较    音符 "+diff(selected.notes(),notes)+"    特效 "+diff(selected.effects(),effects)
                        +"    轨道 "+diff(selected.tracks(),tracks)+"    书签 "+diff(selected.marks(),marks)+"    BPM "+Workstation.number(selected.bpm()));
                if(ImGui.button(selected.pinned()?"取消固定":"固定"))load(c.id,selected.pinned()?UNPIN:PIN,selected.key());
                ImGui.sameLine();if(ImGui.button("恢复为副本"))load(c.id,COPY,selected.key());
                if(ImGui.getContentRegionAvailX()>300)ImGui.sameLine();
                if(ImGui.button("恢复当前工程…"))confirm=true;
                if(confirm){
                    ImGui.textWrapped("将返回大厅并替换当前谱面。自动保留恢复前快照。歌曲或场景文件有变化时，请恢复为副本。");
                    if(ImGui.button("确认返回大厅并恢复"))load(c.id,RESTORE,selected.key());
                    ImGui.sameLine();if(ImGui.button("取消##restore"))confirm=false;
                }
            }
        }
        ImGui.endDisabled();
    }
}
