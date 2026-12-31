package io.github.linusx1402.garrison.worldgen;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/**
 * The extra enchantment of a mounted guard's spear: after the Knockback roll of the loot table (50% none, 30% I, 20% II), a
 * separate {@link #CHANCE} gives the spear ONE more enchantment from the tag {@code guard_spear_extras}. Done here and not
 * in the loot table, because the guard slot functions of the base mod ignore function conditions.
 */
public final class SpearExtras {
    public static final double CHANCE = 0.25;
    public static final TagKey<Enchantment> EXTRAS =
            TagKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_spear_extras"));

    private SpearExtras() {}

    /** Rolls the extra onto {@code spear}; true if one was added. Never replaces an enchantment, never an incompatible one. */
    public static boolean roll(ItemStack spear, RegistryAccess access, RandomSource random) {
        if (spear.isEmpty() || random.nextDouble() >= CHANCE) return false;
        HolderLookup.RegistryLookup<Enchantment> lookup = access.lookupOrThrow(Registries.ENCHANTMENT);
        List<Holder<Enchantment>> options = new ArrayList<>();
        var tagged = lookup.get(EXTRAS);
        if (tagged.isEmpty()) return false;
        for (Holder<Enchantment> e : tagged.get()) {
            if (!e.value().canEnchant(spear)) continue;
            boolean fits = true;
            for (Holder<Enchantment> have : EnchantmentHelper.getEnchantmentsForCrafting(spear).keySet()) {
                if (have.equals(e) || !Enchantment.areCompatible(have, e)) fits = false;
            }
            if (fits) options.add(e);
        }
        if (options.isEmpty()) return false;
        Holder<Enchantment> pick = options.get(random.nextInt(options.size()));
        // A level normal for mob gear: up to the middle of the range, so Sharpness I to III, Unbreaking I to II.
        int max = pick.value().getMaxLevel();
        spear.enchant(pick, 1 + random.nextInt(Math.max(1, (max + 1) / 2)));
        return true;
    }
}
