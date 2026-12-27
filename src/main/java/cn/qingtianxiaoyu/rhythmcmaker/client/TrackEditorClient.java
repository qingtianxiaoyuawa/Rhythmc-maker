package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;

import com.google.gson.Gson;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

import java.util.Arrays;
import java.util.List;

final class TrackEditorClient {
    private static final Gson JSON = new Gson();
    private static final String PROGRESS = "track-switch";
    static TrackEditorPackets.State state;
    static List<ChartManifest.Track> tracks = List.of();
    static List<ChartManifest.BpmEvent> tempos = List.of();
    static int tempoRevision = -1;
    static boolean startOverride;
    static long tempoEpoch;
    private static String tempoChartId;

    static void receiveTempo(MinecraftClient client, TrackEditorPackets.Tempo packet) {
        if (!matches(client, packet.chart())) return;
        if (applyTempo(packet, ClientChartAccess.activeChart())
                && client.currentScreen instanceof TrackPreviewScreen
                && RhythmcMakerClient.isEffectEditorPreviewPrepared())
            RhythmcMakerClient.stopEffectEditorPreview();
    }

    static boolean applyTempo(TrackEditorPackets.Tempo packet, ChartManifest chart) {
        if (packet.chart().equals(tempoChartId) && packet.revision() < tempoRevision) return false;
        var values =
                packet.points().isEmpty()
                        ? null
                        : JSON.fromJson(packet.points(), ChartManifest.BpmEvent[].class);
        var next =
                values == null
                        ? List.<ChartManifest.BpmEvent>of()
                        : List.copyOf(Arrays.asList(values));
        boolean changed =
                !packet.chart().equals(tempoChartId)
                        || startOverride != packet.startOverride()
                        || tempos.size() != next.size();
        if (!changed)
            for (int i = 0; i < next.size(); i++)
                if (tempos.get(i).beat != next.get(i).beat
                        || tempos.get(i).bpm != next.get(i).bpm) {
                    changed = true;
                    break;
                }
        if (changed) { tempoEpoch++; ClientChartAccess.invalidateTempoRead(); }
        tempos = next;
        tempoRevision = packet.revision();
        startOverride = packet.startOverride();
        tempoChartId = packet.chart();
        if (chart != null && packet.chart().equals(chart.id) && !tempos.isEmpty()) {
            if(changed&&chart.bpm>0){
                double sec=ChartTiming.prepare(chart).beatToSeconds(chart.playbackStart(chart.selectedStartBeat));
                double beat=ChartTiming.prepare(tempos,packet.baseBpm()).secondsToBeat(sec);
                chart.preciseStartBeat=Math.clamp((int)Math.round(beat)+1,1,Math.max(1,packet.count()))==packet.start()
                        &&Math.abs(beat-(packet.start()-1d))>1e-9?beat:null;
            }else if(chart.selectedStartBeat!=packet.start())chart.preciseStartBeat=null;
            chart.bpms = new java.util.ArrayList<>(tempos);
            chart.bpm = packet.baseBpm();
            chart.editorBpmAtStart = startOverride;
            chart.totalBeats = packet.end();
            chart.beatCount = packet.count();
            chart.trackLength = packet.length();
            chart.selectedStartBeat = packet.start();
        }
        return changed;
    }

    private static long nextFetch;
    private static long pendingUntil;

    private TrackEditorClient() {}

    static boolean busy() {
        return System.nanoTime() < pendingUntil || state != null && (state.busy() || state.rebuilding());
    }

    static boolean matches(MinecraftClient client, String chart) {
        return client.world != null && ChartDimensionManager.matchesEditorView(client.world.getRegistryKey(), chart,
                RhythmcMakerClient.confirmedEditorChartId());
    }

    static void tick(MinecraftClient client) {
        if (state != null && !matches(client, state.chart())) clear();
        if (!RhythmcMakerClient.canEditTracks(client)) return;
        if ((state == null || tracks.isEmpty()) && System.nanoTime() >= nextFetch) fetch();
    }

