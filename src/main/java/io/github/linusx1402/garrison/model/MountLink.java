package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * Which horse a guard rides. Kept apart from {@link GuardDuty} so foot guards save nothing and no model version
 * changes. {@code horse} is the horse it rides or last rode, {@code wantsMount} says it should be in the saddle, and
 * {@code unseatedAt} is the game time of the last unseat (0 when not relevant), for the remount window. {@code gunner}
 * says the seat the guard is meant for: the back one of a two-seat mount. A gunner sitting in front only steers for its
 * fallen driver.
 */
public record MountLink(Optional<UUID> horse, boolean wantsMount, long unseatedAt, boolean gunner) {
    public static final MountLink EMPTY = new MountLink(Optional.empty(), false, 0L, false);

    public static final MapCodec<MountLink> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            UUIDUtil.CODEC.lenientOptionalFieldOf("horse").forGetter(MountLink::horse),
            Codec.BOOL.optionalFieldOf("wants_mount", false).forGetter(MountLink::wantsMount),
            Codec.LONG.optionalFieldOf("unseated_at", 0L).forGetter(MountLink::unseatedAt),
            Codec.BOOL.lenientOptionalFieldOf("gunner", false).forGetter(MountLink::gunner)).apply(i, MountLink::new));

    public static final Codec<MountLink> CODEC = MAP_CODEC.codec();

    /** A link for the front seat. */
    public MountLink(Optional<UUID> horse, boolean wantsMount, long unseatedAt) {
        this(horse, wantsMount, unseatedAt, false);
    }

    public MountLink withHorse(Optional<UUID> horse) {
        return new MountLink(horse, wantsMount, unseatedAt, gunner);
    }

    public MountLink withWants(boolean wantsMount) {
        return new MountLink(horse, wantsMount, unseatedAt, gunner);
    }

    public MountLink withUnseatedAt(long unseatedAt) {
        return new MountLink(horse, wantsMount, unseatedAt, gunner);
    }

    public MountLink withGunner(boolean gunner) {
        return new MountLink(horse, wantsMount, unseatedAt, gunner);
    }
}
