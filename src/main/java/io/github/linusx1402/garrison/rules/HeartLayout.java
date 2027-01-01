package io.github.linusx1402.garrison.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * Which heart goes where on a guard card, like the player HUD: 2 hp per heart, filled from the left, rows of 10.
 * The golden absorption hearts follow the red ones in order (no separate row). Rounding: the container count is
 * {@code ceil(max / 2)}; any health left over in a container shows at least a half heart ({@code ceil}), so 18.5 of 20 is
 * 9 full and 1 half. Absorption rounds the same way. Zero, negative, NaN or infinite input counts as 0; the drawn
 * hearts are capped at {@link #MAX_ROWS} rows (the exact numbers stay in the tooltip).
 */
public final class HeartLayout {
    public static final int COLUMNS = 10;
    public static final int MAX_ROWS = 6;

    public enum Kind { EMPTY, HALF, FULL, ABS_HALF, ABS_FULL }

    public record Cell(int col, int row, Kind kind) {}

    private HeartLayout() {}

    public static List<Cell> compute(float health, float maxHealth, float absorption) {
        return compute(health, maxHealth, absorption, COLUMNS);
    }

    /** As above with fewer hearts per row for a narrow panel. */
    public static List<Cell> compute(float health, float maxHealth, float absorption, int columns) {
        int cols = Math.max(1, columns);
        int cap = cols * MAX_ROWS;
        float max = sane(maxHealth);
        float hp = Math.min(sane(health), max);
        float abs = sane(absorption);
        int containers = hearts(max);
        int absHearts = hearts(abs);
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < containers && cells.size() < cap; i++) {
            float left = hp - 2f * i;
            Kind kind = left >= 2f ? Kind.FULL : left > 0f ? Kind.HALF : Kind.EMPTY;
            cells.add(new Cell(cells.size() % cols, cells.size() / cols, kind));
        }
        for (int j = 0; j < absHearts && cells.size() < cap; j++) {
            Kind kind = abs - 2f * j >= 2f ? Kind.ABS_FULL : Kind.ABS_HALF;
            cells.add(new Cell(cells.size() % cols, cells.size() / cols, kind));
        }
        return cells;
    }

    public static int rows(float health, float maxHealth, float absorption) {
        return rows(health, maxHealth, absorption, COLUMNS);
    }

    public static int rows(float health, float maxHealth, float absorption, int columns) {
        List<Cell> cells = compute(health, maxHealth, absorption, columns);
        return cells.isEmpty() ? 0 : cells.get(cells.size() - 1).row() + 1;
    }

    private static int hearts(float hp) {
        return (int) Math.min(Integer.MAX_VALUE, Math.ceil(hp / 2f));
    }

    private static float sane(float v) {
        return Float.isNaN(v) || v < 0f ? 0f : Float.isInfinite(v) ? Float.MAX_VALUE : v;
    }
}
