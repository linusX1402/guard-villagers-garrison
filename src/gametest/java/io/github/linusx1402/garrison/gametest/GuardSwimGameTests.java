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
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards swim a bit faster than without the mod's bonus. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardSwimGameTests {
    private static final int LENGTH = 30;

    private GuardSwimGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "guard_swims_a_bit_faster", 200, 0, -236_000, GuardSwimGameTests::race);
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
        Guard fast = swimmer(a, base.offset(1, 2, 1));
        Guard plain = swimmer(a, base.offset(1, 2, 4));
        a.check(fast.getAttribute(NeoForgeMod.SWIM_SPEED).hasModifier(GuardSwim.ID), "a guard has the swim bonus");
        plain.getAttribute(NeoForgeMod.SWIM_SPEED).removeModifier(GuardSwim.ID);
        double[] from = new double[2];
        for (int t = 1; t < 100; t++) a.later(t, () -> {
            for (Guard g : new Guard[] {fast, plain}) g.getMoveControl().setWantedPosition(base.getX() + LENGTH + 20, g.getY(), g.getZ(), 1.0);
        });
        a.later(20, () -> {
            from[0] = fast.getX();
            from[1] = plain.getX();
        });
        a.later(90, () -> {
            double ratio = (fast.getX() - from[0]) / (plain.getX() - from[1]);
            a.check(fast.isInWater() && plain.isInWater(), "both are still in the water");
            a.check(ratio > 1.3 && ratio < 1.8, "swims " + ratio + " times as far (" + (fast.getX() - from[0]) + " and " + (plain.getX() - from[1]) + " blocks)");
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
