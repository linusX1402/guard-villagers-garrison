package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.FoodRules;
import io.github.linusx1402.garrison.rules.FoodRules.Candidate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard with nothing in its off hand (the slot the base mod's eat goal reads) and no target walks to a farmer
 * (bread) or fisherman (cooked cod or salmon) within {@link FoodRules#RANGE} and gets a few. The villager loses
 * nothing. One gift per guard per day: the cooldown is the {@code FOOD_READY_AT} attachment, so it survives a reload.
 * Villagers outside the guard's duty zone are skipped, and a guard that follows, holds or is stuck stays put.
 */
final class GuardFoodGoal extends Goal {
    private static final int CHECK_TICKS = 40;
    private static final int TIMEOUT_TICKS = 300;
    /** Retry delay after a trip that failed (no path, timeout). */
    private static final int FAILED_RETRY_TICKS = 600;
    private static final double SPEED = 0.6;
    private static final int REPATH_TICKS = 20;
    private static final double REACH_Y = 1.5;
    private static final int RECENTLY_HURT_TICKS = 100;

    private final Guard guard;
    private long blockedUntil = Long.MIN_VALUE;
    private @Nullable Villager villager;
    private int ticks;
    private boolean failed;

    GuardFoodGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return false;
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS != 0) return false;
        long now = level.getGameTime();
        if (now < blockedUntil || !FoodRules.ready(now, guard.getData(ModAttachments.FOOD_READY_AT))) return false;
        if (!FoodRules.needsFood(guard.getOffhandItem().isEmpty())) return false;
        if (!guard.onGround() || guard.isInWater()) return false;
        if (guard.getTarget() != null || guard.isPassenger() || guard.isFollowing() || guard.isUsingItem()
                || guard.interacting || guard.isPatrolling() || DutyState.isHoldingForLeader(guard)
                || DutyState.of(guard).isStuck()) return false;
        if (guard.getLastHurtByMobTimestamp() != 0 && guard.tickCount - guard.getLastHurtByMobTimestamp() < RECENTLY_HURT_TICKS) return false;
        villager = findVillager(level);
        // Only walk to a villager there is a way to; a pathless target would be retried at every check.
        if (villager != null && !near() && guard.getNavigation().createPath(villager, 0) == null) {
            blockedUntil = now + FAILED_RETRY_TICKS;
            villager = null;
        }
        return villager != null;
    }

    private @Nullable Villager findVillager(ServerLevel level) {
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        double r = FoodRules.RANGE;
        List<Villager> found = level.getEntitiesOfClass(Villager.class, guard.getBoundingBox().inflate(r, 8, r),
                v -> v.isAlive() && !v.isBaby());
        List<Candidate> candidates = new ArrayList<>(found.size());
        for (Villager v : found) {
            String profession = v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("none");
            boolean inZone = zone == null || zone.contains(v.blockPosition());
            candidates.add(new Candidate(profession, v.distanceToSqr(guard), inZone));
        }
        int index = FoodRules.pick(candidates, r);
        return index < 0 ? null : found.get(index);
    }

    @Override
    public boolean canContinueToUse() {
        return guard.isAlive() && guard.getTarget() == null && !failed && ticks < TIMEOUT_TICKS && villager != null
                && villager.isAlive() && guard.getOffhandItem().isEmpty();
    }

    @Override
    public void start() {
        ticks = 0;
        failed = false;
        if (!guard.getNavigation().moveTo(villager, SPEED) && !near()) failed = true;
    }

    private boolean near() {
        return Math.abs(guard.getX() - villager.getX()) <= FoodRules.REACH && Math.abs(guard.getZ() - villager.getZ()) <= FoodRules.REACH
                && Math.abs(guard.getY() - villager.getY()) <= REACH_Y;
    }

    @Override
    public void tick() {
        ticks++;
        guard.getLookControl().setLookAt(villager, 30.0F, 30.0F);
        if (near()) {
            give();
            return;
        }
        if (guard.getNavigation().isDone() && ticks % REPATH_TICKS == 0 && !guard.getNavigation().moveTo(villager, SPEED)) failed = true;
    }

    private void give() {
        ServerLevel level = (ServerLevel) guard.level();
        String profession = villager.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("none");
        FoodRules.Food food = FoodRules.foodFor(profession, guard.getRandom().nextBoolean());
        if (food == null) {
            failed = true;
            return;
        }
        ItemStack stack = new ItemStack(switch (food) {
            case BREAD -> Items.BREAD;
            case COOKED_COD -> Items.COOKED_COD;
            case COOKED_SALMON -> Items.COOKED_SALMON;
        }, FoodRules.COUNT);
        guard.guardInventory.setItem(Guard.slotToInventoryIndex(EquipmentSlot.OFFHAND), stack);
        if (guard.getOffhandItem().isEmpty()) guard.setItemSlot(EquipmentSlot.OFFHAND, stack.copy());
        guard.setData(ModAttachments.FOOD_READY_AT, level.getGameTime() + FoodRules.COOLDOWN_TICKS);
        villager.getLookControl().setLookAt(guard, 30.0F, 30.0F);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, guard.getX(), guard.getY() + 1.2, guard.getZ(), 3, 0.3, 0.3, 0.3, 0.0);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, villager.getX(), villager.getY() + 1.2, villager.getZ(), 3, 0.3, 0.3, 0.3, 0.0);
        villager = null;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        if (villager != null && guard.level() instanceof ServerLevel level && (failed || ticks >= TIMEOUT_TICKS)) {
            blockedUntil = Math.max(blockedUntil, level.getGameTime() + FAILED_RETRY_TICKS);
        }
        villager = null;
    }
}
