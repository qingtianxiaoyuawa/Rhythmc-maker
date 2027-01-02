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
    private long pendingAt,revision,probeAt,uploaded,healthySince,lastCheck;
    private static final int MAX_FAILURES=3;
    private boolean confirmed;
    private String latest;
    private String scriptName;
    private WebBrowser waiting;
    // Only expect a new paint after sending content. Static pages may sleep indefinitely.
    void send(WebBrowser browser,String script,String name){
        latest=script;scriptName=name;
        sent(browser);
        browser.executeJavaScript(script,name,1);
    }
    private void sent(WebBrowser browser){
        if(waiting==browser)return;
        waiting=browser;revision=browser.paints();uploaded=browser.uploadedPixels();pendingAt=System.nanoTime();probeAt=0;
    }
    private void clearPending(){waiting=null;pendingAt=probeAt=0;}
    private boolean stalled(WebBrowser browser,long now){
        if(waiting!=browser||browser==null)return false;
        if(browser.paints()!=revision&&browser.uploadedPixels()!=uploaded){
            clearPending();
            confirmed=true;
            if(healthySince==0)healthySince=now;
            if(now-healthySince>=30_000_000_000L)attempts=0;
            return false;
        }
        if(probeAt==0&&now-pendingAt>450_000_000L){
            // A redundant update need not change any pixels. Force one tiny repaint before recovery.
            probeAt=now;
            if(latest!=null)browser.executeJavaScript(latest,scriptName,1);
            browser.executeJavaScript("(()=>{let p=document.getElementById('maker-paint');"+
                    "if(!p){p=document.createElement('i');p.id='maker-paint';document.body.append(p)}"+
                    "p.style.cssText='position:fixed;right:0;bottom:0;width:2px;height:2px;pointer-events:none;background:rgba(128,160,192,'+"+
                    "(p.dataset.flip==='1'?0.01:0.04)+')';p.dataset.flip=p.dataset.flip==='1'?'0':'1'})()","maker-paint.js",1);
        }
        return probeAt!=0&&now-probeAt>2_500_000_000L;
    }
    void reset(){
        since=retryAt=lastCheck=0;attempts=0;held=false;newPage();
    }
    void newPage(){
        clearPending();latest=null;confirmed=false;healthySince=0;
    }
    boolean fallback(){
        return attempts>0&&!confirmed||waiting!=null&&System.nanoTime()-pendingAt>450_000_000L;
    }
    boolean paused(){return attempts>=MAX_FAILURES;}
    boolean ready(WebBrowser browser,boolean loaded,Runnable close){
        long now=System.nanoTime();
        var client=MinecraftClient.getInstance();
        long handle=client.getWindow().getHandle();
        boolean retry=client.currentScreen==null&&client.isWindowFocused()&&
                GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_F8)==1&&(GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_LEFT_CONTROL)==1||GLFW.glfwGetKey(handle,GLFW.GLFW_KEY_RIGHT_CONTROL)==1);
        boolean manual=retry&&!held;held=retry;
        if(manual){
            newPage();since=retryAt=0;attempts=0;
            if(browser!=null)close.run();
            return false;
        }
        // Do not count hidden windows, long frames or time spent in another editor as a failed probe.
        boolean gap=lastCheck!=0&&now-lastCheck>1_500_000_000L;
        lastCheck=now;
        if(gap){
            since=0;
            if(waiting!=null){pendingAt=now;probeAt=0;}
        }
        if(!WebBrowser.ready()||paused())return false;
        if(browser!=null&&loaded&&browser.isTextureReady()&&browser.getTextureIdentifier()!=null){
            if(stalled(browser,now)){
                clearPending();close.run();failed();return false;
            }
            since=retryAt=0;return true;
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
        newPage();
        since = 0;
        retryAt = System.nanoTime() + (1L << Math.min(5, attempts)) * 1_000_000_000L;
        attempts = Math.min(6, attempts + 1);
    }
    boolean canOpen() {
        return !paused() && WebBrowser.ready() && System.nanoTime() >= retryAt;
    }
    boolean starting(){
        return switch(WebRuntime.get().state()){
            case DOWNLOADING,STARTING,IDLE -> true;
            default -> false;
        };
    }
    double progress() {
        return WebRuntime.get().state() == space.webgui.wmc.api.RuntimeState.DOWNLOADING
                && downloadPercent >= 0 ? downloadPercent / 100.0 : -1;
    }
    String phase(){
        return switch(WebRuntime.get().state()){
            case DOWNLOADING -> "正在下载界面引擎" + (downloadPercent < 0 ? "" : " " + downloadPercent + "%");
            case STARTING -> "正在启动界面引擎";
            case FAILED,UNAVAILABLE -> "网页界面不可用 · Ctrl+F8 重试";
            case READY -> paused()?"简洁显示 · Ctrl+F8 恢复网页界面":"正在准备界面资源…";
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
        if(progress<0)return;
        int span=Math.max(1,width-12);
        int b=(int)(span*Math.clamp(progress,0,1));
        ctx.fill(x+6,y+27,x+6+b,y+29,0xff63bafa);
    }
}
