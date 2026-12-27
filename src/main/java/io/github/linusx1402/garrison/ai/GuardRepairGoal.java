package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.RepairRules;
import java.util.EnumSet;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard whose weapon or worn armour is nearly spent walks to a grindstone close by, gets a part of the durability
 * back for free, and returns to its duty (the duty goal resumes on its own once this one ends). Not a full repair, and
 * only once per cooldown, so smiths and anvils keep their use. State is transient: nothing is saved.
 */
final class GuardRepairGoal extends Goal {
    private static final int CHECK_TICKS = 40;
    private static final int TIMEOUT_TICKS = 200;
    /** Retry delay after a trip that failed (no path, timeout): shorter than the cooldown after a repair. */
    private static final int FAILED_RETRY_TICKS = 600;
    private static final double SPEED = 0.6;
    private static final double REACH_XZ = 2.0;
    private static final double REACH_Y = 1.5;
    private static final int RECENTLY_HURT_TICKS = 100;
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final Guard guard;
    private long blockedUntil = Long.MIN_VALUE;
    private BlockPos grindstone;
    private int ticks;
    private boolean failed;

    GuardRepairGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** Weapons (swords, axes, spears, bows, crossbows, tridents, shields) and nothing else in the hands. */
    static boolean isWeapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS)
                || stack.is(Items.BOW) || stack.getItem() instanceof CrossbowItem
                || stack.is(Items.TRIDENT) || stack.is(Items.SHIELD);
    }

    private static boolean worn(ItemStack stack, double threshold) {
        return stack.isDamageableItem() && RepairRules.needsRepair(stack.getDamageValue(), stack.getMaxDamage(), threshold);
    }

    /** The live stack in a hand; the main weapon also while the guard eats with that hand on the way to the grindstone. */
    private ItemStack held(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? MainHandMeal.effectiveMainHand(guard) : guard.getItemInHand(hand);
    }

    /** True when the item takes part in repairs: a weapon in a hand or a worn armour piece, and worn out. */
    private boolean anythingWorn() {
        double threshold = GarrisonConfig.GUARD_REPAIR_THRESHOLD.get();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = held(hand);
            if (isWeapon(stack) && worn(stack, threshold)) return true;
        }
        for (EquipmentSlot slot : WORN) if (worn(guard.getItemBySlot(slot), threshold)) return true;
        return false;
    }

    @Override
    public boolean canUse() {
        if (RetreatState.isRetreating(guard)) return false;
        if (!(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return false;
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS != 0) return false;
        long now = level.getGameTime();
        if (now < blockedUntil) return false;
        // A guard in the air or in water has no ground path: try again at the next check instead of failing the trip.
        if (!guard.onGround() || guard.isInWater()) return false;
        if (guard.getTarget() != null || guard.isPassenger() || guard.isFollowing() || guard.isUsingItem()) return false;
        if (guard.getLastHurtByMobTimestamp() != 0 && guard.tickCount - guard.getLastHurtByMobTimestamp() < RECENTLY_HURT_TICKS) return false;
        if (!anythingWorn()) return false;
        Optional<BlockPos> found = findGrindstone(level);
        if (found.isEmpty()) return false;
        grindstone = found.get();
        return true;
    }

    private Optional<BlockPos> findGrindstone(ServerLevel level) {
        int range = GarrisonConfig.GUARD_REPAIR_RANGE.get();
        return level.getPoiManager()
                .findClosest(holder -> holder.is(PoiTypes.WEAPONSMITH), guard.blockPosition(), range, PoiManager.Occupancy.ANY)
                .filter(pos -> level.getBlockState(pos).is(Blocks.GRINDSTONE));
    }

    @Override
    public boolean canContinueToUse() {
        return guard.isAlive() && guard.getTarget() == null && !failed && ticks < TIMEOUT_TICKS && grindstone != null
                && guard.level().getBlockState(grindstone).is(Blocks.GRINDSTONE);
    }

    @Override
    public void start() {
        ticks = 0;
        failed = false;
        if (!guard.getNavigation().moveTo(grindstone.getX() + 0.5, grindstone.getY(), grindstone.getZ() + 0.5, SPEED)) {
            if (!near()) failed = true;
        }
    }

    private boolean near() {
        return Math.abs(guard.getX() - (grindstone.getX() + 0.5)) <= REACH_XZ && Math.abs(guard.getZ() - (grindstone.getZ() + 0.5)) <= REACH_XZ
                && Math.abs(guard.getY() - grindstone.getY()) <= REACH_Y;
    }

    @Override
    public void tick() {
        ticks++;
        guard.getLookControl().setLookAt(grindstone.getX() + 0.5, grindstone.getY() + 0.5, grindstone.getZ() + 0.5);
        if (near()) {
            repair();
            return;
        }
        if (guard.getNavigation().isDone()) {
            // Arrived as far as the path goes, but not close enough: try once more, then give up.
            if (!guard.getNavigation().moveTo(grindstone.getX() + 0.5, grindstone.getY(), grindstone.getZ() + 0.5, SPEED)) failed = true;
        }
    }

    private void repair() {
        ServerLevel level = (ServerLevel) guard.level();
        double threshold = GarrisonConfig.GUARD_REPAIR_THRESHOLD.get();
        double amount = GarrisonConfig.GUARD_REPAIR_AMOUNT.get();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = held(hand);
            if (isWeapon(stack)) restore(stack, threshold, amount);
        }
        for (EquipmentSlot slot : WORN) restore(guard.getItemBySlot(slot), threshold, amount);
        level.playSound(null, grindstone, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
        guard.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        blockedUntil = level.getGameTime() + GarrisonConfig.GUARD_REPAIR_COOLDOWN_TICKS.get();
        grindstone = null;
    }

    private static void restore(ItemStack stack, double threshold, double amount) {
        if (worn(stack, threshold)) stack.setDamageValue(RepairRules.repairedDamage(stack.getDamageValue(), stack.getMaxDamage(), amount));
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        if (grindstone != null && guard.level() instanceof ServerLevel level) {
            // A real failure (no way, too slow) waits a while. An interruption by a higher priority goal does not.
            if (failed || ticks >= TIMEOUT_TICKS) blockedUntil = Math.max(blockedUntil, level.getGameTime() + FAILED_RETRY_TICKS);
        }
        grindstone = null;
    }
}
