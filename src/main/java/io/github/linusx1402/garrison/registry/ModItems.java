package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.item.OrdersScrollItem;
import net.minecraft.world.item.BlockItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(GarrisonMod.MOD_ID);

    public static final DeferredItem<BlockItem> GARRISON_BOARD = ITEMS.registerSimpleBlockItem(ModBlocks.GARRISON_BOARD);
    public static final DeferredItem<OrdersScrollItem> ORDERS_SCROLL = ITEMS.registerItem("orders_scroll", OrdersScrollItem::new, p -> p.stacksTo(1));

    private ModItems() {}
}
