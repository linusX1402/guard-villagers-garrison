package io.github.linusx1402.garrison.store;

import net.minecraft.world.item.ItemStack;

/** One thing a guard does with an item from its store. Add new uses to {@link StoreUses#ALL}. */
public interface StoreUse {
    /** Stable short name, for logs and tests. */
    String id();

    boolean matches(ItemStack stack);
}
