package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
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

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
        interrupt(entity);
        entity.setDeltaMovement(0, entity.getDeltaMovement().y, 0);
        return true;
    }

    @Override
    public void onEffectStarted(LivingEntity entity, int amplifier) {
        interrupt(entity);
    }

    private static void interrupt(LivingEntity entity) {
        if (entity instanceof Mob mob) mob.getNavigation().stop();
        if (entity.isUsingItem()) entity.stopUsingItem();
    }
}
