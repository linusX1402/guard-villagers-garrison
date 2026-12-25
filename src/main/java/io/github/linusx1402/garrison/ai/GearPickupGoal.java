package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.GearPickupRules;
import io.github.linusx1402.garrison.rules.GearPickupRules.Slot;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard with an empty armour slot picks up a loose armour piece it can wear there, and a shield for an empty off hand.
 * Nothing else, and never a swap. Goes through {@link Guard#setItemSlot}, which the base mod keeps in step with its
 * {@code guardInventory}, so the item is saved, shows in the guard's screen and drops on death like given gear.
 * Idle only: no target, not eating or blocking; and never out of an assigned duty zone. State is transient.
 */
final class GearPickupGoal extends Goal {
    private static final int CHECK_TICKS = 20;
    private static final int TIMEOUT_TICKS = 200;
    private static final int FAILED_RETRY_TICKS = 200;
    private static final double SPEED = 0.7;

    private final Guard guard;
    private ItemEntity item;
    private Slot slot;
    private int ticks;
    private long blockedUntil = Long.MIN_VALUE;

    GearPickupGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The slot a stack fills, or NONE for anything that is not armour or a shield. */
    static Slot slotOf(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable != null) {
            return switch (equippable.slot()) {
                case HEAD -> Slot.HEAD;
                case CHEST -> Slot.CHEST;
                case LEGS -> Slot.LEGS;
                case FEET -> Slot.FEET;
                default -> Slot.NONE;
            };
        }
        return stack.has(DataComponents.BLOCKS_ATTACKS) ? Slot.OFFHAND : Slot.NONE;
    }

    private static EquipmentSlot equipmentSlot(Slot slot) {
        return switch (slot) {
            case HEAD -> EquipmentSlot.HEAD;
            case CHEST -> EquipmentSlot.CHEST;
            case LEGS -> EquipmentSlot.LEGS;
            case FEET -> EquipmentSlot.FEET;
            default -> EquipmentSlot.OFFHAND;
        };
    }

    private Set<Slot> emptySlots() {
        Set<Slot> empty = EnumSet.noneOf(Slot.class);
        for (Slot s : Slot.values()) {
            if (s != Slot.NONE && guard.getItemBySlot(equipmentSlot(s)).isEmpty()) empty.add(s);
        }
        return empty;
    }

    private boolean idle() {
        return guard.isAlive() && guard.getTarget() == null && !guard.isPassenger() && !guard.isUsingItem()
                && !guard.isBlocking() && !guard.isEating();
    }

    private boolean eligible(ItemEntity e, Set<Slot> empty, DutyZone zone) {
        if (!e.isAlive() || e.hasPickUpDelay()) return false;
        ItemStack stack = e.getItem();
        Slot s = slotOf(stack);
        if (!GearPickupRules.wants(s, empty)) return false;
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable != null && !equippable.canBeEquippedBy(guard.typeHolder())) return false;
        // Leash and duty win: never walk out of an assigned zone for a pickup.
        return zone == null || zone.contains(e.blockPosition());
    }

    @Override
    public boolean canUse() {
        if (!(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return false;
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS != 0) return false;
        if (level.getGameTime() < blockedUntil || !idle() || guard.isPatrolling()) return false;
        Set<Slot> empty = emptySlots();
        if (empty.isEmpty()) return false;
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        List<ItemEntity> near = level.getEntitiesOfClass(ItemEntity.class,
                guard.getBoundingBox().inflate(GearPickupRules.RANGE), e -> eligible(e, empty, zone));
        List<Boolean> ok = new ArrayList<>();
        List<Double> dist = new ArrayList<>();
        for (ItemEntity e : near) {
            double d = guard.distanceToSqr(e);
            boolean reachable = GearPickupRules.inRange(d)
                    && (GearPickupRules.closeEnough(d) || guard.getNavigation().createPath(e, 0) != null);
            ok.add(reachable);
            dist.add(d);
        }
        int best = GearPickupRules.nearest(ok, dist);
        if (best < 0) return false;
        item = near.get(best);
        slot = slotOf(item.getItem());
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return item != null && item.isAlive() && idle() && ticks < TIMEOUT_TICKS && guard.getItemBySlot(equipmentSlot(slot)).isEmpty();
    }

    @Override
    public void start() {
        ticks = 0;
        guard.getNavigation().moveTo(item, SPEED);
    }

    @Override
    public void tick() {
        ticks++;
        guard.getLookControl().setLookAt(item);
        if (GearPickupRules.closeEnough(guard.distanceToSqr(item))) {
            take();
        } else if (guard.getNavigation().isDone()) {
            guard.getNavigation().moveTo(item, SPEED);
        }
    }

    private void take() {
        ItemStack stack = item.getItem();
        ItemStack one = stack.copyWithCount(1);
        guard.setItemSlot(equipmentSlot(slot), one);
        guard.onItemPickup(item);
        guard.take(item, 1);
        stack.shrink(1);
        if (stack.isEmpty()) item.discard();
        item = null;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        // Still set means the walk ended without a pickup (timeout, no way, interrupted): wait before trying again.
        if (item != null && guard.level() instanceof ServerLevel level && ticks >= TIMEOUT_TICKS) {
            blockedUntil = level.getGameTime() + FAILED_RETRY_TICKS;
        }
        item = null;
    }
}
