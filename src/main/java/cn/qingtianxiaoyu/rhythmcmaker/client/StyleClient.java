package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.WebSidebarHud;
import imgui.ImGui;
import imgui.type.ImInt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.World;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import static org.lwjgl.glfw.GLFW.*;

public final class StyleClient {
    private StyleClient() {}
    interface Action { void run(ServerPlayerEntity p) throws Exception; }
    static void dispatch(Action action,Runnable ok,java.util.function.Consumer<String> error) {
        var mc=MinecraftClient.getInstance();
        var server=mc.getServer();
        if(server==null || mc.player==null){error.accept("请在本机制谱器中操作");return;}
        var id=mc.player.getUuid();
        server.execute(()->{
            try {
                var p=server.getPlayerManager().getPlayer(id);
                if(p==null)throw new IllegalStateException("玩家已离开");
                action.run(p);
                mc.execute(()->{if(mc.getServer()==server)ok.run();});
            } catch(Exception e) {
                mc.execute(()->{if(mc.getServer()==server)error.accept(e.getMessage()==null?"操作失败":e.getMessage());});
            }
        });
    }
    private static void apply(Action a) {
        dispatch(a,()->{},msg->{
            var p=MinecraftClient.getInstance().player;
            if(p!=null)p.sendMessage(Text.literal(msg),true);
        });
    }
    static boolean inHub(MinecraftClient mc) {
        return mc.getServer()!=null && mc.player!=null && mc.world!=null && mc.world.getRegistryKey()==World.OVERWORLD;
    }
    static Workshop.View editing(MinecraftClient mc) {
        var v=Workshop.view();
        return inHub(mc) && v!=null && v.owner().equals(mc.player.getUuid())?v:null;
    }
    private static boolean recoveryShown, outside;
    private static boolean outsideWorkshop(MinecraftClient mc,Workshop.View v) {
        if(v==null || mc.player.age%10!=0)return outside && v!=null;
        var at=mc.player.getBlockPos();
        for(var pos:v.cells().keySet())if(pos.getSquaredDistance(at)<=225)return false;
        return true;
    }
    static void tick(MinecraftClient mc){
        boolean far=outsideWorkshop(mc,editing(mc));
        if(far && !outside && mc.currentScreen==null){
            mc.setScreen(new StyleScreen(StyleScreen.Page.EDIT));
            outside=true;
        } else if(!far)outside=false;
        if(mc.player==null || !Workshop.hasRecovery(mc.player.getUuid())) recoveryShown=false;
        else if(inHub(mc) && mc.currentScreen==null && !recoveryShown){
            recoveryShown=true;
            mc.setScreen(new StyleScreen(StyleScreen.Page.RECOVERY));
        }
    }
    public static boolean inWorkshop() {
        return editing(MinecraftClient.getInstance())!=null;
    }
    public static boolean pick() {
        var mc=MinecraftClient.getInstance();
        var v=editing(mc);
        if(v==null)return false;
        if(mc.crosshairTarget instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && v.cells().containsKey(hit.getBlockPos())){
            var inv=mc.player.getInventory();
            int chosen=inv.getSelectedSlot();
            if(chosen==8){
                chosen=0;
                for(int i=0;i<8;i++)if(inv.getStack(i).isEmpty()){chosen=i;break;}
            }
            int slot=chosen;
            inv.setSelectedSlot(slot);
            apply(p->Workshop.pick(p,hit.getBlockPos(),slot));
        }
        return true;
    }
    // An erased sample has no collision shape. Intersect its editable cell, never a block behind a wall.
    private static BlockPos target(MinecraftClient mc,Workshop.View v,boolean includeAir){
        var hit=mc.crosshairTarget;
        BlockPos pos=hit instanceof BlockHitResult b&&b.getType()==HitResult.Type.BLOCK?b.getBlockPos():null;
        BlockPos best=pos!=null&&v.cells().containsKey(pos)?pos:null;
        if(!includeAir)return best;
        var eye=mc.player.getEyePos();
        double reach=mc.player.getBlockInteractionRange();
        double limit=hit==null||hit.getType()==HitResult.Type.MISS?reach*reach:eye.squaredDistanceTo(hit.getPos());
        var end=eye.add(mc.player.getRotationVec(1).multiply(reach));
        for(var entry:v.cells().entrySet()){
            var cell=entry.getValue();
            if(!v.draft().get(cell.key()).blocks().get(cell.index()).isAir())continue;
            var at=entry.getKey();
            if(eye.squaredDistanceTo(at.toCenterPos())>42)continue;
            var point=new Box(at).raycast(eye,end);
            if(point.isPresent()&&eye.squaredDistanceTo(point.get())<limit){
                best=at;limit=eye.squaredDistanceTo(point.get());
            }
        }
        return best;
    }
    public static boolean click(boolean right,boolean fresh) {
        var mc=MinecraftClient.getInstance();
        if(!inHub(mc) || mc.currentScreen!=null)return false;
        var p=mc.player;
        var v=editing(mc);
        if(v==null) {
            if(!right || !Workshop.entranceVisible() || !Workshop.aiming(p))return false;
            if(fresh)mc.setScreen(new StyleScreen(Workshop.hasRecovery(p.getUuid())?StyleScreen.Page.RECOVERY:StyleScreen.Page.LIBRARY));
            return true;
        }
        if(right && p.getMainHandStack().isOf(RhythmcMaker.WORKSHOP_ITEM)){
            if(fresh)mc.setScreen(new StyleScreen(StyleScreen.Page.EDIT));
        } else if(fresh) {
            boolean clear=!right&&p.isSneaking();
            var pos=target(mc,v,!clear);
            if(pos!=null)apply(sp->Workshop.paint(sp,pos,!right,clear));
        }
        return true;
    }
    public static boolean key(int action,KeyInput key) {
        var mc=MinecraftClient.getInstance();
        if(editing(mc)==null || mc.currentScreen!=null)return false;
        if(mc.player.getMainHandStack().isOf(RhythmcMaker.WORKSHOP_ITEM)
                && (mc.options.dropKey.matchesKey(key) || mc.options.swapHandsKey.matchesKey(key)))return true;
        if((key.modifiers()&GLFW_MOD_CONTROL)==0 || key.key()!=GLFW_KEY_Y && key.key()!=GLFW_KEY_Z)return false;
        if(action==GLFW_PRESS)apply(p->Workshop.history(p,key.key()==GLFW_KEY_Y));
        return true;
    }
    static WebSidebarHud.Content hud(MinecraftClient mc) {
        var v=editing(mc);
        if(v==null)return null;
        var target=target(mc,v,!mc.player.isSneaking());
        var cell=target==null?null:v.cells().get(target);
        var hand=mc.player.getMainHandStack();
        boolean menu=hand.isOf(RhythmcMaker.WORKSHOP_ITEM);
        boolean usable=hand.getItem() instanceof net.minecraft.item.BlockItem block
                && TrackStyle.allowed(block.getBlock().getDefaultState());
        String focus="对准轨道或平台样板";
        if(cell!=null){
            var sample=v.draft().get(cell.key());
            focus=cell.key().part().label+"  ·  "+sample.blocks().get(cell.index()).getBlock().getName().getString();
        }
        String material=menu?"白色羊毛  ·  工坊菜单":usable?hand.getName().getString():
                hand.isEmpty()?"从创造物品栏选取装饰方块":"此物品不能作为装饰方块";
        String action=menu?"右键打开菜单，切换尺寸或保存":usable?"右键填充  ·  左键还原  ·  潜行左键清空":"中键取材  ·  左键还原  ·  潜行左键清空";
        String menuKey=menu?"":"第 9 格 · 菜单";
        return new WebSidebarHud.Content("外观工坊","","",0,new String[]{
                v.draft().name(),v.size().toString(),v.dirty()?"未保存":"已保存",focus,material,action,
                menuKey,v.undo()?"Ctrl+Z 撤销":"",v.redo()?"Ctrl+Y 重做":""},
                true,"",null);
    }

