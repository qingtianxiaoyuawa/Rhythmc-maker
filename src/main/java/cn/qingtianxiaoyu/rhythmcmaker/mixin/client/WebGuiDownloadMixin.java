package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import java.io.IOException;
import java.io.InputStream;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import space.webgui.wmc.core.MavenNativeSource;
import space.webgui.wmc.core.NativeArtifact;
import space.webgui.wmc.core.RangeIgnoredException;

/** Two Maven Central endpoints. WebGUI still checks the pinned native size and digest. */
@Mixin(value = MavenNativeSource.class, remap = false)
abstract class WebGuiDownloadMixin {
    @Shadow @Final private String repositoryUrl;
    @Shadow @Final private String jcefVersion;

    @Inject(method = "open", at = @At("HEAD"), cancellable = true, remap = false)
    private void rhythmcMaker$openNative(NativeArtifact artifact, long offset,
                                         CallbackInfoReturnable<InputStream> result) throws IOException {
        if (!MavenNativeSource.CENTRAL.equals(repositoryUrl)) return;
        try {
            MavenNativeSource alternate = new MavenNativeSource("https://repo.maven.apache.org/maven2", jcefVersion);
            result.setReturnValue(alternate.open(artifact, offset));
        } catch (RangeIgnoredException wholeFile) {
            throw wholeFile; // NativeInstaller must restart the partial file using the returned stream.
        } catch (IOException unavailable) {
            if (Thread.currentThread().isInterrupted()) throw unavailable;
            // Fall through to WebGUI's default repo1 connection, preserving the resume offset.
        }
    }
}
