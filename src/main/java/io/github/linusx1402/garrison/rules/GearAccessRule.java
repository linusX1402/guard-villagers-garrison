package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.Optional;
import java.util.UUID;

/**
 * Who may change a guard's gear (the six equipment slots in the guard screen). The one place for this rule, so it can
 * change in one spot. Everyone else sees the gear read-only. Pure, for unit tests; {@code GuardAccess} feeds it live state.
 * <ul>
 *   <li>PERSONAL: the guard's own player and the players it trusts;</li>
 *   <li>SETTLEMENT_OWNED: the guard's own player; a manager of an OWNED settlement; in an unowned settlement a
 *       commander (a manager there is any player with the rank);</li>
 *   <li>VILLAGE: managers of an OWNED settlement; in an unowned village nobody;</li>
 *   <li>STRAY: nobody.</li>
 * </ul>
 */
public final class GearAccessRule {
    private GearAccessRule() {}

    /**
     * @param guardOwner         the guard's stored owner
     * @param trustedByOwner     the guard's owner trusts the viewer; counts for personal guards only
     * @param managesSettlement  {@link SettlementRule#manages} for the viewer in the guard's settlement (false when it has none)
     * @param settlementOwned    the guard's settlement has an owner
     */
    public static boolean mayEdit(GuardKind kind, UUID viewer, Optional<UUID> guardOwner, boolean trustedByOwner, boolean managesSettlement,
                                  boolean settlementOwned) {
        boolean own = guardOwner.filter(viewer::equals).isPresent();
        return switch (kind) {
            case PERSONAL -> own || (trustedByOwner && guardOwner.isPresent());
            case SETTLEMENT_OWNED -> own || managesSettlement;
            case VILLAGE -> settlementOwned && managesSettlement;
            case STRAY -> false;
        };
    }
}
