package cn.qingtianxiaoyu.rhythmcmaker.common.chart;

import java.util.UUID;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload.Stage;

public final class ChartEntryHandshake {
    private final UUID token = UUID.randomUUID();
    private Stage stage = Stage.CHART;
    private boolean awaitingAck;
    private boolean ready;

    public UUID token() { return token; }
    public Stage stage() { return stage; }
    public boolean awaitingAck() { return awaitingAck; }

    public void awaitAck() {
        if (stage != Stage.CHART && stage != Stage.SONG || awaitingAck || ready) throw new IllegalStateException();
        awaitingAck = true;
    }

    public boolean accepts(ChartEntryAck ack) {
        return awaitingAck && token.equals(ack.token()) && stage == ack.stage();
    }

    public void acknowledge() {
        if (!awaitingAck) throw new IllegalStateException();
        awaitingAck = false;
        ready = true;
    }

    public boolean advance() {
        if ((stage == Stage.CHART || stage == Stage.SONG) && (awaitingAck || !ready) || stage == Stage.COMPLETE) return false;
        stage = Stage.values()[stage.ordinal() + 1];
        ready = false;
        return true;
    }
}
