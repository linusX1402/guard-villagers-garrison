package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.BlacklistRule;
import io.github.linusx1402.garrison.rules.SettlementRule;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.Zone;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import tallestegg.guardvillagers.common.entities.Guard;

/** Reads the world for {@link BlacklistRule}: the settlement-guard side of the blacklist. Server only. */
public final class BlacklistTargets {
    private BlacklistTargets() {}

    /**
     * True when {@code guard} attacks {@code player} on sight: see {@link BlacklistRule}, or an outlaw ({@link Outlaws}). {@code withChase} adds the guard's
     * chase limit (the goal wants it; the base-mod mixin does not, it only lifts refusals).
     */
    public static boolean applies(Guard guard, Player player, boolean withChase) {
        if (!(guard.level() instanceof ServerLevel level) || !guard.hasData(ModAttachments.GUARD_DUTY)) return false;
        GarrisonData data = GarrisonData.get(level.getServer());
        Optional<Settlement> settlement = Memberships.settlementOf(data, guard.getData(ModAttachments.GUARD_DUTY));
        boolean member = settlement.isPresent();
        if (!member) return false;
        if (Outlaws.hostile(level.getServer(), settlement.get().id(), player.getUUID()) && outlawInReach(guard, player, level, withChase)) return true;
        boolean blacklisted = member && SettlementRule.blacklisted(data.access(settlement.get().id()), player.getUUID());
        if (!blacklisted) return false;
        boolean sameLevel = player.level() == level && settlement.get().dimension().equals(level.dimension());
        boolean attackable = !player.isCreative() && !player.isSpectator();
        boolean inside = sameLevel && data.zoneAt(level.dimension(), player.blockPosition(), settlement.get().id()) == Zone.INSIDE;
        boolean chase = !withChase || withinChase(guard, player);
        return BlacklistRule.mayAttack(member, true, sameLevel, inside, attackable,
                player.isAlive(), level.isPvpAllowed(), chase);
    }

    /** A player who hit one of the settlement's guards at very bad reputation; no radius and no PvP rule, as for fighting back. */
    private static boolean outlawInReach(Guard guard, Player player, ServerLevel level, boolean withChase) {
        if (player.level() != level || !player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        int range = GarrisonConfig.HELP_RANGE.get();
        return !withChase || guard.distanceToSqr(player) <= (double) range * range && withinChase(guard, player);
    }

    private static boolean withinChase(Guard guard, Player player) {
        DutyState state = DutyState.of(guard);
        DutyZone zone = state.activeZone(guard);
        return zone == null || state.mayTarget(guard, zone, player);
    }
}
