package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.HelpingGameTests.called;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.guard;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.settlement;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.wide;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.zombie;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyGoal;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.HelpCall;
import io.github.linusx1402.garrison.ai.Helping;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** The help trip (feature/guard-helping, m2-s3): walking to the fight, fighting, returning, re-aiming and ending the call. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HelpTripGameTests {
    private static final int Z = -180_000;

    private HelpTripGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "help_trip_fights_and_returns", 2400, 0, Z, a -> wide(a, HelpTripGameTests::fightsAndReturns));
        M3aArena.register(event, "help_trip_ends_when_threat_dies_elsewhere", 300, 2_000, Z, a -> wide(a, HelpTripGameTests::threatDiesElsewhere));
        M3aArena.register(event, "help_trip_busy_guards_stay", 400, 4_000, Z, a -> wide(a, HelpTripGameTests::busyStay));
        M3aArena.register(event, "help_trip_stays_within_range", 1200, 6_000, Z, a -> wide(a, HelpTripGameTests::withinRange));
        M3aArena.register(event, "help_trip_follows_moving_threat", 1200, 8_000, Z, a -> wide(a, HelpTripGameTests::movingThreat));
        M3aArena.register(event, "help_trip_threat_leaves_range", 600, 10_000, Z, a -> wide(a, HelpTripGameTests::threatLeaves));
        M3aArena.register(event, "help_trip_path_budget", 600, 12_000, Z, a -> wide(a, HelpTripGameTests::pathBudget));
    }

    private static Guard helper(M3aArena a, Settlement s, int x) {
        Guard g = a.guard(a.ground(x, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        return g;
    }

    /** Checks {@code ok} every tick until it holds, then runs {@code then}; fails after {@code limit} ticks. */
    private static void until(M3aArena a, int limit, String what, BooleanSupplier ok, Runnable then) {
        if (ok.getAsBoolean()) {
            then.run();
            return;
        }
        a.check(limit > 0, "timed out waiting for: " + what);
        a.later(1, () -> until(a, limit - 1, what, ok, then));
    }

    private static double distance(BlockPos x, BlockPos y) {
        double dx = x.getX() - y.getX();
        double dz = x.getZ() - y.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static void fightsAndReturns(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 38, GuardRole.HOME);
        Guard helper = helper(a, s, 0);
        Zombie zombie = zombie(a, 40, 2);
        DutyState state = DutyState.of(helper);
        Helping.onThreat(a.level, victim, zombie);
        a.check(called(helper), "the guard 40 blocks away was called");
        until(a, 900, "helper targets the zombie", () -> helper.getTarget() == zombie, () ->
                until(a, 600, "zombie dies", () -> !zombie.isAlive(), () ->
                        until(a, 900, "helper is home again", () -> {
                            var zone = state.activeZone(helper);
                            return zone != null && zone.contains(helper.blockPosition());
                        }, () -> {
                            a.check(state.help(helper) == null, "the call ended");
                            a.finish();
                        })));
    }

    private static void threatDiesElsewhere(M3aArena a) {
        Settlement s = settlement(a);
        Guard helper = helper(a, s, 0);
        Zombie zombie = zombie(a, 40, 0);
        DutyState state = DutyState.of(helper);
        state.answer(new HelpCall(zombie.getUUID(), zombie.blockPosition(), a.level.getGameTime() + 1200), helper.blockPosition());
        a.later(20, () -> {
            a.check(called(helper), "the call is live while the zombie lives");
            zombie.kill(a.level);
            a.later(20, () -> {
                a.check(state.help(helper) == null, "the call is gone after the zombie died");
                a.check(helper.getTarget() == null, "no target");
                a.finish();
            });
        });
    }


    private static void busyStay(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 30, GuardRole.HOME);
        List<Guard> busy = new ArrayList<>();
        // A guard that is busy with a target of its own never answers (HelpRules.mayAnswer). Without AI it keeps that target:
        // a decoy zombie next to it, helmeted so the sun does not kill it. (POST and PATROL guards without a post or route
        // fall back to HOME, and a village guard cannot follow, so those cannot stand for "busy" in a settlement.)
        Zombie decoy = zombie(a, 3, 6);
        decoy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        for (int i = 0; i < 3; i++) {
            Guard g = helper(a, s, 2 + i);
            g.setNoAi(true);
            g.setTarget(decoy);
            busy.add(g);
        }
        // A STAY guard stays at its home spot; check that the role really is kept.
        Guard stay = a.guard(a.ground(6, 0), HelpingGameTests.duty(a, s, GuardRole.STAY), false);
        stay.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        busy.add(stay);
        Zombie zombie = zombie(a, 32, 2);
        // Without a helmet it burns in daylight (Mob.burnUndead also runs without AI) and the check below sees a hurt zombie.
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        Helping.onThreat(a.level, victim, zombie);
        // What matters is that no guard answers the call or goes for the zombie: check that at several moments, and that the
        // zombie, which has no AI, is still alive and unhurt at the end (a guard that fought it would have hurt it).
        a.later(5, () -> a.check(stay.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY).role() == GuardRole.STAY, "the STAY guard keeps its role: "
                + stay.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY).role()));
        for (int t = 50; t < 300; t += 50) {
            a.later(t, () -> {
                for (Guard g : busy) {
                    a.check(!called(g) && g.getTarget() != zombie, "busy guard " + g.getName().getString() + " never answers");
                }
            });
        }
        a.later(300, () -> {
            for (Guard g : busy) {
                a.check(!called(g) && g.getTarget() != zombie, "busy guard " + g.getName().getString() + " never answers");
            }
            a.check(zombie.isAlive() && zombie.getHealth() >= zombie.getMaxHealth(), "nobody went for the zombie");
            a.finish();
        });
    }

    private static void withinRange(M3aArena a) {
        Settlement s = settlement(a);
        Guard helper = helper(a, s, 0);
        Zombie zombie = zombie(a, 44, 0);
        BlockPos start = helper.blockPosition();
        DutyState.of(helper).answer(new HelpCall(zombie.getUUID(), zombie.blockPosition(), a.level.getGameTime() + 1000), start);
        a.later(1000, () -> {
            double limit = GarrisonConfig.HELP_RANGE.get() + GarrisonConfig.HELP_ARRIVE_DISTANCE.get();
            a.check(distance(helper.blockPosition(), zombie.blockPosition()) <= limit, "helper ended within range of the threat's start");
            a.finish();
        });
    }

    private static void movingThreat(M3aArena a) {
        Settlement s = settlement(a);
        Guard helper = helper(a, s, 0);
        Zombie zombie = zombie(a, 16, 0);
        DutyState.of(helper).answer(new HelpCall(zombie.getUUID(), zombie.blockPosition(), a.level.getGameTime() + 1100), helper.blockPosition());
        a.later(20, () -> {
            BlockPos to = a.ground(44, 0);
            zombie.setPos(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
            until(a, 1000, "helper reaches the moved zombie", () -> helper.getTarget() == zombie || !zombie.isAlive(), a::finish);
        });
    }

    private static void threatLeaves(M3aArena a) {
        Settlement s = settlement(a);
        Guard helper = helper(a, s, 0);
        // Out of the guard's own sight but within the help range: a zombie at 16 blocks was sometimes attacked before it was moved away,
        // and a guard in a fight of its own does not look at its call (5 of 60 runs).
        Zombie zombie = zombie(a, 34, 0);
        DutyState state = DutyState.of(helper);
        state.answer(new HelpCall(zombie.getUUID(), zombie.blockPosition(), a.level.getGameTime() + 1100), helper.blockPosition());
        a.later(10, () -> {
            BlockPos to = a.ground(80, 0);
            zombie.setPos(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
            until(a, 100, "the call ends", () -> state.help(helper) == null, () -> {
                a.check(helper.getTarget() == null, "the helper did not take the faraway zombie");
                a.finish();
            });
        });
    }

    private static void pathBudget(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 30, GuardRole.HOME);
        for (int i = 0; i < 8; i++) helper(a, s, i);
        DutyGoal.resetPeakSearches(a.level.dimension());
        List<Zombie> zombies = new ArrayList<>();
        for (int i = 0; i < 6; i++) zombies.add(zombie(a, 32 + i % 3, 2 + i / 3));
        for (Zombie z : zombies) Helping.onThreat(a.level, victim, z);
        a.later(400, () -> {
            int peak = DutyGoal.peakSearchesPerTick(a.level.dimension());
            a.check(peak <= GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.get(), "path searches per tick " + peak + " stay within the budget");
            a.finish();
        });
    }
}
