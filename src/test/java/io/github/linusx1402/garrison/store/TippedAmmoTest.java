package io.github.linusx1402.garrison.store;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.ai.TippedAmmo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TippedAmmoTest {
    @BeforeAll
    static void boot() {
        StoreTestBoot.boot();
    }

    @Test
    void onlyBowsAndCrossbowsUsePouchAmmo() {
        assertTrue(TippedAmmo.usesPouchAmmo(Items.BOW));
        assertTrue(TippedAmmo.usesPouchAmmo(Items.CROSSBOW));
        assertFalse(TippedAmmo.usesPouchAmmo(Items.IRON_SWORD));
        assertFalse(TippedAmmo.usesPouchAmmo(Items.SHIELD));
    }

    @Test
    void takesOneSeparateCopyAndLeavesTheRest() {
        GuardStore store = new GuardStore();
        store.setItem(1, new ItemStack(Items.TIPPED_ARROW, 2));
        ItemStack first = TippedAmmo.forShot(new ItemStack(Items.BOW), store);
        assertEquals(1, first.getCount());
        assertEquals(1, store.getItem(1).getCount());
        first.shrink(1);
        assertEquals(1, store.getItem(1).getCount(), "the copy is separate from the stack");
        assertTrue(TippedAmmo.forShot(new ItemStack(Items.CROSSBOW), store).is(Items.TIPPED_ARROW));
        assertTrue(store.getItem(1).isEmpty());
    }

    @Test
    void spectralCountsAndNothingElseDoes() {
        GuardStore store = new GuardStore();
        store.setItem(0, new ItemStack(Items.ARROW, 8));
        assertTrue(TippedAmmo.forShot(new ItemStack(Items.BOW), store).isEmpty(), "plain arrows stay with the base mod");
        assertEquals(8, store.getItem(0).getCount());
        store.setItem(2, new ItemStack(Items.SPECTRAL_ARROW, 1));
        assertTrue(TippedAmmo.forShot(new ItemStack(Items.BOW), store).is(Items.SPECTRAL_ARROW));
    }

    @Test
    void otherWeaponsNeverTake() {
        GuardStore store = new GuardStore();
        store.setItem(0, new ItemStack(Items.TIPPED_ARROW, 3));
        assertTrue(TippedAmmo.forShot(new ItemStack(Items.IRON_SWORD), store).isEmpty());
        assertTrue(TippedAmmo.forShot(new ItemStack(Items.SHIELD), store).isEmpty());
        assertEquals(3, store.getItem(0).getCount());
    }
}
