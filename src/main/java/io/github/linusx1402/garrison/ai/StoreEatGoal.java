package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.RetreatRules;
import io.github.linusx1402.garrison.rules.StoreHandRules;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A hurt guard out of combat eats one food item from its pouch with the main hand (see {@link MainHandMeal}), then takes
 * its weapon back. No flags: it keeps its duty and walks at half speed while it eats. Mounted guards eat too.
 * Hurt or a target ends it at once, the uneaten item goes back to the pouch.
 */
final class StoreEatGoal extends Goal {
    private static final int CHECK_TICKS = 20;
    /** A resting retreating guard checks more often: it eats soon after it is safe. */
    private static final int RESTING_CHECK_TICKS = 4;
    private static final int RECENTLY_HURT_TICKS = 100;

    private final Guard guard;
    private int cooldown;
    private int slot = -1;
    private float lastHealth;

    StoreEatGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    private boolean inCombat() {
        boolean recentlyHurt = guard.getLastHurtByMobTimestamp() != 0
                && guard.tickCount - guard.getLastHurtByMobTimestamp() < RECENTLY_HURT_TICKS;
        // The retreat decides when the danger is over: a resting guard counts only what it targets.
        if (RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.REST) return guard.getTarget() != null;
        return guard.getTarget() != null || recentlyHurt;
    }

    @Override
    public boolean canUse() {
        boolean resting = RetreatState.phase(guard) == RetreatRules.Phase.REST;
        if (resting && cooldown > RESTING_CHECK_TICKS) cooldown = RESTING_CHECK_TICKS;
        if (--cooldown > 0) return false;
        cooldown = resting ? RESTING_CHECK_TICKS : CHECK_TICKS;
        if (guard.level().isClientSide() || !guard.isAlive() || guard.isUsingItem() || guard.interacting
                || MainHandMeal.isEating(guard)) return false;
        // Running away it would put the food back at once: it eats when it rests.
        if (RetreatState.phase(guard) == RetreatRules.Phase.FLEE) return false;
        if (RetreatGuarding.wantsPotion(guard)) return false; // a retreating guard drinks before it eats
        slot = GuardMeals.findFood(guard);
        return StoreHandRules.shouldEat(guard.getHealth() < guard.getMaxHealth(), slot >= 0, inCombat(), false);
    }

    @Override
    public void start() {
        lastHealth = guard.getHealth();
        MainHandMeal.begin(guard, slot);
    }

    @Override
    public boolean canContinueToUse() {
        if (!MainHandMeal.isEating(guard) || !guard.isAlive() || !guard.isUsingItem() || inCombat()) return false;
        // Any damage (fall, fire, a mob that never became the target) ends the meal too.
        if (guard.getHealth() < lastHealth) return false;
        lastHealth = guard.getHealth();
        return true;
    }

    @Override
    public void stop() {
        MainHandMeal.end(guard);
    }
}
