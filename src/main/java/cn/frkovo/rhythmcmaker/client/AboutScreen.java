package cn.frkovo.rhythmcmaker.client;

import cn.frkovo.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.GlTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

final class AboutScreen extends Screen {
    private static final String[] PAGES = {"版本与更新", "开发者信息", "账户"};
    private static final URI BILIBILI = URI.create("https://space.bilibili.com/3546827443931929");
    private static final URI GITHUB = URI.create("https://github.com/qingtianxiaoyuawa");
    private static final URI RHYTHMC = URI.create("https://rhythmc-wdev.frkovo.uk/profile/82505401?tab=home");
    private static final URI VERSION_SOURCE = URI.create("https://api.github.com/repos/qingtianxiaoyuawa/Rhythmc-maker/contents/gradle.properties?ref=main");
    private static final Pattern VERSION_LINE = Pattern.compile("(?m)^mod_version[ \\t]*=[ \\t]*(\\d+\\.\\d+\\.\\d+)[ \\t]*\\r?$");
    private static final Identifier SUPPORT_QR = Identifier.of("rhythmc_maker", "textures/gui/support_qr.png");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private final String currentVersion = FabricLoader.getInstance().getModContainer("rhythmc_maker")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("未知");
    private final ImInt compactPage = new ImInt();
    private int page;
    private boolean showSupport;
    private boolean checking;
    private String latestVersion;
    private String updateStatus = "";

