package io.github.linusx1402.garrison.store;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GuardStoreTest {
    @BeforeAll
    static void boot() {
        StoreTestBoot.boot();
    }

    @Test
    void insertMergesFirstThenEmptySlotThenReturnsRemainder() {
        GuardStore store = new GuardStore();
        store.setItem(2, new ItemStack(Items.BREAD, 60));
        ItemStack arg = new ItemStack(Items.BREAD, 10);
        ItemStack rest = store.insert(arg);
        assertTrue(rest.isEmpty());
        assertEquals(10, arg.getCount(), "the argument is untouched");
        assertEquals(64, store.getItem(2).getCount());
        assertEquals(6, store.getItem(0).getCount(), "the rest goes to the first empty slot");

        GuardStore full = new GuardStore();
        for (int i = 0; i < 4; i++) full.setItem(i, new ItemStack(Items.STONE, 64));
        ItemStack left = full.insert(new ItemStack(Items.STONE, 5));
        assertEquals(5, left.getCount());
        assertFalse(full.canInsert(new ItemStack(Items.STONE)));
        assertTrue(full.canInsert(new ItemStack(Items.STONE)) == false);
    }

    @Test
    void takeAndDrain() {
        GuardStore store = new GuardStore();
        store.setItem(1, new ItemStack(Items.BREAD, 2));
        store.setItem(3, new ItemStack(Items.SHIELD));
        assertEquals(1, store.find(StoreUses.FOOD));
        assertEquals(3, store.find(StoreUses.SPARE_SHIELD));
        assertEquals(1, store.takeOne(1).getCount());
        assertEquals(1, store.getItem(1).getCount());
        assertEquals(2, store.drainAll().size());
        assertTrue(store.isEmpty());
        assertTrue(store.takeOne(0).isEmpty());
    }

    @Test
    void usePredicates() {
        assertTrue(StoreUses.FOOD.matches(new ItemStack(Items.BREAD)));
        ItemStack inedible = new ItemStack(Items.BREAD);
        inedible.remove(net.minecraft.core.component.DataComponents.CONSUMABLE);
        assertFalse(StoreUses.FOOD.matches(inedible), "food that cannot be consumed would restart meals forever");
        assertFalse(StoreUses.FOOD.matches(new ItemStack(Items.STONE)));
        assertTrue(StoreUses.TIPPED_ARROW.matches(new ItemStack(Items.TIPPED_ARROW)));
        assertTrue(StoreUses.TIPPED_ARROW.matches(new ItemStack(Items.SPECTRAL_ARROW)));
        assertFalse(StoreUses.TIPPED_ARROW.matches(new ItemStack(Items.ARROW)));
        assertFalse(StoreUses.HEALING_POTION.matches(new ItemStack(Items.SPLASH_POTION)));
        assertTrue(StoreUses.SPARE_SHIELD.matches(new ItemStack(Items.SHIELD)));
        assertTrue(StoreUses.isUseful(new ItemStack(Items.BREAD)));
        assertFalse(StoreUses.isUseful(new ItemStack(Items.STONE)));
        assertFalse(StoreUses.isUseful(ItemStack.EMPTY));
    }
}
