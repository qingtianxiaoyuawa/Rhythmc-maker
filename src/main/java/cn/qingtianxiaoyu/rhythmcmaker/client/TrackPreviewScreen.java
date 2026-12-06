package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;

/** A raw world view following the current track's untransformed judgement line. */
interface TrackPreviewScreen {
    double idleCameraBeat();
    Vec3d cameraPosition(double beat);
    float previewFov();
    void presentPreview(MinecraftClient client);
}
