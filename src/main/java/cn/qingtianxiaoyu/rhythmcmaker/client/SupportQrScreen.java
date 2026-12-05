package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.GlTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

final class SupportQrScreen extends Screen {
    private static final Identifier SUPPORT_QR = Identifier.of("rhythmc_maker", "textures/gui/support_qr.png");
    private final Screen parent;

    SupportQrScreen(Screen parent) {
        super(Text.literal("赞赏码"));
        this.parent = parent;
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.max(1.0f, Math.min(520.0f, displayWidth - 24.0f));
            float height = Math.max(1.0f, Math.min(width + 76.0f, displayHeight - 24.0f));
            ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f);
            ImGui.setNextWindowSize(width, height);
            if (ImGui.begin("赞赏码##rhythmc-support-qr", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoDocking)) {
                ImGui.textWrapped("请使用手机扫描赞赏码。");
                ImGui.separator();
                var texture = client.getTextureManager().getTexture(SUPPORT_QR).getGlTexture();
                if (texture instanceof GlTexture image) {
                    float availableWidth = ImGui.getContentRegionAvailX();
                    float availableHeight = ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing() - 8.0f;
                    float size = Math.max(1.0f, Math.min(availableWidth, availableHeight));
                    ImGui.setCursorPosX(ImGui.getCursorPosX() + Math.max(0.0f, (availableWidth - size) * .5f));
                    ImGui.image(image.getGlId(), size, size);
                } else {
                    ImGui.textWrapped("当前渲染环境无法显示赞赏码。");
                }
                ImGui.separator();
                if (ImGui.button((parent == null ? "关闭" : "返回") + "##support-qr-close")) close();
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
            if (client.currentScreen != this) ImGuiRuntime.discardPendingDrawData();
        }
    }

    @Override public void close() { MinecraftClient.getInstance().setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }
    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) close();
        return true;
    }
    @Override public boolean charTyped(CharInput input) { return true; }
    @Override public void removed() { ImGuiRuntime.discardPendingDrawData(); }
}
