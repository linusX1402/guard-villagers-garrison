package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard with an empty crossbow and no target charges it; one with a target leaves it to the base mod's ranged goal. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CrossbowReloadGameTests {
    private static final int Z = -140_000;

    private CrossbowReloadGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "crossbow_reloads_without_target", 200, -90_000, Z, CrossbowReloadGameTests::reloads);
        M3aArena.register(event, "crossbow_no_reload_with_target", 200, -92_000, Z, CrossbowReloadGameTests::noReloadWithTarget);
    }

    private static Guard crossbowGuard(M3aArena a, BlockPos pos) {
        Guard guard = a.guard(pos, GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        return guard;
    }

    private static void reloads(M3aArena a) {
        Guard guard = crossbowGuard(a, a.ground(0, 0));
        a.check(!CrossbowItem.isCharged(guard.getMainHandItem()), "starts empty");
        a.later(120, () -> {
            a.check(CrossbowItem.isCharged(guard.getMainHandItem()), "charged within 120 ticks");
            a.finish();
        });
    }

    private static void noReloadWithTarget(M3aArena a) {
        Guard guard = crossbowGuard(a, a.ground(0, 0));
        Zombie zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(a.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX() + 30, guard.getY(), guard.getZ());
        zombie.setNoAi(true);
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        guard.setTarget(zombie);
        a.later(5, () -> {
            guard.setTarget(zombie);
            a.later(40, () -> {
                // Our goal never starts with a target; the base ranged goal owns charging then, so only check ours did not run.
                boolean ours = guard.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.isRunning()
                        && g.getGoal().getClass().getSimpleName().equals("CrossbowReloadGoal"));
                a.check(!ours, "reload goal idle while a target exists");
                a.finish();
            });
        });
    }
}
