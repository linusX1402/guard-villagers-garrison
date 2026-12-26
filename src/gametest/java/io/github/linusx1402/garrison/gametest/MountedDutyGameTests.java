package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Duty for a guard on its own horse (B2-1). Allowed roles when mounted: patrol, area, post, home, stay and follow;
 * there is no building-guard role to forbid.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedDutyGameTests {
    private MountedDutyGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mounted_duty_patrol_stays_mounted", 2500, MountedDutyGameTests::patrol);
        GameTestArena.register(event, "mounted_duty_unseat_not_away", 300, MountedDutyGameTests::unseatNotAway);
        GameTestArena.register(event, "mounted_duty_horse_death_not_away", 300, MountedDutyGameTests::horseDeathNotAway);
        GameTestArena.register(event, "mounted_duty_reaches_post", 1500, MountedDutyGameTests::reachesPost);
        GameTestArena.register(event, "mounted_duty_leash_drop_is_away", 300, MountedDutyGameTests::leashDropAway);
        GameTestArena.register(event, "mounted_duty_stuck_stays_mounted", 5000, MountedDutyGameTests::stuckStaysMounted);
        GameTestArena.register(event, "mounted_duty_area_stroll_rideable_only", 4000, MountedDutyGameTests::areaStroll);
    }

    private static GuardDuty assigned(GuardRole role, Territory t) {
        return GuardDuty.UNASSIGNED.withRole(role).withTerritoryId(Optional.of(t.id()))
                .withPostId(t.posts().stream().findFirst().map(Post::id));
    }

    private static double flatDistance(Entity entity, BlockPos pos) {
        return Math.hypot(entity.getBlockX() - pos.getX(), entity.getBlockZ() - pos.getZ());
    }

    /** A guard on its own saddled horse. {@code horseAi} false pins the horse, for tests that move the pair by hand. */
    private static Guard rider(GameTestArena a, BlockPos pos, GuardDuty duty, boolean horseAi, Horse[] horseOut) {
        Guard guard = a.guard(pos, duty);
        Horse horse = a.spawn(EntityTypes.HORSE, pos, h -> {
            h.setNoAi(!horseAi);
            h.setTamed(true);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        horseOut[0] = horse;
        return guard;
    }

    private static void patrol(GameTestArena a) {
        List<BlockPos> points = List.of(a.at(0, 0), a.at(12, 0), a.at(6, 10));
        Territory t = a.territory(List.of(), List.of(), points);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(-3, 0), assigned(GuardRole.PATROL, t), true, h);
        List<Integer> visits = new ArrayList<>();
        a.helper.onEachTick(() -> {
            for (int i = 0; i < points.size(); i++) {
                if (flatDistance(guard, points.get(i)) <= 2 && (visits.isEmpty() || visits.getLast() != i)) visits.add(i);
            }
        });
        a.helper.startSequence().thenWaitUntil(() -> a.check(visits.size() >= 4, "visits so far " + visits)).thenExecute(() -> {
            a.check(visits.subList(0, 4).equals(List.of(0, 1, 2, 0)), "points in order, was " + visits);
            a.check(Mounts.ridesOwnMount(guard), "still on its horse at the end");
            a.succeed();
        });
    }

    /** Post well inside the return distance; the pair is carried beyond it, then the guard is unseated. */
    private static Guard farRider(GameTestArena a, Horse[] h) {
        GarrisonConfig.MAX_RETURN_DISTANCE.set(40);
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        return rider(a, a.at(10, 0), assigned(GuardRole.POST, t), false, h);
    }

    /** Carries the pair (the rider follows the horse) beyond the return distance of the post. */
    private static void carryAway(GameTestArena a, Guard guard, Horse horse) {
        BlockPos to = a.at(60, 0);
        horse.setPos(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
    }

    /** Runs the final checks and puts the config back whatever they do. */
    private static void finish(GameTestArena a, int before, Runnable checks) {
        try {
            checks.run();
        } finally {
            GarrisonConfig.MAX_RETURN_DISTANCE.set(before);
        }
        a.succeed();
    }

    private static void unseatNotAway(GameTestArena a) {
        int before = GarrisonConfig.MAX_RETURN_DISTANCE.get();
        Horse[] h = new Horse[1];
        Guard guard = farRider(a, h);
        Horse horse = h[0];
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> carryAway(a, guard, horse))
                .thenIdle(3)
                .thenExecute(() -> {
                    try {
                        a.check(flatDistance(guard, a.centre) > 40, "setup: the guard is beyond the return distance");
                        guard.stopRiding();
                    } catch (RuntimeException e) {
                        GarrisonConfig.MAX_RETURN_DISTANCE.set(before);
                        throw e;
                    }
                })
                .thenIdle(3)
                .thenExecute(() -> finish(a, before, () -> {
                    a.check(flatDistance(guard, a.centre) > 40, "setup: still far from the post");
                    a.check(!DutyState.of(guard).isAway(), "an unseated guard is not carried away");
                    a.check(horse.isAlive(), "setup");
                }));
    }

    /** The link is cleared at death but the rider is ejected about 20 ticks later; in between it must not count as dismounted from a vehicle. */
    private static void horseDeathNotAway(GameTestArena a) {
        int before = GarrisonConfig.MAX_RETURN_DISTANCE.get();
        Horse[] h = new Horse[1];
        Guard guard = farRider(a, h);
        Horse horse = h[0];
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> carryAway(a, guard, horse))
                .thenIdle(3)
                .thenExecute(() -> {
                    try {
                        a.check(flatDistance(guard, a.centre) > 40, "setup: the guard is beyond the return distance");
                        horse.kill(a.level);
                    } catch (RuntimeException e) {
                        GarrisonConfig.MAX_RETURN_DISTANCE.set(before);
                        throw e;
                    }
                })
                .thenIdle(40)
                .thenExecute(() -> finish(a, before, () -> {
                    a.check(guard.getVehicle() == null && guard.isAlive(), "the guard was ejected and is on foot");
                    a.check(flatDistance(guard, a.centre) > 40, "setup: still far from the post");
                    a.check(!DutyState.of(guard).isAway(), "own mount to foot is never away");
                }));
    }

    /** A rider coming from +x on a two-wide horse stops a block beside the exact column; arriving anywhere in the zone ends the trip. */
    private static void reachesPost(GameTestArena a) {
        BlockPos post = a.at(0, 0);
        Territory t = a.territory(List.of(), List.of(post), List.of());
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(14, 3), assigned(GuardRole.POST, t), true, h);
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(flatDistance(guard, post) <= 2, "the guard reaches the post"))
                .thenIdle(30)
                .thenExecuteFor(100, () -> a.check(Mounts.ridesOwnMount(guard) && flatDistance(guard, post) <= 2 && guard.getNavigation().isDone(),
                        "the trip ended: it stays at the post, mounted, no new path"))
                .thenExecute(a::succeed);
    }

    private static void leashDropAway(GameTestArena a) {
        int before = GarrisonConfig.MAX_RETURN_DISTANCE.get();
        Horse[] h = new Horse[1];
        Guard guard = farRider(a, h);
        Horse horse = h[0];
        Mob holder = a.spawn(EntityTypes.PIG, a.at(11, 0), p -> p.setNoAi(true));
        a.helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    horse.setLeashedTo(holder, true);
                    BlockPos to = a.at(60, 0);
                    for (Entity e : List.of(horse, holder)) e.setPos(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                })
                .thenExecuteFor(10, () -> a.check(!DutyState.of(guard).isAway(), "led away on its horse, the guard is not away yet"))
                .thenExecute(horse::dropLeash)
                .thenIdle(3)
                .thenExecute(() -> finish(a, before, () -> {
                    a.check(Mounts.ridesOwnMount(guard), "still on its horse");
                    a.check(DutyState.of(guard).isAway(), "the lead on its horse dropped far from the post: away");
                }));
    }

    private static void stuckStaysMounted(GameTestArena a) {
        BlockPos post = a.at(12, 0);
        for (BlockPos pos : BlockPos.betweenClosed(post.offset(-1, 0, -1), post.offset(1, 3, 1))) {
            if (pos.getX() != post.getX() || pos.getZ() != post.getZ()) a.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        Territory t = a.territory(List.of(), List.of(post), List.of());
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.centre, assigned(GuardRole.POST, t), true, h);
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(DutyState.of(guard).isStuck(), "the mounted guard blocked from its post becomes stuck"))
                .thenExecuteFor(100, () -> a.check(Mounts.ridesOwnMount(guard), "stuck recovery does not dismount"))
                .thenExecute(a::succeed);
    }

    /** A low roof over part of the area: a horse cannot stand under it, so a mounted guard never strolls there (on top is fine). */
    private static void areaStroll(GameTestArena a) {
        BlockPos from = a.at(3, -4);
        BlockPos to = a.at(8, 4);
        for (BlockPos pos : BlockPos.betweenClosed(from.above(2), to.above(2))) a.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        Territory t = a.territory(List.of(a.rect(-10, -10, 12, 10)), List.of(), List.of());
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(-8, 0), assigned(GuardRole.AREA, t), true, h);
        int[] picked = {0};
        int[] moved = {0};
        BlockPos[] last = {guard.blockPosition()};
        Runnable watch = () -> {
            BlockPos p = guard.blockPosition();
            BlockPos target = guard.getNavigation().getTargetPos();
            if (target != null && target.getY() < from.getY() + 2 && target.getX() >= from.getX() && target.getX() <= to.getX() && target.getZ() >= from.getZ() && target.getZ() <= to.getZ()) picked[0]++;
            if (!p.equals(last[0])) moved[0]++;
            last[0] = p;
        };
        // Stroll lengths and pauses are random, so after the minimum time an unlucky guard gets longer to cover the distance.
        a.helper.startSequence().thenExecuteFor(1200, watch).thenWaitUntil(() -> {
            watch.run();
            a.check(moved[0] > 20, "the mounted area guard strolls, moved " + moved[0]);
        }).thenExecute(() -> {
            a.check(Mounts.ridesOwnMount(guard), "still mounted");
            a.check(picked[0] == 0, "never aims under the low roof, ticks with such a target: " + picked[0]);
            a.succeed();
        });
    }
}
