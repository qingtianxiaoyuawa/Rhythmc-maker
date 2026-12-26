package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.ArrayList;
import java.util.Collection;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** JCEF closes each browser under its map lock. onBeforeClose may re-enter that
 * lock and remove the current browser before the next iteration. Snapshot only
 * the close-all traversal, keeping JCEF's real map and disposal callbacks intact. */
@Mixin(value = CefClient.class, remap = false)
abstract class WebGuiCleanupMixin {
    @ModifyExpressionValue(method = "cleanupBrowser(I)V", require = 0, remap = false,
            at = @At(value = "INVOKE", target = "Ljava/util/HashMap;values()Ljava/util/Collection;"))
    private Collection<CefBrowser> rhythmcMaker$snapshotClosingBrowsers(Collection<CefBrowser> browsers) {
        return new ArrayList<>(browsers);
    }
}
