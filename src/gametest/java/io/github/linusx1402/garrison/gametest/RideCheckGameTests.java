package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.RideLegCheck;
import io.github.linusx1402.garrison.ai.RideProbe;
import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The mounted ride check on real terrain: probe horse and probe guard paths compared, with the blocking cells named.
 * Every arena is walled in, so a horse cannot slip out around the feature under test.
 */
// Dedicated-server dist only, like the other game tests.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RideCheckGameTests {
    private static final double FACTOR = 1.5;
    private static final double SLACK = 8.0;
    private static final int MARGIN = 32;
    /** Arena bounds (relative): floor at y=0, border wall one block outside. */
    private static final int X0 = -2, X1 = 26, Z0 = -2, Z1 = 16;

    private RideCheckGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "ride_check_flat_route", RideCheckGameTests::flat);
        register(event, "ride_check_ladder_refused_ramp_passes", RideCheckGameTests::ladderAndRamp);
        register(event, "ride_check_far_detour_refused", RideCheckGameTests::farDetour);
        register(event, "ride_check_narrow_corridor", RideCheckGameTests::narrow);
        register(event, "ride_check_closed_door", RideCheckGameTests::door);
        register(event, "ride_check_unloaded_chunk", RideCheckGameTests::unloaded);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                // loading the chunks takes many ticks, the server ticks as fast as it can
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 20_200, 1, true), helper -> {
                    List<ChunkPos> chunks = probeChunks(helper);
                    chunks.forEach(c -> helper.getLevel().setChunkForced(c.x(), c.z(), true));
                    helper.startSequence()
                            .thenWaitUntil(() -> helper.assertTrue(
                                    chunks.stream().allMatch(c -> LevelRideGrid.isReady(helper.getLevel(), c.getWorldPosition())),
                                    "chunks around the arena are ready"))
                            .thenExecute(() -> body.accept(helper));
                }));
    }

    /** Every chunk a probe can touch: the arena plus a margin. */
    private static List<ChunkPos> probeChunks(GameTestHelper helper) {
        BlockPos a = helper.absolutePos(new BlockPos(X0, 0, Z0));
        BlockPos b = helper.absolutePos(new BlockPos(X1, 0, Z1));
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = (Math.min(a.getX(), b.getX()) - MARGIN) >> 4; x <= (Math.max(a.getX(), b.getX()) + MARGIN) >> 4; x++) {
            for (int z = (Math.min(a.getZ(), b.getZ()) - MARGIN) >> 4; z <= (Math.max(a.getZ(), b.getZ()) + MARGIN) >> 4; z++) {
                chunks.add(new ChunkPos(x, z));
            }
        }
        return chunks;
    }

    private static void fill(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) helper.setBlock(new BlockPos(x, y, z), block);
    }

    /** Stone floor at y=0, air above, a 4-high border wall around. */
    private static void arena(GameTestHelper helper) {
        fill(helper, X0, 1, Z0, X1, 8, Z1, Blocks.AIR);
        fill(helper, X0, 0, Z0, X1, 0, Z1, Blocks.STONE);
        fill(helper, X0, 1, Z0, X1, 4, Z0, Blocks.STONE);
        fill(helper, X0, 1, Z1, X1, 4, Z1, Blocks.STONE);
        fill(helper, X0, 1, Z0, X0, 4, Z1, Blocks.STONE);
        fill(helper, X1, 1, Z0, X1, 4, Z1, Blocks.STONE);
    }

    private static RideLegCheck.LegResult leg(GameTestHelper helper, BlockPos from, BlockPos to) {
        return RideLegCheck.check(helper.getLevel(), helper.absolutePos(from), helper.absolutePos(to), FACTOR, SLACK);
    }

    private static boolean has(GameTestHelper helper, RideLegCheck.LegResult r, Rideable.Reason reason) {
        return r.blockers().stream().anyMatch(b -> b.reason() == reason);
    }

    private static boolean hasAt(GameTestHelper helper, RideLegCheck.LegResult r, Rideable.Reason reason, int x, int z) {
        return r.blockers().stream().anyMatch(b -> {
            BlockPos rel = helper.relativePos(b.pos());
            return b.reason() == reason && rel.getX() == x && rel.getZ() == z;
        });
    }

    private static void flat(GameTestHelper helper) {
        arena(helper);
        var r = leg(helper, new BlockPos(1, 1, 5), new BlockPos(20, 1, 5));
        helper.assertTrue(r.rideable(), "a flat open route should be rideable, got " + r.blockers());
        helper.assertTrue(r.blockers().isEmpty(), "a rideable leg has no blockers");
        helper.succeed();
    }

    private static void ladderAndRamp(GameTestHelper helper) {
        arena(helper);
        // A tower across the arena, reachable only by a ladder at z=5; its top stands at y=5.
        fill(helper, 8, 1, Z0 + 1, X1 - 1, 4, Z1 - 1, Blocks.STONE);
        for (int y = 1; y <= 4; y++) {
            helper.setBlock(new BlockPos(7, y, 5), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        BlockPos from = new BlockPos(2, 1, 5);
        BlockPos to = new BlockPos(13, 5, 5);
        var refused = leg(helper, from, to);
        helper.assertTrue(!refused.rideable(), "a ladder-only climb should be refused");
        helper.assertTrue(hasAt(helper, refused, Rideable.Reason.LADDER, 7, 5), "expected a LADDER blocker at the ladder, got " + refused.blockers());

        // A 2-wide ramp of full blocks four blocks to the side: the horse detours a few blocks and passes.
        for (int x = 4; x <= 7; x++) {
            fill(helper, x, 1, 9, x, x - 3, 10, Blocks.STONE);
        }
        var passes = leg(helper, from, to);
        helper.assertTrue(passes.rideable(), "a ramp four blocks aside should keep the leg rideable, got " + passes.blockers());
        helper.succeed();
    }

    private static void farDetour(GameTestHelper helper) {
        arena(helper);
        // A tower across the arena with a ladder at z=0 and a ramp only at z=14..15: a guard climbs, a horse walks far round.
        fill(helper, 8, 1, Z0 + 1, X1 - 1, 4, Z1 - 1, Blocks.STONE);
        for (int y = 1; y <= 4; y++) {
            helper.setBlock(new BlockPos(7, y, 0), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        for (int x = 4; x <= 7; x++) {
            fill(helper, x, 1, 14, x, x - 3, 15, Blocks.STONE);
        }
        BlockPos from = new BlockPos(2, 1, 0);
        BlockPos to = new BlockPos(13, 5, 0);
        // A horse path exists (up the ramp) and is too long: the refusal is the detour, not a missing path.
        var horse = RideProbe.horsePathLength(helper.getLevel(), helper.absolutePos(from), helper.absolutePos(to));
        var foot = RideProbe.footPathLength(helper.getLevel(), helper.absolutePos(from), helper.absolutePos(to));
        helper.assertTrue(horse.isPresent() && foot.isPresent(), "setup: both a horse path and a foot path exist: " + horse + " " + foot);
        helper.assertTrue(horse.getAsDouble() > foot.getAsDouble() * FACTOR + SLACK, "setup: the horse path is too long: " + horse + " vs " + foot);
        var r = leg(helper, from, to);
        helper.assertTrue(!r.rideable(), "a detour far beyond factor*foot+slack should be refused");
        helper.assertTrue(!r.blockers().isEmpty(), "a refused leg names at least one blocker");
        helper.succeed();
    }

    private static void narrow(GameTestHelper helper) {
        arena(helper);
        fill(helper, X0 + 1, 1, 4, X1 - 1, 3, 4, Blocks.STONE);
        fill(helper, X0 + 1, 1, 6, X1 - 1, 3, 6, Blocks.STONE);
        var r = leg(helper, new BlockPos(0, 1, 5), new BlockPos(24, 1, 5));
        helper.assertTrue(!r.rideable(), "a 1-wide corridor should be refused");
        helper.assertTrue(has(helper, r, Rideable.Reason.NARROW), "expected a NARROW blocker, got " + r.blockers());
        helper.succeed();
    }

    private static void door(GameTestHelper helper) {
        arena(helper);
        fill(helper, 10, 1, Z0 + 1, 10, 3, Z1 - 1, Blocks.STONE);
        BlockPos lower = new BlockPos(10, 1, 5);
        helper.setBlock(lower, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(lower.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        var r = leg(helper, new BlockPos(5, 1, 5), new BlockPos(15, 1, 5));
        helper.assertTrue(!r.rideable(), "a closed door should refuse the leg");
        helper.assertTrue(has(helper, r, Rideable.Reason.DOOR), "expected a DOOR blocker, got " + r.blockers());
        helper.succeed();
    }

    private static void unloaded(GameTestHelper helper) {
        arena(helper);
        BlockPos far = helper.absolutePos(new BlockPos(1, 1, 1)).offset(1_000_000, 0, 1_000_000);
        helper.assertTrue(!helper.getLevel().hasChunkAt(far), "precondition: the far chunk is not loaded");
        var r = RideLegCheck.check(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)), far, FACTOR, SLACK);
        helper.assertTrue(!r.rideable(), "a leg into an unloaded chunk is not rideable");
        helper.assertTrue(r.blockers().stream().anyMatch(b -> b.reason() == Rideable.Reason.UNLOADED), "expected UNLOADED, got " + r.blockers());
        helper.assertTrue(!helper.getLevel().hasChunkAt(far), "the check must not load the far chunk");
        helper.succeed();
    }
}
