package io.github.linusx1402.garrison.rules;

import java.util.ArrayDeque;
import java.util.function.BiPredicate;

/**
 * Splits the item stacks of an inventory over the entries of a cost so that no item is used twice. A stack may fit two
 * entries (an item and a tag holding it); the split is a maximum flow, so a cost that can be paid at all always gets a
 * split that pays it. Counting and taking both use this split, so a passed check can never lead to a partial payment.
 */
public final class UpgradeAllocation {
    private UpgradeAllocation() {}

    /**
     * @param need    items wanted per entry
     * @param stacks  item count per stack
     * @param matches whether entry i accepts stack j
     * @return {@code out[i][j]} items of stack j given to entry i; row sums never exceed {@code need[i]}, column sums never
     *         exceed {@code stacks[j]}, and the total is the largest possible
     */
    public static int[][] allocate(int[] need, int[] stacks, BiPredicate<Integer, Integer> matches) {
        int e = need.length;
        int s = stacks.length;
        int source = e + s;
        int sink = source + 1;
        int n = sink + 1;
        int[][] cap = new int[n][n];
        for (int i = 0; i < e; i++) {
            cap[source][i] = need[i];
            for (int j = 0; j < s; j++) {
                if (stacks[j] > 0 && matches.test(i, j)) cap[i][e + j] = Integer.MAX_VALUE / 2;
            }
        }
        for (int j = 0; j < s; j++) cap[e + j][sink] = stacks[j];
        while (true) {
            int[] parent = new int[n];
            java.util.Arrays.fill(parent, -1);
            parent[source] = source;
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            queue.add(source);
            while (!queue.isEmpty() && parent[sink] < 0) {
                int u = queue.poll();
                for (int v = 0; v < n; v++) {
                    if (parent[v] < 0 && cap[u][v] > 0) {
                        parent[v] = u;
                        queue.add(v);
                    }
                }
            }
            if (parent[sink] < 0) break;
            int push = Integer.MAX_VALUE;
            for (int v = sink; v != source; v = parent[v]) push = Math.min(push, cap[parent[v]][v]);
            for (int v = sink; v != source; v = parent[v]) {
                cap[parent[v]][v] -= push;
                cap[v][parent[v]] += push;
            }
        }
        int[][] out = new int[e][s];
        for (int i = 0; i < e; i++) {
            for (int j = 0; j < s; j++) {
                // The flow on entry->stack is what came back on the reverse edge.
                if (stacks[j] > 0 && matches.test(i, j)) out[i][j] = cap[e + j][i];
            }
        }
        return out;
    }
}
