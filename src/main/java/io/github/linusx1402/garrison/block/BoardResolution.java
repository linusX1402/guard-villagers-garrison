package io.github.linusx1402.garrison.block;

import io.github.linusx1402.garrison.model.Settlement;

/**
 * What a board position resolves to (DECISIONS.md, Settlements: resolution order). Derived from the position and the
 * saved bindings every time; a pending prompt is not saved anywhere.
 */
public sealed interface BoardResolution {
    /** The board works as this settlement's board. */
    record Bound(Settlement settlement) implements BoardResolution {}

    /**
     * The board stands in the padding ring of {@code settlement}: no claimed chunk, no village found. It may only join that
     * settlement; founding is refused here. In the padding of two settlements the nearer centre wins.
     */
    record Padding(Settlement settlement) implements BoardResolution {}

    /**
     * Nothing claims or pads the board's chunk. A player-driven path may found here; a path that only reads founds nothing.
     */
    record Unbound() implements BoardResolution {}

    default Settlement settlementOrNull() {
        return this instanceof Bound b ? b.settlement() : null;
    }
}
