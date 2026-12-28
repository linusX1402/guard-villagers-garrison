package io.github.linusx1402.garrison.block;

import io.github.linusx1402.garrison.model.Settlement;
import java.util.Optional;

/**
 * What a board position resolves to (DECISIONS.md, Settlements: resolution order). Derived from the position and the
 * saved bindings every time; a pending prompt is not saved anywhere.
 */
public sealed interface BoardResolution {
    /** The board works as this settlement's board. */
    record Bound(Settlement settlement) implements BoardResolution {}

    /**
     * The board stands outside every settlement's radius and no village was found: the player founds a new settlement here
     * or, when a settlement lies within twice the radius ({@code candidate}), joins that one instead.
     *
     * @param distance horizontal blocks from the candidate's centre to the board, rounded (0 without a candidate)
     */
    record Prompt(Optional<Settlement> candidate, int distance) implements BoardResolution {}

    /** Nothing covers the board and this path may not found or register anything. */
    record Unbound() implements BoardResolution {}

    default Settlement settlementOrNull() {
        return this instanceof Bound b ? b.settlement() : null;
    }
}
