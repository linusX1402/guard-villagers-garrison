package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.PotionKind;
import io.github.linusx1402.garrison.rules.PotionRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.PotionKinds;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Potion drinks of a guard (combat potions here, the fire resistance drink in S6). The state is transient: the saved part of a
 * drink is {@link MainHandMeal}'s stowed weapon, which {@code DutyEvents.onTick} and the drop mixin already repair after a
 * reload or a death.
 *
 * <p>A drink starts in two phases ({@link #startTwoPhase}): the first clears the target so every attack goal stops itself (and
 * calls its own {@code stopUsingItem} while nothing is in use), the next tick {@link MainHandMeal#begin} takes the bottle.
 * Until then and while the drink runs, {@link #vetoes} refuses new targets.
 */
public final class PotionDrinks {
    /** Close enough to a hit guard that an interruptible drink gives way. */
    static final double CLOSE_HITTER = 3.0;
    /** A drink that ran at least this long was finished, not interrupted. */
    private static final int FINISHED_AFTER = PotionRules.DRINK_TICKS - 3;
    /** Goals only stop on every other tick: this long after phase 1 every attack goal has let go of its bow or shield. */
    private static final int CLEAR_TICKS = 2;

    private static final Map<Guard, State> STATES = new WeakHashMap<>();

    private PotionDrinks() {}

    private static final class State {
        final PotionKind kind;
        final boolean interruptible;
        @Nullable final LivingEntity cleared;
        final int clearedTick;
        boolean begun;
        int startTick;

        State(PotionKind kind, boolean interruptible, @Nullable LivingEntity cleared, int clearedTick) {
            this.clearedTick = clearedTick;
            this.kind = kind;
            this.interruptible = interruptible;
            this.cleared = cleared;
        }
    }

    /** What {@link #tick} reports once a drink is over. {@code cleared} is the target phase 1 dropped. */
    record Done(boolean finished, @Nullable LivingEntity cleared) {}

    public static void install(Guard guard) {
        guard.targetSelector.addGoal(1, new PotionDrinkGoal(guard));
        guard.targetSelector.addGoal(1, new FireDrinkGoal(guard)); // each goal checks its own config toggle
    }

    /** True from the first phase until the drink is over. */
    public static boolean isDrinking(Guard guard) {
        State s = STATES.get(guard);
        return s != null && (!s.begun || MainHandMeal.isEating(guard));
    }

    public static boolean isFireDrink(Guard guard) {
        State s = STATES.get(guard);
        return s != null && s.kind == PotionKind.FIRE_RESISTANCE && isDrinking(guard);
    }

    /** Refuses every new target while a drink runs, except (for an interruptible drink) an enemy up close that hit the guard. */
    public static boolean vetoes(Guard guard, LivingEntity target) {
        State s = STATES.get(guard);
        if (s == null || !isDrinking(guard)) return false;
        return !(s.interruptible && hitsFromClose(guard, target));
    }

    /** {@code attacker} hit the guard just now and stands within {@link #CLOSE_HITTER} blocks. */
    static boolean hitsFromClose(Guard guard, LivingEntity attacker) {
        return guard.getLastHurtByMob() == attacker && guard.distanceTo(attacker) <= CLOSE_HITTER;
    }

    /** A close mob hit the guard within the last two ticks. */
    static boolean hitByCloseMob(Guard guard) {
        LivingEntity hitter = guard.getLastHurtByMob();
        return hitter != null && guard.tickCount - guard.getLastHurtByMobTimestamp() <= 2 && hitsFromClose(guard, hitter);
    }

    /**
     * Phase 1 of a drink (S6 reuses it): clears the target the way {@code LeashGoal} does, so the attack goals stop. The bottle
     * is taken on the next {@link #tick}. {@code interruptible}: a close hitter ends the drink (combat drinks); otherwise all new
     * targets are vetoed. {@code stopNavigation}: false for a retreating guard that must keep moving.
     * @return false, and nothing changed, if a drink is under way or the pouch holds no such potion
     */
    static boolean startTwoPhase(Guard guard, PotionKind kind, boolean interruptible, boolean stopNavigation) {
        if (isDrinking(guard) || MainHandMeal.isEating(guard) || PotionKinds.findKind(GuardStore.of(guard), kind) < 0) return false;
        STATES.put(guard, new State(kind, interruptible, guard.getTarget(), guard.tickCount));
        TargetingGoals.forget(guard);
        CasterFocus.release(guard);
        List.copyOf(guard.targetSelector.getAvailableGoals()).forEach(WrappedGoal::stop);
        guard.setTarget(null);
        if (stopNavigation) guard.getNavigation().stop();
        return true;
    }

    /** Phase 2 and the end watch, once a tick while a state exists. Null while the drink goes on (or none exists). */
    @Nullable
    static Done tick(Guard guard) {
        State s = STATES.get(guard);
        if (s == null) return null;
        if (!s.begun) {
            if (guard.tickCount - s.clearedTick < CLEAR_TICKS) return null;
            // A raised shield (a retreat backing off) would make the drink's startUsingItem do nothing.
            if (guard.isUsingItem()) guard.stopUsingItem();
            boolean ok = MainHandMeal.begin(guard, PotionKinds.findKind(GuardStore.of(guard), s.kind));
            if (!ok) return remove(guard, s, false);
            s.begun = true;
            s.startTick = guard.tickCount;
            return null;
        }
        if (!MainHandMeal.isEating(guard)) return remove(guard, s, guard.tickCount - s.startTick >= FINISHED_AFTER);
        if (!guard.isUsingItem()) {
            // The potion was drunk up (or something stopped the use): hand everything back now.
            boolean finished = guard.tickCount - s.startTick >= FINISHED_AFTER;
            MainHandMeal.end(guard);
            return remove(guard, s, finished);
        }
        return null;
    }

    /** Ends a drink at once, whatever its state: the potion goes back to the pouch, the weapon to the hand. Returns the cleared target. */
    @Nullable
    static LivingEntity end(Guard guard) {
        State s = STATES.get(guard);
        MainHandMeal.end(guard);
        if (s == null) return null;
        STATES.remove(guard);
        return s.cleared;
    }

    private static Done remove(Guard guard, State s, boolean finished) {
        STATES.remove(guard);
        return new Done(finished, s.cleared);
    }

    /** The kind being drunk, or null. */
    @Nullable
    static PotionKind kind(Guard guard) {
        State s = STATES.get(guard);
        return s == null ? null : s.kind;
    }
}
