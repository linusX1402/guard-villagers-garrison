package io.github.linusx1402.garrison.network;

import java.util.List;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * What a guard looks like: the base mod's skin variant (a biome name, empty when unknown) and the six visible
 * equipment slots, one item each (empty allowed). The client draws a stand-in guard from this when the real
 * entity is not loaded. Stacks are copies, never the live ones.
 */
public record GuardEquipment(String variant, ItemStack head, ItemStack chest, ItemStack legs, ItemStack feet,
                             ItemStack mainHand, ItemStack offHand) {
    public static final GuardEquipment EMPTY = new GuardEquipment("", ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
            ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
    private static final int VARIANT_MAX = 64;

    public static final StreamCodec<RegistryFriendlyByteBuf, GuardEquipment> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(VARIANT_MAX), GuardEquipment::variant,
            ItemStack.OPTIONAL_STREAM_CODEC, GuardEquipment::head,
            ItemStack.OPTIONAL_STREAM_CODEC, GuardEquipment::chest,
            ItemStack.OPTIONAL_STREAM_CODEC, GuardEquipment::legs,
            ItemStack.OPTIONAL_STREAM_CODEC, GuardEquipment::feet,
            ItemStack.OPTIONAL_STREAM_CODEC, GuardEquipment::mainHand,
            ItemStack.OPTIONAL_STREAM_CODEC, GuardEquipment::offHand,
            GuardEquipment::new);

    /** Reads the guard's current look on the server. */
    public static GuardEquipment of(Guard guard) {
        String variant = guard.getVariant();
        return new GuardEquipment(variant == null || variant.length() > VARIANT_MAX ? "" : variant,
                one(guard, EquipmentSlot.HEAD), one(guard, EquipmentSlot.CHEST), one(guard, EquipmentSlot.LEGS),
                one(guard, EquipmentSlot.FEET), previewOf(MainHandMeal.effectiveMainHand(guard)), one(guard, EquipmentSlot.OFFHAND));
    }

    /** Components that change how an item looks on the guard; everything else (contents, books, lore...) is dropped. */
    private static final List<DataComponentType<?>> RENDER_COMPONENTS = List.of(DataComponents.DYED_COLOR,
            DataComponents.TRIM, DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponents.ITEM_MODEL,
            DataComponents.EQUIPPABLE, DataComponents.CUSTOM_MODEL_DATA);

    private static ItemStack one(Guard guard, EquipmentSlot slot) {
        return previewOf(guard.getItemBySlot(slot));
    }

    /** A one-item copy carrying only what the preview renders: the item, the render components and a foil flag. */
    public static ItemStack previewOf(ItemStack source) {
        if (source.isEmpty()) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(source.getItem());
        for (DataComponentType<?> type : RENDER_COMPONENTS) copy(source, out, type);
        if (source.hasFoil() && !out.has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)) {
            out.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return out;
    }

    private static <T> void copy(ItemStack from, ItemStack to, DataComponentType<T> type) {
        T value = from.get(type);
        if (value != null) to.set(type, value);
    }

    /** Slot order used by the client: head, chest, legs, feet, main hand, off hand. */
    public List<ItemStack> stacks() {
        return List.of(head, chest, legs, feet, mainHand, offHand);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof GuardEquipment e) || !variant.equals(e.variant)) return false;
        List<ItemStack> a = stacks();
        List<ItemStack> b = e.stacks();
        for (int i = 0; i < a.size(); i++) {
            if (!ItemStack.matches(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        int h = variant.hashCode();
        for (ItemStack s : stacks()) h = h * 31 + ItemStack.hashItemAndComponents(s);
        return h;
    }
}
