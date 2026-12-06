package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.BpmEvent;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit;

import imgui.ImGui;
import imgui.type.ImInt;

import java.util.ArrayList;
import java.util.List;

/** A hidden-only list has no delete target; the last explicit point remains actionable. */
public final class TrackTempoPanelProbe {
    public static void run() {
        var c = new cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest();
        c.id = "global";
        c.bpm = 120;
        var pkt =
                new cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Tempo(
                        "global",
                        1,
                        "[{\"beat\":0,\"bpm\":150},{\"beat\":4,\"bpm\":210}]",
                        120,
                        true,
                        40,
                        40,
                        160,
                        1);
        c.editorActiveTrack = 1;
        TrackEditorClient.applyTempo(pkt, c);
        c.editorActiveTrack = 3;
        TrackEditorClient.applyTempo(pkt, c);
        if (c.bpm != 120
                || !c.editorBpmAtStart
                || ChartTempoEdit.current(TrackEditorClient.tempos, 6) != 210)
            throw new AssertionError("track switch lost shared tempo or metadata base");
        TrackEditorClient.applyTempo(
                new cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets.Tempo(
                        "global", 2, "[{\"beat\":0,\"bpm\":120}]", 120, false, 30, 30, 120, 1),
                c);
        TrackEditorClient.applyTempo(pkt, c);
        if (c.editorBpmAtStart || c.bpms.size() != 1 || c.bpms.getFirst().bpm != 120)
            throw new AssertionError("removed overrides or old revision reappeared");
        if (!System.getProperty("os.name").startsWith("Windows")) return;
        ImGui.createContext();
        try {
            var io = ImGui.getIO();
            io.setIniFilename(null);
            io.setDisplaySize(920, 680);
            io.setDeltaTime(1f / 60f);
            io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
            for (var points :
                    List.of(
                            List.of(new BpmEvent(0, 120)),
                            List.of(new BpmEvent(0, 120), new BpmEvent(4.5, 160)))) {
                var out = new ArrayList<ChartTempoEdit.Edit>();
                var panel = new TrackTempoPanel();
                float[] mouse = new float[2];
                Runnable frame =
                        () -> {
                            ImGui.newFrame();
                            ImGui.setNextWindowPos(12, 12);
                            ImGui.setNextWindowSize(470, 600);
                            ImGui.begin("tempo-probe");
                            panel.draw(points, false, 4.5, 4, true, out::add);
                            mouse[0] = (ImGui.getItemRectMinX() + ImGui.getItemRectMaxX()) * .5f;
                            mouse[1] = (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) * .5f;
                            ImGui.end();
                            ImGui.render();
                        };
                frame.run();
                frame.run();
                io.setMousePos(mouse[0], mouse[1]);
                frame.run();
                io.setMouseDown(0, true);
                frame.run();
                io.setMouseDown(0, false);
                frame.run();
                if (points.size() == 1
                        ? !out.isEmpty()
                        : out.size() != 1
                                || out.getFirst().mode() != ChartTempoEdit.Mode.REMOVE
                                || out.getFirst().beat() != 4.5)
                    throw new AssertionError("hidden default/last visible delete target incorrect");
            }
        } finally {
            ImGui.destroyContext();
        }
    }
}
