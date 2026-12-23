package io.github.linusx1402.garrison.item;

import net.minecraft.world.item.Item;

/** Selection and area logic arrive with the orders client and network steps; this item only carries the active territory. */
public class OrdersScrollItem extends Item {
    public OrdersScrollItem(Item.Properties properties) {
        super(properties);
    }
}