    public static void soundControls(double volume) {
        ImGui.text("音符打击音");
        var selected=new ImInt(Personalization.sound());
        ImGui.setNextItemWidth(Math.max(50,Math.min(230,ImGui.getContentRegionAvailX()-66)));
        if(ImGui.combo("##hit-preset",selected,Personalization.SOUNDS)){
            int sound=selected.get();
            apply(p->Personalization.audio(sound,Personalization.pitchStep()));
        }
        ImGui.sameLine();
        if(ImGui.button("试听")) {
            var p=MinecraftClient.getInstance().player;
            if(p!=null)for(var s:Personalization.layers())p.playSound(s,(float)volume,Personalization.pitch());
        }
        ImGui.text("打击音音高");
        float[] pitch={Personalization.pitch()};
        ImGui.setNextItemWidth(Math.max(40,Math.min(295,ImGui.getContentRegionAvailX())));
        if(ImGui.sliderFloat("##hit-pitch",pitch,.5f,2f,"%.2f")) {
            int step=Math.round(pitch[0]*20);
            if(step!=Personalization.pitchStep())apply(p->Personalization.audio(Personalization.sound(),step));
        }
    }
    public static void styleControls() {
        var mc=MinecraftClient.getInstance();
        boolean disabled=!inHub(mc) || editing(mc)!=null;
        ImGui.text("制谱器轨道");
        ImGui.setNextItemWidth(Math.max(40,Math.min(295,ImGui.getContentRegionAvailX())));
        ImGui.beginDisabled(disabled);
        if(ImGui.beginCombo("##style-choice",Personalization.current().name())) {
            for(var s:Personalization.library()) if(ImGui.selectable(s.name()+"##"+s.id(),s==Personalization.current()))
                apply(p->Personalization.use(p,s.id()));
            ImGui.endCombo();
        }
        ImGui.endDisabled();
        if(disabled && ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled))
            ImGui.setTooltip("请返回制谱器大厅后切换轨道外观");
        ImGui.spacing();
    }
}
