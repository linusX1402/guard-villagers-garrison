package io.github.linusx1402.garrison.ai;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.Instruments;
import org.jspecify.annotations.Nullable;

/** The buff a goat horn blown by a guard gives the guards it calls and those near it: one set of effects per horn. */
public final class HornEffects {
    /** An effect by its registry id (path in the minecraft namespace) and amplifier (0 is level I). */
    public record Buff(String id, int amplifier) {}

    /** What an unknown horn (another mod's) gives. */
    public static final List<Buff> UNKNOWN = List.of(new Buff("speed", 0));
    /** Blocks around the blower within which related guards get the effect too. */
    public static final double NEAR_RADIUS = 32.0;

    private HornEffects() {}

    /** The effects of a horn, {@link #UNKNOWN} for a horn that is none of the eight vanilla ones (or has no instrument). */
    public static List<Buff> of(@Nullable ResourceKey<Instrument> horn) {
        if (Instruments.PONDER_GOAT_HORN.equals(horn)) return List.of(new Buff("resistance", 0));
        if (Instruments.SING_GOAT_HORN.equals(horn)) return List.of(new Buff("regeneration", 0));
        if (Instruments.SEEK_GOAT_HORN.equals(horn)) return List.of(new Buff("speed", 0));
        if (Instruments.FEEL_GOAT_HORN.equals(horn)) return List.of(new Buff("absorption", 1));
        if (Instruments.ADMIRE_GOAT_HORN.equals(horn)) return List.of(new Buff("resistance", 0), new Buff("regeneration", 0));
        if (Instruments.YEARN_GOAT_HORN.equals(horn)) return List.of(new Buff("speed", 0), new Buff("resistance", 0));
        if (Instruments.CALL_GOAT_HORN.equals(horn)) return List.of(new Buff("strength", 0), new Buff("speed", 0));
        if (Instruments.DREAM_GOAT_HORN.equals(horn)) return List.of(new Buff("strength", 0), new Buff("regeneration", 0));
        return UNKNOWN;
    }

    /** True when the wanted effect is no better than what the guard has: same or stronger level with at least as much time left. */
    public static boolean covered(int haveAmplifier, int haveTicks, int wantAmplifier, int wantTicks) {
        return haveAmplifier > wantAmplifier || (haveAmplifier == wantAmplifier && haveTicks >= wantTicks);
    }

    /** Gives {@code buffs} for {@code ticks} to the guard; an effect it already has in the same or a higher level for as long is left alone. */
    public static void give(LivingEntity guard, List<Buff> buffs, int ticks) {
        for (Buff buff : buffs) {
            Optional<Holder.Reference<MobEffect>> effect = BuiltInRegistries.MOB_EFFECT.get(Identifier.withDefaultNamespace(buff.id()));
            if (effect.isEmpty()) continue;
            MobEffectInstance have = guard.getEffect(effect.get());
            // A higher level that runs out sooner stays: the new one would have to replace it.
            if (have != null && (have.getAmplifier() > buff.amplifier() || covered(have.getAmplifier(), have.getDuration(), buff.amplifier(), ticks))) continue;
            guard.addEffect(new MobEffectInstance(effect.get(), ticks, buff.amplifier(), false, true));
        }
    }
}
