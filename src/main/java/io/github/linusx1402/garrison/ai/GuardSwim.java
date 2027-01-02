package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.common.NeoForgeMod;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Guards swim at a steady {@link #BLOCKS_PER_SECOND}, whatever speed the goal asks for ({@code LivingEntitySwimMixin}
 * turns every swimming guard's horizontal input to full length). Vanilla steady state in water is
 * {@code 5 * 0.02 * swimSpeed * inputLength} blocks per tick (horizontal drag 0.8) and input length is capped at 1, so the
 * swim speed attribute carries the rest: 2.2 b/s = 0.11 per tick needs a swim speed of 1.1. A transient modifier, set on
 * every join, so nothing is saved with the guard.
 */
public final class GuardSwim {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_swim");
    /** The pace of a swimming guard. */
    public static final double BLOCKS_PER_SECOND = 2.2;
    /** Added share of the normal swim speed: 5 * 0.02 * (1 + BONUS) * 20 ticks = BLOCKS_PER_SECOND. */
    public static final double BONUS = BLOCKS_PER_SECOND / 2.0 - 1.0;

    private GuardSwim() {}

    static void apply(Guard guard) {
        AttributeInstance swim = guard.getAttribute(NeoForgeMod.SWIM_SPEED);
        if (swim != null) swim.addOrUpdateTransientModifier(new AttributeModifier(ID, BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }
}
