package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;
import com.google.gson.Gson;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

final class TrackEditorClient {
    private static final Gson JSON = new Gson();
    private static final String PROGRESS = "track-switch";
    static TrackEditorPackets.State state;
    static List<ChartManifest.Track> tracks = List.of();
    private static long nextFetch;
    private static long pendingUntil;

    private TrackEditorClient() {}

    static boolean busy() {
        return System.nanoTime() < pendingUntil || state != null && (state.busy() || state.rebuilding());
    }

    static boolean matches(MinecraftClient client, String chart) {
        return client.world != null && client.world.getRegistryKey().getValue().getPath()
                .equals(ChartDimensionManager.stableDimensionId(chart));
    }

    static void tick(MinecraftClient client) {
        if (state != null && !matches(client, state.chart())) clear();
        if (!RhythmcMakerClient.canEditTracks(client)) return;
        if ((state == null || tracks.isEmpty()) && System.nanoTime() >= nextFetch) fetch();
    }

    static void receive(MinecraftClient client, TrackEditorPackets.State packet) {
        if (!matches(client, packet.chart())) return;
        var previous = state;
        boolean switching = previous != null && previous.busy() && previous.progress() >= 0;
        boolean sidebarChanged = previous == null || previous.active() != packet.active()
                || previous.revision() != packet.revision() || previous.divisions() != packet.divisions();
        if (!packet.document().isEmpty()) {
            var decoded = JSON.fromJson(packet.document(), ChartManifest.Track[].class);
            tracks = decoded == null ? List.of() : Arrays.stream(decoded).filter(java.util.Objects::nonNull).toList();
        }
        boolean layoutFinished = !packet.rebuilding() && (state == null || state.rebuilding() || state.divisions() != packet.divisions());
        state = packet;
        if ((packet.rebuilding() || packet.busy()) && client.currentScreen instanceof TrackPreviewScreen) RhythmcMakerClient.stopEffectEditorPreview();
        var chart = ClientChartAccess.activeChart();
        if (layoutFinished && chart != null && packet.chart().equals(chart.id) && chart.divisionsPerBeat != packet.divisions()) {
            ClientChartAccess.applyLocalLayout(cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout.of(
                    chart.laneCount, packet.divisions(), chart.trackHeight));
        }
        if (sidebarChanged) RhythmcMakerClient.requestSidebarRefresh();
        pendingUntil = 0;
        if (!tracks.isEmpty()) nextFetch = 0;
        var hud = HudEventOverlay.getInstance();
        if (packet.busy() && packet.progress() >= 0) {
            hud.updateTrackedProgress(PROGRESS, "切换轨道", packet.message(), packet.progress());
        } else if (switching && !packet.message().isBlank()) {
            hud.finishTrackedProgress(PROGRESS, packet.progress() == 100 ? "轨道切换完成" : "轨道切换失败",
                    packet.message(), packet.progress() == 100);
        } else if (!packet.message().isBlank()) {
            hud.showToast(packet.progress() < 0 ? "轨道操作未完成" : "轨道编辑器", packet.message());
        }
    }

    static String activeLabel(ChartManifest chart) {
        if (state != null && state.chart().equals(chart.id)) {
            for (var track : tracks) if (track.id == state.active()) return cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.label(track);
            return "Track " + state.active();
        }
        var rules = cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.find(chart,
                cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.active(chart));
        return rules == null ? "Track 0" : cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.label(rules);
    }

    static void clear() {
        state = null;
        tracks = List.of();
        nextFetch = 0;
        pendingUntil = 0;
        HudEventOverlay.getInstance().cancelTrackedProgress(PROGRESS);
    }

    static void fetch() {
        if (!ClientPlayNetworking.canSend(TrackEditorPackets.Request.ID)) return;
        nextFetch = System.nanoTime() + 5_000_000_000L;
        ClientPlayNetworking.send(new TrackEditorPackets.Request(TrackEditorPackets.Action.FETCH, "", 0, 0, ""));
    }

    static boolean send(TrackEditorPackets.Action action, int track, Object draft) {
        if (busy() || state == null || !ClientPlayNetworking.canSend(TrackEditorPackets.Request.ID)) return false;
        String document = draft == null ? "" : JSON.toJson(draft);
        if (document.length() > TrackEditorPackets.MAX_DOCUMENT) throw new IllegalArgumentException("轨道事件数据过大");
        pendingUntil = System.nanoTime() + (action == TrackEditorPackets.Action.UPDATE ? 30_000_000_000L : 10_000_000_000L);
        ClientPlayNetworking.send(new TrackEditorPackets.Request(action, state.chart(), state.revision(), track, document));
        return true;
    }
}
