package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.PotionKind;
import io.github.linusx1402.garrison.rules.PotionRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.PotionKinds;
import java.util.EnumSet;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Drinks a fire resistance potion when fire is a real danger (rules in {@link PotionRules#fireNeed}), mid-fight and while
 * retreating too. Like {@link PotionDrinkGoal} it sits flagless on the {@code targetSelector}, always running, and works in
 * {@link #tick}. The drink is not interruptible: damage (the fire itself) never ends it, and every new target is vetoed while it
 * runs. It may replace a combat drink or a meal that is under way.
 */
final class FireDrinkGoal extends Goal {
    private static final int CHECK_TICKS = 5;

    private final Guard guard;
    private final TargetRestore restore = new TargetRestore();
    /** The target a replaced combat drink had cleared, in case this drink's own phase 1 finds none. */
    @Nullable private LivingEntity carried;

    FireDrinkGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (guard.level().isClientSide() || !guard.isAlive()) return;
        if (PotionDrinks.isFireDrink(guard)) {
            watchDrink();
            return;
        }
        restore.tick(guard);
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS == 0) maybeStart();
    }

    private void watchDrink() {
        if (guard.isNoAi() || guard.interacting || guard.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            afterDrink(PotionDrinks.end(guard));
            return;
        }
        PotionDrinks.Done done = PotionDrinks.tick(guard);
        if (done != null) afterDrink(done.cleared()); // finished, or the bottle was gone: either way nothing more to do
    }

    private void afterDrink(@Nullable LivingEntity cleared) {
        restore.set(guard, cleared != null ? cleared : carried);
        carried = null;
    }

    private void maybeStart() {
        if (!GarrisonConfig.FIRE_RESISTANCE_POTIONS.get() || guard.isNoAi() || guard.interacting
                || guard.isPassenger() && !Mounts.ridesOwnMount(guard)) return;
        if (guard.hasEffect(MobEffects.FIRE_RESISTANCE)) return;
        if (PotionKinds.findKind(GuardStore.of(guard), PotionKind.FIRE_RESISTANCE) < 0) return;
        float fraction = guard.getMaxHealth() <= 0 ? 1f : guard.getHealth() / guard.getMaxHealth();
        if (!PotionRules.fireNeed(guard.isInLava(), guard.getRemainingFireTicks(), fraction, guard.isInWater(),
                guard.level().isRainingAt(guard.blockPosition()), false)) return;

        // A combat drink or a meal gives way: the potion or food goes back to the pouch first.
        LivingEntity cleared = null;
        if (PotionDrinks.isDrinking(guard)) cleared = PotionDrinks.end(guard);
        else if (MainHandMeal.isEating(guard)) MainHandMeal.end(guard);
        boolean started = PotionDrinks.startTwoPhase(guard, PotionKind.FIRE_RESISTANCE, false, !RetreatState.isRetreating(guard));
        carried = started ? cleared : null;
        if (!started && cleared != null) restore.set(guard, cleared);
    }
}
