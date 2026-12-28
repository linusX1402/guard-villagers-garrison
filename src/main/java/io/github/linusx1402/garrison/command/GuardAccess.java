package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.GearAccessRule;
import io.github.linusx1402.garrison.settlement.Memberships;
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
        boolean trusted = owner.isPresent() && data.standing(owner.get()).trusts(player.getUUID());
        boolean manages = false;
        boolean owned = false;
        if (kind == GuardKind.SETTLEMENT_OWNED || kind == GuardKind.VILLAGE) {
            Optional<Settlement> settlement = Memberships.settlementOf(data, duty);
            if (settlement.isPresent()) {
                owned = data.access(settlement.get().id()).owner().isPresent();
                manages = Authority.manages(player, settlement.get().id());
            }
        }
        return GearAccessRule.mayEdit(kind, player.getUUID(), owner, trusted, manages, owned);
    }
}
