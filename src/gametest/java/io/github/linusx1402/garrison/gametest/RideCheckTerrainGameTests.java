package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.RideLegCheck;
import io.github.linusx1402.garrison.ai.RideProbe;
import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.Rideable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The mounted ride check over long legs and awkward spots on a large arena: legs past houses, targets against walls,
 * legs longer than one probe search, slopes and carpets. Each test builds its own floor and clears the air above it.
 */
// Dedicated-server dist only, like the other game tests.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RideCheckTerrainGameTests {
    private static final double FACTOR = 1.5;
    private static final double SLACK = 8.0;

    private RideCheckTerrainGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "ride_terrain_long_leg_past_houses", 400, RideCheckTerrainGameTests::pastHouses);
        GameTestArena.register(event, "ride_terrain_target_against_walls", 400, RideCheckTerrainGameTests::againstWalls);
        GameTestArena.register(event, "ride_terrain_open_leg_over_90", 400, RideCheckTerrainGameTests::openLong);
        GameTestArena.register(event, "ride_terrain_long_leg_cut_by_door_wall", 400, RideCheckTerrainGameTests::cutByWall);
        GameTestArena.register(event, "ride_terrain_slope_and_carpet", 400, RideCheckTerrainGameTests::slopeAndCarpet);
    }

    /** Floor top is at y-1 of the arena centre; entering fills floor and clears 8 layers of air over the rectangle. */
    private static void prep(GameTestArena a, int xr, int zr) {
        int fy = a.centre.getY() - 1;
        for (int x = -xr; x <= xr; x++) {
            for (int z = -zr; z <= zr; z++) {
                a.level.setBlock(new BlockPos(a.centre.getX() + x, fy, a.centre.getZ() + z), Blocks.STONE.defaultBlockState(), 2);
                for (int dy = 1; dy <= 8; dy++) {
                    a.level.setBlock(new BlockPos(a.centre.getX() + x, fy + dy, a.centre.getZ() + z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Fills relative x0..x1, z0..z1 from {@code h0} to {@code h1} blocks above the floor (1 = feet level). */
    private static void fill(GameTestArena a, int x0, int z0, int x1, int z1, int h0, int h1, Block block) {
        int fy = a.centre.getY() - 1;
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                for (int h = h0; h <= h1; h++) a.level.setBlock(a.at(x, z).atY(fy + h), block.defaultBlockState(), 2);
    }

    private static BlockPos at(GameTestArena a, int x, int z) {
        return a.at(x, z);
    }

    private static RideLegCheck.LegResult leg(GameTestArena a, BlockPos from, BlockPos to) {
        return RideLegCheck.check(a.level, from, to, FACTOR, SLACK);
    }

    private static void pastHouses(GameTestArena a) {
        prep(a, 45, 14);
        // Four house-like blocks in the way of a 70 block leg; the horse walks round each.
        fill(a, -20, -3, -15, 2, 1, 4, Blocks.STONE_BRICKS);
        fill(a, -5, -2, 0, 3, 1, 4, Blocks.STONE_BRICKS);
        fill(a, 10, -4, 15, 1, 1, 4, Blocks.STONE_BRICKS);
        fill(a, 25, -1, 30, 4, 1, 4, Blocks.STONE_BRICKS);
        var r = leg(a, at(a, -35, 0), at(a, 35, 0));
        a.check(r.rideable(), "a 70 block leg past houses should be rideable, got " + r.blockers());
        a.succeed();
    }

    private static void againstWalls(GameTestArena a) {
        prep(a, 30, 14);
        BlockPos target = at(a, 0, 0);
        // A wall right next to the target on each of the four sides, one at a time.
        int[][] sides = {{1, -3, 1, 3}, {-1, -3, -1, 3}, {-3, 1, 3, 1}, {-3, -1, 3, -1}};
        // The other end lies on the open side, so the guard needs no detour round the wall.
        BlockPos[] fars = {at(a, -20, 0), at(a, 20, 0), at(a, 0, -20), at(a, 0, 20)};
        String[] names = {"east", "west", "south", "north"};
        for (int i = 0; i < sides.length; i++) {
            int[] s = sides[i];
            BlockPos far = fars[i];
            fill(a, s[0], s[1], s[2], s[3], 1, 3, Blocks.STONE_BRICKS);
            var in = leg(a, far, target);
            a.check(in.rideable(), "a post with a wall on its " + names[i] + " side should be reachable, got " + in.blockers() + " foot " + RideProbe.footPathLength(a.level, far, target) + " horse " + RideProbe.horsePathLength(a.level, far, target));
            var out = leg(a, target, far);
            a.check(out.rideable(), "a leg starting against a wall on the " + names[i] + " side should be rideable, got " + out.blockers());
            fill(a, s[0], s[1], s[2], s[3], 1, 3, Blocks.AIR);
        }
        a.succeed();
    }

    private static void openLong(GameTestArena a) {
        prep(a, 52, 10);
        var r = leg(a, at(a, -48, 0), at(a, 48, 0));
        a.check(r.rideable(), "an open 96 block leg should pass, got " + r.blockers());
        // The same leg with the end in a chunk that is not ready is UNLOADED, never "too long".
        var gone = leg(a, at(a, -48, 0), at(a, 48, 2000));
        a.check(!gone.rideable() && gone.blockers().get(0).reason() == Rideable.Reason.UNLOADED, "far unloaded end: " + gone.blockers());
        a.succeed();
    }

    private static void cutByWall(GameTestArena a) {
        prep(a, 52, 75);
        // A wall of full blocks across the leg, far longer than the follow range of a probe, with one door a guard opens.
        fill(a, 0, -70, 0, 70, 1, 3, Blocks.STONE_BRICKS);
        BlockPos lower = at(a, 0, 0).atY(a.centre.getY());
        fill(a, 0, 0, 0, 0, 1, 2, Blocks.AIR);
        a.level.setBlock(lower, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        a.level.setBlock(lower.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        var r = leg(a, at(a, -48, 1), at(a, 48, 1));
        a.check(!r.rideable(), "a 96 block leg through a door in a long wall should be refused");
        a.check(r.blockers().stream().anyMatch(b -> b.reason() == Rideable.Reason.DOOR), "expected a DOOR blocker, got " + r.blockers());
        a.succeed();
    }

    private static void slopeAndCarpet(GameTestArena a) {
        prep(a, 12, 8);
        int fy = a.centre.getY() - 1;
        // A ramp rising one block per block, 7 wide.
        for (int k = 1; k <= 6; k++) fill(a, k, -3, k, 3, 1, k, Blocks.STONE_BRICKS);
        var grid = new LevelRideGrid(a.level);
        BlockPos slope = at(a, 3, 0).atY(fy + 4);
        a.check(Rideable.check(grid, slope.getX(), slope.getY(), slope.getZ()).isEmpty(),
                "a spot on a one-in-one slope should be rideable, got " + Rideable.check(grid, slope.getX(), slope.getY(), slope.getZ()));
        // A post in a field of carpet.
        fill(a, -10, -4, -6, 4, 1, 1, Blocks.CARPET.white());
        BlockPos carpet = at(a, -8, 0);
        var r = Rideable.check(grid, carpet.getX(), carpet.getY(), carpet.getZ());
        a.check(r.isEmpty(), "a spot on carpet should be rideable, got " + r);
        a.succeed();
    }
}
