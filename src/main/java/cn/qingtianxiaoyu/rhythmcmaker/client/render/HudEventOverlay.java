package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.client.RhythmcMakerClient;
import com.google.gson.Gson;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.List;
import land.webgui.browser.WebBrowser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;

public final class HudEventOverlay {
    private static final HudEventOverlay INSTANCE = new HudEventOverlay();
    private static final Gson JSON = new Gson();
    private static final String RESOURCE = "/assets/rhythmc_maker/textures/gui/events.html";
    private static final String DATA_PREFIX = "data:text/html;base64,";
    private static final String EDITOR_OPERATION = "editor-operation";
    private static final String CHART_ENTRY = "chart-entry";
    private static final int CARD_ROW_PIXELS = 74;
    private static final int STACK_PADDING_PIXELS = 4;
    private final HudEventQueue events = new HudEventQueue();
    private HudEventQueue.Event guide;
    private long guideId, guideStart;
    private boolean guideInEditor;
    private WebBrowser browser;
    private final HudReadiness readiness=new HudReadiness();
    private boolean loaded;
    private int pixelWidth;
    private int pixelHeight;
    private List<HudEventQueue.Event> sentEvents = List.of();

    private HudEventOverlay() { }

    public static HudEventOverlay getInstance() {
        return INSTANCE;
    }

