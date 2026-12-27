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
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 100, 1, true), PortalAvoidGameTests::detour));
    }

    /** Floor at y 1 for x 0..8, z 0..9; a wall of portal blocks at x 4, z 0..4; open ground from z 6 on. */
    private static void detour(GameTestHelper helper) {
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 9; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE.defaultBlockState());
                helper.setBlock(new BlockPos(x, 2, z), Blocks.AIR.defaultBlockState());
                helper.setBlock(new BlockPos(x, 3, z), Blocks.AIR.defaultBlockState());
            }
        }
        for (int z = 0; z <= 4; z++) {
            // Flag 16 skips shape updates, or the frameless portal would remove itself.
            for (int y = 2; y <= 3; y++) {
                helper.getLevel().setBlock(helper.absolutePos(new BlockPos(4, y, z)), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
            }
        }
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(1, 2, 2));
        guard.setNoAi(true);
        BlockPos target = helper.absolutePos(new BlockPos(7, 2, 2));
        boolean before = GarrisonConfig.AVOID_PORTALS.get();
        try {
            GarrisonConfig.AVOID_PORTALS.set(true);
            Path avoiding = guard.getNavigation().createPath(target, 0);
            helper.assertTrue(avoiding != null, "a way around the portal wall exists");
            for (int i = 0; i < avoiding.getNodeCount(); i++) {
                BlockPos node = avoiding.getNode(i).asBlockPos();
                helper.assertTrue(Math.abs(node.getX() - helper.absolutePos(new BlockPos(4, 2, 0)).getX()) > 1
                                || node.getZ() > helper.absolutePos(new BlockPos(0, 2, 5)).getZ(),
                        "no node beside a portal, got " + node);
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
}
