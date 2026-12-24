package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * Which settlement a guard belongs to. Membership is explicit and saved on the guard; where the guard stands does
 * not decide it.
 *
 * @param settlement     the settlement it is a member of
 * @param origin         the settlement it was recruited from (kept when it leaves; release sends it back there)
 * @param memberSince    overworld game time when it joined, 0 when not a member; dissolve returns the oldest first
 * @param pendingVillage a worldgen village guard whose village is not registered yet; resolved on its first tick.
 *                       Such a guard is not a member yet.
 */
public record Membership(Optional<UUID> settlement, Optional<UUID> origin, long memberSince, boolean pendingVillage) {
    public static final Membership NONE = new Membership(Optional.empty(), Optional.empty(), 0L, false);

    /**
     * Flat keys, meant to be merged into the duty's map. Every key is lenient: a malformed value falls back to its
     * default instead of failing the whole duty.
     */
    public static final MapCodec<Membership> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            UUIDUtil.CODEC.lenientOptionalFieldOf("settlement").forGetter(Membership::settlement),
            UUIDUtil.CODEC.lenientOptionalFieldOf("origin").forGetter(Membership::origin),
            Codec.LONG.lenientOptionalFieldOf("member_since", 0L).forGetter(Membership::memberSince),
            Codec.BOOL.lenientOptionalFieldOf("pending_village", false).forGetter(Membership::pendingVillage))
            .apply(i, Membership::new));

    /** A worldgen village guard waiting for its village to be registered (a record cannot have a static {@code pendingVillage()} next to the accessor). */
    public static final Membership PENDING_VILLAGE = new Membership(Optional.empty(), Optional.empty(), 0L, true);

    public boolean isMember() {
        return settlement.isPresent();
    }

    /** Joins {@code settlement} at {@code now}; clears the pending flag and keeps the origin. */
    public Membership joined(UUID settlement, long now) {
        return new Membership(Optional.of(settlement), origin, now, false);
    }

    /** Leaves its settlement; keeps the origin. */
    public Membership left() {
        return new Membership(Optional.empty(), origin, 0L, pendingVillage);
    }

    public Membership withOrigin(Optional<UUID> origin) {
        return new Membership(settlement, origin, memberSince, pendingVillage);
    }
}
