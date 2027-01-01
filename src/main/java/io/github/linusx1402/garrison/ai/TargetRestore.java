package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Gives a guard back the target a drink cleared (phase 1), unless the normal target goals found one meanwhile. Shared by the
 * combat potion goal and the fire resistance goal. Never restores onto a retreating guard.
 */
final class TargetRestore {
    private static final int RESTORE_TICKS = 60;
    private static final double RESTORE_RANGE = 32.0;

    @Nullable private LivingEntity pending;
    private int until;

    void set(Guard guard, @Nullable LivingEntity target) {
        // A player on the blacklist is picked again by BlacklistTargetGoal, which also lets go of them; restored here nobody would.
        pending = target instanceof net.minecraft.world.entity.player.Player p && BlacklistTargets.applies(guard, p, true) ? null : target;
        until = guard.tickCount + RESTORE_TICKS;
    }

    void tick(Guard guard) {
        if (pending == null) return;
        LivingEntity t = pending;
        if (guard.tickCount > until || guard.getTarget() != null || !t.isAlive() || t.isRemoved()) {
            pending = null;
            return;
        }
        if (RetreatState.isRetreating(guard) || guard.distanceTo(t) > RESTORE_RANGE || !guard.canAttack(t)
                || !guard.getSensing().hasLineOfSight(t)) return;
        guard.setTarget(t);
        if (guard.getTarget() == t) pending = null;
    }
}
