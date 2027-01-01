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
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.raid.Raid;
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
    private static final TagKey<EntityType<?>> LOW_PRIORITY =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "low_priority_targets"));
    private static final TagKey<EntityType<?>> PRIORITY =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "priority_targets"));

    private final Guard guard;
    private final FightState fight = new FightState();
    private final TargetRestore restore = new TargetRestore();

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
        restore.tick(guard);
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
        if (finished) fight.drinkFinished(PotionRules.pauseTicks(currentLevel()));
        else fight.drinkInterrupted();
        restore.set(guard, cleared);
    }

    private void maybeStart() {
        if (!GarrisonConfig.COMBAT_POTIONS.get() || !(guard.level() instanceof ServerLevel level) || guard.isNoAi()
                || guard.interacting || guard.isPassenger() && !Mounts.ridesOwnMount(guard)) return;
        // Drawing a bow or holding a shield up is the fight itself: phase 1 stops it. Anything else in use (food, a potion) is busy.
        ItemStack using = guard.getUseItem();
        boolean fighting = guard.isUsingItem() && (using.is(Items.BOW) || using.is(Items.CROSSBOW) || using.is(Items.SHIELD));
        boolean busy = guard.isUsingItem() && !fighting || MainHandMeal.isEating(guard);
        boolean retreating = RetreatState.isRetreating(guard) || RetreatState.isSeatedHealing(guard) || RetreatState.wouldRetreat(guard);
        if (busy || retreating || fight.paused()) return;
        int lvl = raidLevel(level);
        Set<PotionKind> active = EnumSet.noneOf(PotionKind.class);
        if (guard.hasEffect(MobEffects.STRENGTH)) active.add(PotionKind.STRENGTH);
        if (guard.hasEffect(MobEffects.SPEED)) active.add(PotionKind.SWIFTNESS);
        if (guard.hasEffect(MobEffects.RESISTANCE) && guard.hasEffect(MobEffects.SLOWNESS)) active.add(PotionKind.TURTLE_MASTER);
        if (active.size() >= PotionRules.maxEffects(lvl)) return;

        double nearestTargeting = Double.POSITIVE_INFINITY;
        double nearestOther = Double.POSITIVE_INFINITY;
        int near = 0;
        boolean strong = false;
        double countRadius = PotionRules.countRadius(lvl);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(PotionRules.watch(lvl)),
                e -> e instanceof Enemy && e.isAlive() && guard.canAttack(e))) {
            double d = guard.distanceTo(e);
            boolean targetsGuard = e instanceof Mob m && m.getTarget() == guard;
            boolean vex = e.getType() == EntityTypes.VEX;
            if (targetsGuard && !vex) nearestTargeting = Math.min(nearestTargeting, d);
            if (!vex || targetsGuard && d < PotionRules.BLOCK_NEAR) {
                if (!targetsGuard || vex) nearestOther = Math.min(nearestOther, d);
            }
            if (vex || d > countRadius || e.is(LOW_PRIORITY)) continue;
            near++;
            if (e.is(PRIORITY) || e.getType() == EntityTypes.RAVAGER) strong = true;
        }
        if (!PotionRules.canStart(lvl, near, strong, nearestTargeting, nearestOther, active.size(), false, false, false)) return;

        int guardsNear = level.getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(16), g -> g != guard && g.isAlive()).size();
        ItemStack hand = MainHandMeal.effectiveMainHand(guard);
        boolean ranged = hand.is(Items.BOW) || hand.is(Items.CROSSBOW);
        GuardStore store = GuardStore.of(guard);
        Set<PotionKind> stored = EnumSet.noneOf(PotionKind.class);
        for (PotionKind k : PotionKind.values()) if (k != PotionKind.FIRE_RESISTANCE && PotionKinds.findKind(store, k) >= 0) stored.add(k);
        boolean onPost = onPost();
        PotionKind kind = PotionRules.pick(ranged, onPost, PotionRules.outnumbered(near, guardsNear),
                PotionRules.availableKinds(stored, active, onPost));
        if (kind != null) PotionDrinks.startTwoPhase(guard, kind, true, true);
    }

    private int currentLevel() {
        return guard.level() instanceof ServerLevel level ? raidLevel(level) : 0;
    }

    private int raidLevel(ServerLevel level) {
        Raid raid = level.getRaidAt(guard.blockPosition());
        boolean ongoing = raid != null && raid.isActive() && !raid.isOver();
        return PotionRules.level(ongoing, ongoing ? raid.getGroupsSpawned() : 0);
    }
    private boolean onPost() {
        var zone = DutyState.of(guard).activeZone(guard);
        return zone != null && (zone.role() == GuardRole.POST || zone.role() == GuardRole.CAMP_POST);
    }
}
