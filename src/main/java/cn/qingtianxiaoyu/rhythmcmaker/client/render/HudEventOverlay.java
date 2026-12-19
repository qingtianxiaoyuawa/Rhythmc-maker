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
            close();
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
        if (!timelineOpen()) events.toast(title, detail);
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
        List<HudEventQueue.Event> snapshot = events.snapshot(true);
        if (snapshot.isEmpty() && browser == null) return;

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
        if(!readiness.ready(browser,loaded,this::close)){
            int y=top;
            for(var event:snapshot){
                if(y+30>screenHeight)break;
                HudReadiness.card(context,y,Math.min(screenWidth-2*margin,Math.max(156,width)),margin,
                        event.title(),event.detail(),event.progress()/100d);y+=32;
            }
            if(browser==null&&readiness.canOpen()){
                try {browser=WebBrowser.create(pageUrl(),true);}
                catch(RuntimeException unavailable){readiness.failed();}
            }
            if(browser==null||!WebBrowser.ready())return;
        }
        if (pixelWidth != width * scale || pixelHeight != height * scale) {
            pixelWidth = width * scale;
            pixelHeight = height * scale;
            browser.resize(pixelWidth, pixelHeight);
        }
        if (!loaded || !browser.isTextureReady()) return;
        if (!snapshot.equals(sentEvents)) {
            browser.executeJavaScript("window.rhythmcEvents?.(" + JSON.toJson(snapshot) + ");",
                    "rhythmc-events.js", 1);
            sentEvents = snapshot;
        }
        if (snapshot.isEmpty()) return;
        var image = browser.getTextureIdentifier();
        if (image != null) {
            context.drawTexture(RenderPipelines.GUI_TEXTURED, image, screenWidth - width - margin, top,
                    0, 0, width, height, width, height);
        }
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
