package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.PortalAvoid;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards plan paths around nether portal blocks, and through them when the config says so. */
// Dedicated-server dist only: see ModelGameTests.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class PortalAvoidGameTests {
    private PortalAvoidGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "portal_avoid_detour");
        var env = event.registerEnvironment(id);
        register(event, "portal_avoid_front", PortalAvoidGameTests::inFront);
        register(event, "portal_avoid_corridor", PortalAvoidGameTests::corridor);
        register(event, "portal_avoid_horse_from_north", PortalAvoidGameTests::horseFromNorth);
        register(event, "portal_avoid_horse_from_west", PortalAvoidGameTests::horseFromWest);
        GameTestArena.register(event, "portal_avoid_back_off", 100, a -> backOff(a, true));
        GameTestArena.register(event, "portal_avoid_back_off_config_off", 100, a -> backOff(a, false));
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 100, 1, true), PortalAvoidGameTests::detour));
    }

    private static void register(RegisterGameTestsEvent event, String name, java.util.function.Consumer<GameTestHelper> test) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 100, 1, true), test));
    }

    private static void floor(GameTestHelper helper) {
        floor(helper, 8, 9);
    }

    /** Instances of a repeated test sit 6 apart in x and 8 in z: a smaller floor keeps them off each other. */
    private static void floor(GameTestHelper helper, int maxX, int maxZ) {
        for (int x = 0; x <= maxX; x++) {
            for (int z = 0; z <= maxZ; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE.defaultBlockState());
                helper.setBlock(new BlockPos(x, 2, z), Blocks.AIR.defaultBlockState());
                helper.setBlock(new BlockPos(x, 3, z), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static void portal(GameTestHelper helper, int x, int z) {
        // Flag 16 skips shape updates, or the frameless portal would remove itself.
        for (int y = 2; y <= 3; y++) {
            helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x, y, z)), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
        }
    }

    private static boolean portalAt(GameTestHelper helper, BlockPos abs) {
        return helper.getLevel().getBlockState(abs).is(Blocks.NETHER_PORTAL) || helper.getLevel().getBlockState(abs.above()).is(Blocks.NETHER_PORTAL);
    }

    private static Guard guard(GameTestHelper helper, int x, int z) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(x, 2, z));
        guard.setNoAi(true);
        // Vanilla plans no ground path for a mob in the air, and without AI a fresh guard never lands.
        guard.setOnGround(true);
        return guard;
    }

    /** Floor at y 1 for x 0..8, z 0..9; a wall of portal blocks at x 4, z 0..4; open ground from z 6 on. */
    private static void detour(GameTestHelper helper) {
        floor(helper);
        for (int z = 0; z <= 4; z++) portal(helper, 4, z);
        Guard guard = guard(helper, 1, 2);
        BlockPos target = helper.absolutePos(new BlockPos(7, 2, 2));
        boolean before = GarrisonConfig.AVOID_PORTALS.get();
        try {
            GarrisonConfig.AVOID_PORTALS.set(true);
            Path avoiding = guard.getNavigation().createPath(target, 0);
            helper.assertTrue(avoiding != null && avoiding.canReach(), "a way around the portal wall exists");
            for (int i = 0; i < avoiding.getNodeCount(); i++) {
                BlockPos node = avoiding.getNode(i).asBlockPos();
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    helper.assertFalse(portalAt(helper, node.relative(d)) || portalAt(helper, node),
                            "with room around, no node beside a portal, got " + node);
                }
            }
            GarrisonConfig.AVOID_PORTALS.set(false);
            Path straight = guard.getNavigation().createPath(target, 0);
            helper.assertTrue(straight != null && straight.getNodeCount() < avoiding.getNodeCount(),
                    "with the config off the short way through the portals is taken");
        } finally {
            GarrisonConfig.AVOID_PORTALS.set(before);
        }
        helper.succeed();
    }

    /** A post directly in front of a portal stays reachable, without entering it. */
    private static void inFront(GameTestHelper helper) {
        floor(helper);
        for (int z = 0; z <= 4; z++) portal(helper, 4, z);
        Guard guard = guard(helper, 1, 2);
        BlockPos front = helper.absolutePos(new BlockPos(3, 2, 2));
        Path path = guard.getNavigation().createPath(front, 0);
        helper.assertTrue(path != null && path.canReach(), "the spot in front of the portal is reachable");
        for (int i = 0; i < path.getNodeCount(); i++) {
            helper.assertFalse(portalAt(helper, path.getNode(i).asBlockPos()), "no node in a portal");
        }
        helper.assertTrue(path.getEndNode().asBlockPos().equals(front), "the path ends in front of the portal");
        helper.succeed();
    }

    /** A one-wide corridor with a portal in its side wall: the guard passes along it, never through the portal. */
    private static void corridor(GameTestHelper helper) {
        floor(helper);
        for (int x = 0; x <= 8; x++) {
            for (int y = 2; y <= 3; y++) {
                helper.setBlock(new BlockPos(x, y, 1), Blocks.STONE.defaultBlockState());
                helper.setBlock(new BlockPos(x, y, 3), Blocks.STONE.defaultBlockState());
            }
        }
        portal(helper, 4, 1);
        Guard guard = guard(helper, 1, 2);
        Path path = guard.getNavigation().createPath(helper.absolutePos(new BlockPos(7, 2, 2)), 0);
        helper.assertTrue(path != null && path.canReach(), "the corridor past the portal is passable");
        for (int i = 0; i < path.getNodeCount(); i++) {
            helper.assertFalse(portalAt(helper, path.getNode(i).asBlockPos()), "no node in the portal");
        }
        helper.succeed();
    }

    private static boolean footprintHasPortal(GameTestHelper helper, BlockPos node, int width) {
        for (int dx = 0; dx < width; dx++) {
            for (int dz = 0; dz < width; dz++) {
                if (portalAt(helper, node.offset(dx, 0, dz))) return true;
            }
        }
        return false;
    }

    private static net.minecraft.world.entity.animal.equine.Horse mountedHorse(GameTestHelper helper, int x, int z) {
        var spawned = io.github.linusx1402.garrison.worldgen.GuardSpawns.spawnMountedGuard(helper.getLevel(),
                helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(x, 2, z))), 0f,
                io.github.linusx1402.garrison.worldgen.GuardSpawns.MountType.HORSE, net.minecraft.util.RandomSource.create(3));
        helper.assertTrue(spawned.isPresent(), "a mounted guard was spawned");
        var horse = (net.minecraft.world.entity.animal.equine.Horse) spawned.get().getVehicle();
        horse.setNoAi(true);
        horse.setOnGround(true);
        return horse;
    }

    private static void horseAvoidsFootprint(GameTestHelper helper, boolean fromNorth) {
        floor(helper);
        // A wall of portals across the way; the way around is at the end of the wall.
        for (int i = 0; i <= 5; i++) {
            if (fromNorth) portal(helper, i, 5);
            else portal(helper, 5, i);
        }
        var horse = mountedHorse(helper, fromNorth ? 2 : 1, fromNorth ? 1 : 2);
        BlockPos target = helper.absolutePos(fromNorth ? new BlockPos(2, 2, 8) : new BlockPos(8, 2, 2));
        boolean before = GarrisonConfig.AVOID_PORTALS.get();
        try {
            GarrisonConfig.AVOID_PORTALS.set(true);
            Path path = horse.getNavigation().createPath(target, 0);
            helper.assertTrue(path != null && path.getNodeCount() > 0, "a path around the wall exists");
            for (int i = 0; i < path.getNodeCount(); i++) {
                BlockPos node = path.getNode(i).asBlockPos();
                helper.assertFalse(footprintHasPortal(helper, node, 2), "the horse's 2x2 footprint at node " + node + " holds a portal");
            }
        } finally {
            GarrisonConfig.AVOID_PORTALS.set(before);
        }
        helper.succeed();
    }

    /** Horse and rider coming from the north of a portal wall: no node whose footprint reaches into it. */
    private static void horseFromNorth(GameTestHelper helper) {
        horseAvoidsFootprint(helper, true);
    }

    /** The same coming from the west. */
    private static void horseFromWest(GameTestHelper helper) {
        horseAvoidsFootprint(helper, false);
    }

    /**
     * Strafes a goal-less guard (facing south, so backwards is north) towards a portal wall three cells behind it. In an arena of its own:
     * near the test grid other tests switch chunks off, the guard then stands frozen, and both tests would show nothing.
     */
    private static void backOff(GameTestArena a, boolean avoid) {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                a.level.setBlockAndUpdate(a.at(x, z).below(), Blocks.STONE.defaultBlockState());
                for (int y = 0; y <= 2; y++) a.level.setBlockAndUpdate(a.at(x, z).above(y), Blocks.AIR.defaultBlockState());
            }
        }
        // Flag 16 skips shape updates, or the frameless portal would remove itself.
        for (int x = -4; x <= 4; x++) {
            for (int y = 0; y <= 1; y++) a.level.setBlock(a.at(x, -3).above(y), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
        }
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.centre, g -> {});
        guard.goalSelector.removeAllGoals(goal -> true);
        guard.targetSelector.removeAllGoals(goal -> true);
        double startZ = guard.getZ();
        boolean before = GarrisonConfig.AVOID_PORTALS.get();
        GarrisonConfig.AVOID_PORTALS.set(avoid);
        boolean[] touched = {false};
        double[] moved = {0.0};
        int ticksBefore = guard.tickCount;
        a.helper.startSequence().thenExecuteFor(60, () -> {
            if (touched[0]) return;
            // A non-player that touches a portal is carried off within the same tick, before this check can see the box:
            // gone from the world counts as having entered the portal.
            if (guard.isRemoved() || guard.level() != a.level) {
                touched[0] = true;
                return;
            }
            moved[0] = startZ - guard.getZ();
            var box = guard.getBoundingBox();
            if (PortalAvoid.boxInPortal((x, y, z) -> a.level.getBlockState(new BlockPos(x, y, z)).is(Blocks.NETHER_PORTAL),
                    box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) {
                touched[0] = true;
                // Gone before the portal can carry it off to the Nether.
                guard.discard();
                return;
            }
            guard.setYRot(0f);
            guard.getMoveControl().strafe(-2.0F, 0.0F);
        }).thenExecute(() -> {
            GarrisonConfig.AVOID_PORTALS.set(before);
            String facts = String.format(java.util.Locale.ROOT, " (moved %.2f back, %d ticks, portal %b)", moved[0], guard.tickCount - ticksBefore,
                    a.level.getBlockState(a.at(0, -3)).is(Blocks.NETHER_PORTAL));
            if (avoid) {
                a.check(!touched[0], "the guard must not touch the portal" + facts);
                a.check(moved[0] > 1.0, "the guard did back off towards the portal" + facts);
            } else {
                a.check(touched[0], "with the config off the guard backs into the portal, so the other test proves something" + facts);
            }
            a.succeed();
        });
    }
}
