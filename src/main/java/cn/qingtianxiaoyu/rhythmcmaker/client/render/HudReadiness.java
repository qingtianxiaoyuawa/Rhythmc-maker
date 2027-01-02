package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import land.webgui.browser.WebBrowser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;
import space.webgui.wmc.api.WebRuntime;

/** Browser-independent fallback. Never restart the process-wide CEF runtime. */
final class HudReadiness {
    private static volatile int downloadPercent = -1;

    static void onClientStarted() {
        var runtime = WebRuntime.get();
        runtime.addListener(new space.webgui.wmc.api.RuntimeListener() {
            @Override public void onDownload(long bytes, long total) {
                downloadPercent = total > 0 ? (int)Math.clamp(100.0 * bytes / total, 0, 100) : -1;
            }
        });
        if (runtime.state() == space.webgui.wmc.api.RuntimeState.IDLE) {
            land.webgui.browser.BrowserBoot.start();
            runtime.whenReady();
        }
    }

    private long since, retryAt;
    private int attempts;
    private boolean held;
    private long pendingAt,revision,probeAt;
    private WebBrowser waiting;
    // Only expect a new paint after sending content. Static pages may sleep indefinitely.
    void sent(WebBrowser browser){
        if(waiting==browser)return;
        waiting=browser;revision=browser.paints();pendingAt=System.nanoTime();probeAt=0;
    }
    private void clearPending(){waiting=null;pendingAt=probeAt=0;}
    private boolean stalled(WebBrowser browser,long now){
        if(waiting!=browser||browser==null)return false;
        if(browser.paints()!=revision){clearPending();return false;}
        if(probeAt==0&&now-pendingAt>450_000_000L){
            // A redundant update need not change any pixels. Force one tiny repaint before recovery.
            probeAt=now;
            browser.executeJavaScript("(()=>{let p=document.getElementById('maker-paint');"+
                    "if(!p){p=document.createElement('i');p.id='maker-paint';document.body.append(p)}"+
                    "p.style.cssText='position:fixed;right:0;bottom:0;width:1px;height:1px;pointer-events:none;background:rgba(128,160,192,'+"+
                    "(p.dataset.flip==='1'?0.01:0.04)+')';p.dataset.flip=p.dataset.flip==='1'?'0':'1'})()","maker-paint.js",1);
        }
        return probeAt!=0&&now-probeAt>900_000_000L;
    }
    void reset(){since=retryAt=0;attempts=0;held=false;clearPending();}
    boolean ready(WebBrowser browser,boolean loaded,Runnable close){
        long now=System.nanoTime();
        var client=MinecraftClient.getInstance();
        long handle=client.getWindow().getHandle();
        boolean retry=client.currentScreen==null&&client.isWindowFocused()&&
                GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_F8)==1&&(GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_LEFT_CONTROL)==1||GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_RIGHT_CONTROL)==1);
        boolean manual=retry&&!held;held=retry;
        if(manual){
            clearPending();since=retryAt=0;attempts=0;
            if(browser!=null)close.run();
            return false;
        }
        if(!WebBrowser.ready())return false;
        if(browser!=null&&loaded&&browser.isTextureReady()&&browser.getTextureIdentifier()!=null){
            if(stalled(browser,now)){
                clearPending();close.run();failed();return false;
            }
            since=retryAt=0;attempts=0;return true;
        }
        if(browser!=null){
            if (since == 0) since = now;
            if (now - since > 12_000_000_000L) {
                close.run();
                failed();
            }
        }
        return false;
    }
    void failed() {
        clearPending();
        since = 0;
        retryAt = System.nanoTime() + (1L << Math.min(5, attempts)) * 1_000_000_000L;
        attempts = Math.min(6, attempts + 1);
    }
    boolean canOpen() {
        return WebBrowser.ready() && System.nanoTime() >= retryAt;
    }
    double progress() {
        return WebRuntime.get().state() == space.webgui.wmc.api.RuntimeState.DOWNLOADING
                && downloadPercent >= 0 ? downloadPercent / 100.0 : -1;
    }
    String phase(){
        return switch(WebRuntime.get().state()){
            case DOWNLOADING -> "正在下载界面引擎" + (downloadPercent < 0 ? "" : " " + downloadPercent + "%");
            case STARTING -> "正在启动界面引擎";
            case FAILED,UNAVAILABLE -> "界面引擎不可用 · 请检查网络后重启游戏";
            case READY -> attempts>=3?"自动重试中 · Ctrl+F8 立即重试":"正在准备界面资源…";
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
