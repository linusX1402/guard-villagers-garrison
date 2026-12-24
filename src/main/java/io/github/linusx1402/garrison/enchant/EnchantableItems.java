package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

/** Gives shields and horse armour an enchantability so the enchanting table accepts them. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class EnchantableItems {
    private EnchantableItems() {}

    @SubscribeEvent
    public static void onModifyDefaults(ModifyDefaultComponentsEvent event) {
        set(event, Items.SHIELD, 10);
        set(event, Items.LEATHER_HORSE_ARMOR, 15);
        set(event, Items.COPPER_HORSE_ARMOR, 8);
        set(event, Items.IRON_HORSE_ARMOR, 9);
        set(event, Items.GOLDEN_HORSE_ARMOR, 25);
        set(event, Items.DIAMOND_HORSE_ARMOR, 10);
        set(event, Items.NETHERITE_HORSE_ARMOR, 15);
    }

    private static void set(ModifyDefaultComponentsEvent event, Item item, int value) {
        event.modify(item, (builder, lookup, stack) -> builder.set(DataComponents.ENCHANTABLE, new Enchantable(value)));
    }
}
