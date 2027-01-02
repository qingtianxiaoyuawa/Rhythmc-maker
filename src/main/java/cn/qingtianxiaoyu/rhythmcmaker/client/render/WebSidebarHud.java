package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import land.webgui.browser.WebBrowser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;

public final class WebSidebarHud {
    private static final Gson JSON = new Gson();
    private static final String RESOURCE = "/assets/rhythmc_maker/textures/gui/sidebar.html";
    private static final String DATA_PREFIX = "data:text/html;base64,";
    private WebBrowser browser;
    private final HudReadiness readiness=new HudReadiness();
    private boolean loaded;
    private int pixelWidth;
    private int pixelHeight;
    private Content sentContent;
    private String sentIdentity;
    // Keep the region texture at its original height until the CSS exit transition has painted.
    private static final long EXIT_NANOS = 180_000_000L;
    private long exitUntil;
    private boolean sentExit;

    public record Region(boolean scene, boolean stamp, boolean outside, int distance, String target,
                         String a, String b, int selected, String key, String rule, String feedback, String sneak, boolean singlePoint) {}

    public record Content(String status, String currentTime, String totalTime,
                          double progress, String[] details, boolean hubContent, String editingTrack, Region region) {
        public Content {
            progress = Double.isFinite(progress) ? Math.clamp(progress, 0.0, 1.0) : 0.0;
        }
    }

    public void register() {
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> HudReadiness.onClientStarted());
        WebBrowser.addListener(new WebBrowser.Listener() {
            @Override public void onLoadStart(WebBrowser source,String url){
                MinecraftClient.getInstance().execute(()->{if(source==browser){readiness.newPage();loaded=false;sentContent=null;}});
            }
            @Override
            public void onLoadEnd(WebBrowser source, String url, int status) {
                MinecraftClient.getInstance().execute(() -> {
                    if (source == browser && url.startsWith(DATA_PREFIX)) {
                        sentContent = null;
                        loaded = true;
                    }
                });
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(()->{close();readiness.reset();}));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> close());
    }

    public boolean regionExiting() {
        return exitUntil != 0 && System.nanoTime() < exitUntil;
    }

    /** A null content means the scene has no ordinary sidebar to restore. */
    public void render(DrawContext context, String identity, Content content) {
        boolean exiting = false;
        if (content != null && content.region() != null) {
            exitUntil = 0;
        } else if (sentContent != null && sentContent.region() != null) {
            if (exitUntil == 0) exitUntil = System.nanoTime() + EXIT_NANOS;
            if (regionExiting()) {
                content = sentContent;
                identity = sentIdentity;
                exiting = true;
            } else {
                sentContent = null;
                exitUntil = 0;
            }
        }
        if (content == null) return;

        int screenWidth = context.getScaledWindowWidth();
        int screenHeight = context.getScaledWindowHeight();
        if (screenWidth < 72 || screenHeight < 48) return;

        int scale = Math.max(1, (int) MinecraftClient.getInstance().getWindow().getScaleFactor());
        int margin = Math.max(2, 10 / scale);
        int width = width(screenWidth, scale, margin);
        int height = Math.min(screenHeight - 2 * margin, viewportHeight(content.hubContent(), !content.editingTrack().isEmpty(), scale, content.region()!=null));
        boolean ready=readiness.ready(browser,loaded,this::close);
        if(!ready||readiness.fallback()){
            if(!WebBrowser.ready()&&readiness.starting()){
                HudReadiness.card(context,margin,Math.min(screenWidth-2*margin,Math.max(156,width)),margin,
                        content.status(),readiness.phase(),readiness.progress());
            }else nativeSidebar(context,content,width,height,margin);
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
            sentIdentity = null;
        }
        if (!loaded || !browser.isTextureReady()) return;
        if (exiting != sentExit || !Objects.equals(identity, sentIdentity) || !sameContent(content, sentContent)) {
            String state = JSON.toJson(content) + "," + JSON.toJson(identity) + "," + exiting;
            readiness.send(browser,"window.rhythmcHud?.(" + state + ");", "rhythmc-sidebar.js");
            sentContent = content;
            sentIdentity = identity;
            sentExit = exiting;
        }
        var image = browser.getTextureIdentifier();
        if (ready && !readiness.fallback() && image != null) {
            // WebGUI uploads Chromium's physical pixels; DrawContext places the quad in GUI units.
            context.drawTexture(RenderPipelines.GUI_TEXTURED, image, screenWidth - width - margin, margin,
                    0, 0, width, height, width, height);
        }
    }

