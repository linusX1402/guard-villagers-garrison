package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.rules.FightState;
import io.github.linusx1402.garrison.rules.PotionKind;
import io.github.linusx1402.garrison.rules.PotionRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.PotionKinds;
import java.util.EnumSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Drinks one combat potion before a serious fight, while no enemy is close (rules in {@link PotionRules}). It sits on the
 * {@code targetSelector} and does not use its flags: it is always "running" and works in {@link #tick}, so it also watches the
 * drink every tick, ends it on a close hitter or a retreat, and gives the guard its target back afterwards.
 */
final class PotionDrinkGoal extends Goal {
    private static final int CHECK_TICKS = 10;
    private static final int RESTORE_TICKS = 60;
    private static final double RESTORE_RANGE = 32.0;
    private static final TagKey<EntityType<?>> LOW_PRIORITY =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "low_priority_targets"));
    private static final TagKey<EntityType<?>> PRIORITY =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "priority_targets"));

    private final Guard guard;
    private final FightState fight = new FightState();
    @Nullable private LivingEntity restore;
    private int restoreUntil;

    PotionDrinkGoal(Guard guard) {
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
        boolean hit = guard.getLastHurtByMob() != null && guard.tickCount - guard.getLastHurtByMobTimestamp() <= 1;
        fight.tick(1, guard.getTarget() != null, hit, PotionDrinks.isDrinking(guard));
        if (PotionDrinks.isDrinking(guard)) {
            if (PotionDrinks.kind(guard) == PotionKind.FIRE_RESISTANCE) return; // S6 owns that drink
            watchDrink();
            return;
        }
        restoreTarget();
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS == 0) maybeStart();
    }

    private void watchDrink() {
        boolean stop = !GarrisonConfig.COMBAT_POTIONS.get() || RetreatState.isRetreating(guard) || guard.isNoAi()
                || guard.interacting || PotionDrinks.hitByCloseMob(guard);
        if (stop) {
            afterDrink(PotionDrinks.end(guard), false);
            return;
        }
        PotionDrinks.Done done = PotionDrinks.tick(guard);
        if (done != null) afterDrink(done.cleared(), done.finished());
    }

    private void afterDrink(@Nullable LivingEntity cleared, boolean finished) {
        if (finished) fight.drinkFinished();
        restore = cleared;
        restoreUntil = guard.tickCount + RESTORE_TICKS;
    }

    /** The drink dropped the target; unless the normal target goals found one, take it back while it is still valid. */
    private void restoreTarget() {
        if (restore == null) return;
        LivingEntity t = restore;
        if (guard.tickCount > restoreUntil || guard.getTarget() != null || !t.isAlive() || t.isRemoved()) {
            restore = null;
            return;
        }
        if (RetreatState.isRetreating(guard) || guard.distanceTo(t) > RESTORE_RANGE || !guard.canAttack(t)
                || !guard.getSensing().hasLineOfSight(t)) return;
        guard.setTarget(t);
        if (guard.getTarget() == t) restore = null;
    }

    private void maybeStart() {
        if (!GarrisonConfig.COMBAT_POTIONS.get() || !(guard.level() instanceof ServerLevel level) || guard.isNoAi()
                || guard.interacting || guard.isPassenger() && !Mounts.ridesOwnMount(guard)) return;
        // Drawing a bow or holding a shield up is the fight itself: phase 1 stops it. Anything else in use (food, a potion) is busy.
        ItemStack using = guard.getUseItem();
        boolean fighting = guard.isUsingItem() && (using.is(Items.BOW) || using.is(Items.CROSSBOW) || using.is(Items.SHIELD));
        boolean busy = guard.isUsingItem() && !fighting || MainHandMeal.isEating(guard);
        boolean retreating = RetreatState.isRetreating(guard);
        if (busy || retreating || fight.drankThisFight()) return;
        boolean effectActive = guard.hasEffect(MobEffects.STRENGTH) || guard.hasEffect(MobEffects.SPEED)
                || guard.hasEffect(MobEffects.RESISTANCE);
        if (effectActive) return;

        double nearest = Double.MAX_VALUE;
        int near = 0;
        boolean strong = false;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(PotionRules.WATCH),
                e -> e instanceof Enemy && e.isAlive() && guard.canAttack(e))) {
            double d = guard.distanceTo(e);
            nearest = Math.min(nearest, d);
            if (d > 16 || e.is(LOW_PRIORITY)) continue;
            near++;
            if (e.is(PRIORITY) || e.getType() == EntityTypes.RAVAGER) strong = true;
        }
        if (nearest == Double.MAX_VALUE) return;
        boolean raid = level.isRaided(guard.blockPosition());
        if (!PotionRules.canStart(PotionRules.serious(raid, near, strong), nearest, false, false, false, false)) return;

        int guardsNear = level.getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(16), g -> g != guard && g.isAlive()).size();
        ItemStack hand = MainHandMeal.effectiveMainHand(guard);
        boolean ranged = hand.is(Items.BOW) || hand.is(Items.CROSSBOW);
        GuardStore store = GuardStore.of(guard);
        java.util.Set<PotionKind> available = java.util.EnumSet.noneOf(PotionKind.class);
        for (PotionKind k : PotionKind.values()) if (k != PotionKind.FIRE_RESISTANCE && PotionKinds.findKind(store, k) >= 0) available.add(k);
        PotionKind kind = PotionRules.pick(ranged, onPost(), PotionRules.outnumbered(near, guardsNear), available);
        if (kind != null) PotionDrinks.startTwoPhase(guard, kind, true, true);
    }

    private boolean onPost() {
        var zone = DutyState.of(guard).activeZone(guard);
        return zone != null && (zone.role() == GuardRole.POST || zone.role() == GuardRole.CAMP_POST);
    }
}