    static void receive(MinecraftClient client, TrackEditorPackets.State packet) {
        if (!matches(client, packet.chart())) return;
        var previous = state;
        boolean sameChart = previous != null && previous.chart().equals(packet.chart());
        if (previous != null && !sameChart) HudEventOverlay.getInstance().cancelTrackedProgress(PROGRESS);
        boolean switching = sameChart && previous.busy() && previous.progress() >= 0;
        boolean sidebarChanged = !sameChart || previous.active() != packet.active()
                || previous.revision() != packet.revision() || previous.divisions() != packet.divisions();
        if (!packet.document().isEmpty()) {
            var decoded = JSON.fromJson(packet.document(), ChartManifest.Track[].class);
            tracks = decoded == null ? List.of() : Arrays.stream(decoded).filter(java.util.Objects::nonNull).toList();
        }
        boolean layoutFinished = !packet.rebuilding() && (state == null || state.rebuilding() || state.divisions() != packet.divisions());
        state = packet;
        if (!packet.rebuilding() && packet.progress()==100 && packet.message().startsWith("制谱器轨道调整完成")
                && client.currentScreen instanceof TrackEditorScreen screen) screen.layoutCompleted(packet.message());
        if ((packet.rebuilding() || packet.busy()) && client.currentScreen instanceof TrackPreviewScreen) RhythmcMakerClient.stopEffectEditorPreview();
        var chart = ClientChartAccess.activeChart();
        if (layoutFinished && chart != null && packet.chart().equals(chart.id) && chart.divisionsPerBeat != packet.divisions()) {
            ClientChartAccess.applyLocalLayout(cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout.of(
                    chart.laneCount, packet.divisions(), chart.trackHeight));
        }
        if (sidebarChanged) RhythmcMakerClient.requestSidebarRefresh();
        pendingUntil = 0;
        if (!tracks.isEmpty()) nextFetch = 0;
        HudEventOverlay.getInstance().trackState(PROGRESS, switching, previous == null ? "" : previous.message(),
                packet.busy(), packet.progress(), packet.message());
    }

    static String activeLabel(ChartManifest chart) {
        if (state != null && state.chart().equals(chart.id)) {
            for (var track : tracks) if (track.id == state.active()) return cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.label(track);
            return "Track " + state.active();
        }
        var rules = cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.find(chart,
                cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.active(chart));
        return rules == null
                ? "Track 0"
                : cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules.label(rules);
    }

    static void clear() {
        state = null;
        tempos = List.of();
        tempoRevision = -1;
        startOverride = false;
        tempoChartId = null;
        tracks = List.of();
        nextFetch = 0;
        pendingUntil = 0;
        HudEventOverlay.getInstance().cancelTrackedProgress(PROGRESS);
    }

    static void fetch() {
        if (!ClientPlayNetworking.canSend(TrackEditorPackets.Request.ID)) return;
        nextFetch = System.nanoTime() + 5_000_000_000L;
        ClientPlayNetworking.send(
                new TrackEditorPackets.Request(TrackEditorPackets.Action.FETCH, "", 0, 0, ""));
    }

    static boolean send(TrackEditorPackets.Action action, int track, Object draft) {
        if (busy() || state == null || !ClientPlayNetworking.canSend(TrackEditorPackets.Request.ID)) return false;
        String document = draft == null ? "" : JSON.toJson(draft);
        if (document.length() > TrackEditorPackets.MAX_DOCUMENT)
            throw new IllegalArgumentException("轨道事件数据过大");
        if (action != TrackEditorPackets.Action.FETCH && EditorStageCamera.requested()) RhythmcMakerClient.stopEffectEditorPreview();
        pendingUntil = System.nanoTime() + (action == TrackEditorPackets.Action.UPDATE ? 30_000_000_000L : 10_000_000_000L);
        ClientPlayNetworking.send(new TrackEditorPackets.Request(action, state.chart(), state.revision(), track, document));
        return true;
    }
}
