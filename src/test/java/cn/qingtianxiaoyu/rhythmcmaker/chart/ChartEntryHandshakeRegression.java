package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryAck;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryHandshake;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload.Stage;

public final class ChartEntryHandshakeRegression {
    private ChartEntryHandshakeRegression() { }

    public static void main(String[] args) {
        ChartEntryHandshake handshake = new ChartEntryHandshake();
        require(handshake.stage() == Stage.CHART && !handshake.advance(), "chart transfer must await client confirmation");
        acknowledge(handshake, Stage.CHART);
        require(handshake.advance() && handshake.stage() == Stage.TRACK, "chart receipt must unlock track loading");
        require(handshake.advance() && handshake.stage() == Stage.SONG, "completed track must unlock song loading");
        require(!handshake.advance(), "song must be decoded before chunk loading");
        acknowledge(handshake, Stage.SONG);
        require(handshake.advance() && handshake.stage() == Stage.CHUNKS, "verified song must unlock chunk loading");
        require(handshake.advance() && handshake.stage() == Stage.COMPLETE, "loaded chunks must complete entry");
        require(!handshake.advance(), "completed entry cannot advance again");
        System.out.println("Chart entry handshake regression passed");
    }

    private static void acknowledge(ChartEntryHandshake handshake, Stage stage) {
        handshake.awaitAck();
        ChartEntryAck wrong = new ChartEntryAck(java.util.UUID.randomUUID(), stage, true);
        require(!handshake.accepts(wrong), "wrong token must be rejected");
        ChartEntryAck matching = new ChartEntryAck(handshake.token(), stage, true);
        require(handshake.accepts(matching), "matching acknowledgement must be accepted");
        handshake.acknowledge();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
