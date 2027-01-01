// Adapted for Maker (2027) from RhythMC Charter 0.5.3-beta.2, export/OptimizerPipeline.java
// Copyright (c) 2026 Frkovo. SPDX-License-Identifier: GPL-3.0-or-later
package cn.qingtianxiaoyu.rhythmcmaker.chart.compiler;

import java.util.List;

/**
 * 按档位串起有损优化 pass。每个 pass 的结果最后都由 {@link EquivalenceChecker} 整体比对，
 * 不一致时 {@link ChartCompiler} 退回安全档。
 */
final class OptimizerPipeline {
    private OptimizerPipeline() {
    }

    static void run(ExportIr ir, ExportIr reference, ExportOptions options, Diagnostic.Sink sink, List<Msg> log) {
        if (!options.tier().atLeast(ExportOptions.Tier.STANDARD)) return;
        ChartSim sim = new ChartSim(ir.bpms);
        int chars = DisplayPasses.compactTexts(ir);
        if (chars > 0) log.add(Msg.of("charter.export.optimizer.textCompact", chars));
        int dead = DisplayPasses.removeDeadDisplayEffects(ir);
        if (dead > 0) log.add(Msg.of("charter.export.optimizer.deadDisplay", dead));
        MergePasses.mergeDisplays(ir, options, sim, log);
        DisplayPasses.lowerSyncToFrames(ir, options, sim, log);
        dead = DisplayPasses.removeDeadDisplayEffects(ir);
        if (dead > 0) log.add(Msg.of("charter.export.optimizer.deadFrame", dead));
        MergePasses.mergeTracks(ir, options, sim, sink, log);
        if (options.tier().atLeast(ExportOptions.Tier.MAX)) {
            MaxPasses.run(ir, reference, options, sim, sink, log);
        }
        int renamed = DisplayPasses.shortenIds(ir);
        if (renamed > 0) log.add(Msg.of("charter.export.optimizer.shortenIds", renamed));
    }
}
