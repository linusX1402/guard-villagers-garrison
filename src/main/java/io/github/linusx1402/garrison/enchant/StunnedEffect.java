package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Brief stun from Concussive Guard: no walking, no jumping. Attack interruption is added where needed. */
public class StunnedEffect extends MobEffect {
    public StunnedEffect() {
        super(MobEffectCategory.HARMFUL, 0xC8C8A0);
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "effect.stunned.speed");
        addAttributeModifier(Attributes.MOVEMENT_SPEED, id, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Identifier jump = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "effect.stunned.jump");
        addAttributeModifier(Attributes.JUMP_STRENGTH, jump, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }
}
