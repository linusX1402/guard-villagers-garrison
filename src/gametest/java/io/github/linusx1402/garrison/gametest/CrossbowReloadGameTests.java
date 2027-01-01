package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import java.util.List;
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
        M3aArena.register(event, "drawing_slows_on_foot", 100, -94_000, Z, CrossbowReloadGameTests::drawingSlows);
    }

    private static Guard crossbowGuard(M3aArena a, BlockPos pos) {
        Guard guard = a.guard(pos, GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        return guard;
    }

    /** Real pace (the square of the speed attribute) while drawing a bow or loading a crossbow, and after it. */
    private static void drawingSlows(M3aArena a) {
        for (net.minecraft.world.item.Item weapon : List.of(Items.BOW, Items.CROSSBOW)) {
            Guard guard = a.guard(a.ground(weapon == Items.BOW ? 0 : 4, 0), GuardDuty.UNASSIGNED, true);
            guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
            var speed = net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED;
            double[] before = new double[1];
            a.later(5, () -> {
                before[0] = guard.getAttributeValue(speed);
                guard.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
            });
            a.later(8, () -> {
                double pace = Math.pow(guard.getAttributeValue(speed) / before[0], 2);
                a.check(guard.isUsingItem() && pace > 0.2 && pace < 0.35, weapon + ": pace while drawing " + pace);
                guard.stopUsingItem();
            });
            a.later(12, () -> a.check(guard.getAttributeValue(speed) == before[0], weapon + ": full speed after the shot"));
        }
        a.later(14, a::finish);
    }

    private static void reloads(M3aArena a) {
        Guard guard = crossbowGuard(a, a.ground(0, 0));
        a.check(!CrossbowItem.isCharged(guard.getMainHandItem()), "starts empty");
        a.later(120, () -> {
            a.check(CrossbowItem.isCharged(guard.getMainHandItem()), "charged within 120 ticks");
            a.finish();
        });
    }

    /**
     * With a target the reload goal never starts, without one it does. The guard has no AI here (its goals are not
     * ticked), so neither the base mod's ranged goal nor its target goals can clear the target behind the test's back
     * (the base ranged goal does, in stop()); the goal's own decision is asked directly. Its check runs every 20th call,
     * so 25 calls cover one full cycle.
     */
    private static void noReloadWithTarget(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        Zombie zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(a.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX() + 10, guard.getY(), guard.getZ());
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        Goal reload = guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g.getClass().getSimpleName().equals("CrossbowReloadGoal")).findFirst().orElse(null);
        a.check(reload != null, "the reload goal is registered");
        guard.setTarget(zombie);
        a.check(guard.getTarget() == zombie, "the guard has a target");
        for (int i = 0; i < 25; i++) a.check(!reload.canUse(), "reload goal does not start with a target (call " + i + ")");
        guard.setTarget(null);
        boolean started = false;
        for (int i = 0; i < 25; i++) started |= reload.canUse();
        a.check(started, "the same goal does start once the target is gone");
        a.finish();
    }
}
