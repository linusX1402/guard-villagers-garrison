package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.StoreHand;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Food and a spare shield move from the store into the off hand: once, whole, never duplicated. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StoreHandGameTests {
    private static final int Z = -300_000;
    private static final int WAIT = 60;

    private StoreHandGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_hand_eats_from_store", 200, -300_000, Z, StoreHandGameTests::eats);
        M3aArena.register(event, "store_hand_full_health_keeps_food", 200, -302_000, Z, StoreHandGameTests::fullHealth);
        M3aArena.register(event, "store_hand_spare_shield_equips", 200, -304_000, Z, StoreHandGameTests::shieldEquips);
        M3aArena.register(event, "store_hand_ranged_no_shield", 200, -306_000, Z, StoreHandGameTests::rangedNoShield);
        M3aArena.register(event, "store_hand_shield_wins_over_food", 200, -308_000, Z, StoreHandGameTests::shieldWins);
        M3aArena.register(event, "store_hand_eats_one_at_a_time_then_shield", 300, -312_000, Z, StoreHandGameTests::oneAtATime);
        M3aArena.register(event, "store_hand_bowl_returns_to_pouch", 200, -314_000, Z, StoreHandGameTests::bowlReturns);
        M3aArena.register(event, "store_hand_conservation_after_reload", 100, -310_000, Z, StoreHandGameTests::reload);
    }

    private static boolean inStep(Guard guard) {
        return ItemStack.matches(guard.getOffhandItem(),
                guard.guardInventory.getItem(Guard.slotToInventoryIndex(EquipmentSlot.OFFHAND)));
    }

    private static void eats(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        guard.setHealth(guard.getMaxHealth() - 3.0F);
        GuardStore.of(guard).setItem(1, new ItemStack(Items.BREAD, 3));
        a.later(WAIT, () -> {
            ItemStack off = guard.getOffhandItem();
            // One item moves at a time; the base eat goal may already have eaten it.
            int left = GuardStore.of(guard).getItem(1).getCount();
            a.check(left == 2, "two bread stay in the store, has " + left);
            a.check(off.isEmpty() || off.is(Items.BREAD) && off.getCount() == 1, "the off hand holds at most one bread, has " + off);
            a.check(guard.getHealth() > guard.getMaxHealth() - 3.0F || !off.isEmpty(), "the guard ate or is about to");
            a.check(inStep(guard), "the base inventory is in step with the off hand");
            a.finish();
        });
    }

    private static void fullHealth(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        GuardStore.of(guard).setItem(0, new ItemStack(Items.BREAD, 3));
        a.later(WAIT, () -> {
            a.check(guard.getOffhandItem().isEmpty(), "the off hand stays empty at full health");
            a.check(GuardStore.of(guard).getItem(0).getCount() == 3, "the bread stays in the store");
            a.finish();
        });
    }

    private static void shieldEquips(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        GuardStore.of(guard).setItem(2, new ItemStack(Items.SHIELD));
        a.later(WAIT, () -> {
            a.check(guard.getOffhandItem().is(Items.SHIELD), "the shield is in the off hand");
            a.check(GuardStore.of(guard).isEmpty(), "the store is empty");
            a.check(inStep(guard), "the base inventory is in step with the off hand");
            a.check(!StoreHand.moveToOffhand(guard, 2), "a second move does nothing");
            // A shield already in hand is never swapped.
            GuardStore.of(guard).setItem(0, new ItemStack(Items.SHIELD));
            a.check(!StoreHand.moveToOffhand(guard, 0) && GuardStore.of(guard).getItem(0).is(Items.SHIELD), "a full off hand is not touched");
            a.finish();
        });
    }

    private static void rangedNoShield(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        guard.setHealth(5.0F);
        GuardStore.of(guard).setItem(0, new ItemStack(Items.SHIELD));
        GuardStore.of(guard).setItem(1, new ItemStack(Items.BREAD, 3));
        a.later(WAIT, () -> {
            a.check(!guard.getOffhandItem().is(Items.SHIELD), "no shield for a bow guard, has " + guard.getOffhandItem());
            a.check(GuardStore.of(guard).getItem(0).is(Items.SHIELD), "the shield stays in the store");
            a.check(GuardStore.of(guard).getItem(1).getCount() < 3, "the bow guard took bread (one at a time), has " + GuardStore.of(guard).getItem(1));
            a.finish();
        });
    }

    private static void shieldWins(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        guard.setHealth(5.0F);
        GuardStore.of(guard).setItem(0, new ItemStack(Items.BREAD, 3));
        GuardStore.of(guard).setItem(1, new ItemStack(Items.SHIELD));
        a.later(WAIT, () -> {
            a.check(guard.getOffhandItem().is(Items.SHIELD), "the shield won the off hand, has " + guard.getOffhandItem());
            a.check(GuardStore.of(guard).getItem(0).getCount() == 3 && GuardStore.of(guard).getItem(1).isEmpty(), "the food stays, the shield left");
            a.finish();
        });
    }

    private static void reload(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        GuardStore.of(guard).setItem(3, new ItemStack(Items.BREAD, 5));
        a.check(StoreHand.moveToOffhand(guard, 3), "the move works");
        a.check(!StoreHand.moveToOffhand(guard, 3), "a second move finds nothing");
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, a.level.registryAccess());
        guard.saveWithoutId(out);
        Guard loaded = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, a.level.registryAccess(), out.buildResult()));
        a.check(GuardStore.of(loaded).isEmpty(), "the reloaded store is empty");
        a.check(loaded.getOffhandItem().is(Items.BREAD) && loaded.getOffhandItem().getCount() == 5, "the off hand holds 5 bread, has " + loaded.getOffhandItem());
        a.check(inStep(loaded), "the base inventory of the reloaded guard is in step");
        a.finish();
    }

    private static void oneAtATime(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        guard.setHealth(guard.getMaxHealth() - 3.0F);
        GuardStore.of(guard).setItem(0, new ItemStack(Items.BREAD, 16));
        a.later(WAIT, () -> {
            int total = GuardStore.of(guard).getItem(0).getCount() + guard.getOffhandItem().getCount();
            a.check(GuardStore.of(guard).getItem(0).getCount() >= 15, "at least 15 bread stay in the pouch, has " + GuardStore.of(guard).getItem(0));
            a.check(guard.getOffhandItem().getCount() <= 1, "the off hand never holds more than one");
            a.check(total >= 15, "no bread was lost beyond the one eaten, total " + total);
            guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            guard.setHealth(guard.getMaxHealth());
            GuardStore.of(guard).setItem(1, new ItemStack(Items.SHIELD));
            a.later(60, () -> {
                a.check(guard.getOffhandItem().is(Items.SHIELD), "the spare shield is equipped, has " + guard.getOffhandItem());
                a.finish();
            });
        });
    }

    private static void bowlReturns(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BOWL));
        a.later(WAIT, () -> {
            a.check(guard.getOffhandItem().isEmpty(), "the bowl left the off hand, has " + guard.getOffhandItem());
            a.check(GuardStore.of(guard).getItem(0).is(Items.BOWL), "the bowl is in the pouch");
            // No room: it stays.
            for (int i = 0; i < GuardStore.SIZE; i++) GuardStore.of(guard).setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.GLASS_BOTTLE));
            a.later(WAIT, () -> {
                a.check(guard.getOffhandItem().is(Items.GLASS_BOTTLE), "with no room the bottle stays in the off hand");
                // Room for only four of ten: four move, six stay, none are duplicated.
                GuardStore.of(guard).setItem(0, new ItemStack(Items.BOWL, 60));
                guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BOWL, 10));
                a.later(WAIT, () -> {
                    a.check(GuardStore.of(guard).getItem(0).getCount() == 64, "four bowls moved to the pouch");
                    a.check(guard.getOffhandItem().getCount() == 6, "six bowls stay in the off hand, has " + guard.getOffhandItem());
                    a.finish();
                });
            });
        });
    }
}
