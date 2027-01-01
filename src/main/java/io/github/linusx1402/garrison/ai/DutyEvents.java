package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class DutyEvents {
    /**
     * Speed modifier of the melee chase. The base mod runs at 1.0 on top of a base speed of 0.5, twice a villager's,
     * so guards raced at enemies faster than anything they chase. 0.75 still outruns zombies and raiders. A mounted guard chases at 1.0 (see {@link GuardChaseGoal}).
     */
    public static final double MELEE_CHASE_SPEED = 0.75;
    /** The base mod's spear speeds, kept: a charge's damage grows with its speed, and the charge stays below the melee chase. */
    static final double SPEAR_CHARGE_SPEED = 0.7;
    static final double SPEAR_REPOSITION_SPEED = 0.8;

    private DutyEvents() {}

    /** The chunk may still be loading here, so everything that reads the world waits for the first tick. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Guard guard)) return;
        // Saved while the base mod's screen was open and never closed (a crash): the guard would load frozen.
        if (guard.interacting) guard.interacting = false;
        // Before the early return, on every join (also on reload): the base mod adds the horse compensator only in startRiding.
        Mounts.ensureModifiers(guard);
        GuardSwim.apply(guard);
        if (guard.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof DutyGoal)) return;
        guard.goalSelector.addGoal(0, new LeashGoal(guard));
        // No flags: sets a target only while the guard has none, so the base target goals (retaliation) are never blocked.
        guard.targetSelector.addGoal(0, new BlacklistTargetGoal(guard));
        // Above duty, repair, food and combat: a hurt guard in a fight runs instead; only runs while a retreat is active.
        guard.goalSelector.addGoal(1, new RetreatGoal(guard));
        guard.goalSelector.addGoal(1, new HornGoal(guard));
        // Above duty (3), repair (2) and drift (4); it only runs without a target, so combat is never held back.
        guard.goalSelector.addGoal(1, new ViewerHoldGoal(guard));
        guard.goalSelector.addGoal(3, new DutyGoal(guard));
        // Above the duty mover so a worn-out guard can leave its post for a grindstone; it ends when a target appears.
        guard.goalSelector.addGoal(2, new GuardRepairGoal(guard));
        // Walks to the horse of a Mount order; only runs with a pending order and no target.
        guard.goalSelector.addGoal(2, new MountGoal(guard));
        // Above duty (3): below it, the guard walks off to its post during the boarding cooldown and gets out of reach of
        // its horse. Bounded by the remount window, never during a fight, and it yields to a Mount order.
        guard.goalSelector.addGoal(2, new RemountGoal(guard));
        // Same rank: an idle guard without food walks to a nearby farmer or fisherman; never with a target.
        guard.goalSelector.addGoal(2, new GuardFoodGoal(guard));
        // Below combat (2, 3) and above the base mod's strolls (5, 8): a stray with a village to drift to drifts instead
        // of strolling. Same rank as the base mod's MoveBackToVillageGoal and FollowHeroGoal, so neither cuts the other off.
        guard.goalSelector.addGoal(4, new StrayDriftGoal(guard));
        // Same rank as the base mod's FollowHeroGoal, which the mixins switch off while the guard rides its own mount.
        guard.goalSelector.addGoal(4, new MountedFollowGoal(guard));
        // No flags: reloads an empty crossbow while the guard walks its duty and has no target.
        guard.goalSelector.addGoal(5, new CrossbowReloadGoal(guard));
        // No flags, once a second each: food from the store for a hurt guard, a spare shield for a melee guard.
        guard.goalSelector.addGoal(5, new SpareShieldGoal(guard));
        guard.goalSelector.addGoal(5, new StoreEatGoal(guard));
        GuardMeals.replaceOffhandGoal(guard);
        // Above duty (3), like repair and food, so a posted guard gets to it: loose armour and shields for empty slots,
        // only when idle and for items inside the duty zone.
        guard.goalSelector.addGoal(2, new GearPickupGoal(guard));
        // Each adds its own goals when its config is on.
        TargetingGoals.install(guard);
        CasterFocus.install(guard);
        PotionDrinks.install(guard);
        guard.goalSelector.removeAllGoals(g -> g instanceof Guard.GuardMeleeGoal || g instanceof Guard.PassiveMobSpearUseGoal);
        // As vanilla zombies do: the spear charge ranks above melee, so after each charge and retreat the guard charges
        // again. At equal rank the melee goal took over after the first charge and the guard only jabbed.
        guard.goalSelector.addGoal(2, new GuardSpearGoal(guard, SPEAR_CHARGE_SPEED, SPEAR_REPOSITION_SPEED, 10.0F, 2.0F));
        guard.goalSelector.addGoal(3, new GuardChaseGoal(guard, MELEE_CHASE_SPEED, true));
        // Bow guards on foot stand and draw like crossbow guards instead of strafing; riders keep the base behaviour.
        guard.goalSelector.removeAllGoals(g -> g.getClass() == Guard.GuardBowAttack.class);
        guard.goalSelector.addGoal(3, new GuardBowGoal(guard));
        // Priority 1 like the retreat (which it yields to): out of the roar box of a stunned ravager, back after the roar.
        guard.goalSelector.addGoal(1, new RavagerEvadeGoal(guard));
        // No flags, and added after the base mod's ranged goals: it overrides their movement while they keep shooting.
        guard.goalSelector.addGoal(3, new MountedKeepDistanceGoal(guard));
        // Only where the base config lets guards use doors at all.
        boolean doors = guard.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof Guard.GuardInteractDoorGoal);
        if (doors) {
            guard.goalSelector.removeAllGoals(g -> g instanceof Guard.GuardInteractDoorGoal);
            guard.goalSelector.addGoal(4, new GuardDoorGoal(guard));
        }
    }

    @SubscribeEvent
    static void onTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Guard guard && guard.level() instanceof ServerLevel level) {
            GunnerGate.sync(guard);
            // A meal whose goal never got to stop it (save and load, dimension change): item use is not saved, so on the first tick
            // after joining this puts the weapon back. Idempotent with the goal's own stop().
            if (!guard.isUsingItem() && MainHandMeal.isEating(guard)) MainHandMeal.end(guard);
            MountTargets.tick(guard);
            DutyState.of(guard).tick(guard, level);
            DutyState.of(guard).retreat().tick(guard, level);
            DrawSlow.tick(guard);
        }
    }

    @SubscribeEvent
    static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof Guard guard)) return;
        if (refuses(guard, target)) event.setCanceled(true);
    }

    /** True when the guard may not take {@code target}: the vetoes of every rule, then the duty zone. The goat horn asks it before it blows. */
    static boolean refuses(Guard guard, LivingEntity target) {
        // Before the zone check, also for a guard without a duty: never the own mount, its riders or a mount that carries a guard.
        if (MountTargets.forbids(guard, target)) return true;
        if (RetreatState.vetoes(guard, target) || ManagerPeace.protects(guard, target)) return true;
        if (CasterFocus.vetoes(guard, target) || PotionDrinks.vetoes(guard, target) || TargetingGoals.vetoes(guard, target)) return true;
        DutyState state = DutyState.of(guard);
        DutyZone zone = state.activeZone(guard);
        return zone != null && !state.mayTarget(guard, zone, target);
    }
}
