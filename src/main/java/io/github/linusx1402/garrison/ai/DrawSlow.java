package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.GuardSpeed;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard on foot goes slowly while it draws a bow or loads a crossbow, as a player does. The modifier sits on the speed
 * attribute, so it covers paths and strafing alike; it is transient, so a save in the middle of a shot leaves nothing behind.
 * A guard that runs from an enemy keeps its pace.
 */
public final class DrawSlow {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "drawing_slow");

    private DrawSlow() {}

    static void tick(Guard guard) {
        AttributeInstance speed = guard.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean slow = drawing(guard) && !guard.isPassenger() && !RetreatState.isRetreating(guard) && !RavagerEvadeGoal.isEvading(guard);
        if (slow == speed.hasModifier(ID)) return;
        if (slow) speed.addTransientModifier(new AttributeModifier(ID, GuardSpeed.DRAWING_MODIFIER, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else speed.removeModifier(ID);
    }

    private static boolean drawing(Guard guard) {
        return guard.isUsingItem() && (guard.getUseItem().getItem() instanceof BowItem || guard.getUseItem().getItem() instanceof CrossbowItem);
    }
}
