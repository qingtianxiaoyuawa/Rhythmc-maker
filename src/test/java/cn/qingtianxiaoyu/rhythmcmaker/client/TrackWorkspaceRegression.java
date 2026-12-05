package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TimelineRange;

public final class TrackWorkspaceRegression {
    public static void main(String[] args) {
        var range = new TimelineRange();
        near(range.left(), 0); near(range.span(), 1);
        range.zoom(.25, 1, 240);
        near(range.left(), .05); near(range.span(), .8);
        near(range.left() + .25 * range.span(), .25);
        range.pan(1);
        near(range.left() + range.span(), 1);
        range.zoom(.5, 1000, 240);
        near(range.span(), 1.0 / 240);
        range.reveal(0, 240); near(range.left(), 0);
        range.reveal(240, 240); near(range.left() + range.span(), 1);
        range.zoom(1, -1000, 240); near(range.span(), 1); near(range.left(), 0);
        System.out.println("TrackWorkspaceRegression passed");
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > 1e-9) throw new AssertionError(actual + " != " + expected);
    }
}
