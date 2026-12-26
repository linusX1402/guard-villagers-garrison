package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.rules.DissolveRule;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

/**
 * What the dissolve decided for a member that was not loaded at the time ({@link DissolveRule}): applied by
 * {@code DutyState.repair} when the guard loads, then dropped. Kept at most {@code tombstoneDays}, like tombstones.
 *
 * @param guard      the guard's entity UUID
 * @param outcome    personal (back to its owner) or stray
 * @param settlement the dissolved settlement (the guard's duty still names it)
 * @param centre     the settlement's centre: a guard that goes back to its owner gets HOME there
 * @param decidedAt  overworld game time of the dissolve
 */
public record DissolveOutcome(UUID guard, DissolveRule.Outcome outcome, UUID settlement, GlobalPos centre, long decidedAt) {
    private static final Codec<DissolveRule.Outcome> OUTCOME_CODEC = Codec.STRING.comapFlatMap(
            s -> {
                try {
                    return com.mojang.serialization.DataResult.success(DissolveRule.Outcome.valueOf(s.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    return com.mojang.serialization.DataResult.error(() -> "unknown dissolve outcome " + s);
                }
            },
            o -> o.name().toLowerCase(Locale.ROOT));

    /** Every key is required: an entry that cannot be read is skipped on its own (the saved list is lenient). */
    public static final Codec<DissolveOutcome> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("guard").forGetter(DissolveOutcome::guard),
            OUTCOME_CODEC.fieldOf("outcome").forGetter(DissolveOutcome::outcome),
            UUIDUtil.CODEC.fieldOf("settlement").forGetter(DissolveOutcome::settlement),
            GlobalPos.CODEC.fieldOf("centre").forGetter(DissolveOutcome::centre),
            Codec.LONG.fieldOf("decided_at").forGetter(DissolveOutcome::decidedAt)).apply(i, DissolveOutcome::new));

    /** A list that skips entries it cannot read instead of failing as a whole. */
    public static final Codec<java.util.List<DissolveOutcome>> LENIENT_LIST = RosterEntry.skipBad(CODEC);

    /** True once the record is older than {@code days} in-game days. */
    public boolean expired(long gameTime, int days) {
        return gameTime - decidedAt > days * Tombstone.DAY_TICKS;
    }
}
