package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Who may change a guard's gear (the six equipment slots in the guard screen). The one place for this rule, so it can
 * change in one spot. Everyone else sees the gear read-only. Pure, for unit tests; {@code GuardAccess} feeds it live state.
 * <ul>
 *   <li>PERSONAL: the owner only (trusted players may give orders, but not change gear);</li>
 *   <li>SETTLEMENT_OWNED: the guard's own owner, every player who owns a territory of its settlement, and every player
 *       trusted by one of those territory owners (settlements have no owner of their own). No rank is needed;</li>
 *   <li>VILLAGE and STRAY: nobody.</li>
 * </ul>
 */
public final class GearAccessRule {
    private GearAccessRule() {}

    /**
     * @param owner                  the guard's stored owner
     * @param territoryOwners        owners of the territories of the guard's settlement (empty unless SETTLEMENT_OWNED)
     * @param trustedByTerritoryOwner some territory owner of that settlement trusts {@code viewer}
     */
    public static boolean mayEdit(GuardKind kind, UUID viewer, Optional<UUID> owner, Collection<UUID> territoryOwners,
                                  boolean trustedByTerritoryOwner) {
        return switch (kind) {
            case PERSONAL -> owner.filter(viewer::equals).isPresent();
            case SETTLEMENT_OWNED -> owner.filter(viewer::equals).isPresent() || territoryOwners.contains(viewer) || trustedByTerritoryOwner;
            case VILLAGE, STRAY -> false;
        };
    }
}
