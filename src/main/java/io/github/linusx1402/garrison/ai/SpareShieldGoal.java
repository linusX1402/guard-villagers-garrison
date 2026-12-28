package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.StoreHandRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import io.github.linusx1402.garrison.worldgen.RangedOffhand;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A melee guard with an empty off hand puts on a spare shield from its store (also one that never had a shield, and
 * also in combat, since it is instant). Never for a guard with a bow or crossbow. No flags, once a second; the work
 * happens in {@link #canUse}.
 */
final class SpareShieldGoal extends Goal {
    private static final int CHECK_TICKS = 20;

    private final Guard guard;
    private int cooldown;

    SpareShieldGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        if (--cooldown > 0) return false;
        cooldown = CHECK_TICKS;
        if (guard.level().isClientSide() || !guard.isAlive() || guard.isUsingItem()) return false;
        GuardStore store = GuardStore.of(guard);
        int shield = store.find(StoreUses.SPARE_SHIELD);
        if (StoreHandRules.shouldEquipShield(guard.getOffhandItem().isEmpty(), shield >= 0,
                RangedOffhand.isRanged(MainHandMeal.effectiveMainHand(guard)))) {
            StoreHand.moveToOffhand(guard, shield);
        }
        return false;
    }
}
