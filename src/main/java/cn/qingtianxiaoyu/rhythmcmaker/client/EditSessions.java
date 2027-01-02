package cn.qingtianxiaoyu.rhythmcmaker.client;

import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import imgui.ImGui;
import net.minecraft.client.MinecraftClient;

/** The client keeps only acknowledged editor stacks. Restoring an entry opens a draft;
 * it cannot change other editors or write a project without going through Save. */
public final class EditSessions {
    private EditSessions(){}
    private static final Map<String,Stack> history=new LinkedHashMap<>();
    private static String request;
    private static int delta;
    private record Stack(Object source,List<?> undo,List<?> redo){}
    static void clear(){history.clear();request=null;delta=0;}
    public static <T> void saved(String editor,Object source,Deque<T> undo,Deque<T> redo){
        if(undo.isEmpty()&&redo.isEmpty())history.remove(editor);
        else history.put(editor,new Stack(source,List.copyOf(undo),List.copyOf(redo)));
    }
    @SuppressWarnings("unchecked")
    public static <T> int restore(String editor,Object source,Deque<T> undo,Deque<T> redo){
        var state=history.get(editor);
        int steps=Objects.equals(request,editor)?delta:0;
        if(Objects.equals(request,editor)){request=null;delta=0;}
        if(state==null)return 0;
        if(!Objects.equals(state.source,source)){history.remove(editor);return 0;}
        undo.clear();undo.addAll((List<T>)state.undo);
        redo.clear();redo.addAll((List<T>)state.redo);
        return steps;
    }
    static boolean tempoRequested(){return "BPM".equals(request);}
    static void open(String editor,int steps){
        request=editor;delta=steps;
        MinecraftClient.getInstance().setScreen(editor.startsWith("特效")?new EffectTrackScreen(editor.endsWith("2.0")):new TrackEditorScreen());
    }
    static class Panel {
        private RhythmcMaker.HistoryView view;
        private boolean loading,busy;
        private String tab="音符编辑";
        private int move;
        private void load(){
            var mc=MinecraftClient.getInstance();var server=mc.getServer();if(server==null||mc.player==null)return;
            loading=true;var id=mc.player.getUuid();server.execute(()->{
                var list=RhythmcMaker.history(server,id);
                mc.execute(()->{loading=false;if(mc.getServer()==server){view=list;if(list.scope().contains("/scene/"))tab="场景编辑";}});
            });
        }
        void render(){
            if(view==null&&!loading)load();
            if(view==null){ImGui.textDisabled("正在读取操作历史…");return;}
            boolean scene=view.scope().contains("/scene/");
            if(!scene){
                String[] tabs={"音符编辑","轨道编辑","特效 2.0","特效 1.0","BPM"};
                var n=new imgui.type.ImInt(Math.max(0,Arrays.asList(tabs).indexOf(tab)));
                ImGui.setNextItemWidth(122);
                if(ImGui.combo("##env",n,tabs)){tab=tabs[n.get()];move=0;}
                ImGui.sameLine();
            }
            if(ImGui.button("刷新##log")){move=0;load();}
            String key=tab.equals("轨道编辑")?"轨道 "+(TrackEditorClient.state==null?0:TrackEditorClient.state.active()):tab;
            boolean region=tab.equals("音符编辑")||scene;
            Stack stack=history.get(key);
            int back=region?(int)view.entries().stream().filter(e->!e.undone()).count():stack==null?0:stack.undo.size();
            int future=region?view.entries().size()-back:stack==null?0:stack.redo.size();
            ImGui.textWrapped(region?"当前环境 · "+tab+"。关闭菜单后按 Ctrl + Z 撤销，Ctrl + Y 或 Ctrl + Shift + Z 重做。音符与方块分别记录。":"打开编辑器后按 Ctrl + Z 撤销，Ctrl + Y 或 Ctrl + Shift + Z 重做。保存后才应用，轨道历史按当前轨道显示。");
            ImGui.beginDisabled(busy||loading);
            ImGui.beginDisabled(back==0);
            if(ImGui.button("撤销##log"))move=-1;
            ImGui.endDisabled();ImGui.sameLine();ImGui.beginDisabled(future==0);
            if(ImGui.button("重做##log"))move=1;
            ImGui.endDisabled();ImGui.sameLine();ImGui.textDisabled(back+" 步  ·  可重做 "+future+" 步");
            if(move!=0){
                if(ImGui.button((region?"确认":"打开草稿，")+(move<0?"撤销 ":"重做 ")+Math.abs(move)+" 步")){
                    if(region){busy=true;QuickTools.travel(move<0,Math.abs(move),view,()->{busy=false;load();});}
                    else open(key,move);
                    move=0;
                }
                ImGui.sameLine();if(ImGui.button("取消##jump"))move=0;
            }
            ImGui.separator();
            if(back+future==0)ImGui.textDisabled("当前环境尚无可恢复的操作");
            for(int i=back+future;i>=0&&back+future>0;i--){
                String label=i==0?"开始编辑":key+"  ·  第 "+i+" 步";
                if(region&&i>0){
                    var row=view.entries().get(i-1);
                    label=java.time.Instant.ofEpochMilli(row.date()).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0)
                            +"    "+row.label()+"  ·  "+row.count()+" 项";
                }
                if(ImGui.selectable((i==back?"当前   ":i>back?"已撤销   ":"")+label+"##history"+i,i==back+move))move=i-back;
            }
            ImGui.endDisabled();
        }
    }
}
