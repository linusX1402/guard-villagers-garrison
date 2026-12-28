package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.Test;

class MountKindTest {
    @Test void theFourMountsAreFoundByType() {
        assertEquals(Optional.of(MountKind.HORSE), MountKind.of(EntityTypes.HORSE));
        assertEquals(Optional.of(MountKind.DONKEY), MountKind.of(EntityTypes.DONKEY));
        assertEquals(Optional.of(MountKind.MULE), MountKind.of(EntityTypes.MULE));
        assertEquals(Optional.of(MountKind.CAMEL), MountKind.of(EntityTypes.CAMEL));
    }

    @Test void relativesAreNoMounts() {
        for (EntityType<?> type : List.of(EntityTypes.CAMEL_HUSK, EntityTypes.ZOMBIE_HORSE, EntityTypes.SKELETON_HORSE,
                EntityTypes.LLAMA, EntityTypes.TRADER_LLAMA)) {
            assertEquals(Optional.empty(), MountKind.of(type), type.toString());
        }
    }

    @Test void onlyTheCamelSeatsTwoAndNeedsMoreHeadroom() {
        for (MountKind kind : MountKind.values()) {
            assertEquals(kind == MountKind.CAMEL ? 2 : 1, kind.seats(), kind.name());
            assertEquals(kind == MountKind.CAMEL ? 4 : 3, kind.headroom(), kind.name());
        }
    }
}
