package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

/**
 * Start-sorted strips: skip blocks whose latest end is strictly before the viewport. A long strip
 * beginning offscreen still qualifies, without forcing a scan of all intervening blocks.
 */
final class EffectIntervalIndex {
    private static final int BLOCK = 32;
    private final int size, leaves;
    private final double[] maxEnd;

    EffectIntervalIndex(int count, IntToDoubleFunction endAt) {
        size = count;
        int blocks = (count + BLOCK - 1) / BLOCK, power = 1;
        while (power < blocks) power *= 2;
        leaves = power;
        maxEnd = new double[power * 2];
        Arrays.fill(maxEnd, Double.NEGATIVE_INFINITY);
        for (int i = 0; i < count; i++) {
            int slot = power + i / BLOCK;
            maxEnd[slot] = Math.max(maxEnd[slot], endAt.applyAsDouble(i));
        }
        for (int i = power - 1; i > 0; i--) maxEnd[i] = Math.max(maxEnd[i * 2], maxEnd[i * 2 + 1]);
    }

    int nextCandidate(int from, double lower) {
        if (from >= size) return size;
        int block = from / BLOCK, node = leaves + block;
        if (maxEnd[node] >= lower) return from;
        while (node > 1) {
            if ((node & 1) == 0 && maxEnd[node + 1] >= lower) {
                node++;
                while (node < leaves) node = maxEnd[node * 2] >= lower ? node * 2 : node * 2 + 1;
                return (node - leaves) * BLOCK;
            }
            node >>= 1;
        }
        return size;
    }
}
