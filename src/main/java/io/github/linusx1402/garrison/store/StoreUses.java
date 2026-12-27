package io.github.linusx1402.garrison.store;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

/** What a guard can do with items in its store. Anything else is only carried. */
public final class StoreUses {
    private StoreUses() {}

    private record Use(String id, java.util.function.Predicate<ItemStack> test) implements StoreUse {
        @Override
        public boolean matches(ItemStack stack) {
            return !stack.isEmpty() && test.test(stack);
        }
    }

    /** Eaten to heal. Potions are drunk, not eaten. */
    public static final StoreUse FOOD = new Use("food",
            s -> s.has(DataComponents.FOOD) && !s.is(Items.POTION));

    /** Shot first by ranged guards (tipped, and spectral by default). */
    public static final StoreUse TIPPED_ARROW = new Use("tipped_arrow",
            s -> s.is(Items.TIPPED_ARROW) || s.is(Items.SPECTRAL_ARROW));

    /** A drinkable potion that heals or regenerates. Splash and lingering do not count. */
    public static final StoreUse HEALING_POTION = new Use("healing_potion", s -> {
        if (!s.is(Items.POTION)) return false;
        PotionContents contents = s.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (var effect : contents.getAllEffects()) {
            if (effect.getEffect().is(MobEffects.INSTANT_HEALTH) || effect.getEffect().is(MobEffects.REGENERATION)) return true;
        }
        return false;
    });

    /** Same test as the gear pickup: a shield or anything that blocks attacks. */
    public static final StoreUse SPARE_SHIELD = new Use("spare_shield",
            s -> s.is(Items.SHIELD) || s.has(DataComponents.BLOCKS_ATTACKS));

    public static final List<StoreUse> ALL = List.of(FOOD, TIPPED_ARROW, HEALING_POTION, SPARE_SHIELD);

    public static boolean isUseful(ItemStack stack) {
        for (StoreUse use : ALL) if (use.matches(stack)) return true;
        return false;
    }
}
