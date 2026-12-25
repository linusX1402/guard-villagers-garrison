package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import java.lang.reflect.Field;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Crossbow guards open fire from 15 blocks (not 8) and their bolts hit a target that far away. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CrossbowRangeGameTests {
    private static final int Z = -142_000;

    private CrossbowRangeGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "crossbow_goal_range_is_15", 40, -94_000, Z, CrossbowRangeGameTests::goalRange);
        M3aArena.register(event, "crossbow_hits_target_at_13", 120, -96_000, Z, CrossbowRangeGameTests::hitsAt13);
    }

    private static void goalRange(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        Goal goal = guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g.getClass().getSimpleName().equals("RangedCrossbowAttackPassiveGoal")).findFirst().orElse(null);
        a.check(goal != null, "the crossbow goal is registered");
        boolean found = false;
        try {
            for (Field f : goal.getClass().getDeclaredFields()) {
                if (f.getType() != float.class) continue;
                f.setAccessible(true);
                float v = f.getFloat(goal);
                found |= v == 15f || v == 225f;
            }
        } catch (ReflectiveOperationException e) {
            a.check(false, "reflection failed: " + e);
        }
        a.check(found, "the goal's attack radius is 15 (or its square)");
        a.finish();
    }

    private static void hitsAt13(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new net.minecraft.world.item.ItemStackTemplate(Items.ARROW)));
        guard.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX() + 0.5, guard.getY(), guard.getZ() + 13);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        guard.setTarget(zombie);
        float before = zombie.getHealth();
        guard.performCrossbowAttack(guard, 1.6f);
        a.later(60, () -> {
            a.check(zombie.getHealth() < before, "the bolt hit the target 13 blocks away (health " + zombie.getHealth() + ")");
            a.finish();
        });
    }
}
