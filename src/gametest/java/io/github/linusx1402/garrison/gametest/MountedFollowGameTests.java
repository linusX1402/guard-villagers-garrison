package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MountedFollowGoal;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.RideProbe;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.rules.MountedFollowRules;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.block.state.BlockState;
import io.github.linusx1402.garrison.ai.RemountGoal;
import tallestegg.guardvillagers.configuration.GuardConfig;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Following on horseback (B2-2): start/stop distances, catch-up speed, teleport with the horse, the base mod's follow switched off. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedFollowGameTests {
    private MountedFollowGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mounted_follow_start_stop", 600, MountedFollowGameTests::startStop);
        GameTestArena.register(event, "mounted_follow_catch_up", 200, MountedFollowGameTests::catchUp);
        GameTestArena.register(event, "mounted_follow_teleport", 300, MountedFollowGameTests::teleports);
        GameTestArena.register(event, "mounted_follow_no_spot_no_teleport", 300, MountedFollowGameTests::noSpot);
        GameTestArena.register(event, "mounted_follow_base_follow_off", 400, MountedFollowGameTests::baseFollowOff);
        GameTestArena.register(event, "mounted_follow_remount_then_follow", 600, MountedFollowGameTests::remountThenFollow);
        GameTestArena.register(event, "mounted_follow_unseat_stops_horse", 300, MountedFollowGameTests::unseatStopsHorse);
        GameTestArena.register(event, "mounted_follow_leashed_no_teleport", 300, MountedFollowGameTests::leashedNoTeleport);
        GameTestArena.register(event, "mounted_follow_teleport_option_off", 300, MountedFollowGameTests::teleportOptionOff);
        GameTestArena.register(event, "mounted_follow_spot_refuses_hazards", 100, MountedFollowGameTests::spotRefusesHazards);
        GameTestArena.register(event, "mounted_follow_low_roof_stops", 400, MountedFollowGameTests::lowRoofStops);
        GameTestArena.register(event, "mounted_low_roof_paths", 200, MountedFollowGameTests::lowRoofPaths);
        GameTestArena.register(event, "mounted_follow_high_roof_passes", 400, MountedFollowGameTests::highRoofPasses);
        GameTestArena.register(event, "mounted_follow_ground_speed", 1200, MountedFollowGameTests::groundSpeed);
    }

    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 0.5, a.centre.getY(), a.centre.getZ() + 0.5);
        return player;
    }

    /** A guard on its own saddled horse (the horse keeps its AI: it has to walk), following {@code leader}. {@code horseOut} receives the horse. */
    private static Guard rider(GameTestArena a, ServerPlayer leader, BlockPos at, Horse[] horseOut) {
        Guard guard = foot(a, leader, at);
        Horse horse = a.spawn(EntityTypes.HORSE, at, h -> {
            h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.225);
            h.setTamed(true);
            h.setOwner(leader);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        horseOut[0] = horse;
        return guard;
    }

    private static Guard foot(GameTestArena a, ServerPlayer leader, BlockPos at) {
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), at, g -> g.setData(ModAttachments.GUARD_DUTY,
                GuardDuty.UNASSIGNED.withCommander(Optional.of(leader.getUUID())).withLeader(Optional.of(leader.getUUID()))));
        guard.setFollowing(true);
        return guard;
    }

    private static boolean running(Guard guard, Class<? extends Goal> type) {
        return guard.goalSelector.getAvailableGoals().stream().anyMatch(w -> type.isInstance(w.getGoal()) && w.isRunning());
    }

    private static MountedFollowGoal goal(Guard guard) {
        return guard.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal).filter(MountedFollowGoal.class::isInstance)
                .map(MountedFollowGoal.class::cast).findFirst().orElseThrow(() -> new AssertionError("MountedFollowGoal is not installed"));
    }

    private static void startStop(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(9, 0), h);
        // A follower near its leader still strolls (base mod, on foot too); here only the follow may move it.
        guard.goalSelector.removeAllGoals(g -> g instanceof RandomStrollGoal);
        double[] last = new double[2];
        a.helper.startSequence().thenExecute(() -> {
            a.check(Mounts.ridesOwnMount(guard), "setup: riding the own mount");
            a.check(guard.distanceTo(player) < 10, "setup: inside the start distance, was " + guard.distanceTo(player));
            last[0] = guard.getX();
            last[1] = guard.getZ();
        }).thenIdle(60).thenExecute(() -> {
            a.check(Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]) < 0.5, "inside the start distance: stays");
            a.check(!running(guard, MountedFollowGoal.class), "the goal is idle inside the start distance");
            player.setPos(guard.getX() - 14, a.centre.getY(), guard.getZ());
        }).thenWaitUntil(() -> a.check(running(guard, MountedFollowGoal.class), "starts above the start distance")).thenWaitUntil(() -> {
            a.check(guard.distanceTo(player) <= 5.5, "rides up to the stop distance, was " + guard.distanceTo(player));
        }).thenWaitUntil(() -> a.check(!running(guard, MountedFollowGoal.class), "the goal stops")).thenExecute(() -> {
            // measured from the moment the goal has stopped: what is left is coasting
            last[0] = guard.getX();
            last[1] = guard.getZ();
        }).thenIdle(30).thenExecute(() -> {
            a.check(!running(guard, MountedFollowGoal.class), "the goal stopped");
            a.check(Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]) < 1.5, "stands near the stop distance, moved "
                    + Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]));
            a.check(guard.distanceTo(player) >= 2.0, "does not ride into the leader, was " + guard.distanceTo(player));
            a.check(Mounts.ridesOwnMount(guard), "still riding");
            a.succeed();
        });
    }

    private static void catchUp(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard near = rider(a, player, a.at(0, 15), h);
        Guard far = rider(a, player, a.at(-4, -26), new Horse[1]);
        a.helper.startSequence().thenWaitUntil(() -> {
            a.check(running(near, MountedFollowGoal.class) && running(far, MountedFollowGoal.class), "both follow");
            a.check(goal(near).speed() == MountedFollowRules.FOLLOW_SPEED, "inside the catch-up distance: normal speed, was " + goal(near).speed());
            a.check(goal(far).speed() == MountedFollowRules.CATCH_UP_SPEED, "beyond the catch-up distance: catch-up speed, was " + goal(far).speed());
        }).thenExecute(a::succeed);
    }

    private static void teleports(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(0, 40), h);
        a.helper.startSequence().thenWaitUntil(() -> {
            a.check(guard.distanceTo(player) < 8, "the guard is next to the leader, was " + guard.distanceTo(player));
            a.check(h[0].distanceTo(player) < 8, "the horse is next to the leader, was " + h[0].distanceTo(player));
            a.check(h[0].distanceTo(guard) < 1.5, "horse and rider together");
            a.check(Mounts.ridesOwnMount(guard) && guard.getVehicle() == h[0], "the rider is still seated");
        }).thenExecute(a::succeed);
    }

    /** A roof two blocks over the whole ring around the leader: no horse fits, so nothing may jump. */
    private static void noSpot(GameTestArena a) {
        ServerPlayer player = player(a);
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) a.level.setBlock(a.centre.offset(x, 2, z), Blocks.STONE.defaultBlockState(), 3);
        }
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(0, 60), h);
        double[] last = {guard.getX(), guard.getZ()};
        int[] ticks = {0};
        boolean[] jumped = {false};
        a.helper.startSequence().thenWaitUntil(() -> {
            if (Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]) > 5) jumped[0] = true;
            last[0] = guard.getX();
            last[1] = guard.getZ();
            a.check(++ticks[0] >= 80, "watching the guard");
        }).thenExecute(() -> {
            for (int x = -8; x <= 8; x++) {
                for (int z = -8; z <= 8; z++) a.level.setBlock(a.centre.offset(x, 2, z), Blocks.AIR.defaultBlockState(), 3);
            }
            a.check(!jumped[0], "no clear spot: the guard keeps catching up on foot-speed, it never jumps");
            a.check(guard.distanceTo(player) > 20, "still far away, was " + guard.distanceTo(player));
            a.check(Mounts.ridesOwnMount(guard), "still riding");
            a.succeed();
        });
    }

    private static void baseFollowOff(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard mounted = rider(a, player, a.at(0, 40), h);
        Guard onFoot = foot(a, player, a.at(30, 0));
        // the base teleport must not run for a rider (it would move the rider alone)
        double x = mounted.getX();
        double z = mounted.getZ();
        mounted.tryToTeleportToOwner();
        a.check(mounted.getX() == x && mounted.getZ() == z && Mounts.ridesOwnMount(mounted), "tryToTeleportToOwner is skipped while riding the own mount");
        boolean[] baseRanOnFoot = {false};
        a.helper.startSequence().thenWaitUntil(() -> {
            a.check(mounted.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof Guard.FollowHeroGoal),
                    "setup: the base follow goal is installed");
            a.check(!running(mounted, Guard.FollowHeroGoal.class), "the base follow does not run while riding the own mount");
            a.check(running(mounted, MountedFollowGoal.class), "the mounted follow runs instead");
            if (running(onFoot, Guard.FollowHeroGoal.class)) baseRanOnFoot[0] = true;
            a.check(baseRanOnFoot[0], "control: the base follow still runs for a guard on foot");
        }).thenExecute(a::succeed);
    }

    /** RemountGoal (2) beats the base and mounted follow (4) for MOVE; after the remount the guard follows mounted again. */
    private static void remountThenFollow(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(14, 0), h);
        boolean[] remountRan = {false};
        boolean[] followRanDuringRemount = {false};
        a.helper.startSequence().thenExecute(() -> {
            guard.stopRiding();
            a.check(Mounts.link(guard).unseatedAt() > 0, "the unseat is noticed");
        }).thenWaitUntil(() -> {
            // Goals are re-evaluated every second tick: a follow goal from before the unseat may report running for one tick, so
            // only the ticks while the RemountGoal itself runs count.
            if (running(guard, RemountGoal.class)) {
                remountRan[0] = true;
                if (running(guard, Guard.FollowHeroGoal.class) || running(guard, MountedFollowGoal.class)) followRanDuringRemount[0] = true;
            }
            a.check(Mounts.ridesOwnMount(guard), "the guard is back on its horse");
        }).thenWaitUntil(() -> {
            a.check(remountRan[0], "the RemountGoal ran");
            a.check(!followRanDuringRemount[0], "no follow goal took the MOVE flag from the remount");
            a.check(running(guard, MountedFollowGoal.class), "keeps following, mounted");
        }).thenExecute(a::succeed);
    }

    /** The horse was sent after the leader; once the guard is unseated and fights, the horse must stand, so the remount stays possible. */
    private static void unseatStopsHorse(GameTestArena a) {
        ServerPlayer player = player(a);
        player.setPos(a.centre.getX() + 0.5, a.centre.getY(), a.centre.getZ() + 18.5);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(0, 0), h);
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(0, -2), z -> z.setNoAi(true));
        double[] at = new double[2];
        a.helper.startSequence().thenWaitUntil(() -> {
            a.check(running(guard, MountedFollowGoal.class) && !h[0].getNavigation().isDone(), "setup: the horse is on its way");
        }).thenExecute(() -> {
            guard.setTarget(zombie);
            guard.stopRiding();
            a.check(h[0].getNavigation().isDone(), "the horse's navigation is stopped at the unseat");
            at[0] = h[0].getX();
            at[1] = h[0].getZ();
        }).thenIdle(40).thenExecute(() -> {
            a.check(Math.hypot(h[0].getX() - at[0], h[0].getZ() - at[1]) < 3.0,
                    "the horse stands (coasting only), moved " + Math.hypot(h[0].getX() - at[0], h[0].getZ() - at[1]));
            a.succeed();
        });
    }

    /** A leashed horse is neither followed nor teleported: the lead would be torn. */
    private static void leashedNoTeleport(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(0, 60), h);
        h[0].setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(a.level, a.centre.offset(0, 0, 60)), true);
        double[] at = {guard.getX(), guard.getZ()};
        a.helper.startSequence().thenIdle(100).thenExecute(() -> {
            a.check(h[0].isLeashed(), "still on the lead");
            a.check(Math.hypot(guard.getX() - at[0], guard.getZ() - at[1]) < 4.0, "no teleport, no ride: moved "
                    + Math.hypot(guard.getX() - at[0], guard.getZ() - at[1]));
            a.check(!running(guard, MountedFollowGoal.class), "the follow does not run while the horse is leashed");
            a.succeed();
        });
    }

    /** The base mod's option "guardTeleport" also switches the mounted teleport off. */
    private static void teleportOptionOff(GameTestArena a) {
        boolean before = GuardConfig.COMMON.guardTeleport.get();
        GuardConfig.COMMON.guardTeleport.set(false);
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(0, 60), h);
        double[] at = {guard.getX(), guard.getZ()};
        double[] last = {guard.getX(), guard.getZ()};
        boolean[] jumped = {false};
        a.helper.onEachTick(() -> {
            if (Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]) > 5) jumped[0] = true;
            last[0] = guard.getX();
            last[1] = guard.getZ();
        });
        // idle, never wait: a failed wait would end the test without the restore below
        a.helper.startSequence().thenExecute(() -> { }).thenIdle(150).thenExecute(() -> {
            try {
                a.check(Math.hypot(guard.getX() - at[0], guard.getZ() - at[1]) < 60, "sanity: moved");
                a.check(!jumped[0], "no teleport while guardTeleport is off");
                a.check(guard.distanceTo(player) < 59, "rode towards the leader, was " + guard.distanceTo(player));
            } finally {
                GuardConfig.COMMON.guardTeleport.set(before);
            }
            a.succeed();
        });
    }

    /** findSpot refuses powder snow, fire, magma and leaves; each case is tried over the whole ring, with a control without the hazard. */
    private static void spotRefusesHazards(GameTestArena a) {
        Horse horse = a.spawn(EntityTypes.HORSE, a.at(0, 0), h -> { });
        BlockState ground = a.level.getBlockState(a.centre.below());
        a.helper.startSequence().thenExecute(() -> {
            try {
                a.check(MountedFollowGoal.findSpot(a.level, horse, a.centre, 0) != null, "control: a clear spot exists");
                fill(a, 0, Blocks.POWDER_SNOW.defaultBlockState());
                a.check(MountedFollowGoal.findSpot(a.level, horse, a.centre, 0) == null, "powder snow at the feet: no spot");
                fill(a, 0, Blocks.FIRE.defaultBlockState());
                a.check(MountedFollowGoal.findSpot(a.level, horse, a.centre, 0) == null, "fire at the feet: no spot");
                fill(a, 0, Blocks.AIR.defaultBlockState());
                fill(a, -1, Blocks.MAGMA_BLOCK.defaultBlockState());
                a.check(MountedFollowGoal.findSpot(a.level, horse, a.centre, 0) == null, "magma as the floor: no spot");
                fill(a, -1, Blocks.OAK_LEAVES.defaultBlockState());
                a.check(MountedFollowGoal.findSpot(a.level, horse, a.centre, 0) == null, "leaves as the floor: no spot");
                fill(a, -1, ground);
                a.check(MountedFollowGoal.findSpot(a.level, horse, a.centre, 0) != null, "control again: the spot is back");
            } finally {
                fill(a, 0, Blocks.AIR.defaultBlockState());
                fill(a, -1, ground);
            }
            a.succeed();
        });
    }

    private static void fill(GameTestArena a, int dy, BlockState state) {
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) a.level.setBlock(a.centre.offset(x, dy, z), state, 3);
        }
    }

    /** A roof two blocks over the feet (a two-high tunnel) from x = 4: the rider's head would be in it, so the follower waits outside. */
    private static void lowRoofStops(GameTestArena a) {
        roofRun(a, 2, false);
    }

    private static void highRoofPasses(GameTestArena a) {
        roofRun(a, 3, true);
    }

    private static void roofRun(GameTestArena a, int roofHeight, boolean mustPass) {
        ServerPlayer player = player(a);
        player.setPos(a.centre.getX() + 30.5, a.centre.getY(), a.centre.getZ() + 0.5);
        for (int x = 4; x <= 40; x++) {
            for (int z = -30; z <= 30; z++) a.level.setBlock(a.centre.offset(x, roofHeight, z), Blocks.STONE.defaultBlockState(), 3);
        }
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(-2, 0), h);
        float health = guard.getHealth();
        double[] maxX = {guard.getX()};
        a.helper.startSequence().thenExecute(() -> { }).thenWaitUntil(() -> {
            maxX[0] = Math.max(maxX[0], guard.getX());
            a.check(a.helper.getTick() > 0 && (mustPass ? guard.getX() > a.centre.getX() + 8 : guard.tickCount > 200), "the ride has run");
        }).thenExecute(() -> {
            for (int x = 4; x <= 40; x++) {
                for (int z = -30; z <= 30; z++) a.level.setBlock(a.centre.offset(x, roofHeight, z), Blocks.AIR.defaultBlockState(), 3);
            }
            if (mustPass) {
                a.check(guard.getHealth() >= health, "no damage under a three-high roof");
            } else {
                a.check(maxX[0] < a.centre.getX() + 4.5, "the horse does not ride under a two-high roof, got to x " + (maxX[0] - a.centre.getX()));
                a.check(guard.getHealth() >= health && guard.isAlive(), "no damage");
                a.check(Mounts.ridesOwnMount(guard), "still riding");
            }
            a.succeed();
        });
    }

    private static void roof(GameTestArena a, int fromX, int toX, int fromZ, int toZ, boolean place) {
        BlockState state = (place ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) a.level.setBlock(a.centre.offset(x, 2, z), state, 3);
        }
    }

    private static boolean lowAt(Path path, BlockPos centre, int fromX, int toX, int fromZ, int toZ) {
        for (int i = 1; i < path.getNodeCount(); i++) {
            int x = path.getNode(i).x - centre.getX();
            int z = path.getNode(i).z - centre.getZ();
            // the footprint covers the node and the next column
            if (x + 1 >= fromX && x <= toX && z + 1 >= fromZ && z <= toZ) return true;
        }
        return false;
    }

    /**
     * The search itself counts the rider, so it holds for every goal: around a small low roof, never under a wide one, back out
     * from wherever the horse came to rest at the edge, and out from under a roof.
     */
    private static void lowRoofPaths(GameTestArena a) {
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(-2, 0), h);
        guard.goalSelector.removeAllGoals(g -> true);
        a.helper.startSequence().thenWaitUntil(() -> a.check(h[0].onGround(), "setup: the horse stands")).thenExecute(() -> {
            BlockPos c = a.centre;
            String wrong = null;
            // small enough that the way round stays inside the horse's search range (16 blocks)
            roof(a, 3, 5, -1, 1, true);
            Path around = guard.getNavigation().createPath(a.at(9, 0), 0);
            if (around == null || !around.canReach()) wrong = "a way round a small low roof, got " + around;
            else if (lowAt(around, c, 3, 5, -1, 1)) wrong = "the way round a small low roof stays clear of it";
            guard.getNavigation().stop();
            roof(a, 3, 5, -1, 1, false);

            roof(a, 4, 12, -30, 30, true);
            // the resting places before the edge: every one keeps a way back and none leads in
            for (double x : new double[] {2.7, 3.0, 3.2, 3.5, 3.9}) {
                h[0].setPos(c.getX() + x, c.getY(), c.getZ() + 0.5);
                guard.getNavigation().stop();
                Path back = guard.getNavigation().createPath(a.at(-6, 0), 0);
                if (wrong == null && (back == null || !back.canReach())) wrong = "a way back from x " + x;
                guard.getNavigation().stop();
                Path in = guard.getNavigation().createPath(a.at(9, 0), 0);
                if (wrong == null && in != null && lowAt(in, c, 4, 12, -30, 30)) wrong = "no way in from x " + x;
            }
            // the route checker must agree with the live horse
            if (wrong == null && RideProbe.horsePathLength(a.level, a.at(0, 0), a.at(8, 0)).isPresent()) wrong = "the route checker refuses a low roof";
            if (wrong == null && RideProbe.horsePathLength(a.level, a.at(0, 0), a.at(-8, 0)).isEmpty()) wrong = "the route checker accepts open ground";
            // an inner corner: the centre is clear, the other three columns are low, and so is every neighbour
            h[0].setPos(c.getX() - 9.5, c.getY(), c.getZ() + 0.5);
            roof(a, -14, -6, -4, 4, true);
            roof(a, -10, -10, 0, 0, false);
            guard.getNavigation().stop();
            Path corner = guard.getNavigation().createPath(a.at(-20, 0), 0);
            if (wrong == null && (corner == null || !corner.canReach() || corner.getNodeCount() < 2)) wrong = "a way out of an inner corner";
            roof(a, -14, -6, -4, 4, false);
            // slid under the edge: out again first, although the target is deeper in
            h[0].setPos(c.getX() + 4.4, c.getY(), c.getZ() + 0.5);
            guard.getNavigation().stop();
            Path slid = guard.getNavigation().createPath(a.at(20, 0), 0);
            if (wrong == null && (slid == null || slid.getEndNode().x > c.getX() + 2)) wrong = "a horse that slid under the edge turns back";
            h[0].setPos(c.getX() + 8.5, c.getY(), c.getZ() + 0.5);
            guard.getNavigation().stop();
            Path out = guard.getNavigation().createPath(a.at(-2, 0), 0);
            if (wrong == null && (out == null || !out.canReach())) wrong = "a horse under the roof rides out";
            roof(a, 4, 12, -30, 30, false);
            if (wrong != null) a.check(false, wrong);
            a.succeed();
        });
    }

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    /**
     * Measures ground speed (blocks/s) of a horse with movement speed 0.225 under the guard-mounted modifiers (no compensator,
     * mountedSpeedFactor) for several path speed modifiers, and the distance it coasts after the navigation stops.
     */
    private static void groundSpeed(GameTestArena a) {
        ServerPlayer player = player(a);
        double[] modifiers = {MountedFollowRules.FOLLOW_SPEED, MountedFollowRules.CATCH_UP_SPEED};
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, a.at(0, 0), h);
        guard.setFollowing(false);
        // only the test steers the horse: a stroll of the guard would take over its navigation
        guard.goalSelector.removeAllGoals(g -> true);
        int[] phase = {0, 0};
        double[] mark = new double[2];
        double[] results = new double[modifiers.length];
        a.helper.startSequence().thenExecute(() -> { }).thenWaitUntil(() -> {
            int i = phase[0];
            int t = phase[1]++;
            if (i >= modifiers.length) return;
            if (t == 0) {
                h[0].teleportTo(a.centre.getX() + 0.5, a.centre.getY(), a.centre.getZ() - 60.5);
                h[0].setDeltaMovement(0, 0, 0);
            }
            if (t % 10 == 1) h[0].getNavigation().moveTo(a.centre.getX() + 0.5, a.centre.getY(), a.centre.getZ() + 40.5, modifiers[i]);
            if (t == 60) {
                mark[0] = h[0].getX();
                mark[1] = h[0].getZ();
            }
            if (t == 120) {
                results[i] = Math.hypot(h[0].getX() - mark[0], h[0].getZ() - mark[1]) / 60.0 * 20.0;
                LOGGER.info("F6-MEASURE modifier {} -> {} blocks/s", modifiers[i], results[i]);
                h[0].getNavigation().stop();
                mark[0] = h[0].getX();
                mark[1] = h[0].getZ();
            }
            if (t == 121 + 30) {
                LOGGER.info("F6-MEASURE modifier {} coasts {} blocks after the stop", modifiers[i], Math.hypot(h[0].getX() - mark[0], h[0].getZ() - mark[1]));
                phase[0]++;
                phase[1] = 0;
            }
            a.check(false, "measuring " + i);
        }).thenWaitUntil(() -> a.check(phase[0] >= modifiers.length, "measured")).thenExecute(() -> {
            // Lower bound 0.85, not 0.9: the steady horse speed is 8.588 blocks/s in every run, so 0.9 * 9.486 = 8.537 leaves no room, and a single lost tick in the window gave 8.423 once.
            a.check(results[0] >= 0.85 * 42.16 * 0.225 && results[0] <= 1.1 * 42.16 * 0.225, "follow modifier 1.0 is the speed a player rides (42.16 * 0.225 = 9.5 blocks/s): " + results[0] + " blocks/s");
            a.check(results[1] >= 0.85 * 42.16 * 0.225 && results[1] <= 1.1 * 42.16 * 0.225, "catch-up modifier is the same 1.0: " + results[1] + " blocks/s");
            a.succeed();
        });
    }
}
