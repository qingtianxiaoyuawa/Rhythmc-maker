package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;

/** Press and release are consumed as one gesture. Menus and chat own their own input. */
public final class QuickTools extends Screen {
    public static final String[] LABELS={"谱面菜单","播放设置","实机测试","书签管理","设置","操作历史","谱面检查","谱面定位","轨道编辑","特效编辑"};
    public static boolean saveKey(KeyInput input){
        int modifiers=input.modifiers()&(GLFW_MOD_SHIFT|GLFW_MOD_CONTROL|GLFW_MOD_ALT|GLFW_MOD_SUPER);
        return input.key()==GLFW_KEY_S&&modifiers==GLFW_MOD_ALT;
    }
    private static int recent;
    private static long since;
    private static boolean down;
    private final int[] tools;
    private final int trigger;
    private int chosen=-1;
    private QuickTools(){
        super(Text.literal("快捷工具"));
        var cfg=ClientChartAccess.config();trigger=cfg.wheelKey;tools=order(cfg.wheelOrder);
    }
    public static int[] order(String text){
        try{
            var result=Arrays.stream(text.split(",")).mapToInt(Integer::parseInt).toArray();
            if(result.length==8&&Arrays.stream(result).allMatch(i->i>=0&&i<LABELS.length)&&Arrays.stream(result).distinct().count()==8)return result;
        }catch(RuntimeException ignored){}
        return new int[]{0,1,2,3,4,5,6,7};
    }
    private static void open(int choice){
        var mc=MinecraftClient.getInstance();
        if(!RhythmcMakerClient.chartEditing(mc)||mc.player==null||ClientSceneAccess.operationBusy())return;
        recent=choice;
        switch(choice){
            case 0->mc.setScreen(PlayTestClient.chartMenu(RhythmcMakerClient.confirmedEditorChartId()));
            case 1->mc.setScreen(new PlaybackMenuScreen());
            case 2->mc.setScreen(new ChartMenuScreen(3,false));
            case 3->mc.setScreen(new ChartMenuScreen(0,true));
            case 4->mc.setScreen(new SettingsScreen());
            case 5->mc.setScreen(new ChartMenuScreen(6,false));
            case 6->mc.setScreen(new ChartMenuScreen(5,false));
            case 7->mc.setScreen(new ChartMenuScreen());
            case 8->{if(RhythmcMakerClient.canEditTracks(mc))mc.setScreen(new TrackEditorScreen());}
            case 9->mc.setScreen(new EffectVersionScreen());
        }
    }
    static void tick(MinecraftClient mc){
        if(down&&!(mc.currentScreen instanceof QuickTools)&&
                (!mc.isWindowFocused()||mc.currentScreen!=null||!RhythmcMakerClient.chartEditing(mc))){
            down=false;since=0;
        }
        if(since==0)return;
        if(down&&System.nanoTime()-since>=185_000_000L){since=0;mc.setScreen(new QuickTools());}
    }
    static void travel(boolean undo,int n,RhythmcMaker.HistoryView expected,Runnable refreshed){
        var mc=MinecraftClient.getInstance();var server=mc.getServer();
        if(server==null||mc.player==null)return;
        var id=mc.player.getUuid();
        server.execute(()->RhythmcMaker.moveHistory(server,id,undo,n,expected,msg->mc.execute(()->{
            if(mc.getServer()!=server)return;
            Workstation.toast(msg,n>1?"共 "+n+" 步":undo?"Ctrl + Y 重做":"Ctrl + Z 撤销");
            refreshed.run();
        })));
    }
    public static boolean key(int action,KeyInput input){
        var mc=MinecraftClient.getInstance();
        if(mc.player==null||mc.getServer()==null||!RhythmcMakerClient.isEditorDimension(mc)||PlayTestClient.active())return false;
        int k=input.key(),m=input.modifiers()&(GLFW_MOD_SHIFT|GLFW_MOD_CONTROL|GLFW_MOD_ALT|GLFW_MOD_SUPER);
        if(k==ClientChartAccess.config().wheelKey&&(m==0||down&&action==GLFW_RELEASE)&&(mc.currentScreen instanceof QuickTools||
                mc.currentScreen==null&&RhythmcMakerClient.chartEditing(mc))){
            if(action==GLFW_PRESS&&!down){since=System.nanoTime();down=true;}
            if(action==GLFW_RELEASE){
                down=false;
                if(mc.currentScreen==null&&since!=0&&mc.isWindowFocused())open(recent);
                since=0;
            }
            return true;
        }
        if(action==GLFW_RELEASE)return false;
        boolean history=m==GLFW_MOD_CONTROL&&(k==GLFW_KEY_Z||k==GLFW_KEY_Y)||m==(GLFW_MOD_CONTROL|GLFW_MOD_SHIFT)&&k==GLFW_KEY_Z;
        if(mc.currentScreen!=null){
            if(action==GLFW_REPEAT&&saveKey(input)&&RhythmcMakerClient.isTimelineEditor(mc.currentScreen))return true;
            if(action==GLFW_REPEAT&&RhythmcMakerClient.isTimelineEditor(mc.currentScreen)&&ImGuiRuntime.isInitialized()
                    &&!ImGui.getIO().getWantTextInput()&&(k==GLFW_KEY_M||k==GLFW_KEY_O||k==GLFW_KEY_I))return true;
            if(!(mc.currentScreen instanceof RegionScreen region)||!history||region.editingText()||region.inSettings())return false;
        }
        if(history&&!RhythmcMakerClient.playing()){
            if(action==GLFW_PRESS&&!RegionClient.writing())travel(k==GLFW_KEY_Z&&m==GLFW_MOD_CONTROL,1,null,()->{});
            return true;
        }
        if(mc.currentScreen!=null)return false;
        var c=ClientChartAccess.activeChart();
        if(c==null)return false;
        if(RhythmcMakerClient.chartEditing(mc)&&saveKey(input)){
            if(action==GLFW_PRESS){
                var server=mc.getServer();var id=mc.player.getUuid();
                server.execute(()->RhythmcMaker.flushEditor(server,id,c.id).whenComplete((v,f)->mc.execute(()->{
                    if(server==mc.getServer())Workstation.toast(f==null?"谱面已保存":"保存失败",f==null?c.title:"请检查当前谱面和磁盘空间");
                })));
            }
            return true;
        }
        if((RhythmcMakerClient.playing()&&(k==GLFW_KEY_I||k==GLFW_KEY_O))
                ||RhythmcMakerClient.chartEditing(mc)&&(m==0&&k==GLFW_KEY_M||m==GLFW_MOD_ALT&&(k==GLFW_KEY_LEFT||k==GLFW_KEY_RIGHT))){
            return action==GLFW_REPEAT||Workstation.key(input,c,RhythmcMakerClient.navigatorBeat(),b->SongNavigator.teleport(c,b));
        }
        return false;
    }
    @Override public void render(DrawContext context,int mx,int my,float delta){
        if(client==null||!client.isWindowFocused()||!RhythmcMakerClient.chartEditing(client)){close();return;}
        boolean release=!down||glfwGetKey(client.getWindow().getHandle(),trigger)!=GLFW_PRESS;
        if(release){int target=chosen;close();if(target>=0)open(target);return;}
        if(!ImGuiRuntime.beginFrame(client))return;
        try{
            var io=ImGui.getIO();var draw=ImGui.getForegroundDrawList();
            float x=io.getDisplaySizeX()*.5f,y=io.getDisplaySizeY()*.5f;
            float radius=Math.min(228,Math.min(x,y)*.82f),inner=radius*.36f;
            double dx=io.getMousePosX()-x,dy=io.getMousePosY()-y;
            int hit=Math.hypot(dx,dy)<inner?-1:TrackWheelScreen.sector(dx,dy,8);
            chosen=hit<0?-1:tools[hit];
            draw.addRectFilled(0,0,x*2,y*2,0x690d0906);
            draw.addCircleFilled(x,y,radius+4,0xfb1b1612,96);
            for(int i=0;i<8;i++){
                double angle=i*Math.PI/4-Math.PI/2;
                int color=i==hit?0xff9e6539:tools[i]==recent?0xff543d29:0xff342820;
                for(int j=0;j<14;j++){
                    double a=angle+(j/14.-.5)*.775,b=angle+((j+1)/14.-.5)*.775;
                    float ax=(float)Math.cos(a),ay=(float)Math.sin(a),bx=(float)Math.cos(b),by=(float)Math.sin(b);
                    draw.addQuadFilled(x+inner*ax,y+inner*ay,x+radius*ax,y+radius*ay,x+radius*bx,y+radius*by,x+inner*bx,y+inner*by,color);
                }
                text(draw,x+radius*.696f*(float)Math.cos(angle),y+radius*.696f*(float)Math.sin(angle),LABELS[tools[i]],0xfff8f5ef);
            }
            text(draw,x,y,hit<0?"松开取消":"松开打开",0xffeacc94);
        }finally{ImGuiRuntime.endFrame();}
    }
    private static void text(ImDrawList d,float x,float y,String text,int col){
        var size=new ImVec2();ImGui.calcTextSize(size,text);d.addText(x-size.x/2,y-size.y/2,col,text);
    }
    @Override public void removed(){down=false;since=0;super.removed();}
    @Override public void close(){down=false;since=0;super.close();}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext context,int x,int y,float delta){}
}
