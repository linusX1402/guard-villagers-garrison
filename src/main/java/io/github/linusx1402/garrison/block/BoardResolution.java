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
     * The board stands outside every settlement's radius but within twice the radius of {@code candidate}: the player
     * chooses between joining it and founding a new settlement.
     *
     * @param distance horizontal blocks from the candidate's centre to the board, rounded
     */
    record Prompt(Settlement candidate, int distance) implements BoardResolution {}

    /** Nothing covers the board and this path may not found or register anything. */
    record Unbound() implements BoardResolution {}

    default Settlement settlementOrNull() {
        return this instanceof Bound b ? b.settlement() : null;
    }
}
