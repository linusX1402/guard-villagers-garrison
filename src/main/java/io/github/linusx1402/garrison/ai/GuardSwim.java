package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.common.NeoForgeMod;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards swim faster than other mobs. A transient modifier, set on every join, so nothing is saved with the guard. */
public final class GuardSwim {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_swim");
    /** Added share of the normal swim speed. */
    public static final double BONUS = 0.5;

    private GuardSwim() {}

    static void apply(Guard guard) {
        AttributeInstance swim = guard.getAttribute(NeoForgeMod.SWIM_SPEED);
        if (swim != null) swim.addOrUpdateTransientModifier(new AttributeModifier(ID, BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }
}
