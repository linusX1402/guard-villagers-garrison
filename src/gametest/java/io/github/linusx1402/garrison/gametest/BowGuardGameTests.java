package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Bow guards stand while they draw, back off from a close target, and leave no sideways drift after strafing. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BowGuardGameTests {
    private static final int Z = -150_000;

    private BowGuardGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "bow_guard_stands_while_drawing", 200, -95_000, Z, BowGuardGameTests::standsAndHits);
        M3aArena.register(event, "bow_guard_backs_off_when_close", 120, -96_000, Z, BowGuardGameTests::backsOff);
        M3aArena.register(event, "guard_sideways_input_clears_after_strafe", 60, -97_000, Z, BowGuardGameTests::sidewaysClears);
    }

    private static Guard bowGuard(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.ARROW, 64));
        return guard;
    }

    private static Zombie zombie(M3aArena a, Guard guard, double dz) {
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX(), guard.getY(), guard.getZ() + dz);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        return zombie;
    }

    private static void standsAndHits(M3aArena a) {
        Guard guard = bowGuard(a);
        Zombie zombie = zombie(a, guard, 9);
        float before = zombie.getHealth();
        guard.setTarget(zombie);
        double[] moved = {0};
        double[] last = {guard.getX(), guard.getZ()};
        for (int t = 10; t <= 150; t++) {
            a.later(t, () -> {
                moved[0] += Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]);
                last[0] = guard.getX();
                last[1] = guard.getZ();
            });
        }
        a.later(150, () -> {
            a.check(moved[0] < 1.0, "the guard stood while it drew and shot, it moved " + moved[0] + " blocks");
            a.check(zombie.getHealth() < before, "and still hit the target (health " + zombie.getHealth() + ")");
            a.finish();
        });
    }

    private static void backsOff(M3aArena a) {
        Guard guard = bowGuard(a);
        Zombie zombie = zombie(a, guard, 2.5);
        guard.setTarget(zombie);
        double startDist = guard.distanceTo(zombie);
        a.later(50, () -> {
            a.check(guard.distanceTo(zombie) > startDist + 0.8, "the guard backed off from " + startDist + " to " + guard.distanceTo(zombie));
            a.finish();
        });
    }

    private static void sidewaysClears(M3aArena a) {
        Guard guard = bowGuard(a);
        a.later(5, () -> guard.getMoveControl().strafe(0.5F, 0.5F));
        a.later(12, () -> {
            a.check(guard.xxa == 0.0F, "no sideways input is left after the strafe ended: " + guard.xxa);
            a.finish();
        });
    }
}
