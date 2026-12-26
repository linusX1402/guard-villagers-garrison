package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * An unassign of a guard that was not loaded: the roster entry already went back to HOME, and {@code DutyState.repair}
 * applies the same to the guard when it loads, then drops this record. Kept at most {@code tombstoneDays}.
 *
 * @param guard     the guard's entity UUID
 * @param decidedAt overworld game time of the unassign
 */
public record PendingUnassign(UUID guard, long decidedAt) {
    /** Every key is required: an entry that cannot be read is skipped on its own (the saved list is lenient). */
    public static final Codec<PendingUnassign> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("guard").forGetter(PendingUnassign::guard),
            Codec.LONG.fieldOf("decided_at").forGetter(PendingUnassign::decidedAt)).apply(i, PendingUnassign::new));

    public static final Codec<List<PendingUnassign>> LENIENT_LIST = RosterEntry.skipBad(CODEC);

    /** True once the record is older than {@code days} in-game days. */
    public boolean expired(long gameTime, int days) {
        return gameTime - decidedAt > days * Tombstone.DAY_TICKS;
    }
}
