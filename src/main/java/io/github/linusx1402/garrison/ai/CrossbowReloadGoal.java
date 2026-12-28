package io.github.linusx1402.garrison.ai;

import java.util.EnumSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Keeps a guard's crossbow loaded: with no target and an empty crossbow in hand, the guard charges it, so a fight
 * starts with a bolt in the string (the base mod's ranged goal then fires at once, see its {@code isCharged} check).
 * No flags: the guard walks and looks as before while it charges. Checked once a second; stops when a target appears.
 */
final class CrossbowReloadGoal extends Goal {
    private static final int CHECK_TICKS = 20;

    private final Guard guard;
    private int cooldown;
    private InteractionHand hand = InteractionHand.MAIN_HAND;

    CrossbowReloadGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        if (--cooldown > 0) return false;
        cooldown = CHECK_TICKS;
        if (guard.level().isClientSide() || !guard.isAlive() || guard.getTarget() != null || guard.isUsingItem()
                || RetreatState.isRetreating(guard)) return false; // no charging while it runs; a loaded crossbow stays loaded
        if (!guard.isHolding(s -> s.getItem() instanceof CrossbowItem)) return false;
        hand = ProjectileUtil.getWeaponHoldingHand(guard, item -> item instanceof CrossbowItem);
        return !CrossbowItem.isCharged(guard.getItemInHand(hand));
    }

    @Override
    public boolean canContinueToUse() {
        return guard.isAlive() && guard.getTarget() == null && !RetreatState.isRetreating(guard) && guard.isUsingItem()
                && guard.getUseItem().getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(guard.getUseItem());
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        guard.startUsingItem(hand);
        guard.setChargingCrossbow(true);
    }

    @Override
    public void tick() {
        ItemStack use = guard.getUseItem();
        if (guard.isUsingItem() && guard.getTicksUsingItem() >= CrossbowItem.getChargeDuration(use, guard)) {
            guard.releaseUsingItem();
        }
    }

    @Override
    public void stop() {
        if (guard.isUsingItem() && guard.getUseItem().getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(guard.getUseItem())) {
            guard.stopUsingItem();
        }
        guard.setChargingCrossbow(false);
    }
}
