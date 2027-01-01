package io.github.linusx1402.garrison.client;

/**
 * Width shares of a compact guard row's names, pure so it can be tested.
 */
public final class RowWidths {
    private RowWidths() {}

    /**
     * Divides {@code room} over parts that each need {@code needs[i]}: a part that needs less than an even share keeps what it
     * needs and the others share the rest evenly, so long names are shortened evenly and stay recognisable.
     */
    public static int[] evenShares(int room, int[] needs) {
        int n = needs.length;
        int[] out = new int[n];
        boolean[] done = new boolean[n];
        int left = Math.max(0, room);
        int open = n;
        boolean changed = true;
        while (changed && open > 0) {
            changed = false;
            int share = left / open;
            for (int i = 0; i < n; i++) {
                if (!done[i] && needs[i] <= share) {
                    out[i] = needs[i];
                    left -= needs[i];
                    done[i] = true;
                    open--;
                    changed = true;
                }
            }
        }
        for (int i = 0; i < n; i++) if (!done[i]) out[i] = left / open;
        return out;
    }
}
