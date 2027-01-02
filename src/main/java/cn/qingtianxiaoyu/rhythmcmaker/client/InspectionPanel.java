package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackProfile;
import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import static org.lwjgl.glfw.GLFW.*;
import net.minecraft.client.MinecraftClient;
import java.util.*;

final class InspectionPanel {
    private static final String[] CATEGORY={"全部分类","音符","轨道","特效","场景","游玩","性能","BPM"};
    private static final String[] LEVEL={"全部级别","错误","警告","建议"};
    private static final int[] COLORS={0xff8b83ff,0xff75c9ff,0xffcce7a6};
    private record Group(int severity,int category,String name){}
    private final Map<Group,List<ChartInspection.Issue>> groups=new LinkedHashMap<>();
    private final Set<Group> open=new HashSet<>();
    private final int[] counts=new int[4];
    private final ImString query=new ImString(160);
    private String selected,metrics;
    private float scroll;
    private long stamp=-1;
    private boolean first=true,restore,details,hot,slow=true;
    private boolean jumpToSelection;
    private int key;
    private final WaveStrip wave=new WaveStrip();
    private final ImInt type=new ImInt(),level=new ImInt();
    private boolean busy,loaded,confirm,ignored;
    private String status="";
    private ChartInspection.Report report;
    private List<PlaybackProfile.Sample> trace=List.of(),worst=List.of();
    private List<ChartInspection.Issue> filtered=List.of();
    private int tab;
    private double beat;
    private long revision=-1;
    private void run(ChartManifest c,boolean repair){
        var mc=MinecraftClient.getInstance();var server=mc.getServer();
        if(busy||mc.player==null||server==null)return;
        var id=c.id;var uuid=mc.player.getUuid();
        busy=loaded=true;confirm=false;status=repair?"正在保存快照并清理…":"正在检查完整谱面…";
        if(repair){
            int track=report.active(),count=report.duplicates();
            long expected=stamp;
            server.execute(()->{
                if(RhythmcMaker.inspectionRevision(server,id)!=expected){
                    mc.execute(()->{busy=false;status="谱面已修改，请重新检查后再清理。";});return;
                }
                RhythmcMaker.removeDuplicates(server,uuid,id,track,count,msg->mc.execute(()->{
                if(mc.getServer()!=server)return;
                busy=false;Workstation.toast("谱面检查",msg);
                if(msg.startsWith("已移除"))run(c,false);
                else status=msg;
                }));
            });
            return;
        }
        server.execute(()->{
            try{
                long checked=RhythmcMaker.inspectionRevision(server,id);
                RhythmcMaker.inspect(server,id).whenComplete((r,f)->mc.execute(()->{
                    if(mc.getServer()!=server)return;
                    if(f!=null){failed();return;}
                    report=r;busy=false;revision=-1;status="";
                    stamp=checked;samples(id);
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
    void captureWheel(){if(tab==1)wave.captureWheel();}
    private void samples(String id){
        trace=PlaybackProfile.report(id);
        double fps=Double.POSITIVE_INFINITY,tps=20,ms=0;
        var peaks=new ArrayList<PlaybackProfile.Sample>();
        boolean previous=false;
        for(var v:trace){
            fps=Math.min(fps,v.fps());tps=Math.min(tps,v.tps());ms=Math.max(ms,v.slowestFrame());
            boolean delayed=v.slowestFrame()>33.34||v.updateMs()>50||v.tps()<18;
            if(delayed){
                if(!previous)peaks.add(v);
                else if(weight(v)>weight(peaks.getLast()))peaks.set(peaks.size()-1,v);
            }
            previous=delayed;
        }
        worst=peaks.stream().sorted(Comparator.comparingDouble(InspectionPanel::weight).reversed()).limit(24).toList();
        metrics=String.format(Locale.ROOT,"最低 FPS  %.0f     最低 TPS  %.1f     最大帧耗时  %.1f ms",fps,tps,ms);
    }
    void draw(ChartManifest c,boolean entering){
        if(!loaded)run(c,false);
        else if(entering&&!busy){
            confirm=false;restore=true;samples(c.id);
            var mc=MinecraftClient.getInstance();var server=mc.getServer();String id=c.id;
            if(server!=null)server.execute(()->{
                long checked=RhythmcMaker.inspectionRevision(server,id);
                mc.execute(()->{if(mc.getServer()==server&&checked!=stamp&&!busy&&Workstation.inspection==this)run(c,false);});
            });
        }
        ImGui.beginDisabled(busy);
        for(int i=0;i<2;i++){
            boolean active=i==tab;
            if(active)ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button,0xff91602c);
            if(ImGui.button(i==0?"检查结果":"性能分析")){tab=i;confirm=false;}
            if(active)ImGui.popStyleColor();
            ImGui.sameLine();
        }
        if(ImGui.button("重新检查"))run(c,false);
        ImGui.separator();
        if(!status.isEmpty())ImGui.textWrapped(status);
        if(report!=null&&!busy){
            if(tab==0)problems(c);else performance(c);
        }
        ImGui.endDisabled();
    }
    boolean key(int k){
        if(tab!=0||busy||report==null)return false;
        if(k==GLFW_KEY_ESCAPE){
            if(confirm){confirm=false;return true;}
            if(selected!=null){selected=null;return true;}
        }
        if(k==GLFW_KEY_ENTER||k==GLFW_KEY_UP||k==GLFW_KEY_DOWN){key=k;return true;}
        return false;
    }
    private void rebuild(ChartManifest c){
        var hidden=Workstation.data(c).ignored;
        String q=query.get().strip().toLowerCase(Locale.ROOT);
        groups.clear();Arrays.fill(counts,0);
        var seen=new HashSet<String>();
        for(int j=0;j<3;j++)for(var issue:report.issues()){
            if(issue.severity()!=j||hidden.contains(issue.token())!=ignored||!seen.add(issue.token()))continue;
            if(type.get()!=0&&issue.category()!=type.get()-1)continue;
            if(!q.isEmpty()&&!issue.reason().toLowerCase(Locale.ROOT).contains(q))continue;
            counts[0]++;counts[j+1]++;
            if(level.get()!=0&&level.get()!=j+1)continue;
            String name=issue.reason().startsWith("事件密集 ·")?"事件密集":issue.reason();
            var g=new Group(j,issue.category(),name);
            groups.computeIfAbsent(g,k->new ArrayList<>()).add(issue);
            if(first&&j==0){open.add(g);first=false;}
        }
        groups.values().forEach(v->v.sort(Comparator.comparingDouble(ChartInspection.Issue::beat)));
        revision=Workstation.generation;
    }
    private boolean repairable(Group g){
        return !ignored&&report.duplicates()>0&&g.name.equals("属性完全相同的重复音符");
    }
    private static boolean locatable(ChartInspection.Issue row){
        return !row.reason().startsWith("基础 BPM")&&!row.reason().startsWith("找不到初始场景")
                &&!row.reason().startsWith("场景文件")&&!row.reason().startsWith("轨道缺失");
    }
    private void locate(ChartManifest c,ChartInspection.Issue row){
        if(!locatable(row))return;
        if(row.hit()!=null&&row.track()>=0&&row.category()!=1)PlayTestClient.locateIssue(c.id,row.hit());
        else jump(c,row.beat());
    }
    private void problems(ChartManifest c){
        if(report.total()==0){ImGui.spacing();ImGui.text("未发现已知问题");summary();return;}
        if(revision!=Workstation.generation)rebuild(c);
        boolean changed=false;
        for(int i=0;i<4;i++){
            if(i>0)ImGui.sameLine();
            boolean active=i==level.get();
            if(active)ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button,0xff91602c);
            if(ImGui.button((i==0?"全部":LEVEL[i])+" "+counts[i])){level.set(i);changed=true;}
            if(active)ImGui.popStyleColor();
        }
        ImGui.setNextItemWidth(116);changed|=ImGui.combo("##category",type,CATEGORY);
        ImGui.sameLine();if(ImGui.checkbox("已忽略",ignored)){ignored=!ignored;changed=true;}
        if(ImGui.getContentRegionAvailX()>370)ImGui.sameLine();
        ImGui.setNextItemWidth(-1);changed|=ImGui.inputTextWithHint("##issue-search","搜索问题",query);
        if(changed){confirm=false;selected=null;rebuild(c);scroll=0;restore=true;}
        if(report.total()>report.issues().size())ImGui.textDisabled("仅列出 10 000 条，优先显示错误。");
        if(groups.isEmpty()){
            ImGui.textDisabled("没有匹配的问题");
            if(ImGui.button("重置筛选")){type.set(0);level.set(0);ignored=false;query.set("");revision=-1;}
            return;
        }
        if(key!=0){
            filtered=groups.entrySet().stream().filter(e->open.contains(e.getKey())||e.getValue().size()==1&&!repairable(e.getKey()))
                    .flatMap(e->e.getValue().stream()).toList();
            int i=0;while(i<filtered.size()&&!filtered.get(i).token().equals(selected))i++;
            if(key==GLFW_KEY_ENTER){if(i<filtered.size())locate(c,filtered.get(i));}
            else if(!filtered.isEmpty()){jumpToSelection=true;selected=filtered.get(i==filtered.size()?0:Math.clamp(i+(key==GLFW_KEY_DOWN?1:-1),0,filtered.size()-1)).token();}
        }
        if(ImGui.beginChild("issues",0,Math.max(90,ImGui.getContentRegionAvailY()-ImGui.getFrameHeightWithSpacing()),false)){
            if(restore){ImGui.setScrollY(scroll);restore=false;}else scroll=ImGui.getScrollY();
            for(var entry:groups.entrySet()){
                var g=entry.getKey();var v=entry.getValue();
                String name=LEVEL[g.severity]+" · "+ChartInspection.GROUPS[g.category]+"    "+g.name;
                if(v.size()==1&&!repairable(g)){
                    if(jumpToSelection&&v.getFirst().token().equals(selected))scrollTo(0);
                    row(c,v.getFirst(),name+"    ");continue;
                }
                ImGui.pushID(g.hashCode());
                if(WaveStrip.header(name+"    ("+v.size()+")",open.contains(g))){
                    if(!open.add(g))open.remove(g);confirm=false;
                }
                if(open.contains(g)){
                    if(repairable(g))repair(c);
                    if(jumpToSelection)for(int i=0;i<v.size();i++)if(v.get(i).token().equals(selected)){scrollTo(i);break;}
                    imgui.ImGuiListClipper.forEach(v.size(),new imgui.callback.ImListClipperCallback(){
                        @Override public void accept(int i){row(c,v.get(i),"");}
                    });
                }
                ImGui.popID();
            }
        }
        ImGui.endChild();key=0;summary();
    }
    private void scrollTo(int i){
        float y=ImGui.getCursorPosY()+i*ImGui.getTextLineHeightWithSpacing();
        if(y<scroll||y+ImGui.getFrameHeight()>scroll+ImGui.getWindowHeight())
            ImGui.setScrollY(Math.max(0,y-ImGui.getWindowHeight()*.4f));
        jumpToSelection=false;
    }
    private void summary(){ImGui.textDisabled("已检查  "+report.notes()+" 个音符    "+report.effects()+" 个特效");}
    private void repair(ChartManifest c){
        if(!confirm){
            if(ImGui.button("清理当前轨道的重复音符 ("+report.duplicates()+")"))confirm=true;
        }else{
            ImGui.textWrapped("将保存快照，移除轨道 "+report.active()+" 上 "+report.duplicates()+" 个完全重复的音符。每组保留一个，跳过 HOLD。");
            if(ImGui.button("确认清理"))run(c,true);
            ImGui.sameLine();if(ImGui.button("取消"))confirm=false;
        }
    }
    private void row(ChartManifest c,ChartInspection.Issue issue,String prefix){
        var hit=issue.hit();
        String pos=!locatable(issue)?"":Workstation.number(issue.beat()+1)+" Beat"+(issue.track()<0?"":"    轨道 "+issue.track())+
                (hit==null?"":"    X "+Workstation.number(hit.x())+"   Y "+Workstation.number(hit.y()));
        ImGui.pushID(issue.token());
        ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text,COLORS[issue.severity()]);
        if(ImGui.selectable(prefix+pos,issue.token().equals(selected)))selected=issue.token();
        ImGui.popStyleColor();
        if(ImGui.isItemHovered()){
            if(ImGui.isMouseDoubleClicked(0))locate(c,issue);
            ImGui.setTooltip((issue.reason()+" · "+pos).replace("%","%%"));
        }
        if(ImGui.beginPopupContextItem("issue-options")){
            if(locatable(issue)&&ImGui.menuItem("定位至此处"))locate(c,issue);
            if(ImGui.menuItem("复制问题信息"))ImGui.setClipboardText(issue.reason()+"  "+pos);
            if(ImGui.menuItem(ignored?"恢复提示":"忽略此问题")){
                var data=Workstation.data(c);
                if(ignored)data.ignored.remove(issue.token());else data.ignored.add(issue.token());
                Workstation.save(c);
            }
            ImGui.endPopup();
        }
        ImGui.popID();
    }
    private void performance(ChartManifest c){
        ImGui.text("谱面密度");ImGui.sameLine();wave.modes();
        wave.overview(c,beat,Math.min(82,WaveStrip.menuHeight()),false);
        if(wave.changed)beat=wave.pick;
        if(wave.doubleClicked)jump(c,wave.pick);
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),w=Math.max(1,ImGui.getContentRegionAvailX());
        var draw=ImGui.getWindowDrawList();var a=report.heat();
        int max=Math.max(1,Arrays.stream(a).max().orElse(1));
        double start=wave.viewStart(),span=wave.viewEnd()-start;
        for(int i=0;i<a.length;i++){
            float l=(float)((i*report.end()/a.length-start)/span),r=(float)(((i+1)*report.end()/a.length-start)/span);
            if(r<=0||l>=1)continue;
            float intensity=(float)Math.sqrt(a[i]/(double)max);
            draw.addRectFilled(x+Math.max(0,l)*w,y,x+Math.min(1,r)*w,y+12,intensity>.8?0xff7871e9:intensity>.5?0xff9fc792:intensity>.18?0xffd2af69:0xff443b30);
        }
        ImGui.invisibleButton("##heat",w,12);
        if(ImGui.isItemHovered()){
            double at=start+Math.clamp((ImGui.getMousePosX()-x)/w,0,1)*span;
            ImGui.setTooltip("相对事件密度 · "+WaveStrip.label(c,at)+" · 双击定位");
            if(ImGui.isMouseDoubleClicked(0))jump(c,at);
        }
        ImGui.spacing();
        if(trace.isEmpty())ImGui.textWrapped("完成一次正式播放或实机测试后，可查看实际运行性能。");
        else{
            ImGui.text("上次播放实测");ImGui.textWrapped(metrics);
            if(!worst.isEmpty()){
                if(WaveStrip.header("慢帧与更新延迟",slow))slow=!slow;
                if(slow)for(var v:worst)sample(c,v,false);
            }
        }
        if(WaveStrip.header("高密度拍点",hot))hot=!hot;
        if(hot)for(var h:report.hot()){
            if(ImGui.selectable(Workstation.number(h.beat()+1)+" Beat    音符 "+h.notes()+"    特效 "+h.starts()+"    文本约 "+h.captions()+"    轨道变化 "+h.tracks()))
                jump(c,h.beat());
        }
        if(trace.isEmpty())return;
        if(WaveStrip.header("详细性能数据",details))details=!details;
        if(details){
            var last=trace.getLast().diagnostics();
            long total=last.poolHits()+last.poolMisses();
            ImGui.textWrapped("实体池命中 "+(total==0?"暂无":String.format(Locale.ROOT,"%.1f%%",100d*last.poolHits()/total))
                    +"    创建 "+last.generatedEntities()+"    回收 "+last.recycledEntities()+"    跳转重建 "+last.seekRebuilds()+" 次");
            imgui.ImGuiListClipper.forEach(trace.size(),new imgui.callback.ImListClipperCallback(){
                @Override public void accept(int i){ImGui.pushID(i);sample(c,trace.get(i),true);ImGui.popID();}
            });
        }
    }
    private void sample(ChartManifest c,PlaybackProfile.Sample v,boolean details){
        String text=String.format(Locale.ROOT,"%.2f Beat    %.0f FPS    %.1f TPS    %.1f ms",1+v.beat(),v.fps(),v.tps(),v.slowestFrame());
        if(ImGui.selectable(text))jump(c,v.beat());
        if(details)ImGui.textDisabled(String.format(Locale.ROOT,"音符 %d   文本 %d   池内 %d   更新 %.1f ms   偏差 %s",v.notes(),v.texts(),v.pool(),v.updateMs(),
                        Double.isFinite(v.drift())?String.format(Locale.ROOT,"%+.1f ms",v.drift()):"—"));
    }
}
