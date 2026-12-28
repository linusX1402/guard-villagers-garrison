package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards pick up food into the pouch (the store), whole stacks up to the room, and conserve every item. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StorePickupGameTests {
    private static final int Z = -280_000;

    private StorePickupGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_pickup_bread", 300, -280_000, Z, StorePickupGameTests::bread);
        M3aArena.register(event, "store_pickup_partial_stack_conserved", 300, -282_000, Z, StorePickupGameTests::partial);
        M3aArena.register(event, "store_pickup_config_off", 250, -284_000, Z, StorePickupGameTests::configOff);
        M3aArena.register(event, "store_pickup_two_guards_conserved", 300, -286_000, Z, StorePickupGameTests::twoGuards);
        M3aArena.register(event, "store_pickup_gear_has_priority", 300, -288_000, Z, StorePickupGameTests::gearFirst);
        M3aArena.register(event, "store_pickup_ignores_rotten_flesh", 250, -292_000, Z, StorePickupGameTests::rottenFlesh);
        M3aArena.register(event, "store_pickup_full_store_ignores_food", 250, -290_000, Z, StorePickupGameTests::fullStore);
        M3aArena.register(event, "store_pickup_ignores_stone", 250, -294_000, Z, StorePickupGameTests::stone);
    }

    private static Guard bareGuard(M3aArena a, int dx) {
        Guard guard = a.guard(a.ground(dx, 0), GuardDuty.UNASSIGNED, false);
        for (EquipmentSlot s : EquipmentSlot.values()) {
            if (s != EquipmentSlot.BODY && s != EquipmentSlot.SADDLE) guard.setItemSlot(s, ItemStack.EMPTY);
        }
        return guard;
    }

    private static ItemEntity drop(M3aArena a, ItemStack stack, int dx) {
        BlockPos at = a.ground(dx, 0);
        ItemEntity item = new ItemEntity(a.level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, stack);
        item.setDeltaMovement(0, 0, 0);
        a.level.addFreshEntity(item);
        a.track(item);
        return item;
    }

    private static int count(GuardStore store, Item item) {
        int n = 0;
        for (int i = 0; i < GuardStore.SIZE; i++) {
            if (store.getItem(i).is(item)) n += store.getItem(i).getCount();
        }
        return n;
    }

    private static void fill(GuardStore store, int slots) {
        for (int i = 0; i < slots; i++) store.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
    }

    private static void bread(M3aArena a) {
        Guard guard = bareGuard(a, 0);
        ItemEntity item = drop(a, new ItemStack(Items.BREAD, 5), 5);
        a.later(250, () -> {
            a.check(count(GuardStore.of(guard), Items.BREAD) == 5, "all 5 bread are in the store");
            a.check(!item.isAlive(), "the item entity is gone");
            a.finish();
        });
    }

    private static void partial(M3aArena a) {
        Guard guard = bareGuard(a, 0);
        GuardStore store = GuardStore.of(guard);
        fill(store, 3);
        store.setItem(3, new ItemStack(Items.BREAD, 44));
        ItemEntity item = drop(a, new ItemStack(Items.BREAD, 64), 4);
        a.later(250, () -> {
            a.check(count(store, Items.BREAD) == 64, "the store holds 64 bread, got " + count(store, Items.BREAD));
            a.check(item.isAlive() && item.getItem().getCount() == 44, "exactly 44 stay on the ground, got "
                    + (item.isAlive() ? item.getItem().getCount() : -1));
            a.finish();
        });
    }

    private static void configOff(M3aArena a) {
        boolean before = GarrisonConfig.STORE_PICKUP.get();
        GarrisonConfig.STORE_PICKUP.set(false);
        a.onRelease(() -> GarrisonConfig.STORE_PICKUP.set(before));
        Guard guard = bareGuard(a, 0);
        ItemEntity bread = drop(a, new ItemStack(Items.BREAD, 5), 4);
        ItemEntity arrow = drop(a, new ItemStack(Items.SPECTRAL_ARROW, 3), -4);
        a.later(200, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "the store stays empty with the option off");
            a.check(bread.isAlive() && arrow.isAlive(), "food and arrows stay on the ground");
            a.finish();
        });
    }

    private static void twoGuards(M3aArena a) {
        Guard one = bareGuard(a, 0);
        Guard two = bareGuard(a, 2);
        ItemEntity item = drop(a, new ItemStack(Items.BREAD, 10), 1);
        a.later(250, () -> {
            int held = count(GuardStore.of(one), Items.BREAD) + count(GuardStore.of(two), Items.BREAD);
            int ground = item.isAlive() ? item.getItem().getCount() : 0;
            a.check(held + ground == 10, "total conserved: held " + held + " + ground " + ground);
            a.check(held == 10, "the bread ended up in a store, held " + held);
            a.finish();
        });
    }

    private static void gearFirst(M3aArena a) {
        Guard guard = bareGuard(a, 0);
        ItemEntity helmet = drop(a, new ItemStack(Items.IRON_HELMET), 3);
        ItemEntity bread = drop(a, new ItemStack(Items.BREAD, 4), 6);
        a.later(280, () -> {
            a.check(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the helmet is worn, not stored");
            a.check(count(GuardStore.of(guard), Items.IRON_HELMET) == 0, "the helmet is not in the store");
            a.check(count(GuardStore.of(guard), Items.BREAD) == 4 && !bread.isAlive(), "the bread is stored too");
            a.check(!helmet.isAlive(), "the helmet entity is gone");
            a.finish();
        });
    }

    /** One guard only: a second one with room could stroll over and take the bread. */
    private static void fullStore(M3aArena a) {
        Guard guard = bareGuard(a, 0);
        fill(GuardStore.of(guard), 4);
        ItemEntity bread = drop(a, new ItemStack(Items.BREAD, 5), 4);
        a.later(200, () -> {
            a.check(bread.isAlive() && bread.getItem().getCount() == 5, "a full store ignores food");
            a.finish();
        });
    }

    private static void stone(M3aArena a) {
        Guard guard = bareGuard(a, 0);
        ItemEntity stone = drop(a, new ItemStack(Items.STONE, 5), 4);
        a.later(200, () -> {
            a.check(stone.isAlive() && GuardStore.of(guard).isEmpty(), "stone is ignored");
            a.finish();
        });
    }

    private static void rottenFlesh(M3aArena a) {
        Guard guard = bareGuard(a, 0);
        ItemEntity item = drop(a, new ItemStack(Items.ROTTEN_FLESH, 5), 5);
        a.later(200, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "the store stays empty");
            a.check(item.isAlive() && item.getItem().getCount() == 5, "the rotten flesh stays on the ground");
            a.finish();
        });
    }
}
