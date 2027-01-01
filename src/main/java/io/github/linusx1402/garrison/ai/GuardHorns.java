package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.store.GuardStore;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.InstrumentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.InstrumentItem;
import net.minecraft.world.item.Instruments;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/** The goat horns of guards: who carries one, and the horn at spawn. The call itself is {@link HornCall}. */
public final class GuardHorns {
    /** The horns most guards spawn with, each equally likely. */
    public static final List<ResourceKey<Instrument>> COMMON_HORNS =
            List.of(Instruments.PONDER_GOAT_HORN, Instruments.SEEK_GOAT_HORN, Instruments.SING_GOAT_HORN);
    /** The rare ones; which of them a guard gets depends on its village type, see {@link #rareFor}. */
    public static final List<ResourceKey<Instrument>> RARE_HORNS = List.of(Instruments.FEEL_GOAT_HORN, Instruments.ADMIRE_GOAT_HORN,
            Instruments.CALL_GOAT_HORN, Instruments.YEARN_GOAT_HORN, Instruments.DREAM_GOAT_HORN);
    /** Share of rare horns: 35%, split evenly among the rare kinds of the village type. */
    public static final double RARE_SHARE = 0.35;

    private GuardHorns() {}

    /**
     * The rare horns a village type may have: savanna and desert dream and call, taiga and snowy yearn and admire, plains
     * feel. Any other type (swamp, jungle, modded, none) counts as plains.
     */
    public static List<ResourceKey<Instrument>> rareFor(@Nullable ResourceKey<VillagerType> type) {
        if (VillagerType.SAVANNA.equals(type) || VillagerType.DESERT.equals(type)) return List.of(Instruments.DREAM_GOAT_HORN, Instruments.CALL_GOAT_HORN);
        if (VillagerType.TAIGA.equals(type) || VillagerType.SNOW.equals(type)) return List.of(Instruments.YEARN_GOAT_HORN, Instruments.ADMIRE_GOAT_HORN);
        return List.of(Instruments.FEEL_GOAT_HORN);
    }

    /** The village type of a biome, plains for an unknown one. */
    public static ResourceKey<VillagerType> typeOf(Holder<Biome> biome) {
        return VillagerType.byBiome(biome);
    }

    /** True when the stack is a goat horn. */
    public static boolean isHorn(ItemStack stack) {
        return stack.is(Items.GOAT_HORN);
    }

    /** A goat horn anywhere in the guard's pouch or hands; null if there is none. */
    public static @Nullable ItemStack find(Guard guard) {
        if (isHorn(guard.getMainHandItem())) return guard.getMainHandItem();
        if (isHorn(guard.getOffhandItem())) return guard.getOffhandItem();
        GuardStore store = GuardStore.of(guard);
        for (int i = 0; i < GuardStore.SIZE; i++) if (isHorn(store.getItem(i))) return store.getItem(i);
        return null;
    }

    /** The pouch slot of a goat horn, or -1 (a horn in a hand is not in the pouch). */
    public static int storeSlot(Guard guard) {
        GuardStore store = GuardStore.of(guard);
        for (int i = 0; i < GuardStore.SIZE; i++) if (isHorn(store.getItem(i))) return i;
        return -1;
    }

    /** The instrument of a horn: its own, else the first regular goat horn. */
    public static @Nullable Instrument instrumentOf(ItemStack horn, RegistryAccess access) {
        var component = horn.get(net.minecraft.core.component.DataComponents.INSTRUMENT);
        if (component != null) return component.instrument().value();
        return access.lookupOrThrow(Registries.INSTRUMENT).get(InstrumentTags.REGULAR_GOAT_HORNS)
                .flatMap(set -> set.stream().findFirst()).map(Holder::value).orElse(null);
    }

    /** Spawn roll with the configured chance. */
    public static boolean rollSpawn(Guard guard, RegistryAccess access, RandomSource random) {
        return rollSpawn(guard, access, random, GarrisonConfig.HORN_SPAWN_CHANCE.get());
    }

    /** Spawn roll with the configured chance, for a guard of the village type of {@code biome}. */
    public static boolean rollSpawn(Guard guard, RegistryAccess access, RandomSource random, Holder<Biome> biome) {
        return rollSpawn(guard, access, random, GarrisonConfig.HORN_SPAWN_CHANCE.get(), typeOf(biome));
    }

    public static boolean rollSpawn(Guard guard, RegistryAccess access, RandomSource random, double chance) {
        return rollSpawn(guard, access, random, chance, null);
    }

    /**
     * Gives a new guard a goat horn (mostly a common one, see {@link #COMMON_HORNS}) with {@code chance}, in a free pouch slot. Never replaces
     * anything and never adds a second horn. True if one was given. Only for guards that just spawned.
     */
    public static boolean rollSpawn(Guard guard, RegistryAccess access, RandomSource random, double chance, @Nullable ResourceKey<VillagerType> type) {
        if (chance <= 0 || random.nextDouble() >= chance || find(guard) != null) return false;
        List<ResourceKey<Instrument>> kinds = random.nextDouble() < RARE_SHARE ? rareFor(type) : COMMON_HORNS;
        var pick = access.lookupOrThrow(Registries.INSTRUMENT).get(kinds.get(random.nextInt(kinds.size())));
        if (pick.isEmpty()) return false;
        ItemStack horn = InstrumentItem.create(Items.GOAT_HORN, pick.get());
        GuardStore store = GuardStore.of(guard);
        if (!store.canInsert(horn)) return false;
        return store.insert(horn).isEmpty();
    }
}
