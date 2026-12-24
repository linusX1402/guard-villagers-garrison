package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.jspecify.annotations.Nullable;

/** Raid pillagers get a small extra chance of an enchanted crossbow (config: raid_pillager_extra_enchant_chance). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class RaidEnchantEvents {
    private static final TagKey<Enchantment> CROSSBOW =
            TagKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "crossbow"));

    /** Raiders only carry the lower levels. */
    private static final int MAX_LEVEL = 2;

    private RaidEnchantEvents() {}

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || e.loadedFromDisk()) return;
        if (!(e.getEntity() instanceof Pillager p) || p.getCurrentRaid() == null) return;
        ItemStack crossbow = p.getMainHandItem();
        if (!crossbow.is(Items.CROSSBOW)) return;
        if (p.getRandom().nextFloat() < EnchantConfig.RAID_PILLAGER_EXTRA_ENCHANT_CHANCE.get()) apply(level, crossbow, p.getRandom());
    }

    /** Adds one random mod crossbow enchantment (compatible with the existing ones) at level I or II; null if none fits. */
    public static @Nullable Holder<Enchantment> apply(ServerLevel level, ItemStack crossbow, RandomSource random) {
        var existing = EnchantmentHelper.getEnchantmentsForCrafting(crossbow);
        List<Holder<Enchantment>> candidates = new ArrayList<>();
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        registry.get(CROSSBOW).ifPresent(set -> set.forEach(h -> {
            if (existing.getLevel(h) > 0) return;
            for (Holder<Enchantment> other : existing.keySet()) if (!Enchantment.areCompatible(h, other)) return;
            candidates.add(h);
        }));
        if (candidates.isEmpty()) return null;
        Holder<Enchantment> pick = candidates.get(random.nextInt(candidates.size()));
        int lvl = 1 + random.nextInt(Math.min(MAX_LEVEL, pick.value().getMaxLevel()));
        crossbow.enchant(pick, lvl);
        return pick;
    }
}