    public void register() {
        WebBrowser.addListener(new WebBrowser.Listener() {
            @Override public void onLoadStart(WebBrowser source,String url){
                MinecraftClient.getInstance().execute(()->{if(source==browser){readiness.newPage();loaded=false;sentEvents=List.of();}});
            }
            @Override
            public void onLoadEnd(WebBrowser source, String url, int status) {
                MinecraftClient.getInstance().execute(() -> {
                    if (source == browser && url.startsWith(DATA_PREFIX)) {
                        sentEvents = List.of();
                        loaded = true;
                    }
                });
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            events.clear();
            guide = null;
            close();readiness.reset();
        }));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            events.clear();
            close();
        });
    }

    private static boolean timelineOpen() {
        return RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen);
    }

    public void showToast(String title, String detail) {
        if(timelineOpen())editorNotice(title,detail);else events.toast(title, detail);
    }

    public void editorNotice(String title,String detail) {
        guideInEditor=true;
        guideStart=System.nanoTime();
        guide=new HudEventQueue.Event(--guideId,title,detail,-1,false);
    }
    public void guideChanged(boolean shown, boolean editor) {
        guideInEditor = editor;
        guideStart = System.nanoTime();
        guide = new HudEventQueue.Event(--guideId,shown ? "轨道轮廓已显示" : "轨道轮廓已隐藏",
                shown ? "再按 X 隐藏轨道轮廓" : "按 X 重新显示轨道轮廓",-1,false);
    }

    private List<HudEventQueue.Event> withGuide(List<HudEventQueue.Event> items, boolean editor) {
        if (guide == null) return items;
        long age = System.nanoTime()-guideStart;
        if (age>=1_860_000_000L || guideInEditor != editor) {
            guide = null;
            return items;
        }
        if (age>=1_600_000_000L && !guide.exiting())
            guide = new HudEventQueue.Event(guide.id(),guide.title(),guide.detail(),-1,true);
        var result = new java.util.ArrayList<HudEventQueue.Event>(items.size()+1);
        result.add(guide);
        result.addAll(items);
        return result;
    }

    /** Timeline screens hide the regular HUD. Reuse the same WebGUI texture inside the stage. */
    private int guideFrame=-1;
    void timelineNotice(){
        if(guide==null||!guideInEditor||!timelineOpen()||guideFrame==imgui.ImGui.getFrameCount())return;
        float width=imgui.ImGui.getIO().getDisplaySizeX();
        float w=Math.min(244,width-16);
        if(w>=140)paintNotice(width-w-8,12,w,78,true);
    }
    public void renderGuide(EffectPreviewViewport view) {
        if (guide == null || view.width()<170 || view.height()<126) return;
        float w = Math.min(244,view.width()-16);
        paintNotice(view.right()-w-6,view.top()+46,w,78,false);
    }
    private void paintNotice(float x,float y,float w,float h,boolean foreground){
        var snapshot=withGuide(List.of(),true);
        if(snapshot.isEmpty())return;
        guideFrame=imgui.ImGui.getFrameCount();
        var draw=foreground?imgui.ImGui.getForegroundDrawList():imgui.ImGui.getBackgroundDrawList();
        boolean ready=readiness.ready(browser,loaded,this::close);
        if (!ready||readiness.fallback()) {
            openBrowser();
            if(browser!=null&&WebBrowser.ready()&&(pixelWidth!=(int)w||pixelHeight!=(int)h)){
                browser.resize((int)w,(int)h);pixelWidth=(int)w;pixelHeight=(int)h;sentEvents=null;
            }
            draw.pushClipRect(x,y,x+w,y+h,true);
            draw.addRectFilled(x,y,x+w,y+52,0xf2261d17,6);
            draw.addText(x+10,y+6,0xffffdc8e,snapshot.getFirst().title());
            draw.addText(x+10,y+28,0xffeee2d6,snapshot.getFirst().detail());
            draw.popClipRect();
            if(ready)updateTexture(snapshot,(int)w,(int)h);
            return;
        }
        var image = updateTexture(snapshot,(int)w,(int)h);
        if (image == null) return;
        var texture = MinecraftClient.getInstance().getTextureManager().getTexture(image).getGlTexture();
        if (texture instanceof net.minecraft.client.texture.GlTexture gl && !gl.isClosed())
            draw.addImage(gl.getGlId(),x,y,x+w,y+h,0,0,1,1);
    }

    private void openBrowser() {
        if(browser==null&&readiness.canOpen()){
            try {browser=WebBrowser.create(pageUrl(),true);}
            catch(RuntimeException unavailable){readiness.failed();}
        }
    }

    public void notifySaveStatus(String message) {
        if (message == null) return;
        if (message.equals("曲绘已保存")) showToast("保存完成", "曲绘已保存");
        else if (message.equals("谱面信息已保存")) showToast("保存完成", "谱面信息已保存");
        else if (message.equals("谱面信息保存失败") || message.startsWith("保存曲绘失败：")
                || message.startsWith("保存失败：")) showToast("保存失败", "请检查当前谱面并重试");
    }

    public void updateProgress(String title, String detail, int percent) {
        updateTrackedProgress(EDITOR_OPERATION, title, detail, percent);
    }

    public void finishProgress() {
        if (timelineOpen()) events.cancelProgress(EDITOR_OPERATION); else events.completeProgress(EDITOR_OPERATION);
    }

    public void trackState(String key, boolean wasBusy, String previousMessage, boolean busy, int percent, String message) {
        TrackHudFeedback.apply(events, key, timelineOpen(), wasBusy, previousMessage, busy, percent, message);
    }

    public void cancelTrackedProgress(String key) { events.cancelProgress(key); }

    public void updateTrackedProgress(String key, String title, String detail, int percent) {
        if (!timelineOpen()) events.progress(key, title, detail, percent);
    }

    public void finishTrackedProgress(String key, String title, String detail, boolean success) {
        if (timelineOpen()) { events.cancelProgress(key); return; }
        if (success) events.completeProgress(key, title, detail);
        else {
            events.cancelProgress(key);
            events.toast(title, detail);
        }
    }

    public void updateChartEntry(String title, String detail, int percent) {
        events.progress(CHART_ENTRY, title, detail, percent);
    }

    public void finishChartEntry(String title, String detail) {
        events.completeProgress(CHART_ENTRY, title, detail);
    }

    public void cancelChartEntry(String detail) {
        events.cancelProgress(CHART_ENTRY);
        events.toast("进入谱面失败", detail);
    }

    public void render(DrawContext context, int sidebarHeight) {
        if (RhythmcMakerClient.isTimelineEditor(MinecraftClient.getInstance().currentScreen)) return;
        List<HudEventQueue.Event> snapshot = withGuide(events.snapshot(true),false);
        if (snapshot.isEmpty() && browser == null) {
            readiness.ready(null,false,this::close);
            return;
        }

        int screenWidth = context.getScaledWindowWidth();
        int screenHeight = context.getScaledWindowHeight();
        if (screenWidth < 90 || screenHeight < 54) return;
        int scale = Math.max(1, (int) MinecraftClient.getInstance().getWindow().getScaleFactor());
        int margin = Math.max(2, 10 / scale);
        int width = WebSidebarHud.width(screenWidth, scale, margin);
        int top = margin + sidebarHeight;
        int rows = Math.min(HudEventQueue.MAX_EVENTS,
                ((screenHeight - top - margin) * scale - STACK_PADDING_PIXELS) / CARD_ROW_PIXELS);
        if (rows < 1) return;
        // Keep the browser viewport unchanged when the number of events changes.
        int height = Math.ceilDiv(rows * CARD_ROW_PIXELS + STACK_PADDING_PIXELS, scale);
        if (rows < snapshot.size()) snapshot = snapshot.subList(0, rows);
        boolean ready=readiness.ready(browser,loaded,this::close);
        if(!ready||readiness.fallback()){
            int y=top;
            for(var event:snapshot){
                if(y+30>screenHeight)break;
                HudReadiness.card(context,y,Math.min(screenWidth-2*margin,Math.max(156,width)),margin,
                        event.title(),event.detail(),event.progress()/100d);y+=32;
            }
            openBrowser();
            if(browser==null||!WebBrowser.ready())return;
        }
        var image = updateTexture(snapshot,width*scale,height*scale);
        if (ready && !readiness.fallback() && image != null) {
            context.drawTexture(RenderPipelines.GUI_TEXTURED, image, screenWidth - width - margin, top,
                    0, 0, width, height, width, height);
        }
    }

    private net.minecraft.util.Identifier updateTexture(List<HudEventQueue.Event> snapshot,int width,int height) {
        if (pixelWidth != width || pixelHeight != height) {
            pixelWidth = width;
            pixelHeight = height;
            browser.resize(pixelWidth, pixelHeight);
            sentEvents = null;
        }
        if (!loaded || !browser.isTextureReady()) return null;
        if (!snapshot.equals(sentEvents)) {
            readiness.send(browser,"window.rhythmcEvents?.(" + JSON.toJson(snapshot) + ");",
                    "rhythmc-events.js");
            sentEvents = snapshot;
        }
        return snapshot.isEmpty() ? null : browser.getTextureIdentifier();
    }

    private void close() {
        if (browser != null) browser.close();
        browser = null;
        loaded = false;
        pixelWidth = 0;
        pixelHeight = 0;
        sentEvents = List.of();
    }

    private static String pageUrl() {
        try (var page = HudEventOverlay.class.getResourceAsStream(RESOURCE)) {
            if (page == null) throw new IOException("Missing " + RESOURCE);
            return DATA_PREFIX + Base64.getEncoder().encodeToString(page.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
