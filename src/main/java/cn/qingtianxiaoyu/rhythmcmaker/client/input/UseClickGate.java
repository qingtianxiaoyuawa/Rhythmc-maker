package cn.qingtianxiaoyu.rhythmcmaker.client.input;

public final class UseClickGate {
    private boolean pending;

    public void capture() { pending = true; }

    public boolean consume() {
        boolean captured = pending;
        pending = false;
        return captured;
    }
}
