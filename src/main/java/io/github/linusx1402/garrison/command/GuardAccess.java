package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.GearAccessRule;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/** Server-side access checks that are not orders: who may change a guard's gear. Live state in, {@link GearAccessRule} decides. */
public final class GuardAccess {
    private GuardAccess() {}

    /** True when {@code player} may put items into or take items out of the guard's equipment slots. Never trusts the client. */
    public static boolean mayEditGear(ServerPlayer player, Guard guard) {
        if (!Authority.isActing(player) || !guard.isAlive() || guard.level() != player.level()) return false;
        GarrisonData data = GarrisonData.get(player.level().getServer());
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        GuardKind kind = Authority.kindOf(data, duty);
        Optional<UUID> owner = duty.owner();
        List<UUID> territoryOwners = new ArrayList<>();
        boolean trusted = false;
        if (kind == GuardKind.SETTLEMENT_OWNED) {
            Optional<Settlement> settlement = Memberships.settlementOf(data, duty);
            if (settlement.isPresent()) {
                for (Territory t : data.territoriesOf(settlement.get().id())) {
                    territoryOwners.add(t.ownerId());
                    if (data.standing(t.ownerId()).trusts(player.getUUID())) trusted = true;
                }
            }
        }
        return GearAccessRule.mayEdit(kind, player.getUUID(), owner, territoryOwners, trusted);
    }
}
