package cn.frkovo.rhythmcmaker.client.render;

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
    private final HudEventQueue events = new HudEventQueue();
    private WebBrowser browser;
    private boolean loaded;
    private int pixelWidth;
    private int pixelHeight;
    private boolean renderScaleConfigured;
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

    public void showToast(String title, String detail) {
        events.toast(title, detail);
    }

    public void notifySaveStatus(String message) {
        if (message == null) return;
        if (message.equals("曲绘已保存")) showToast("保存完成", "曲绘已保存");
        else if (message.equals("谱面信息已保存")) showToast("保存完成", "谱面信息已保存");
        else if (message.equals("谱面信息保存失败") || message.startsWith("保存曲绘失败：")
                || message.startsWith("保存失败：")) showToast("保存失败", "请检查当前谱面并重试");
    }

    public void updateProgress(String title, String detail, int percent) {
        events.progress(EDITOR_OPERATION, title, detail, percent);
    }

    public void finishProgress() {
        events.completeProgress(EDITOR_OPERATION);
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

    public void render(DrawContext context) {
        if (!WebBrowser.ready()) return;
        List<HudEventQueue.Event> snapshot = events.snapshot(loaded);
        if (snapshot.isEmpty() && browser == null) return;

        int screenWidth = context.getScaledWindowWidth();
        int screenHeight = context.getScaledWindowHeight();
        if (screenWidth < 90 || screenHeight < 54) return;
        int scale = Math.max(1, (int) MinecraftClient.getInstance().getWindow().getScaleFactor());
        int margin = Math.max(3, 10 / scale);
        int width = Math.min(screenWidth - 2 * margin, Math.min(360 / scale, Math.max(180 / scale, screenWidth * 2 / 5)));
        int cardHeight = Math.max(1, 74 / scale);
        int visibleCount = Math.min(snapshot.size(), Math.max(1, (screenHeight - 2 * margin) / cardHeight));
        if (visibleCount < snapshot.size()) snapshot = snapshot.subList(0, visibleCount);
        int height = Math.min(screenHeight - 2 * margin, Math.max(1, snapshot.size() * cardHeight));
        if (browser == null) browser = WebBrowser.create(pageUrl(), true);
        if (pixelWidth != width * scale || pixelHeight != height * scale) {
            pixelWidth = width * scale;
            pixelHeight = height * scale;
            browser.resize(pixelWidth, pixelHeight);
            renderScaleConfigured = false;
        }
        if (!renderScaleConfigured && browser.view() != null) {
            browser.setRenderScale(width, height, scale);
            renderScaleConfigured = true;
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
            context.drawTexture(RenderPipelines.GUI_TEXTURED, image, margin, margin,
                    0, 0, width, height, width, height);
        }
    }

    private void close() {
        if (browser != null) browser.close();
        browser = null;
        loaded = false;
        pixelWidth = 0;
        pixelHeight = 0;
        renderScaleConfigured = false;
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
