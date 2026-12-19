package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import land.webgui.browser.WebBrowser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;
import space.webgui.wmc.api.WebRuntime;

/** Browser-independent fallback. Never restart the process-wide CEF runtime. */
final class HudReadiness {
    private long since, retryAt;
    private int attempts;
    private boolean held;
    void reset(){since=retryAt=0;attempts=0;held=false;}
    boolean ready(WebBrowser browser,boolean loaded,Runnable close){
        long now=System.nanoTime();
        var client=MinecraftClient.getInstance();
        long handle=client.getWindow().getHandle();
        boolean retry=client.currentScreen==null&&client.isWindowFocused()&&
                GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_F8)==1&&GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_LEFT_CONTROL)==1;
        boolean manual=retry&&!held;held=retry;
        if(!WebBrowser.ready())return false;
        if(browser!=null&&loaded&&browser.isTextureReady()&&browser.getTextureIdentifier()!=null){
            since=retryAt=0;attempts=0;return true;
        }
        if(since==0)since=now;
        if(manual){attempts=0;retryAt=0;}
        if(manual||now-since>12_000_000_000L&&attempts<3){
            if(browser!=null)close.run();
            since=now;
            if(!manual){retryAt=now+(1L<<attempts)*1_000_000_000L;attempts++;}
            return false;
        }
        return false;
    }
    void failed(){since=0;retryAt=System.nanoTime()+2_000_000_000L;attempts=Math.min(4,attempts+1);}
    boolean canOpen(){return WebBrowser.ready()&&attempts<=3&&System.nanoTime()>=retryAt;}
    String phase(){
        return switch(WebRuntime.get().state()){
            case DOWNLOADING -> "正在下载浏览器运行环境";
            case STARTING -> "正在启动界面引擎";
            case FAILED,UNAVAILABLE -> "界面引擎不可用 · 请检查网络后重启游戏";
            case READY -> attempts>=3?"页面加载超时 · Ctrl+F8 重试":"正在准备界面资源…";
            default -> "正在初始化界面…";
        };
    }
    static void card(DrawContext ctx,int y,int width,int margin,String title,String detail,double progress){
        var font=MinecraftClient.getInstance().textRenderer;
        int x=ctx.getScaledWindowWidth()-margin-width, right=x+width;
        ctx.fill(x+2,y,right-2,y+30,0xef122235);
        ctx.fill(x,y+2,right,y+28,0xef122235);
        ctx.drawTextWithShadow(font,font.trimToWidth(title,width-12),x+6,y+4,0xffe7f0fb);
        ctx.drawTextWithShadow(font,font.trimToWidth(detail,width-12),x+6,y+16,0xff9fcbef);
        int span=Math.max(1,width-12);
        int a=progress<0?(int)((System.nanoTime()/18_000_000L)%Math.max(1,span*3/4)):0;
        int b=progress<0?a+span/4:(int)(span*Math.clamp(progress,0,1));
        ctx.fill(x+6+a,y+27,x+6+b,y+29,0xff63bafa);
    }
}