    private static void nativeSidebar(DrawContext context,Content c,int width,int height,int margin){
        var font=MinecraftClient.getInstance().textRenderer;
        var region=c.region();
        String title=region==null?c.status()+"  "+c.currentTime()+" / "+c.totalTime()
                :"区域编辑器 · "+region.distance()+" 格";
        String[] lines=region==null?c.details():new String[]{region.target(),region.feedback(),
                region.singlePoint()?region.a():region.a()+"  "+region.b(),region.rule(),region.key(),region.sneak()};
        int x=context.getScaledWindowWidth()-margin-width;
        int line=font.fontHeight+2;
        int bottom=margin+height;
        context.fill(x,margin,x+width,bottom,0xef122235);
        context.drawTextWithShadow(font,font.trimToWidth(title,width-10),x+5,margin+3,0xffe7f0fb);
        int y=margin+line+3;
        if(region==null&&!c.editingTrack().isEmpty()&&y+line<=bottom){
            context.drawTextWithShadow(font,font.trimToWidth(c.editingTrack(),width-10),x+5,y,0xff9fcbef);
            y+=line;
        }
        if(lines!=null)for(String value:lines){
            if(y+line>bottom-2)break;
            if(value==null||value.isBlank())continue;
            context.drawTextWithShadow(font,font.trimToWidth(value,width-10),x+5,y,0xff9fcbef);
            y+=line;
        }
        context.fill(x,bottom-2,x+(int)(width*c.progress()),bottom,0xff63bafa);
    }

    static int width(int screenWidth, int scale, int margin) {
        return Math.min(screenWidth - 2 * margin, Math.min(360 / scale, Math.max(180 / scale, screenWidth * 2 / 5)));
    }

    /** Left edge of the right-aligned sidebar in ImGui window coordinates. */
    public static float regionLeft(float displayWidth) {
        var window = MinecraftClient.getInstance().getWindow();
        int scale = Math.max(1, (int) window.getScaleFactor());
        int margin = Math.max(2, 10 / scale);
        int guiWidth = Math.max(1, window.getScaledWidth());
        return displayWidth * (guiWidth - margin - width(guiWidth, scale, margin)) / guiWidth;
    }

    public static int viewportHeight(boolean hubContent, boolean hasEditingTrack, int scale, boolean region) {
        if(region)return Math.ceilDiv(244,scale);
        return (hubContent ? 200 : hasEditingTrack ? 156 : 126) / scale;
    }

    private static boolean sameContent(Content a, Content b) {
        return b != null && a.progress() == b.progress() && a.hubContent() == b.hubContent()
                && a.status().equals(b.status()) && a.currentTime().equals(b.currentTime())
                && a.totalTime().equals(b.totalTime()) && a.editingTrack().equals(b.editingTrack())
                && Arrays.equals(a.details(), b.details()) && Objects.equals(a.region(),b.region());
    }

    private void close() {
        if (browser != null) browser.close();
        browser = null;
        loaded = false;
        pixelWidth = 0;
        pixelHeight = 0;
        sentContent = null;
        sentIdentity = null;
        sentExit = false;
        exitUntil = 0;
    }

    private static String pageUrl() {
        try (var page = WebSidebarHud.class.getResourceAsStream(RESOURCE)) {
            if (page == null) throw new IOException("Missing " + RESOURCE);
            return DATA_PREFIX + Base64.getEncoder().encodeToString(page.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
