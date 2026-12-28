package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.RetreatRecoverRules;
import io.github.linusx1402.garrison.rules.RetreatRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;
import net.minecraft.core.component.DataComponents;

/**
 * What the hands do while the guard flees and rests: a shield guard backs off facing a close threat with the shield up,
 * and a resting guard drinks one healing or regeneration potion from its pouch before it eats (through {@link MainHandMeal},
 * the only place that swaps the main hand). Everything here runs from {@link RetreatGoal}, so a guard that is not
 * retreating never drinks a pouch potion.
 */
final class RetreatGuarding {
    /** Ticks between two instant potions, so the next check sees the result of the last. */
    private static final int DRINK_PAUSE = 40;
    private static final int STUCK_CHECK_TICKS = 10;
    private static final int RUN_AFTER_STUCK = 40;

    /** Transient per guard, never saved (the retreat itself is not saved either). */
    private static final class Hands {
        boolean backing;
        boolean drinking;
        Vec3 lastPos = Vec3.ZERO;
        long lastCheck;
        long runUntil;
        long nextDrink;
    }

    private static final Map<Guard, Hands> HANDS = new WeakHashMap<>();

    private RetreatGuarding() {}

    private static Hands hands(Guard guard) {
        return HANDS.computeIfAbsent(guard, g -> new Hands());
    }

    /** A guard with a shield in the off hand that is not on cooldown. */
    static boolean shieldReady(Guard guard) {
        return guard.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) && guard.shieldCoolDown <= 0;
    }

    /** Only the shield: food in the off hand (the base mod's own meal) is left alone. */
    private static void lowerShield(Guard guard) {
        if (guard.isUsingItem() && guard.getUsedItemHand() == InteractionHand.OFF_HAND
                && guard.getUseItem().has(DataComponents.BLOCKS_ATTACKS)) guard.stopUsingItem();
    }

    /**
     * Called before the retreat steers while fleeing. True when the guard backs off facing the threat this tick (the goal
     * then does not steer); false when it runs, with the shield down.
     */
    static boolean backOff(Guard guard, @Nullable LivingEntity threat) {
        Hands h = hands(guard);
        long now = guard.level().getGameTime();
        if (threat == null || !threat.isAlive()) {
            h.backing = false;
            lowerShield(guard);
            return false;
        }
        var move = RetreatRecoverRules.move(shieldReady(guard), guard.isPassenger(), guard.distanceTo(threat), h.backing);
        if (now < h.runUntil) move = RetreatRecoverRules.Move.RUN;
        if (move == RetreatRecoverRules.Move.RUN) {
            h.backing = false;
            lowerShield(guard);
            return false;
        }
        if (!h.backing) {
            h.backing = true;
            h.lastPos = guard.position();
            h.lastCheck = now;
        } else if (now - h.lastCheck >= STUCK_CHECK_TICKS) {
            // Only movement away from the threat counts: at a ledge or water the vanilla strafe turns round and walks forward.
            Vec3 away = guard.position().subtract(threat.position()).horizontal().normalize();
            boolean stuck = RetreatRecoverRules.stuck(guard.position().subtract(h.lastPos).dot(away));
            h.lastPos = guard.position();
            h.lastCheck = now;
            if (stuck) {
                h.backing = false;
                h.runUntil = now + RUN_AFTER_STUCK;
                RetreatState.of(guard).hurry();
                lowerShield(guard);
                return false;
            }
        }
        if (!PotionDrinks.isFireDrink(guard)) MainHandMeal.end(guard);
        h.drinking = false;
        if (!guard.isUsingItem() && !PotionDrinks.isFireDrink(guard)) guard.startUsingItem(InteractionHand.OFF_HAND);
        double dx = threat.getX() - guard.getX();
        double dz = threat.getZ() - guard.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        guard.setYRot(yaw);
        guard.yBodyRot = yaw;
        guard.setYHeadRot(yaw);
        guard.getLookControl().setLookAt(threat, 30.0F, 30.0F);
        guard.getNavigation().stop();
        guard.getMoveControl().strafe(-1.0F, 0.0F);
        return true;
    }

    static void flee(Guard guard, @Nullable LivingEntity threat) {
        Hands h = hands(guard);
        // No meal while the danger is near: a potion or food goes back to the pouch.
        if ((h.drinking || MainHandMeal.isEating(guard)) && !PotionDrinks.isFireDrink(guard)) MainHandMeal.end(guard);
        h.drinking = false;
    }

    static void rest(Guard guard, @Nullable LivingEntity threat) {
        Hands h = hands(guard);
        h.backing = false;
        if (PotionDrinks.isFireDrink(guard)) {
            // It took the place of a healing drink, and the burning must not end it.
            h.drinking = false;
            return;
        }
        long now = guard.level().getGameTime();
        if (h.drinking) {
            if (!MainHandMeal.isEating(guard)) {
                h.drinking = false;
            } else if (guard.hurtTime > 0 || guard.getTarget() != null || !guard.isUsingItem()) {
                // Hit or noticed: the full potion goes back. Finished: the bottle goes back.
                MainHandMeal.end(guard);
                h.drinking = false;
                h.nextDrink = now + DRINK_PAUSE;
            }
            return;
        }
        // The shield comes down before any meal or drink.
        lowerShield(guard);
        if (now < h.nextDrink || guard.hurtTime > 0) return;
        int slot = GuardStore.of(guard).find(StoreUses.HEALING_POTION);
        if (RetreatRecoverRules.shouldDrink(true, true, belowReturn(guard), slot >= 0,
                guard.hasEffect(MobEffects.REGENERATION), guard.isUsingItem() || MainHandMeal.isEating(guard))
                && MainHandMeal.begin(guard, slot)) {
            h.drinking = true;
        }
    }

    private static boolean belowReturn(Guard guard) {
        int back = RetreatRules.effectiveReturn(GarrisonConfig.RETREAT_BELOW_PERCENT.get(), GarrisonConfig.RETREAT_RETURN_PERCENT.get());
        return RetreatRules.percent(guard.getHealth(), guard.getMaxHealth()) < back;
    }

    /** True while a retreating guard should drink first, so the meal goal waits (the potion comes before the food). */
    static boolean wantsPotion(Guard guard) {
        if (!RetreatState.isRetreating(guard) && !RetreatState.isSeatedHealing(guard)) return false;
        return GuardStore.of(guard).find(StoreUses.HEALING_POTION) >= 0 && belowReturn(guard)
                && !guard.hasEffect(MobEffects.REGENERATION);
    }

    /** The retreat ended or the guard was cornered: put anything away that the other methods took out. */
    static void end(Guard guard) {
        Hands h = HANDS.remove(guard);
        if (h != null && h.drinking) MainHandMeal.end(guard);
        if (h != null && h.backing) lowerShield(guard);
    }
}
