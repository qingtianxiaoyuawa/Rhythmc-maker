package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.input.UseClickGate;

public final class NoteEditorInputRegression {
    private NoteEditorInputRegression() { }

    public static void main(String[] args) {
        UseClickGate gate = new UseClickGate();
        require(!gate.consume(), "a held press must not be inferred without a click edge");
        gate.capture();
        require(gate.consume(), "one right-click edge must be consumed once");
        require(!gate.consume(), "continued hold ticks must not repeat the action");
        gate.capture();
        require(gate.consume(), "a later click must trigger again");
        System.out.println("Note editor input regression passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
