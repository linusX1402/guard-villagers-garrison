package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.registry.ModEnchantments;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Gives spawned horse armour a small chance of one of the mod's horse armour enchantments. Loot tables cannot read the
 * config, so the spawn code rolls the plain table and calls this with the configured chance.
 */
public final class HorseArmourEnchants {
    private static final List<ResourceKey<Enchantment>> CANDIDATES =
            List.of(ModEnchantments.GALLOPING, ModEnchantments.LEAPING, ModEnchantments.FORDING, ModEnchantments.WAR_BARDING);

    private HorseArmourEnchants() {}

    /**
     * With probability {@code chance}, adds one random enchantment of {@link #CANDIDATES} at level 1. Does nothing for a stack
     * the enchantments do not support (so not for anything but horse armour) or when {@code chance <= 0}.
     */
    public static void maybeEnchant(ItemStack armour, RegistryAccess access, RandomSource random, double chance) {
        if (armour.isEmpty() || chance <= 0.0 || random.nextDouble() >= chance) return;
        var registry = access.lookupOrThrow(Registries.ENCHANTMENT);
        List<Holder<Enchantment>> options = new ArrayList<>();
        for (ResourceKey<Enchantment> key : CANDIDATES) {
            registry.get(key).ifPresent(holder -> {
                if (holder.value().isSupportedItem(armour)) options.add(holder);
            });
        }
        if (options.isEmpty()) return;
        armour.enchant(options.get(random.nextInt(options.size())), 1);
    }
}
