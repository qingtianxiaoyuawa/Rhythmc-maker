package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import land.webgui.server.WebviewServerConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep custom join pages and Maker's own browsers. Only skip WebGUI's bundled tutorial. */
@Mixin(value = WebviewServerConfig.class, remap = false)
abstract class WebGuiStarterHudMixin {
    @Inject(method = "autoHudOnJoin()Z", at = @At("RETURN"), cancellable = true, remap = false)
    private static void rhythmcMaker$skipStarterHud(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ()) return;
        String url = WebviewServerConfig.autoHudUrl().split("[?#]", 2)[0];
        if (!"webgui://hud.html".equals(url) && !"webgui:///hud.html".equals(url)) return;
        Path page = WebviewServerConfig.bundledPagesRoot().resolve("hud.html");
        // The first join can precede extraction of the bundled example.
        if (Files.notExists(page, LinkOption.NOFOLLOW_LINKS)) {
            result.setReturnValue(false);
            return;
        }
        if (!Files.isRegularFile(page, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (Files.size(page) > 4096) return;
            String html = Files.readString(page);
            if (html.isBlank() || html.contains("<title>WebGUI HUD</title>") && html.contains("This overlay is <code>config/webgui/web/hud.html</code>")
                    && html.contains("<kbd>F6</kbd> main menu") && html.contains("<kbd>F12</kbd> developer tools")) {
                result.setReturnValue(false);
            }
        } catch (IOException ignored) {
            // Let WebGUI handle pages that are inaccessible or not UTF-8.
        }
    }
}
