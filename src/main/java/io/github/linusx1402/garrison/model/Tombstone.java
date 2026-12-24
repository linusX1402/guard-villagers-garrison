package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

/**
 * What remains of a deleted territory: the settlement it belonged to, that settlement's centre at the time and when
 * it was deleted. Guards that were unloaded at the deletion and still carry the old assignment go home with it.
 */
public record Tombstone(UUID territoryId, UUID settlementId, GlobalPos centre, long deletedAt) {
    public static final long DAY_TICKS = 24000L;

    public static final Codec<Tombstone> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("territory").forGetter(Tombstone::territoryId),
            UUIDUtil.CODEC.fieldOf("settlement").forGetter(Tombstone::settlementId),
            GlobalPos.CODEC.fieldOf("centre").forGetter(Tombstone::centre),
            Codec.LONG.fieldOf("deleted_at").forGetter(Tombstone::deletedAt)).apply(i, Tombstone::new));

    /** True once the tombstone is older than {@code days} in-game days. */
    public boolean expired(long gameTime, int days) {
        return gameTime - deletedAt > days * DAY_TICKS;
    }
}
