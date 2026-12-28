package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard never targets a player who may give it full orders (and so manage its gear): the owner of a personal guard and
 * the players that owner trusts, the owner and whitelist of an owned settlement, commanders for a guard of an unowned one.
 * Hitting the guard changes nothing. Only a blacklisted player inside ({@link BlacklistTargets}) stays a target. Server only.
 */
public final class ManagerPeace {
    private ManagerPeace() {}

    /** True when {@code guard} must not target {@code target}. Cheap for everything that is not a player. */
    public static boolean protects(Guard guard, LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || !(guard.level() instanceof ServerLevel level)
                || !guard.hasData(ModAttachments.GUARD_DUTY)) return false;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        int allowed = Authority.allowedFor(GarrisonData.get(level.getServer()), player.getUUID(), duty);
        if ((allowed & CommandPolicy.FULL_ORDERS) == 0) return false;
        return !BlacklistTargets.applies(guard, player, false);
    }
}
