package io.github.linusx1402.garrison.client;

/** Pure height maths for lists in small windows. No client classes, so it runs headless. */
public final class ListFit {
    private ListFit() {}

    /**
     * The row height to use: {@code normal} when {@code minRows} of them plus one header fit in {@code room}, else
     * {@code compact} (never above {@code normal}).
     */
    public static int rowHeight(int room, int header, int normal, int compact, int minRows) {
        return header + minRows * normal <= room ? normal : Math.min(normal, compact);
    }

    /** The first row to show so that {@code selected} is visible: unchanged when it is already among the {@code shown} rows. */
    public static int offsetFor(int selected, int current, int shown) {
        if (selected < 0) return current;
        if (selected >= current && selected < current + Math.max(1, shown)) return current;
        return selected == 1 ? 0 : selected; // row 0 is the section header: keep it with the first guard
    }
}
