package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.settlement.Memberships;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard never targets a player who commands it: its own player, the players that owner trusts with personal guards, the
 * owner and whitelist of an owned settlement, and commanders for an owned guard in an unowned one. Not commanders for the
 * village guards of an unowned settlement: nobody manages their gear, and they would be killed without a fight.
 * Hitting the guard changes nothing. Only a blacklisted player inside and an outlaw
 * ({@link BlacklistTargets}, {@link Outlaws}) stay targets. Server only.
 */
public final class ManagerPeace {
    private ManagerPeace() {}

    /** True when {@code guard} must not target {@code target}. Cheap for everything that is not a player. */
    public static boolean protects(Guard guard, LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || !(guard.level() instanceof ServerLevel level)
                || !guard.hasData(ModAttachments.GUARD_DUTY)) return false;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        GarrisonData data = GarrisonData.get(level.getServer());
        int allowed = Authority.allowedFor(data, player.getUUID(), duty);
        if ((allowed & CommandPolicy.FULL_ORDERS) == 0) return false;
        if (Authority.kindOf(data, duty) == GuardKind.VILLAGE && !ownedSettlement(data, duty)) return false;
        return !BlacklistTargets.applies(guard, player, false);
    }

    private static boolean ownedSettlement(GarrisonData data, GuardDuty duty) {
        return Memberships.settlementOf(data, duty).filter(s -> data.access(s.id()).owner().isPresent()).isPresent();
    }
}
