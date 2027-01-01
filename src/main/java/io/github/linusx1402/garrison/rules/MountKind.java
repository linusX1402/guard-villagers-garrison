package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;

/**
 * What a guard can ride. Looked up by entity type only: camel husks, zombie and skeleton horses and llamas are
 * {@code AbstractHorse} too and are not mounts.
 */
public enum MountKind {
    HORSE(1, 3),
    DONKEY(1, 3),
    MULE(1, 3),
    CAMEL(2, 4);

    private final int seats;
    private final int headroom;

    MountKind(int seats, int headroom) {
        this.seats = seats;
        this.headroom = headroom;
    }

    /** How many riders it takes. */
    public int seats() {
        return seats;
    }

    /** Free blocks of height a rider on it needs. */
    public int headroom() {
        return headroom;
    }

    /** The kind of this entity type, empty if guards cannot ride it. */
    public static Optional<MountKind> of(EntityType<?> type) {
        if (type == EntityTypes.HORSE) return Optional.of(HORSE);
        if (type == EntityTypes.DONKEY) return Optional.of(DONKEY);
        if (type == EntityTypes.MULE) return Optional.of(MULE);
        if (type == EntityTypes.CAMEL) return Optional.of(CAMEL);
        return Optional.empty();
    }
}
