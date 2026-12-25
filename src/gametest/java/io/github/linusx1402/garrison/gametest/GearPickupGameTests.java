package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards pick up loose armour for an empty slot, only when idle, and ignore everything else. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GearPickupGameTests {
    private static final int Z = -146_000;

    private GearPickupGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "gear_pickup_wears_dropped_helmet", 300, -90_000, Z, GearPickupGameTests::wearsHelmet);
        M3aArena.register(event, "gear_pickup_ignores_when_slot_filled", 200, -92_000, Z, GearPickupGameTests::slotFilled);
        M3aArena.register(event, "gear_pickup_ignores_in_combat", 200, -94_000, Z, GearPickupGameTests::inCombat);
        M3aArena.register(event, "gear_pickup_posted_guard_takes_gear_in_zone_only", 300, -98_000, Z, GearPickupGameTests::postedGuard);
        for (int i = 0; i < 20; i++) {
            int phase = i;
            M3aArena.register(event, "gear_pickup_phase_" + i, 200, -110_000 - 2_000 * i, Z, a -> anyPhase(a, phase));
        }
        M3aArena.register(event, "gear_pickup_ignores_sword", 200, -96_000, Z, GearPickupGameTests::ignoresSword);
    }

    /** The first check happens {@code phase} ticks after the drop: also while guard and item are still settling. */
    private static void anyPhase(M3aArena a, int phase) {
        Guard guard = bareGuard(a);
        guard.tickCount = 40 - phase - guard.getId() % 20;
        drop(a, guard, new ItemStack(Items.IRON_HELMET), 5);
        a.later(150, () -> {
            a.check(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the guard wears the helmet, first check at tick " + phase);
            a.finish();
        });
    }

    private static Guard bareGuard(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            guard.setItemSlot(s, ItemStack.EMPTY);
        }
        return guard;
    }

    private static ItemEntity drop(M3aArena a, Guard guard, ItemStack stack, int dx) {
        BlockPos at = a.ground(dx, 0);
        ItemEntity item = new ItemEntity(a.level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, stack);
        item.setDeltaMovement(0, 0, 0);
        a.level.addFreshEntity(item);
        a.track(item);
        return item;
    }

    private static void wearsHelmet(M3aArena a) {
        Guard guard = bareGuard(a);
        ItemEntity item = drop(a, guard, new ItemStack(Items.IRON_HELMET), 5);
        a.later(250, () -> {
            a.check(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the guard wears the dropped helmet");
            a.check(guard.guardInventory.getItem(Guard.slotToInventoryIndex(EquipmentSlot.HEAD)).is(Items.IRON_HELMET),
                    "the helmet is in the guard's inventory too, so it is saved");
            a.check(!item.isAlive(), "the item entity is gone");
            a.finish();
        });
    }

    private static void slotFilled(M3aArena a) {
        Guard guard = bareGuard(a);
        guard.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        ItemEntity item = drop(a, guard, new ItemStack(Items.DIAMOND_HELMET), 4);
        a.later(150, () -> {
            a.check(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the worn helmet is kept");
            a.check(item.isAlive() && item.getItem().is(Items.DIAMOND_HELMET), "the second helmet stays on the ground");
            a.finish();
        });
    }

    private static void inCombat(M3aArena a) {
        Guard guard = bareGuard(a);
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX() - 6, guard.getY(), guard.getZ());
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        ItemEntity item = drop(a, guard, new ItemStack(Items.IRON_HELMET), 4);
        for (int t = 0; t <= 120; t += 10) a.later(Math.max(t, 1), () -> guard.setTarget(zombie));
        a.later(125, () -> {
            a.check(guard.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "a guard in combat takes no gear");
            a.check(item.isAlive(), "the helmet stays on the ground");
            a.finish();
        });
    }

    /** A guard on duty (home zone of 32 blocks, 30 from its centre) takes the helmet inside the zone, not the boots outside. */
    private static void postedGuard(M3aArena a) {
        BlockPos at = a.ground(0, 0);
        BlockPos centre = at.offset(-30, 0, 0);
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(GlobalPos.of(a.level.dimension(), centre)));
        Guard guard = a.guard(at, duty, false);
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            guard.setItemSlot(s, ItemStack.EMPTY);
        }
        ItemEntity inside = drop(a, guard, new ItemStack(Items.IRON_HELMET), -5);
        ItemEntity outside = drop(a, guard, new ItemStack(Items.IRON_BOOTS), 5);
        a.later(250, () -> {
            a.check(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the posted guard takes the helmet inside its zone");
            a.check(guard.getItemBySlot(EquipmentSlot.FEET).isEmpty() && outside.isAlive(), "the boots outside the zone stay on the ground");
            a.finish();
        });
    }

    private static void ignoresSword(M3aArena a) {
        Guard guard = bareGuard(a);
        ItemEntity item = drop(a, guard, new ItemStack(Items.IRON_SWORD), 3);
        a.later(150, () -> {
            a.check(guard.getMainHandItem().isEmpty(), "weapons are not picked up");
            a.check(item.isAlive(), "the sword stays on the ground");
            a.finish();
        });
    }
}
