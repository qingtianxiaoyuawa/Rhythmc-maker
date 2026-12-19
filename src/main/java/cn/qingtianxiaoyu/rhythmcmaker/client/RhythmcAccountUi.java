package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;

import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.GlTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/** One in-memory account shared by the title screen and About. All UI and texture state is client-thread only. */
final class RhythmcAccountUi {
    private static final Identifier AVATAR = Identifier.of("rhythmc_maker", "net/account_avatar");
    private static final int AVATAR_PIXELS = 96;
    private static final int CARD_HEIGHT = 82;
    private static final boolean NET_LOGIN_ENABLED = false;
    private static final String NET_UNAVAILABLE = "RhythMC Net 暂未接入";
    private static final Text TITLE = Text.literal("RhythMC 账户");
    private static Attempt attempt;
    private static RhythmcAccountOAuth.Login login;
    private static NativeImageBackedTexture avatar;
    private static String status = "";

    private static final class Attempt { volatile boolean cancelled; }
    record CardBounds(int x, int y, int width, int height) { }

    static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof TitleScreen)) return;
            var buttons = Screens.getButtons(screen);
            buttons.removeIf(AccountCard.class::isInstance);
            int menuTop = height / 4 + 48;
            int right = width / 2 + 124, top = menuTop;
            for (var widget : buttons) {
                if (widget.visible && widget.getX() < width / 2 + 124 && widget.getRight() > width / 2 - 108
                        && widget.getY() >= height / 4 && widget.getY() <= menuTop + 132) {
                    right = Math.max(right, widget.getRight());
                    if (widget.getWidth() >= 100) top = Math.min(top, widget.getY());
                }
            }
            CardBounds bounds = bounds(width, height, right, top);
            buttons.add(new AccountCard(client, screen, bounds));
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (login != null && System.nanoTime() - login.expiresAtNanos() >= 0) {
                clear(client);
                status = "登录已过期，请重新登录。";
            }
        });
    }

    static CardBounds bounds(int width, int height, int menuRight, int menuTop) {
        int x = menuRight + 12;
        int space = width - x - 10;
        if (space >= 80 && height - menuTop >= CARD_HEIGHT + 10) {
            return new CardBounds(x, menuTop, Math.min(106, space), CARD_HEIGHT);
        }
        // Narrow or high-GUI-scale windows still get a focusable title-screen entry above the menu.
        int w = Math.min(100, Math.max(1, width - 12));
        return new CardBounds(Math.max(0, width - w - 6), 6, w, 20);
    }

    static String name(MinecraftClient client) {
        if (login != null) return login.profile().name();
        return client.player == null ? client.getSession().getUsername() : client.player.getName().getString();
    }

    static String detail() { return login != null ? "ID: " + login.profile().id() : "离线模式"; }

    static void renderPanel(MinecraftClient client) {
        if (!NET_LOGIN_ENABLED) {
            ImGui.textWrapped(NET_UNAVAILABLE + "，当前可继续使用离线模式。");
            ImGui.beginDisabled();
            ImGui.button("登录##rhythmc-account-login");
            ImGui.endDisabled();
            return;
        }
        if (login != null) {
            ImGui.textUnformatted(name(client));
            ImGui.textDisabled(detail());
            if (ImGui.button("退出登录##rhythmc-account-logout")) {
                var previous = login;
                clear(client);
                status = "已退出 RhythMC Maker。浏览器的官网登录不受影响。";
                Thread.startVirtualThread(() -> RhythmcAccountOAuth.revoke(previous));
            }
        } else if (attempt != null) {
            ImGui.textWrapped("请在系统浏览器完成 RhythMC 登录与授权，然后返回游戏。");
            ImGui.textDisabled("若网页提示客户端未注册，请联系 RhythMC 站点管理员。");
            if (ImGui.button("取消登录##rhythmc-account-cancel")) {
                attempt.cancelled = true;
                attempt = null;
                status = "已取消登录。";
            }
        } else {
            ImGui.textWrapped("当前为离线模式，请先登录 RhythMC 账户。");
            ImGui.textWrapped("官网将请求资料、长期登录、作品读取及发布管理权限。当前 Maker 仅使用账户资料，不会读取、发布或修改作品，也不会保存长期会话。");
            if (ImGui.button("登录##rhythmc-account-login")) start(client);
        }
        if (!status.isBlank()) ImGui.textWrapped(status);
    }

    static void renderImGuiAvatar(String name, float size) {
        if (avatar != null && avatar.getGlTexture() instanceof GlTexture image) {
            float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
            ImGui.getWindowDrawList().addImageRounded(image.getGlId(), x, y, x + size, y + size,
                    0, 0, 1, 1, 0xFFFFFFFF, ImGuiRuntime.PANEL_RADIUS);
            ImGui.dummy(size, size);
            return;
        }
        String initial = AboutScreen.avatarInitial(name);
        var label = new ImVec2();
        ImGui.calcTextSize(label, initial);
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + size, y + size, ImGui.getColorU32(ImGuiCol.Button), ImGuiRuntime.PANEL_RADIUS);
        draw.addText(x + (size - label.x) * .5f, y + (size - label.y) * .5f, ImGui.getColorU32(ImGuiCol.Text), initial);
        ImGui.dummy(size, size);
    }

    private static void start(MinecraftClient client) {
        if (!NET_LOGIN_ENABLED || attempt != null || login != null) return;
        Attempt current = new Attempt();
        attempt = current;
        status = "正在等待浏览器授权…";
        Thread.startVirtualThread(() -> {
            try {
                var account = RhythmcAccountOAuth.login(uri -> client.execute(() -> {
                    if (attempt != current) return;
                    try { Util.getOperatingSystem().open(uri); }
                    catch (RuntimeException ignored) {
                        current.cancelled = true;
                        attempt = null;
                        status = "无法打开系统浏览器，请检查系统默认浏览器。";
                    }
                }), () -> current.cancelled);
                client.execute(() -> {
                    if (attempt != current) {
                        Thread.startVirtualThread(() -> RhythmcAccountOAuth.revoke(account));
                        return;
                    }
                    attempt = null;
                    login = account;
                    status = "";
                    Thread.startVirtualThread(() -> fetchAvatar(client, account));
                });
            } catch (IOException | InterruptedException | RuntimeException failure) {
                client.execute(() -> {
                    if (attempt != current) return;
                    attempt = null;
                    status = failure instanceof RhythmcAccountOAuth.Problem ? failure.getMessage()
                            : "无法连接 RhythMC 或读取账户，请稍后重试。";
                });
            }
        });
    }

    private static void fetchAvatar(MinecraftClient client, RhythmcAccountOAuth.Login account) {
        try {
            BufferedImage pixels = readAvatar(RhythmcAccountOAuth.avatar(account.profile().avatarUrl()));
            if (pixels != null) client.execute(() -> {
                if (login != account) return;
                NativeImage nativeImage = new NativeImage(AVATAR_PIXELS, AVATAR_PIXELS, false);
                int side = Math.min(pixels.getWidth(), pixels.getHeight());
                int ox = (pixels.getWidth() - side) / 2, oy = (pixels.getHeight() - side) / 2;
                for (int y = 0; y < AVATAR_PIXELS; y++) for (int x = 0; x < AVATAR_PIXELS; x++) {
                    nativeImage.setColorArgb(x, y, pixels.getRGB(ox + x * side / AVATAR_PIXELS, oy + y * side / AVATAR_PIXELS));
                }
                NativeImageBackedTexture image = null;
                try {
                    image = new NativeImageBackedTexture(() -> "RhythMC account avatar", nativeImage);
                    client.getTextureManager().registerTexture(AVATAR, image);
                    avatar = image;
                } catch (RuntimeException ignored) {
                    if (image == null) nativeImage.close(); else image.close();
                }
            });
        } catch (IOException | InterruptedException | RuntimeException ignored) {
            // Initial remains visible if the profile has no supported public avatar.
        }
    }

    static BufferedImage readAvatar(byte[] bytes) throws IOException {
        if (bytes.length == 0) return null;
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                return width > 0 && height > 0 && width <= 2048 && height <= 2048 ? reader.read(0) : null;
            } finally { reader.dispose(); }
        }
    }

    private static void clear(MinecraftClient client) {
        login = null;
        if (avatar != null) {
            avatar = null;
            client.getTextureManager().destroyTexture(AVATAR);
        }
    }

    private static final class AccountCard extends ClickableWidget {
        private final MinecraftClient client;
        private final Screen parent;
        private String tooltip = "";

        AccountCard(MinecraftClient client, Screen parent, CardBounds bounds) {
            super(bounds.x(), bounds.y(), bounds.width(), bounds.height(), TITLE);
            this.client = client;
            this.parent = parent;
        }

        @Override public void onClick(Click click, boolean doubled) { open(); }
        @Override public boolean keyPressed(KeyInput key) {
            if (!isFocused() || !key.isEnterOrSpace()) return false;
            playDownSound(client.getSoundManager());
            open();
            return true;
        }
        private void open() { client.setScreen(new AboutScreen(parent, true)); }
        @Override protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }

        @Override protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            String name = name(client);
            String action = !NET_LOGIN_ENABLED ? "Net 暂未接入" : login == null ? "登录 RhythMC" : detail();
            String nextTooltip = name + "\n" + (NET_LOGIN_ENABLED ? action : NET_UNAVAILABLE);
            if (!nextTooltip.equals(tooltip)) {
                tooltip = nextTooltip;
                setTooltip(Tooltip.of(Text.literal(tooltip)));
            }

            boolean highlighted = isHovered() || isFocused();
            int edge = highlighted ? 0xFF75BAF2 : 0xFF455C75;
            int surface = highlighted ? 0xFF17273B : 0xFF111C2A;
            int radius = Math.max(2, Math.round((float) ImGuiRuntime.PANEL_RADIUS / client.getWindow().getScaleFactor()));
            PanelBackdrop.rounded(context, x, y, w, h, radius, edge);
            PanelBackdrop.rounded(context, x + 1, y + 1, w - 2, h - 2, radius - 1, surface);
            if (h < CARD_HEIGHT) {
                line(context, NET_LOGIN_ENABLED ? "RhythMC 账户" : action, x + 6, y + (h - client.textRenderer.fontHeight) / 2, w - 12, 0xFFF1F6FF);
                return;
            }

            int size = 20, ax = x + 8, ay = y + 9;
            if (avatar == null) {
                PanelBackdrop.rounded(context, ax, ay, size, size, radius, 0xFF294A69);
                String initial = AboutScreen.avatarInitial(name);
                context.drawText(client.textRenderer, initial, ax + (size - client.textRenderer.getWidth(initial)) / 2,
                        ay + (size - client.textRenderer.fontHeight) / 2, 0xFFF1F6FF, false);
            } else {
                context.drawTexture(RenderPipelines.GUI_TEXTURED, AVATAR, ax, ay, 0, 0, size, size,
                        AVATAR_PIXELS, AVATAR_PIXELS, AVATAR_PIXELS, AVATAR_PIXELS);
            }
            line(context, "RhythMC", ax + size + 6, ay + (size - client.textRenderer.fontHeight) / 2, w - 42, 0xFFBBD3ED);
            context.fill(x + 8, y + 37, x + w - 8, y + 38, 0xFF34475B);
            line(context, name, x + 8, y + 45, w - 16, 0xFFF5F8FF);
            line(context, action, x + 8, y + 61, w - 16, NET_LOGIN_ENABLED && login == null ? 0xFFA9D6FF : 0xFFB7C6D9);
        }

        private void line(DrawContext context, String value, int x, int y, int width, int color) {
            var text = client.textRenderer;
            if (width < text.getWidth("…")) return;
            String shown = text.getWidth(value) <= width ? value : text.trimToWidth(value, width - text.getWidth("…")) + "…";
            context.drawText(text, shown, x, y, color, false);
        }
    }
}
