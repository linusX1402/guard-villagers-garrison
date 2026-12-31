package io.github.linusx1402.garrison.client;

/**
 * The width split of a compact guard row, pure so it can be tested: the name gets what it needs up to 58% of the free width,
 * the place gets the rest and is left out (0) when less than {@link #MIN_PLACE} pixels remain.
 */
public final class RowWidths {
    private RowWidths() {}

    public static final int MIN_PLACE = 24;
    /** The name's cap, in percent of the free width. */
    public static final int NAME_SHARE_PERCENT = 58;

    /** {@code name}: pixels given to the name; {@code place}: pixels given to the place (0: not shown). */
    public record Split(int name, int place) {}

    /** @param gap pixels between the name and the place */
    public static Split split(int free, int nameNeed, int placeNeed, int gap) {
        if (free <= 0) return new Split(0, 0);
        int name = Math.min(nameNeed, free * NAME_SHARE_PERCENT / 100);
        if (name >= nameNeed && nameNeed <= free && placeNeed <= 0) return new Split(name, 0);
        int rest = free - name - gap;
        if (rest < MIN_PLACE) {
            // No room worth showing for the place: the name may take everything it needs.
            return new Split(Math.min(nameNeed, free), 0);
        }
        return new Split(name, Math.min(rest, placeNeed));
    }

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
