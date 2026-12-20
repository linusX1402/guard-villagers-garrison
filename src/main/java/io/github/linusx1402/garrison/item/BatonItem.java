package io.github.linusx1402.garrison.item;

import net.minecraft.world.item.Item;

/** Selection and area logic arrive with the baton client and network steps; this item only carries the active territory. */
public class BatonItem extends Item {
    public BatonItem(Item.Properties properties) {
        super(properties);
    }
}
