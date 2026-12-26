package io.github.linusx1402.garrison.ai;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard's normal attack with a spear (a jab, no charge), on foot and mounted. */
final class SpearStab {
    /** Vanilla's knockback of a player's stab. */
    private static final float KNOCKBACK = 0.4F;
    /** An enemy this close (blocks) is inside the spear's minimum reach. */
    private static final double TOUCHING = 1.0;

    private SpearStab() {}

    static boolean holdsSpear(Guard guard) {
        return guard.getMainHandItem().has(DataComponents.KINETIC_WEAPON);
    }

    /**
     * Whether a jab reaches the target. Vanilla forbids it inside the spear's minimum reach, and a fast enemy never leaves
     * that: the guard would stand there and take the hits, so up close it may jab too.
     */
    static boolean reaches(Guard guard, LivingEntity target) {
        if (guard.isWithinMeleeAttackRange(target)) return true;
        AABB box = guard.getBoundingBox();
        if (guard.getVehicle() != null) box = box.minmax(guard.getVehicle().getBoundingBox());
        return box.inflate(TOUCHING, 0, TOUCHING).intersects(target.getHitbox());
    }

    /**
     * Swings and hits. Spear damage carries no knockback of its own; vanilla adds it in a player's stab, but not in a mob's
     * melee attack, so it is added here.
     */
    static void jab(Guard guard, ServerLevel level, LivingEntity target) {
        ItemStack spear = guard.getMainHandItem();
        PiercingWeapon piercing = spear.get(DataComponents.PIERCING_WEAPON);
        DamageSource source = spear.getDamageSource(guard);
        Vec3 before = target.getDeltaMovement();
        guard.swingForAttack(InteractionHand.MAIN_HAND);
        if (guard.doHurtTarget(level, target) && piercing != null && piercing.dealsKnockback()) {
            guard.causeExtraKnockback(target, KNOCKBACK, before, source, (float) guard.getAttributeValue(Attributes.ATTACK_DAMAGE), false);
        }
    }
}
