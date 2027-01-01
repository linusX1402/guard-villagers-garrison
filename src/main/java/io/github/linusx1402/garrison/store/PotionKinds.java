package io.github.linusx1402.garrison.store;

import io.github.linusx1402.garrison.rules.PotionKind;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Which combat potion an item is. Plain drinkable potions only, never splash or lingering. */
public final class PotionKinds {
    private PotionKinds() {}

    @Nullable
    public static PotionKind of(ItemStack s) {
        if (s.isEmpty() || !s.is(Items.POTION)) return null;
        var contents = s.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return null;
        for (var effect : contents.getAllEffects()) {
            var e = effect.getEffect();
            if (e.is(MobEffects.STRENGTH)) return PotionKind.STRENGTH;
            if (e.is(MobEffects.SPEED)) return PotionKind.SWIFTNESS;
            if (e.is(MobEffects.RESISTANCE)) return PotionKind.TURTLE_MASTER;
            if (e.is(MobEffects.FIRE_RESISTANCE)) return PotionKind.FIRE_RESISTANCE;
        }
        return null;
    }

    /** First pouch slot holding a potion of this kind, or -1. */
    public static int findKind(GuardStore store, PotionKind kind) {
        for (int i = 0; i < GuardStore.SIZE; i++) if (of(store.getItem(i)) == kind) return i;
        return -1;
    }
}
