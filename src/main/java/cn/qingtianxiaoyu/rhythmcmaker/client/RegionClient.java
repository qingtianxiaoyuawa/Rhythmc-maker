package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.world.*;
import net.minecraft.client.MinecraftClient;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.WebSidebarHud;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.debug.gizmo.GizmoDrawing;
import static org.lwjgl.glfw.GLFW.*;

public final class RegionClient {
    private RegionClient(){}
    private static Settings track=new Settings(), building=new Settings();
    static Settings s=track;
    static Bounds bounds;
    static Feedback result=new Feedback();
    private static int selectedNotes;
    static String status="";
    static int distance=5,convertType;
    static double convertHeight;
    static boolean scene,live=true;
    static RegionPlacement placement;
    private static double wheel;
    static boolean writing(){return pending!=0 && !reading && confirming;}
    static boolean placing(){return placement!=null;}
    private static KeyBinding generate;
    private static Object world;
    private static boolean active;
    private static long serial, pending, sent, lastInfo, due;
    private static Op preview;
    private static final Parts incoming=new Parts();
    private static Point displayed;
    private static boolean confirming, reading;
    private static long deletePreview;
    static Point buildingPoint;
    private static long catalogSerial;
    private static java.util.function.Consumer<Gallery> catalogResult;
    static void browse(String group,int page,String filter,java.util.function.Consumer<Gallery> result){
        if(pending!=0 || preview!=null || bounds==null || !(MinecraftClient.getInstance().currentScreen instanceof RegionScreen))return;
        var request=new Settings();
        request.op=Op.CATALOG;request.group=group;request.galleryPage=page;request.filter=filter;
        request.check();
        if(!ClientPlayNetworking.canSend(Command.ID))return;
        catalogResult=result;
        catalogSerial=pending=++serial;
        confirming=reading=false;sent=System.currentTimeMillis();
        Parts.send(JSON.toJson(request),7900,part->ClientPlayNetworking.send(new Command(catalogSerial,bounds.scope(),true,part)));
    }
    static boolean singlePoint(){
        var action=RegionScreen.currentAction();
        return scene?action==Op.STRUCTURE || action==Op.LOAD:action==Op.CONFIG && !RegionComposer.picking();
    }
    static Point activePoint(){return scene?buildingPoint:RegionComposer.anchor;}
    static void setAnchor(Point point){
        toolChanged();
        if(scene){
            buildingPoint=point;
            status="已设置 A 点";
            schedule(RegionScreen.currentAction());
            return;
        }
        RegionComposer.anchor=point;
        status="已设置配置起点";
        schedule(Op.CONFIG);
    }
    private static String lastScope="";
    static void register(KeyBinding.Category category){
        generate=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.region_generate",InputUtil.Type.KEYSYM,GLFW_KEY_G,category));
        ClientPlayNetworking.registerGlobalReceiver(Reply.ID,(packet,context)->context.client().execute(()->receive(packet)));
        ClientTickEvents.END_CLIENT_TICK.register(RegionClient::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(RegionClient::renderSamples);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(RegionClient::render);
    }
    public static boolean held(){
        var mc=MinecraftClient.getInstance();
        return mc.player!=null && mc.player.getMainHandStack().isOf(RhythmcMaker.REGION_EDITOR_ITEM)
            && RhythmcMakerClient.isEditorDimension(mc);
    }
    private static boolean shift(MinecraftClient mc){return mc.options.sneakKey.isPressed() || pressed(mc.getWindow().getHandle(),GLFW_KEY_LEFT_SHIFT);}
    private static boolean pressed(long w,int k){return glfwGetKey(w,k)==GLFW_PRESS;}
    static Point target(){
        var mc=MinecraftClient.getInstance();
        if(mc.player==null)return null;
        var v=mc.player.getEyePos().add(mc.player.getRotationVec(1).multiply(distance));
        return new Point(MathHelper.floor(v.x),MathHelper.floor(v.y),MathHelper.floor(v.z));
    }
    private static void tick(MinecraftClient mc){
        BuildingImages.tick(mc,scene && held() && mc.world!=null);
        boolean g=false;while(generate.wasPressed())g=true;
        if(!held()){
            if(active){RegionScreen.releasePanel();active=false;pending=0;displayed=null;preview=null;placement=null;wheel=0;bounds=null;result=new Feedback();}
            if(mc.world!=world){RegionComposer.anchor=null;world=mc.world;track.a=track.b=building.a=building.b=null;selectedNotes=0;}
            return;
        }
        boolean mode=mc.player.getInventory().getStack(RhythmcMaker.SCENE_SETTINGS_SLOT).isOf(RhythmcMaker.SCENE_SETTINGS_ITEM);
        if(!active || mode!=scene || world!=mc.world){
            if(mode!=scene || world!=mc.world)RegionComposer.anchor=null;
            if(world!=mc.world || mode!=scene){track.a=track.b=building.a=building.b=null;selectedNotes=0;}
            RegionScreen.releasePanel();
            buildingPoint=null;catalogResult=null;
            world=mc.world;active=true;scene=mode;s=scene?building:track;bounds=null;pending=lastInfo=0;displayed=null;
            status="正在读取编辑范围…";placement=null;wheel=0;preview=null;
        }
        if(scene)RhythmcMakerClient.cancelSceneSelection();
        long now=System.currentTimeMillis();
        if(pending!=0 && now-sent>(reading?800:30000)){pending=0;if(!reading)status="等待超时，请核对结果";}
        if(pending==0 && (bounds==null && now-lastInfo>1000 || now-lastInfo>4000)){
            send(Op.INFO,true);lastInfo=now;
        }
        if(mc.currentScreen==null){
            s.target=displayed!=null?displayed:target();
            if(g && acceptsApplyKey())applyCurrent();
        }
        if(preview!=null && pending==0 && now>=due && bounds!=null){var op=preview;preview=null;send(op,true);}
    }
    static void schedule(Op op){
        if(placing() && op!=placement.tool())return;
        if(!placing() && !live && (scene || op!=Op.SELECT && op!=Op.ATTR))return;
        if(!scene && op==Op.CONFIG && RegionComposer.anchor==null)return;
        if(scene && (op==Op.LOAD || op==Op.STRUCTURE) && buildingPoint==null)return;
        preview=op;due=System.currentTimeMillis()+180;
    }
    static void send(Op op,boolean test){
        if(!scene && op==Op.DELETE && !test){
            if(singlePoint()){status="请切换到批量编辑，确认选区后删除";return;}
            if(s.a==null || s.b==null){status="请先框选要删除的音符";return;}
            preview=null;
            long prior=serial;
            send(Op.DELETE,true);
            if(pending>prior)deletePreview=pending;
            return;
        }
        transmit(op,test,-1);
    }
    static void transmit(Op op,boolean test,long deleteRevision){
        if(!held() || !ClientPlayNetworking.canSend(Command.ID)){status="服务端未启用区域编辑器";return;}
        if(op!=Op.INFO && bounds==null){status="请等待读取编辑范围";return;}
        if(op!=Op.CANCEL && pending!=0 && !reading && confirming){status="正在处理上一次操作";return;}
        if(placing() && op!=Op.INFO && op!=Op.CANCEL){
            if(op!=placement.tool())cancelPlacement();
            else if(placement.origin()){status="按 Alt＋滚轮移动目标";return;}
        }
        if(op!=Op.INFO){
            if(MinecraftClient.getInstance().currentScreen==null && displayed!=null)s.target=displayed;
            if(s.target==null)s.target=target();
            s.op=op;
            if(!test)preview=null;
        }
        var data=op==Op.INFO?new Settings():placing() && op==placement.tool()?placement.request(s,bounds):s;
        if(scene && (op==Op.LOAD || op==Op.STRUCTURE)){
            if(buildingPoint==null){status="左键设置 A 点后再生成";return;}
            data=s.copy();data.a=buildingPoint;data.b=null;data.target=buildingPoint;
        }
        if(!scene && op==Op.DELETE && !test){
            data=s.copy();data.deleteRevision=deleteRevision;
        }
        if(!scene && op==Op.TYPE){
            data=s.copy();
            data.type=convertType;
            data.y=convertHeight;
        }
        if(!scene && generation(op))try{data=RegionComposer.request(s,op);}
        catch(IllegalArgumentException e){if(!confirming)pending=0;status=e.getMessage();result=new Feedback();return;}
        data.op=op;
        if(op!=Op.INFO)try{data.check();}catch(IllegalArgumentException e){status=e.getMessage();return;}
        pending=++serial;confirming=!test;reading=op==Op.INFO;sent=System.currentTimeMillis();
        if(!test)status="正在处理 · "+(scene && op==Op.FLIP?"前后镜像":op.label);
        try{Parts.send(JSON.toJson(data),7900,part->ClientPlayNetworking.send(new Command(pending,bounds==null?"":bounds.scope(),test,part)));}
        catch(IllegalArgumentException invalid){pending=0;status=invalid.getMessage();}
    }
    private static void receive(Reply packet){
        if(packet.serial()!=pending || !held())return;
        String json=incoming.read(packet.serial(),packet.json());
        if(json==null)return;
        Feedback f=JSON.fromJson(json,Feedback.class);
        if(f.progress){sent=System.currentTimeMillis();if(packet.serial()!=catalogSerial)status=f.message;return;}
        pending=0;
        if(f.bounds!=null){
            if((f.bounds.divisions()==0)!=scene){bounds=null;return;}
            if(!lastScope.isEmpty() && !lastScope.equals(f.bounds.scope()) || bounds!=null && !bounds.equals(f.bounds)){clear();s.a=s.b=null;selectedNotes=0;}
            boolean recheck=bounds==null && !scene && s.a!=null && s.b!=null;
            lastScope=f.bounds.scope();
            bounds=f.bounds;
            if(recheck && !singlePoint())schedule(RegionScreen.trackAction()==Op.ATTR?Op.ATTR:Op.SELECT);
            if(!scene && reading && singlePoint() && RegionComposer.anchor!=null && status.startsWith("正在读取"))schedule(Op.CONFIG);
        }
        if(packet.serial()==catalogSerial){
            if(catalogResult!=null)catalogResult.accept(f.gallery);
            catalogResult=null;
            if(f.gallery==null)status=f.message;
            return;
        }
        if(scene && f.applied){
            f.samples.clear();
            if(s.op==Op.STORE)RegionScreen.currentPanel().refreshPresets();
        }
        if(f.message.isEmpty()){if(status.startsWith("正在读取"))status="";return;}
        if(f.applied && (s.op==Op.DELETE || s.op==Op.MOVE || s.op==Op.DUPLICATE))f.samples.clear();
        if(f.applied && placing() && s.op==placement.tool())cancelPlacement();
        if(placing() && !scene && s.op==placement.tool() && f.message.startsWith("预览"))selectedNotes=f.selected;
        // A placement preview or an INFO refresh does not change the current selection.
        if(!scene && (s.op==Op.SELECT || f.applied && (f.changed>0 || s.op==Op.COPY || s.op==Op.STORE)))
            selectedNotes=f.selected;
        status=f.message;
        if(!scene && s.op==Op.SELECT && f.message.startsWith("预览"))status="";
        if(!live && (s.op==Op.SELECT || s.op==Op.ATTR))f.samples.clear();
        if(deletePreview==packet.serial() && s.op==Op.DELETE && f.changed>0 && f.deleteRevision>=0){
            preview=null;
            var mc=MinecraftClient.getInstance();
            if(mc.currentScreen==null)openMenu(mc);
            if(mc.currentScreen instanceof RegionScreen panel)panel.confirmDelete(f);
        }
        result=f;
        if(!scene && f.applied && s.op==Op.CAPTURE && f.phrase!=null){
            selectedNotes=f.selected;
            if(RegionComposer.saving)RegionComposer.pendingSave=f.phrase;
            else RegionComposer.select(f.phrase,true);
            f.samples.clear();schedule(Op.CONFIG);
        }
        if(!scene && (s.op==Op.ATTR || generation(s.op)) && f.message.startsWith("预"))selectedNotes=f.selected;
        if(f.applied && !scene && s.op==Op.RANDOM && RegionComposer.seed.isBlank()){
            RegionComposer.roll();
            schedule(Op.RANDOM);
        }
        if(!scene && f.applied && s.op==Op.ATTR)schedule(Op.ATTR);
        if(!scene && s.op==Op.SELECT && generation(RegionScreen.trackAction()) && preview==null)schedule(RegionScreen.trackAction());
    }
    static void toolChanged(){
        preview=null;
        if(!confirming && !reading)pending=0;
        catalogResult=null;
        result=new Feedback();
        status="";
        if(placing())cancelPlacement();
    }
    private static boolean acceptsApplyKey(){
        var op=RegionScreen.currentAction();
        return !scene || placing() || op!=null;
    }
    static void applyCurrent(){
        Op op=placing()?placement.tool():RegionScreen.currentAction();
        if(!placing() && (op==Op.DUPLICATE || op==Op.MOVE && !RegionScreen.preciseMove())){
            startPlacement(op);
            return;
        }
        if(op==Op.CONFIG&&RegionComposer.picking()){
            if(s.a==null||s.b==null){status="左键设置 A 点，右键设置 B 点";return;}
            RegionComposer.saving=false;
            send(Op.CAPTURE,false);
            return;
        }
        if(op!=null)send(op,false);
    }
    static void clear(){
        if(!confirming)pending=0;
        if(scene)buildingPoint=null;else RegionComposer.anchor=null;
        if(!singlePoint()){s.a=s.b=null;selectedNotes=0;}
        s.start=s.end=-1;placement=null;wheel=0;preview=null;result=new Feedback();status=singlePoint()?"已清除起点":"已清除选区";
    }
    static void cancelPlacement(){
        if(!confirming)pending=0;
        placement=null;wheel=0;preview=null;result=new Feedback();status="";
    }
    private static boolean beginPlacement(Op op){
        if(writing()){status="请等待操作完成";return false;}
        if(bounds==null || s.a==null || s.b==null){status="请先设置 A、B 两点";return false;}
        if(op!=Op.DUPLICATE && op!=Op.MOVE){status="请选择复制粘贴或移动";return false;}
        cancelPlacement();
        placement=new RegionPlacement(op,0,0,0);
        return true;
    }
    static void startPlacement(Op op){
        if(!beginPlacement(op))return;
        MinecraftClient.getInstance().setScreen(null);
    }
    private static Point facing(){
        var v=MinecraftClient.getInstance().player.getRotationVec(1);
        return RegionPlacement.direction(v.x,v.y,v.z);
    }
    static void nudge(double amount){
        if(writing() || !Double.isFinite(amount))return;
        if(!active || (!placing() && !beginPlacement(RegionScreen.currentAction())))return;
        if(wheel*amount<0)wheel=0;
        wheel+=Math.clamp(amount,-128,128);
        int steps=(int)wheel;
        if(steps==0)return;
        wheel-=steps;
        Point axis=facing();
        if(!scene && placement.tool()==Op.DUPLICATE && s.absolute && axis.z()==0){
            status="已锁定 X、Y，请沿轨道滚动";return;
        }
        placement=placement.step(axis,steps);
        if(!confirming)pending=0;
        result=new Feedback();
        status=placement.origin()?"目标与原位相同":"";
        preview=placement.origin()?null:placement.tool();
        due=System.currentTimeMillis()+80;
    }
    private static void openMenu(MinecraftClient mc){
        if(!active)tick(mc);
        if(!active)return;
        if(displayed==null)displayed=target();
        s.target=displayed;
        if(!placing() && !generation(RegionScreen.currentAction()))preview=null;
        mc.setScreen(RegionScreen.currentPanel());
    }
    public static boolean click(boolean right,boolean fresh){
        var mc=MinecraftClient.getInstance();
        if(!held() || mc.currentScreen!=null)return false;
        if(!fresh || !active || writing())return true;
        if(placing()){
            if(right)applyCurrent();else cancelPlacement();
            return true;
        }
        if(right && shift(mc))return true;
        if(shift(mc)){
            clear();
            return true;
        }
        Point p=displayed!=null?displayed:target();
        if(singlePoint()){if(!scene || !right)setAnchor(p);return true;}
        if(right)s.b=p;else s.a=p;
        s.start=s.end=-1;
        result=new Feedback();selectedNotes=0;status=right?"已设置 B 点":"已设置 A 点";
        if(s.a!=null && s.b!=null){
            Op action=RegionScreen.currentAction();
            schedule(scene && (action==Op.FILL || action==Op.REPLACE || action==Op.SHAPE) || !scene && (action==Op.CURVE || action==Op.ATTR)?action:Op.SELECT);
        }
        return true;
    }
    public static boolean scroll(double dy){
        var mc=MinecraftClient.getInstance();
        if(!held() || mc.currentScreen!=null || dy==0)return false;
        long window=mc.getWindow().getHandle();
        if(pressed(window,GLFW_KEY_LEFT_ALT) || pressed(window,GLFW_KEY_RIGHT_ALT)){
            nudge(dy);
            return true;
        }
        if(!pressed(window,GLFW_KEY_LEFT_CONTROL) && !pressed(window,GLFW_KEY_RIGHT_CONTROL))return false;
        distance=Math.clamp(distance+(dy>0?1:-1),1,128);displayed=target();return true;
    }
    static String generateKey(){
        return generate.getBoundKeyLocalizedText().getString();
    }
    public static boolean key(long window,int action,KeyInput input){
        if(action==GLFW_RELEASE || !held())return false;
        var mc=MinecraftClient.getInstance();
        // Keep text fields usable and consume repeats so holding R cannot toggle twice.
        if(mc.currentScreen!=null && !(mc.currentScreen instanceof RegionScreen))return false;
        if(input.key()==GLFW_KEY_R){
            if(mc.currentScreen instanceof RegionScreen screen && screen.editingText())return false;
            if(action==GLFW_PRESS && !pressed(window,GLFW_KEY_F3)
                    && (input.modifiers() & (GLFW_MOD_CONTROL|GLFW_MOD_ALT|GLFW_MOD_SUPER))==0){
                if(mc.currentScreen instanceof RegionScreen screen)screen.close();
                else openMenu(mc);
            }
            return true;
        }
        // Vanilla delivers one press to every binding on that key (including swap hands).
        if(active && (mc.currentScreen==null || mc.currentScreen instanceof RegionScreen) && acceptsApplyKey() && generate!=null && !generate.isUnbound() && generate.matchesKey(input)
                && !pressed(window,GLFW_KEY_F3) && (input.modifiers() & (GLFW_MOD_CONTROL|GLFW_MOD_ALT|GLFW_MOD_SUPER))==0){
            if(mc.currentScreen instanceof RegionScreen screen && (screen.editingText() || screen.inSettings()))return false;
            if(action==GLFW_PRESS)applyCurrent();
            return true;
        }
        if(mc.currentScreen!=null || action!=GLFW_PRESS)return false;
        int key=input.key();
        if(key==GLFW_KEY_ESCAPE && scene && pending!=0 && !reading && confirming){send(Op.CANCEL,false);return true;}
        if(key==GLFW_KEY_ESCAPE && placing()){if(!writing())cancelPlacement();return true;}
        if(key==GLFW_KEY_DELETE){if(!placing())send(Op.DELETE,false);return true;}
        if((input.modifiers() & GLFW_MOD_CONTROL)==0)return false;
        switch(key){
            case GLFW_KEY_C, GLFW_KEY_V -> {
                if(!placing() && !writing()){
                    RegionScreen.selectDuplicate();
                    startPlacement(Op.DUPLICATE);
                }
            }
            case GLFW_KEY_Z -> send(Op.UNDO,false);
            case GLFW_KEY_Y -> send(Op.REDO,false);
            default -> {return false;}
        }
        return true;
    }
    private static void render(WorldRenderContext ctx){
        if(!active||!held())return;
        var mc=MinecraftClient.getInstance();
        if(mc.currentScreen==null)displayed=target();
        if(displayed==null)return;
        try(var ignored=mc.worldRenderer.startDrawingGizmos()){
            Point p=s.a!=null?s.a:displayed,q=s.b!=null?s.b:displayed;
            if(singlePoint()){
                Point anchor=activePoint();
                RegionOutline.marker(anchor,bounds!=null && !bounds.valid(anchor)?RegionOutline.INVALID:RegionOutline.A,false);
                if(!displayed.equals(anchor))RegionOutline.marker(displayed,bounds!=null && !bounds.valid(displayed)?RegionOutline.INVALID:RegionOutline.TARGET,true);
                return;
            }
            if((scene || RegionScreen.trackAction()!=Op.CURVE) && (s.a!=null||s.b!=null)){
                double x=Math.min(p.x(),q.x()),y=Math.min(p.y(),q.y()),z=Math.min(p.z(),q.z());
                double X=Math.max(p.x(),q.x())+1,Y=Math.max(p.y(),q.y())+1,Z=Math.max(p.z(),q.z())+1;
                if(!scene && bounds!=null){
                    if(s.range>=2){x=bounds.min().x();X=bounds.max().x()+1;}
                    if((s.range&1)==1){y=bounds.min().y();Y=bounds.max().y()+1;}
                }
                if(z<Z)RegionOutline.selection(x,y,z,X,Y,Z,s.a!=null&&s.b!=null,scene,bounds==null?0:bounds.divisions());
                if(placing())RegionOutline.destination(x,y,z,X,Y,Z,placement,facing(),result.out+result.clash>0);
            }
            RegionOutline.marker(s.a,RegionOutline.A,false);
            RegionOutline.marker(s.b,RegionOutline.B,false);
            if(placing())return;
            boolean outside=bounds!=null&&!bounds.valid(displayed);
            if(outside || !displayed.equals(s.a) && !displayed.equals(s.b))
                RegionOutline.marker(displayed,outside?RegionOutline.INVALID:RegionOutline.TARGET,true);
        }
    }
    private static void renderSamples(WorldRenderContext ctx){
        if(!active || !held() || result.samples.isEmpty() || result.applied && generation(s.op))return;
        var camera=MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos();
        var matrices=ctx.matrices();matrices.push();
        try{
            matrices.translate(-camera.x,-camera.y,-camera.z);
            var buf=ctx.consumers().getBuffer(RenderLayers.linesTranslucent());
            for(var n:result.samples){
                if(n.kind()==4 && !scene && generation(RegionScreen.trackAction()))continue;
                if(!scene && (n.kind()==5 || n.kind()==6)){
                    // Low markers leave the model and the selection wireframe readable.
                    outline(ctx,buf,n.x()+.17,n.y()+.04,n.z()+.17,n.x()+.83,n.y()+.08,n.z()+.83,
                            n.kind()==5?0xee82dff2:0xeefbc68b,1.7f);
                    continue;
                }
                int color=n.kind()<0?RegionOutline.INVALID:n.kind()==4?RegionOutline.A:s.op==Op.CURVE?0xDD5AFFEE:0xDDFFAE42;
                outline(ctx,buf,n.x()+.1,n.y()+.1,n.z()+.1,n.x()+.9,n.y()+.9,n.z()+.9,color,1.6f);
            }
        }finally{matrices.pop();}
    }
    private static void outline(WorldRenderContext ctx,VertexConsumer buf,double x,double y,double z,double X,double Y,double Z,int color,float width){
        VertexRendering.drawOutline(ctx.matrices(),buf,VoxelShapes.cuboid(x,y,z,X,Y,Z),0,0,0,color,width);
    }
    static String describe(Point p){
        if(p==null)return "未设";
        if(scene || bounds==null)return p.x()+"，"+p.y()+"，"+p.z();
        int d=bounds.divisions(),k=-3-p.z();
        return "X "+p.x()+"  Y "+(p.y()==65?"HOLD":p.y()-66)+"  拍点 "+Math.floorDiv(k,d)+" + "+Math.floorMod(k,d)+"/"+d;
    }
    static boolean showsHud(){
        var mc=MinecraftClient.getInstance();
        return active && held() && displayed!=null && !mc.options.hudHidden
                && (mc.currentScreen==null || mc.currentScreen instanceof RegionScreen);
    }

    static WebSidebarHud.Region hud(){
        if(!showsHud())return null;
        String feedback=status.startsWith("已设置 ") || status.equals("已清除选区")?"":status;
        boolean outside=bounds!=null && !bounds.valid(displayed);
        var action=RegionScreen.trackAction();
        String rule=scene?(RegionScreen.currentAction()==Op.FLIP?"前后镜像":RegionScreen.currentAction().label):RegionComposer.summary(action);
        if(placing()){
            rule=placement.tool().label;
            outside=result.out+result.clash>0;
        }
        return new WebSidebarHud.Region(scene,placing(),outside,distance,placing()?placement.offset(bounds.divisions()):describe(displayed),
                singlePoint()?(activePoint()==null?"":describe(activePoint())):s.a==null?"":describe(s.a),
                singlePoint() || s.b==null?"":describe(s.b),selectedNotes,placing()?RegionPlacement.axisName(facing(),scene):generateKey(),rule,feedback,
                MinecraftClient.getInstance().options.sneakKey.getBoundKeyLocalizedText().getString(),singlePoint());
    }
}
