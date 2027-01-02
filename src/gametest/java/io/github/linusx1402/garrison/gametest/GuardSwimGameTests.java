package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardSwim;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards swim about 2.2 blocks per second, whatever speed the goal asks for. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardSwimGameTests {
    private static final int LENGTH = 30;

    private GuardSwimGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "guard_swims_at_a_steady_pace", 200, 0, -236_000, GuardSwimGameTests::race);
    }

    private static void race(M3aArena a) {
        for (int x = 0; x <= LENGTH; x += 10) a.force(a.ground(x, 0));
        a.forceThen(a.ground(LENGTH, 0), () -> swim(a));
    }

    private static void swim(M3aArena a) {
        BlockPos base = a.ground(0, 0);
        // Two lanes of water, three deep, side by side with a wall between them.
        for (int x = -1; x <= LENGTH; x++) for (int z = 0; z <= 6; z++) for (int y = 0; y < 4; y++) {
            boolean wall = x == -1 || x == LENGTH || z % 3 == 0 || y == 0;
            a.level.setBlock(base.offset(x, y, z), (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState(), 2);
        }
        a.onRelease(() -> {
            for (int y = 3; y >= 0; y--) for (int x = -1; x <= LENGTH; x++) for (int z = 0; z <= 6; z++) a.level.setBlock(base.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        });
        Guard[] guards = {swimmer(a, base.offset(1, 2, 1)), swimmer(a, base.offset(1, 2, 4))};
        double[] modifiers = {0.5, 1.0};
        double[] from = new double[2];
        for (int t = 1; t < 100; t++) a.later(t, () -> {
            for (int i = 0; i < 2; i++) guards[i].getMoveControl().setWantedPosition(base.getX() + LENGTH + 20, guards[i].getY(), guards[i].getZ(), modifiers[i]);
        });
        a.later(20, () -> {
            for (int i = 0; i < 2; i++) from[i] = guards[i].getX();
        });
        a.later(80, () -> {
            for (int i = 0; i < 2; i++) {
                double perSecond = (guards[i].getX() - from[i]) / 3.0;
                a.check(guards[i].isInWater(), "guard " + i + " is still in the water");
                a.check(Math.abs(perSecond - GuardSwim.BLOCKS_PER_SECOND) < GuardSwim.BLOCKS_PER_SECOND * 0.15,
                        "guard " + i + " (modifier " + modifiers[i] + ") swims " + perSecond + " blocks per second");
            }
            a.finish();
        });
    }

    private static Guard swimmer(M3aArena a, BlockPos pos) {
        Guard g = a.guard(pos, GuardDuty.UNASSIGNED, false);
        g.removeAllGoals(goal -> true);
        g.targetSelector.removeAllGoals(goal -> true);
        g.goalSelector.addGoal(0, new FloatGoal(g));
        return g;
    }
}
