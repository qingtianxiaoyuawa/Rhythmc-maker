package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.InternalAudioEngine;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.HudEventOverlay;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryAck;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload.Stage;
import com.google.gson.Gson;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class ChartEntryTransfer {
    private static final Gson JSON = new Gson();
    private UUID token;
    private ByteArrayOutputStream data = new ByteArrayOutputStream();
    private ChartManifest pendingChart;
    private Path pendingAudio;
    private String activeChartId;
    private Path activeAudio;

    boolean isLoading() { return token != null; }
    String confirmedChartId() { return isLoading() ? null : activeChartId; }

    Path audioFor(ChartManifest chart) {
        return chart != null && chart.id.equals(activeChartId) ? activeAudio : null;
    }

    void receive(MinecraftClient client, ChartEntryPayload packet, InternalAudioEngine engine, double rate, double volume) {
        HudEventOverlay hud = HudEventOverlay.getInstance();
        if (token == null) {
            if (packet.stage() != Stage.CHART) return;
            token = packet.token();
            if (client.currentScreen != null) client.setScreen(null);
        }
        if (!token.equals(packet.token())) return;
        if (packet.stage() == Stage.FAILED) {
            resetPending();
            hud.cancelChartEntry(packet.detail());
            return;
        }
        if (packet.stage() == Stage.COMPLETE) {
            if (pendingChart == null || pendingAudio == null) {
                resetPending();
                hud.cancelChartEntry("谱面或歌曲未就绪");
                return;
            }
            deleteAudio(activeAudio);
            activeChartId = pendingChart.id;
            activeAudio = pendingAudio;
            ClientChartAccess.setActiveChart(pendingChart);
            RhythmcMakerClient.requestSidebarRefresh();
            pendingAudio = null;
            resetPending();
            hud.finishChartEntry(packet.stage().label(), packet.detail());
            return;
        }
        hud.updateChartEntry(packet.stage().label(), packet.detail(), packet.percent());
        if ((packet.stage() != Stage.CHART && packet.stage() != Stage.SONG) || packet.data().length == 0) return;
        if (data == null || data.size() + packet.data().length > ChartEntryPayload.MAX_TRANSFER_BYTES) {
            data = null;
            if (packet.last()) acknowledge(packet, false);
            return;
        }
        data.writeBytes(packet.data());
        if (!packet.last()) return;
        byte[] bytes = data.toByteArray();
        data = new ByteArrayOutputStream();
        if (packet.stage() == Stage.CHART) {
            CompletableFuture.supplyAsync(() -> JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), ChartManifest.class))
                    .whenComplete((chart, failure) -> client.execute(() -> {
                        if (!packet.token().equals(token)) return;
                        boolean ready = failure == null && chart != null && chart.id != null && !chart.id.isBlank() && chart.notes != null;
                        if (ready) pendingChart = chart;
                        acknowledge(packet, ready);
                    }));
        } else {
            CompletableFuture.supplyAsync(() -> stageAudio(bytes)).whenComplete((path, failure) -> client.execute(() -> {
                if (!packet.token().equals(token)) { deleteAudio(path); return; }
                if (failure != null) { acknowledge(packet, false); return; }
                pendingAudio = path;
                engine.open(path, 0.0, rate, volume, false).whenComplete((ignored, decodeFailure) -> client.execute(() -> {
                    if (packet.token().equals(token)) acknowledge(packet, decodeFailure == null);
                    else deleteAudio(path);
                }));
            }));
        }
    }

    private static void acknowledge(ChartEntryPayload packet, boolean ready) {
        ClientPlayNetworking.send(new ChartEntryAck(packet.token(), packet.stage(), ready));
    }

    void clearOutsideEditor(MinecraftClient client) {
        if (activeAudio != null && client.player != null && !RhythmcMakerClient.isEditorDimension(client)) clearActive();
    }

    void disconnect() {
        resetPending();
        clearActive();
        ClientChartAccess.setActiveChart(null);
    }

    private void clearActive() {
        deleteAudio(activeAudio);
        activeAudio = null;
        activeChartId = null;
    }

    private void resetPending() {
        token = null;
        data = new ByteArrayOutputStream();
        pendingChart = null;
        deleteAudio(pendingAudio);
        pendingAudio = null;
    }

    private static Path stageAudio(byte[] bytes) {
        Path path = null;
        try {
            path = Files.createTempFile("rhythmc-maker-chart-entry-", ".audio");
            return Files.write(path, bytes);
        } catch (IOException failure) {
            deleteAudio(path);
            throw new CompletionException(failure);
        }
    }

    private static void deleteAudio(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); }
        catch (IOException failure) { LoggerFactory.getLogger("rhythmc_maker").debug("Cannot delete cached chart audio", failure); }
    }
}
