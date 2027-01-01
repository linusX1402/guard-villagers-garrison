package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Camels;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** A camel with its AI under a guard: the Brain keeps out of the way, the guard steers, at the configured speeds. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelRidingGameTests {
    private CamelRidingGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "ridden_camel_does_not_stroll_sit_or_panic", 700, CamelRidingGameTests::staysPut);
        GameTestArena.register(event, "ridden_camel_walks_where_guard_goes", 600, CamelRidingGameTests::walks);
        GameTestArena.register(event, "sitting_camel_stands_when_guard_mounts", 300, CamelRidingGameTests::standsUp);
        GameTestArena.register(event, "camel_travel_speed_near_foot_guard", 300, a -> speeds(a, false));
        GameTestArena.register(event, "camel_stroll_speed_near_foot_guard", 300, a -> speeds(a, 0.5));
        GameTestArena.register(event, "camel_full_pace_speed_like_foot_guard", 300, a -> speeds(a, true));
        GameTestArena.register(event, "camel_charge_faster_than_travel", 400, CamelRidingGameTests::chargeAgainstTravel);
        GameTestArena.register(event, "second_rider_keeps_one_compensator", 100, CamelRidingGameTests::secondRider);
    }

    private static Camel camel(GameTestArena a, int x, int z) {
        return a.spawn(EntityTypes.CAMEL, a.at(x, z), c -> {
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    private static Guard guard(GameTestArena a, int x, int z) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(x, z), g -> {});
    }

    private static void board(GameTestArena a, Guard guard, Camel camel) {
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(camel.getUUID())).withWants(true));
        a.check(guard.startRiding(camel, true, true), "setup: the guard should board");
        Mounts.ensureModifiers(guard);
    }

    private static void staysPut(GameTestArena a) {
        Camel camel = camel(a, 0, 0);
        Guard guard = guard(a, 0, 0);
        guard.setNoAi(true);
        camel.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(a.at(12, 0), 1.0F, 0));
        board(a, guard, camel);
        Vec3 start = camel.position();
        long begin = a.level.getGameTime();
        camel.hurtServer(a.level, a.level.damageSources().cactus(), 1.0F);
        a.helper.startSequence().thenWaitUntil(() -> {
            a.check(!camel.isCamelSitting(), "a guard's camel should not sit down");
            a.check(camel.position().distanceTo(start) < 1.0, "the camel should not walk off, moved " + camel.position().distanceTo(start));
            a.check(!camel.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET), "the Brain's walk target should be gone");
            a.helper.assertTrue(a.level.getGameTime() - begin >= 600, "600 ticks");
        }).thenExecute(a::succeed);
    }

    private static void walks(GameTestArena a) {
        Camel camel = camel(a, 0, 0);
        Guard guard = guard(a, 0, 0);
        board(a, guard, camel);
        Vec3 target = Vec3.atBottomCenterOf(a.at(20, 8));
        a.helper.startSequence().thenWaitUntil(() -> {
            guard.getNavigation().moveTo(target.x, target.y, target.z, 0.6);
            a.helper.assertTrue(guard.getVehicle() == camel && camel.position().distanceTo(target) < 3.0,
                    "the camel should reach the guard's target, " + camel.position().distanceTo(target) + " away");
        }).thenExecute(a::succeed);
    }

    private static void standsUp(GameTestArena a) {
        Camel camel = camel(a, 0, 0);
        Guard guard = guard(a, 3, 0);
        guard.setNoAi(true);
        camel.sitDown();
        a.helper.startSequence().thenIdle(60)
                .thenExecute(() -> {
                    a.check(camel.isCamelSitting(), "setup: the camel should still sit");
                    board(a, guard, camel);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    a.check(!camel.isCamelSitting(), "the camel should get up for its guard");
                    a.succeed();
                });
    }

    /** A camel with a guard and a guard on foot walk side by side; their distances over the same ticks are compared. */
    private static void speeds(GameTestArena a, double duty) {
        speeds(a, false, duty);
    }

    private static void speeds(GameTestArena a, boolean charge) {
        speeds(a, charge, 0.6);
    }

    /** Long, as a guard on foot now and then loses over a block to a new path; short enough that neither reaches its target. */
    private static final int SPEED_TICKS = 100;

    /** {@code duty}: the foot guard's duty modifier; the camel gets it through Camels.dutyModifier. */
    private static void speeds(GameTestArena a, boolean charge, double duty) {
        Camel camel = camel(a, -30, 0);
        Guard rider = guard(a, -30, 0);
        board(a, rider, camel);
        Guard walker = guard(a, -30, 8);
        Vec3[] from = new Vec3[2];
        int[] tick = new int[1];
        a.helper.onEachTick(() -> {
            if (++tick[0] > 25 + SPEED_TICKS + 5) return;
            // Repeated, so no stroll of the base mod takes over.
            double modifier = charge ? 1.0 : Camels.dutyModifier(rider, duty < 0.55, duty);
            if (tick[0] % 5 == 1) {
                walkEast(a, rider, 0, modifier);
                // The pace of the same goal on foot.
                walkEast(a, walker, 8, charge ? 1.0 : duty);
            }
        });
        a.helper.startSequence().thenIdle(25)
                .thenExecute(() -> {
                    from[0] = camel.position();
                    from[1] = walker.position();
                })
                .thenIdle(SPEED_TICKS)
                .thenExecute(() -> {
                    double mounted = camel.position().distanceTo(from[0]);
                    double foot = walker.position().distanceTo(from[1]);
                    double ratio = mounted / foot;
                    com.mojang.logging.LogUtils.getLogger().info("Camel {} blocks, foot guard {} blocks in {} ticks (charge: {})", mounted, foot, SPEED_TICKS, charge);
                    a.check(foot > 3, "setup: the foot guard should walk, went " + foot);
                    a.check(ratio > 0.8 && ratio < 1.25,
                            "camel " + mounted + " against foot " + foot + " blocks, ratio " + ratio);
                    a.succeed();
                });
    }

    /** The same camel, first at full travel pace, then at the modifier a spear charge uses (Camels.chargeModifier). */
    private static void chargeAgainstTravel(GameTestArena a) {
        Camel camel = camel(a, -30, 0);
        Guard rider = guard(a, -30, 0);
        board(a, rider, camel);
        double chargeModifier = Camels.chargeModifier(rider).orElseThrow();
        boolean[] charging = new boolean[1];
        int[] tick = new int[1];
        a.helper.onEachTick(() -> {
            if (++tick[0] % 5 == 1 && tick[0] < 130) walkEast(a, rider, 0, charging[0] ? chargeModifier : 1.0);
        });
        Vec3[] from = new Vec3[1];
        double[] travel = new double[1];
        a.helper.startSequence().thenIdle(25)
                .thenExecute(() -> from[0] = camel.position())
                .thenIdle(40)
                .thenExecute(() -> {
                    travel[0] = camel.position().distanceTo(from[0]) * 30 / 40;
                    charging[0] = true;
                })
                .thenIdle(20)
                .thenExecute(() -> from[0] = camel.position())
                .thenIdle(30)
                .thenExecute(() -> {
                    double charge = camel.position().distanceTo(from[0]);
                    com.mojang.logging.LogUtils.getLogger().info("Camel travel {} blocks, charge {} blocks in 30 ticks (ratio {}, modifier {})", travel[0], charge, charge / travel[0], chargeModifier);
                    a.check(travel[0] > 3, "setup: the camel should walk, went " + travel[0]);
                    a.check(charge >= travel[0] * 1.3, "charge " + charge + " against travel " + travel[0] + " blocks");
                    a.succeed();
                });
    }

    private static void walkEast(GameTestArena a, Mob mob, int z, double modifier) {
        Vec3 target = Vec3.atBottomCenterOf(a.at(15, z));
        mob.getNavigation().moveTo(target.x, target.y, target.z, modifier);
    }

    private static void secondRider(GameTestArena a) {
        Camel camel = camel(a, 0, 0);
        camel.setNoAi(true);
        var speed = camel.getAttribute(Attributes.MOVEMENT_SPEED);
        double base = speed.getValue();
        Guard driver = guard(a, 0, 0);
        Guard gunner = guard(a, 2, 0);
        board(a, driver, camel);
        double ridden = speed.getValue();
        board(a, gunner, camel);
        a.check(camel.getPassengers().size() == 2 && camel.getFirstPassenger() == driver, "setup: driver in front, gunner behind");
        a.check(speed.getValue() == ridden, "a second rider changes nothing, " + ridden + " became " + speed.getValue());
        gunner.stopRiding();
        a.check(speed.getModifier(Mounts.COMPENSATOR_ID) == null && speed.getModifier(Mounts.SPEED_ID) != null,
                "only our own modifier stays when the back rider leaves");
        a.check(speed.getValue() == ridden, "speed after the back rider left: " + speed.getValue());
        driver.stopRiding();
        a.check(speed.getValue() == base, "nobody on it: base speed " + base + ", got " + speed.getValue());
        a.succeed();
    }
}
