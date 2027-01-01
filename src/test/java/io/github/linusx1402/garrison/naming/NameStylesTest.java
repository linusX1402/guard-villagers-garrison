package io.github.linusx1402.garrison.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.npc.villager.VillagerType;
import org.junit.jupiter.api.Test;

class NameStylesTest {
    @Test
    void everyVanillaVillagerTypeMaps() {
        assertEquals(NameStyle.ARABIC, NameStyles.of(VillagerType.DESERT));
        assertEquals(NameStyle.AFRICAN, NameStyles.of(VillagerType.SAVANNA));
        assertEquals(NameStyle.AFRICAN, NameStyles.of(VillagerType.JUNGLE));
        assertEquals(NameStyle.NORTHERN, NameStyles.of(VillagerType.SNOW));
        assertEquals(NameStyle.CENTRAL, NameStyles.of(VillagerType.PLAINS));
        assertEquals(NameStyle.CENTRAL, NameStyles.of(VillagerType.TAIGA));
        assertEquals(NameStyle.CENTRAL, NameStyles.of(VillagerType.SWAMP));
    }

    @Test
    void unknownIsCentral() {
        assertEquals(NameStyle.CENTRAL, NameStyles.of(null));
        assertEquals(NameStyle.CENTRAL, NameStyles.of(ResourceKey.create(Registries.VILLAGER_TYPE, Identifier.parse("some_mod:lava"))));
    }

    @Test
    void suffixesAndFlags() {
        assertEquals("central", NameStyle.CENTRAL.fileSuffix());
        assertEquals("northern", NameStyle.NORTHERN.fileSuffix());
        assertEquals("arabic", NameStyle.ARABIC.fileSuffix());
        assertEquals("african", NameStyle.AFRICAN.fileSuffix());
        assertEquals(true, NameStyle.ARABIC.simpleEpithetsOnly() && NameStyle.AFRICAN.simpleEpithetsOnly());
        assertEquals(false, NameStyle.CENTRAL.simpleEpithetsOnly() || NameStyle.NORTHERN.simpleEpithetsOnly());
    }
}