    AboutScreen() { super(Text.literal("关于")); }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.max(1.0f, Math.min(displayWidth - 24.0f, Math.max(560.0f, displayWidth * .78f)));
            float height = Math.max(1.0f, Math.min(displayHeight - 24.0f, Math.max(360.0f, displayHeight * .78f)));
            ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f, ImGuiCond.Appearing);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Appearing);
            if (ImGui.begin("关于##rhythmc-about", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoDocking)) {
                renderContent(client);
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
            if (client.currentScreen != this) ImGuiRuntime.discardPendingDrawData();
        }
    }

    private void renderContent(MinecraftClient client) {
        String playerName = client.player == null ? client.getSession().getUsername() : client.player.getName().getString();
        float availableWidth = ImGui.getContentRegionAvailX();
        boolean narrow = availableWidth < 450.0f || ImGui.getContentRegionAvailY() < 260.0f;
        if (narrow) {
            compactPage.set(page);
            ImGui.setNextItemWidth(Math.max(1.0f, availableWidth));
            if (ImGui.combo("##about-page", compactPage, PAGES)) page = compactPage.get();
        }
        float footer = narrow ? 52.0f : ImGui.getFrameHeightWithSpacing() + 8.0f;
        float contentHeight = Math.max(1.0f, ImGui.getContentRegionAvailY() - footer);
        if (!narrow) {
            float side = Math.min(210.0f, Math.max(170.0f, availableWidth * .24f));
            if (ImGui.beginChild("##about-nav", side, contentHeight, true)) {
                for (int i = 0; i < PAGES.length; i++) {
                    if (ImGui.selectable(PAGES[i] + "##about-nav-" + i, page == i, 0,
                            Math.max(1.0f, ImGui.getContentRegionAvailX()), 38.0f)) page = i;
                }
                ImGui.setCursorPosY(ImGui.getCursorPosY() + Math.max(0.0f, ImGui.getContentRegionAvailY() - 112.0f));
                ImGui.separator();
                renderProfile(playerName, 64.0f, false);
            }
            ImGui.endChild();
            ImGui.sameLine();
        }
        if (ImGui.beginChild("##about-content", Math.max(1.0f, ImGui.getContentRegionAvailX()), contentHeight, true)) {
            ImGui.textUnformatted(PAGES[page]);
            ImGui.separator();
            switch (page) {
                case 0 -> renderVersions(client);
                case 1 -> renderDeveloper(client);
                case 2 -> ImGui.textWrapped("当前为离线模式。账户登录、头像与个人资料设置将在后续版本接入。");
                default -> { }
            }
        }
        ImGui.endChild();
        if (narrow) {
            renderProfile(playerName, 34.0f, true);
            ImGui.sameLine();
        } else {
            ImGui.separator();
        }
        if (ImGui.button("关闭##about-close")) close();
    }

    private static void renderProfile(String name, float size, boolean compact) {
        String initial = avatarInitial(name);
        var labelSize = new ImVec2();
        ImGui.calcTextSize(labelSize, initial);
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + size, y + size, ImGui.getColorU32(ImGuiCol.Button), 8.0f);
        draw.addText(x + (size - labelSize.x) * .5f, y + (size - labelSize.y) * .5f, ImGui.getColorU32(ImGuiCol.Text), initial);
        ImGui.dummy(size, size);
        if (compact) ImGui.sameLine();
        if (compact) {
            float width = Math.max(1.0f, ImGui.getContentRegionAvailX() - 74.0f);
            if (ImGui.beginChild("##about-profile-name", width, size, false, ImGuiWindowFlags.NoScrollbar)) ImGui.textUnformatted(name);
            ImGui.endChild();
        } else {
            ImGui.textWrapped(name);
            ImGui.textDisabled("离线模式");
        }
    }

    static String avatarInitial(String name) {
        String value = name == null ? "" : name.strip();
        if (value.isEmpty()) return "?";
        int codePoint = value.codePoints().filter(Character::isLetter).findFirst().orElse(value.codePointAt(0));
        return new String(Character.toChars(Character.toUpperCase(codePoint)));
    }

    private void renderVersions(MinecraftClient client) {
        ImGui.textUnformatted("当前版本    " + currentVersion);
        ImGui.spacing();
        ImGui.textUnformatted("最新版本    " + (latestVersion == null ? "尚未检查" : latestVersion));
        ImGui.sameLine();
        boolean wasChecking = checking;
        if (wasChecking) ImGui.beginDisabled();
        if (ImGui.button("检查更新##about-check")) checkVersion(client);
        if (wasChecking) ImGui.endDisabled();
        if (!updateStatus.isBlank()) ImGui.textWrapped(updateStatus);
        ImGui.textDisabled("最新版本以 GitHub main 分支为准。");
    }

    private void checkVersion(MinecraftClient client) {
        checking = true;
        updateStatus = "正在检查…";
        var request = HttpRequest.newBuilder(VERSION_SOURCE)
                .header("Accept", "application/vnd.github.raw+json")
                .timeout(Duration.ofSeconds(12)).build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, failure) -> client.execute(() -> {
            checking = false;
            if (failure != null || response.statusCode() != 200) {
                updateStatus = "检查失败，请检查网络后重试。";
                return;
            }
            var version = VERSION_LINE.matcher(response.body());
            if (!version.find()) {
                updateStatus = "无法读取远端版本，请稍后重试。";
                return;
            }
            latestVersion = version.group(1);
            try {
                int comparison = Version.parse(currentVersion).compareTo(Version.parse(latestVersion));
                updateStatus = comparison < 0 ? "发现新版本。" : comparison == 0 ? "当前已是最新版本。" : "当前版本高于 GitHub 主分支版本。";
            } catch (VersionParsingException ignored) {
                updateStatus = "已读取远端版本，当前版本无法比较。";
            }
        }));
    }

    private void renderDeveloper(MinecraftClient client) {
        ImGui.textUnformatted("开发者    qingtianxiaoyu_1");
        ImGui.spacing();
        linkRow("B 站", BILIBILI);
        linkRow("GitHub", GITHUB);
        linkRow("RhythMC", RHYTHMC);
        ImGui.textUnformatted("赞赏码");
        ImGui.sameLine(106.0f);
        if (ImGui.button((showSupport ? "收起" : "点击打开") + "##about-support")) showSupport = !showSupport;
        if (showSupport) {
            ImGui.spacing();
            var texture = client.getTextureManager().getTexture(SUPPORT_QR).getGlTexture();
            if (texture instanceof GlTexture image) {
                float size = Math.max(1.0f, Math.min(360.0f, ImGui.getContentRegionAvailX()));
                ImGui.image(image.getGlId(), size, size);
            } else {
                ImGui.textWrapped("当前渲染环境无法显示赞赏码。");
            }
        }
    }

    private void linkRow(String label, URI uri) {
        ImGui.textUnformatted(label);
        ImGui.sameLine(106.0f);
        if (ImGui.button("点击打开##about-link-" + label)) ConfirmLinkScreen.open(this, uri);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }
    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) close();
        return true;
    }
    @Override public boolean charTyped(CharInput input) { return true; }
    @Override public void removed() { ImGuiRuntime.discardPendingDrawData(); }
}
