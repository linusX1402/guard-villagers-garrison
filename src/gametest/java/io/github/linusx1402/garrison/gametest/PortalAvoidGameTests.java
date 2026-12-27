package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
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
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 9; z++) {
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
}
