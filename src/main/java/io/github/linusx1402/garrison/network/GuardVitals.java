package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * What the guard cards draw as hearts: health, maximum, golden absorption hearts, and the heart style
 * ({@link #NORMAL}, {@link #POISON}, {@link #WITHER}). Vanilla does not send a non-player's absorption or effects to
 * clients, so the server puts them in the snapshot.
 */
public record GuardVitals(float health, float maxHealth, float absorption, int heartStyle) {
    public static final int NORMAL = 0;
    public static final int POISON = 1;
    public static final int WITHER = 2;

    public static final StreamCodec<ByteBuf, GuardVitals> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, GuardVitals::health,
            ByteBufCodecs.FLOAT, GuardVitals::maxHealth,
            ByteBufCodecs.FLOAT, GuardVitals::absorption,
            ByteBufCodecs.VAR_INT, GuardVitals::heartStyle,
            GuardVitals::new);

    public static GuardVitals of(LivingEntity guard) {
        return new GuardVitals(guard.getHealth(), guard.getMaxHealth(), guard.getAbsorptionAmount(), styleOf(guard));
    }

    /** Wither wins over poison, as in the player HUD. */
    public static int styleOf(LivingEntity guard) {
        if (guard.hasEffect(MobEffects.WITHER)) return WITHER;
        if (guard.hasEffect(MobEffects.POISON)) return POISON;
        return NORMAL;
    }
}
