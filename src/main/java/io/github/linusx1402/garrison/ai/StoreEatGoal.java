package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.StoreHandRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import io.github.linusx1402.garrison.worldgen.RangedOffhand;
import java.util.EnumSet;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.ai.goal.Goal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A hurt guard with an empty off hand, out of combat, takes one food item from its store into the off hand; the base mod's eat
 * goal then eats it. No flags, checked once a second. Mounted guards are allowed (the hands are free).
 * The goal does its work in {@link #canUse} and never starts.
 */
final class StoreEatGoal extends Goal {
    private static final int CHECK_TICKS = 20;
    private static final int RECENTLY_HURT_TICKS = 100;

    private final Guard guard;
    private int cooldown;

    StoreEatGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        if (--cooldown > 0) return false;
        cooldown = CHECK_TICKS;
        if (guard.level().isClientSide() || !guard.isAlive() || guard.isUsingItem()) return false;
        boolean recentlyHurt = guard.getLastHurtByMobTimestamp() != 0
                && guard.tickCount - guard.getLastHurtByMobTimestamp() < RECENTLY_HURT_TICKS;
        GuardStore store = GuardStore.of(guard);
        returnEmptyContainer(store);
        int food = store.find(StoreUses.FOOD);
        boolean shield = store.find(StoreUses.SPARE_SHIELD) >= 0;
        boolean ranged = RangedOffhand.isRanged(guard.getMainHandItem());
        if (StoreHandRules.shouldEat(guard.getHealth() < guard.getMaxHealth(), guard.getOffhandItem().isEmpty(), food >= 0,
                guard.getTarget() != null || recentlyHurt, shield, !ranged)) {
            StoreHand.moveOneToOffhand(guard, food);
        }
        return false;
    }

    /** A bowl or glass bottle left in the off hand after a meal goes back into the store if there is room. */
    private void returnEmptyContainer(GuardStore store) {
        ItemStack off = guard.getOffhandItem();
        if (!(off.is(Items.BOWL) || off.is(Items.GLASS_BOTTLE)) || !store.canInsert(off)) return;
        // Whatever did not fit stays in the hand; keeping the whole stack there would duplicate the part that fitted.
        guard.setItemSlot(EquipmentSlot.OFFHAND, store.insert(off.copy()));
    }
}
