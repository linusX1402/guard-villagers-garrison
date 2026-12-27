package io.github.linusx1402.garrison.naming;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.biome.Biome;

/** Picks a {@link NameStyle} from a biome, through vanilla's biome to villager type table. */
public final class NameStyles {
    private NameStyles() {}

    /** Pure mapping from a villager type; anything unknown is central. */
    public static NameStyle of(ResourceKey<VillagerType> type) {
        if (type == null) return NameStyle.CENTRAL;
        if (type.equals(VillagerType.DESERT)) return NameStyle.ARABIC;
        if (type.equals(VillagerType.SAVANNA) || type.equals(VillagerType.JUNGLE)) return NameStyle.AFRICAN;
        if (type.equals(VillagerType.SNOW)) return NameStyle.NORTHERN;
        return NameStyle.CENTRAL;
    }

    public static NameStyle ofBiome(Holder<Biome> biome) {
        return of(VillagerType.byBiome(biome));
    }

    /**
     * Style at a position. {@code getBiome} reads the generator's biome for unloaded chunks without loading them, so this is
     * safe for far away settlements.
     */
    public static NameStyle at(ServerLevel level, BlockPos pos) {
        return ofBiome(level.getBiome(pos));
    }

    /** Style of a settlement, taken from the biome at its centre. */
    public static NameStyle ofSettlement(ServerLevel level, BlockPos centre) {
        return at(level, centre);
    }
}
