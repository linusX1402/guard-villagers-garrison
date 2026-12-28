package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Guards repair worn gear at a grindstone: +25% of the maximum durability for items under 25%, once per cooldown,
 * never while fighting, never for items above the threshold.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RepairGameTests {
    private static final int Z = -142_000;
    private static final int SWORD = 250;
    /** 10% durability left. */
    private static final int WORN = 225;
    /** +25% of 250, rounded up. */
    private static final int REPAIRED = WORN - 63;

    private RepairGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "repair_walks_to_grindstone_and_cools_down", 500, -90_000, Z, RepairGameTests::repairsOnce);
        M3aArena.register(event, "repair_skipped_above_threshold", 200, -92_000, Z, RepairGameTests::aboveThreshold);
        M3aArena.register(event, "repair_never_exceeds_max", 400, -94_000, Z, RepairGameTests::capped);
        M3aArena.register(event, "repair_not_with_target", 200, -96_000, Z, RepairGameTests::notWithTarget);
        M3aArena.register(event, "repair_check_due_while_falling", 400, -98_000, Z, RepairGameTests::dueWhileFalling);
        M3aArena.register(event, "repair_interrupted_walk_resumes", 500, -100_000, Z, RepairGameTests::interruptedResumes);
        M3aArena.register(event, "repair_during_meal_repairs_stowed_weapon", 500, -102_000, Z, RepairGameTests::duringMeal);
    }

    private static Guard swordGuard(M3aArena a, int damage) {
        return swordGuard(a, damage, 0);
    }

    /** {@code lift} blocks above the ground: the guard falls first. */
    private static Guard swordGuard(M3aArena a, int damage, int lift) {
        BlockPos grindstone = a.ground(6, 0);
        a.level.setBlockAndUpdate(grindstone, Blocks.GRINDSTONE.defaultBlockState());
        Guard guard = a.guard(a.ground(0, 0).above(lift), GuardDuty.UNASSIGNED, false);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        a.check(sword.getMaxDamage() == SWORD, "iron sword has " + SWORD + " durability, not " + sword.getMaxDamage());
        sword.setDamageValue(damage);
        guard.setItemSlot(EquipmentSlot.MAINHAND, sword);
        return guard;
    }

    private static void repairsOnce(M3aArena a) {
        Guard guard = swordGuard(a, WORN);
        a.later(300, () -> {
            a.check(guard.getMainHandItem().getDamageValue() == REPAIRED,
                    "repaired by 25% of max: damage " + guard.getMainHandItem().getDamageValue() + ", expected " + REPAIRED);
            guard.getMainHandItem().setDamageValue(WORN);
            a.later(150, () -> {
                a.check(guard.getMainHandItem().getDamageValue() == WORN, "the cooldown blocks a second repair");
                a.finish();
            });
        });
    }

    /** A meal starts just before the guard reaches the grindstone: the stowed sword is repaired, not skipped for a whole cooldown. */
    private static void duringMeal(M3aArena a) {
        Guard guard = swordGuard(a, WORN);
        GuardStore.of(guard).setItem(0, new ItemStack(Items.BREAD));
        double x = a.ground(6, 0).getX() + 0.5;
        eatWhenClose(a, guard, x, 250);
        a.later(400, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "the bread was eaten (test setup)");
            a.check(guard.getMainHandItem().is(Items.IRON_SWORD) && guard.getMainHandItem().getDamageValue() == REPAIRED,
                    "the sword was repaired during the meal: " + guard.getMainHandItem() + ", damage " + guard.getMainHandItem().getDamageValue());
            a.finish();
        });
    }

    private static void eatWhenClose(M3aArena a, Guard guard, double x, int left) {
        double distance = Math.abs(guard.getX() - x);
        if (distance < 2.6) {
            a.check(distance > 2.0, "caught before it arrived (test setup), distance " + distance);
            a.check(MainHandMeal.begin(guard, 0), "the meal starts");
        } else if (left > 0) {
            a.later(1, () -> eatWhenClose(a, guard, x, left - 1));
        }
    }

    private static void aboveThreshold(M3aArena a) {
        Guard guard = swordGuard(a, 175); // 30% left
        a.later(120, () -> {
            a.check(guard.getMainHandItem().getDamageValue() == 175, "a sword at 30% is left alone");
            a.finish();
        });
    }

    private static void capped(M3aArena a) {
        double before = GarrisonConfig.GUARD_REPAIR_AMOUNT.get();
        GarrisonConfig.GUARD_REPAIR_AMOUNT.set(1.0);
        a.onRelease(() -> GarrisonConfig.GUARD_REPAIR_AMOUNT.set(before));
        Guard guard = swordGuard(a, 200);
        a.later(300, () -> {
            a.check(guard.getMainHandItem().getDamageValue() == 0, "repair stops at full durability: damage " + guard.getMainHandItem().getDamageValue());
            a.finish();
        });
    }

    /**
     * The guard has no AI here, so the base mod's target goals cannot clear the target; the repair goal's own decision
     * is asked directly. Its check runs on every 40th tick of the guard, so 90 ticks cover two full cycles.
     */
    private static void notWithTarget(M3aArena a) {
        a.level.setBlockAndUpdate(a.ground(6, 0), Blocks.GRINDSTONE.defaultBlockState());
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(WORN);
        guard.setItemSlot(EquipmentSlot.MAINHAND, sword);
        Zombie zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(a.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX() + 12, guard.getY(), guard.getZ());
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        Goal repair = guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g.getClass().getSimpleName().equals("GuardRepairGoal")).findFirst().orElse(null);
        a.check(repair != null, "the repair goal is registered");
        // No AI means no movement ticks, so the guard never registers the ground below it: say it stands there.
        guard.setOnGround(true);
        guard.setTarget(zombie);
        probe(a, repair, 90, false, () -> {
            guard.setTarget(null);
            probe(a, repair, 90, true, a::finish);
        });
    }

    /** The 40-tick check falls while the guard is still dropping: it must not count as a failed trip and block the goal. */
    private static void dueWhileFalling(M3aArena a) {
        Guard guard = swordGuard(a, WORN, 8);
        // The check is due on the guard's next tick, long before it lands.
        guard.tickCount = 40 - Math.floorMod(guard.getId(), 40) - 1;
        a.check(!guard.onGround(), "the guard starts in the air");
        a.later(300, () -> {
            a.check(guard.getMainHandItem().getDamageValue() == REPAIRED,
                    "repaired although the check came while falling: damage " + guard.getMainHandItem().getDamageValue());
            a.finish();
        });
    }

    /** A higher priority goal stops the walk (e.g. the owner opens the guard screen): the repair resumes soon, not after the failure delay. */
    private static void interruptedResumes(M3aArena a) {
        Guard guard = swordGuard(a, WORN);
        net.minecraft.world.entity.ai.goal.WrappedGoal wrapped = guard.goalSelector.getAvailableGoals().stream()
                .filter(g -> g.getGoal().getClass().getSimpleName().equals("GuardRepairGoal")).findFirst().orElse(null);
        a.check(wrapped != null, "the repair goal is registered");
        waitRunning(a, wrapped, 200, () -> {
            a.check(guard.getMainHandItem().getDamageValue() == WORN, "still walking, not repaired yet");
            wrapped.stop();
            a.later(250, () -> {
                a.check(guard.getMainHandItem().getDamageValue() == REPAIRED,
                        "repaired after the interruption: damage " + guard.getMainHandItem().getDamageValue());
                a.finish();
            });
        });
    }

    private static void waitRunning(M3aArena a, net.minecraft.world.entity.ai.goal.WrappedGoal goal, int left, Runnable then) {
        if (goal.isRunning()) {
            then.run();
            return;
        }
        a.check(left > 0, "the repair goal started to walk");
        if (left > 0) a.later(1, () -> waitRunning(a, goal, left - 1, then));
    }

    /** Asks {@code goal.canUse()} on each of the next {@code ticks} ticks; {@code expectStart} says whether any call must say yes. */
    private static void probe(M3aArena a, Goal goal, int ticks, boolean expectStart, Runnable then) {
        probeStep(a, goal, ticks, expectStart, false, then);
    }

    private static void probeStep(M3aArena a, Goal goal, int left, boolean expectStart, boolean started, Runnable then) {
        boolean now = started | goal.canUse();
        if (!expectStart) a.check(!now, "the repair goal does not start while the guard has a target");
        if (left == 0 || (expectStart && now)) {
            if (expectStart) a.check(now, "the same goal starts once the target is gone");
            then.run();
            return;
        }
        a.later(1, () -> probeStep(a, goal, left - 1, expectStart, now, then));
    }
}
