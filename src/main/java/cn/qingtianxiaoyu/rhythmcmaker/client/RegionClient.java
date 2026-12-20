package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.world.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShapes;
import static org.lwjgl.glfw.GLFW.*;

public final class RegionClient {
    private RegionClient(){}
    private static Settings track=new Settings(), building=new Settings();
    static Settings s=track;
    static Bounds bounds;
    static Feedback result=new Feedback();
    static String status="";
    static int distance=5;
    static boolean scene,stamp,live=true;
    static Op quick=Op.GENERATE;
    private static KeyBinding generate;
    private static Object world;
    private static boolean active;
    private static long serial, pending, sent, lastInfo, due;
    private static Op preview;
    private static Point displayed, lastTarget;
    private static boolean confirming, reading;
    private static String lastScope="";
    static void register(KeyBinding.Category category){
        building.dz=1;
        generate=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.rhythmc_maker.region_generate",InputUtil.Type.KEYSYM,GLFW_KEY_G,category));
        ClientPlayNetworking.registerGlobalReceiver(Reply.ID,(packet,context)->context.client().execute(()->receive(packet)));
        ClientTickEvents.END_CLIENT_TICK.register(RegionClient::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(RegionClient::render);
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
        boolean g=false;while(generate.wasPressed())g=true;
        if(!held()){
            if(active){active=false;pending=0;displayed=null;preview=null;stamp=false;bounds=null;result=new Feedback();}
            if(mc.world!=world){world=mc.world;track.a=track.b=building.a=building.b=null;track.selected=false;}
            return;
        }
        boolean mode=mc.player.getInventory().getStack(RhythmcMaker.SCENE_SETTINGS_SLOT).isOf(RhythmcMaker.SCENE_SETTINGS_ITEM);
        if(!active || mode!=scene || world!=mc.world){
            if(world!=mc.world || mode!=scene){track.a=track.b=building.a=building.b=null;track.selected=false;}
            world=mc.world;active=true;scene=mode;s=scene?building:track;bounds=null;pending=lastInfo=0;displayed=null;
            status="正在读取编辑范围…";stamp=false;preview=null;
        }
        if(scene)RhythmcMakerClient.cancelSceneSelection();
        long now=System.currentTimeMillis();
        if(pending!=0 && now-sent>(reading?800:30000)){pending=0;if(!reading)status="等待超时，请核对结果";}
        if(pending==0 && (bounds==null && now-lastInfo>1000 || now-lastInfo>4000)){
            send(Op.INFO,true);lastInfo=now;
        }
        if(mc.currentScreen==null){
            s.target=displayed!=null?displayed:target();
            if(g && !scene)send(quick,false);
            if(stamp && !java.util.Objects.equals(s.target,lastTarget)){
                lastTarget=s.target;preview=Op.PASTE;due=now+100;
            }
        }
        if(preview!=null && pending==0 && now>=due && bounds!=null){var op=preview;preview=null;send(op,true);}
    }
    static void schedule(Op op){
        if(!live)return;
        preview=op;due=System.currentTimeMillis()+180;
    }
    static void send(Op op,boolean test){
        if(!held() || !ClientPlayNetworking.canSend(Command.ID)){status="服务端未启用区域编辑器";return;}
        if(op!=Op.INFO && bounds==null){status="请等待读取编辑范围";return;}
        if(op!=Op.CANCEL && pending!=0 && !reading && confirming){status="正在处理上一次操作";return;}
        if(op!=Op.INFO){
            if(MinecraftClient.getInstance().currentScreen==null && displayed!=null)s.target=displayed;
            if(s.target==null)s.target=target();
            s.op=op;
            if(op==Op.CURVE || op==Op.GENERATE){quick=op;s.curveMode=op==Op.CURVE;}
            if(!test)preview=null;
        }
        var data=op==Op.INFO?new Settings():s;
        data.op=op;
        if(op!=Op.INFO)try{data.check();}catch(IllegalArgumentException e){status=e.getMessage();return;}
        pending=++serial;confirming=!test;reading=op==Op.INFO;sent=System.currentTimeMillis();
        if(!test)status="正在处理 · "+(scene && op==Op.FLIP?"前后镜像":op.label);
        ClientPlayNetworking.send(new Command(pending,bounds==null?"":bounds.scope(),test,JSON.toJson(data)));
    }
    private static void receive(Reply packet){
        if(packet.serial()!=pending || !held())return;
        Feedback f=JSON.fromJson(packet.json(),Feedback.class);
        if(f.progress){sent=System.currentTimeMillis();status=f.message;return;}
        pending=0;
        if(f.bounds!=null){
            if((f.bounds.divisions()==0)!=scene){bounds=null;return;}
            if(!lastScope.isEmpty() && !lastScope.equals(f.bounds.scope()) || bounds!=null && !bounds.equals(f.bounds))clear();
            lastScope=f.bounds.scope();
            bounds=f.bounds;
        }
        if(f.message.isEmpty()){if(status.startsWith("正在读取"))status="";return;}
        status=f.message;result=f;
        if(f.applied && !scene && s.op==Op.GENERATE)RegionLibrary.recent(s.pattern);
        if(f.applied && !scene && (f.changed>0 || s.op==Op.SELECT))s.selected=s.op!=Op.DELETE && s.op!=Op.CUT;
    }
    static void load(Settings rule){
        var copy=rule.copy();copy.a=s.a;copy.b=s.b;copy.target=s.target;s=track=copy;
        if(rule.op!=Op.STACK)quick=rule.op;
    }
    static void clear(){
        if(!confirming)pending=0;
        s.a=s.b=null;s.start=s.end=-1;s.selected=false;stamp=false;preview=null;result=new Feedback();status="已清除选区";
    }
    private static void endStamp(){
        if(!confirming)pending=0;
        stamp=false;preview=null;result=new Feedback();
    }
    static void startStamp(){
        stamp=true;lastTarget=null;
        MinecraftClient.getInstance().setScreen(null);
    }
    public static boolean click(boolean right,boolean fresh){
        var mc=MinecraftClient.getInstance();
        if(!held() || mc.currentScreen!=null)return false;
        if(!fresh || !active)return true;
        if(stamp){
            if(right){s.target=displayed!=null?displayed:target();send(Op.PASTE,false);}else endStamp();
            return true;
        }
        if(shift(mc)){
            if(right)mc.setScreen(new RegionScreen());else clear();
            return true;
        }
        Point p=displayed!=null?displayed:target();
        if(right)s.b=p;else s.a=p;
        s.selected=false;s.start=s.end=-1;
        result=new Feedback();status=right?"已设置 B 点":"已设置 A 点";
        if(s.a!=null&&s.b!=null)schedule(Op.SELECT);
        return true;
    }
    public static boolean scroll(double dy){
        var mc=MinecraftClient.getInstance();
        if(!held()||mc.currentScreen!=null||!shift(mc)||dy==0)return false;
        distance=Math.clamp(distance+(dy>0?1:-1),1,128);displayed=target();return true;
    }
    static String generateKey(){
        return generate.getBoundKeyLocalizedText().getString();
    }
    public static boolean key(long window,int action,KeyInput input){
        if(action==GLFW_RELEASE || !held() || MinecraftClient.getInstance().currentScreen!=null)return false;
        // Vanilla delivers one press to every binding on that key (including swap hands).
        if(active && !scene && generate!=null && !generate.isUnbound() && generate.matchesKey(input)
                && !pressed(window,GLFW_KEY_F3) && (input.modifiers() & (GLFW_MOD_CONTROL|GLFW_MOD_ALT|GLFW_MOD_SUPER))==0){
            if(action==GLFW_PRESS)send(quick,false);
            return true;
        }
        if(action!=GLFW_PRESS)return false;
        int key=input.key();
        if(key==GLFW_KEY_ESCAPE && scene && pending!=0 && !reading && confirming){send(Op.CANCEL,false);return true;}
        if(key==GLFW_KEY_ESCAPE && stamp){endStamp();return true;}
        if(key==GLFW_KEY_DELETE){send(Op.DELETE,false);return true;}
        if((input.modifiers() & GLFW_MOD_CONTROL)==0)return false;
        switch(key){
            case GLFW_KEY_C -> send(Op.COPY,false);
            case GLFW_KEY_X -> send(Op.CUT,false);
            case GLFW_KEY_V -> {if(stamp)endStamp();else startStamp();}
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
        var camera=mc.gameRenderer.getCamera().getCameraPos();
        var matrices=ctx.matrices();matrices.push();
        try{
            matrices.translate(-camera.x,-camera.y,-camera.z);
            var buf=ctx.consumers().getBuffer(RenderLayers.linesTranslucent());
            Point p=s.a!=null?s.a:displayed,q=s.b!=null?s.b:displayed;
            if(s.a!=null||s.b!=null){
                double x=Math.min(p.x(),q.x()),y=Math.min(p.y(),q.y()),z=Math.min(p.z(),q.z());
                double X=Math.max(p.x(),q.x())+1,Y=Math.max(p.y(),q.y())+1,Z=Math.max(p.z(),q.z())+1;
                if(!scene && bounds!=null){
                    if(s.range>=2){x=bounds.min().x();X=bounds.max().x()+1;}
                    if((s.range&1)==1){y=65;Y=bounds.max().y()+1;}
                }
                int color=s.a!=null&&s.b!=null?0xCCFF655F:0xAAFFFFFF;
                outline(ctx,buf,x,y,z,X,Y,Z,color,1.8f);
                int spacing=Math.max(1,(int)Math.ceil((Z-z)/32));
                for(double k=z+spacing;k<Z;k+=spacing)outline(ctx,buf,x,y,k,X,Y,k+.002,0x46FF8278,1);
            }
            marker(ctx,buf,s.a,0xFF54EF88,.03);marker(ctx,buf,s.b,0xFF5199FF,.03);
            marker(ctx,buf,displayed,bounds==null?0xFFBBBBDD:bounds.valid(displayed)?0xFF85FAFF:0xFFFF2222,.065);
            for(var n:result.samples){
                int color=n.kind()<0?0xFFFF2323:n.kind()==4?0xFF75FB8C:s.op==Op.CURVE?0xDD5AFFEE:0xDDFFAE42;
                outline(ctx,buf,n.x()+.1,n.y()+.1,n.z()+.1,n.x()+.9,n.y()+.9,n.z()+.9,color,1.6f);
            }
        }finally{matrices.pop();}
    }
    private static void marker(WorldRenderContext ctx,VertexConsumer buf,Point p,int color,double margin){
        if(p!=null)outline(ctx,buf,p.x()-margin,p.y()-margin,p.z()-margin,p.x()+1+margin,p.y()+1+margin,p.z()+1+margin,color,2.7f);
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
    public static void hud(DrawContext context){
        var mc=MinecraftClient.getInstance();
        if(!active || !held() || mc.currentScreen!=null || displayed==null || mc.options.hudHidden)return;
        var lines=new java.util.ArrayList<String>();
        lines.add(scene?"区域编辑器 · 场景":"区域编辑器 · 轨道 "+(bounds==null?"…":bounds.track()));
        lines.add("目标  "+describe(displayed)+"  ·  "+distance+" 格");
        if(bounds!=null&&!bounds.valid(displayed))lines.add("当前位置超出允许放置范围");
        if(s.a!=null)lines.add("A   "+describe(s.a));
        if(s.b!=null)lines.add("B   "+describe(s.b));
        if(!scene)lines.add(generateKey()+" 生成  "+(quick==Op.CURVE?s.curve.label:s.pattern.label)+"  1/"+s.division);
        lines.add(stamp?"右键放置  ·  左键退出粘贴":"左键 A  ·  右键 B  ·  潜行 + 右键 菜单");
        lines.add("潜行 + 滚轮 调距  ·  潜行 + 左键 清除");
        if(!status.isEmpty())lines.add(status);
        int width=Math.min(context.getScaledWindowWidth()-16,Math.max(180,lines.stream().mapToInt(mc.textRenderer::getWidth).max().orElse(0)+14));
        int y=Math.max(6,context.getScaledWindowHeight()/2-lines.size()*6);
        context.fill(6,y-5,6+width,y+lines.size()*12,0xBA101827);
        context.fill(6,y-5,8,y+lines.size()*12,scene?0xFFBD91FF:0xFF52E4EE);
        for(int i=0;i<lines.size();i++){
            String line=lines.get(i);
            context.drawTextWithShadow(mc.textRenderer,mc.textRenderer.trimToWidth(line,width-12),13,y+12*i,
                i==0?0xFF87EAFF:line.contains("超出")?0xFFFF7777:0xFFF1F5FF);
        }
    }
}
