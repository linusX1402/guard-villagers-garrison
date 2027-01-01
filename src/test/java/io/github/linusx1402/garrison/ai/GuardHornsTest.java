package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.item.Instruments;
import org.junit.jupiter.api.Test;

class GuardHornsTest {
    @Test
    void rareHornsFollowTheVillageType() {
        assertEquals(List.of(Instruments.DREAM_GOAT_HORN, Instruments.CALL_GOAT_HORN), GuardHorns.rareFor(VillagerType.SAVANNA));
        assertEquals(GuardHorns.rareFor(VillagerType.SAVANNA), GuardHorns.rareFor(VillagerType.DESERT));
        assertEquals(List.of(Instruments.YEARN_GOAT_HORN, Instruments.ADMIRE_GOAT_HORN), GuardHorns.rareFor(VillagerType.TAIGA));
        assertEquals(GuardHorns.rareFor(VillagerType.TAIGA), GuardHorns.rareFor(VillagerType.SNOW));
        assertEquals(List.of(Instruments.FEEL_GOAT_HORN), GuardHorns.rareFor(VillagerType.PLAINS));
    }

    @Test
    void otherTypesCountAsPlains() {
        assertEquals(GuardHorns.rareFor(VillagerType.PLAINS), GuardHorns.rareFor(VillagerType.SWAMP));
        assertEquals(GuardHorns.rareFor(VillagerType.PLAINS), GuardHorns.rareFor(VillagerType.JUNGLE));
        assertEquals(GuardHorns.rareFor(VillagerType.PLAINS), GuardHorns.rareFor(null));
    }

    @Test
    void everyRareHornBelongsToSomeType() {
        for (var type : List.of(VillagerType.SAVANNA, VillagerType.TAIGA, VillagerType.PLAINS)) {
            for (var horn : GuardHorns.rareFor(type)) assertFalse(GuardHorns.COMMON_HORNS.contains(horn));
        }
    }
}
