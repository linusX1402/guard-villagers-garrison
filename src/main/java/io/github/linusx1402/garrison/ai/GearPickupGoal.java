package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.GearPickupRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import io.github.linusx1402.garrison.rules.GearPickupRules.Slot;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.pathfinder.Path;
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
    private static final int REPATH_TICKS = 20;
    private static final int UNREACHABLE_TICKS = 200;
    private static final int UNREACHABLE_CAP = 32;

    private final Guard guard;
    private ItemEntity item;
    private Slot slot;
    private boolean forStore;
    private int ticks;
    private long blockedUntil = Long.MIN_VALUE;
    /** Items found unreachable, until the game time given. Bounded; entries expire. */
    private final Map<UUID, Long> unreachable = new HashMap<>();

    GearPickupGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The slot a stack fills, or NONE for anything that is not armour or a shield. */
    static Slot slotOf(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable != null) {
            Slot slot = switch (equippable.slot()) {
                case HEAD -> Slot.HEAD;
                case CHEST -> Slot.CHEST;
                case LEGS -> Slot.LEGS;
                case FEET -> Slot.FEET;
                default -> Slot.NONE;
            };
            // Armour only: elytra, carved pumpkins and mob heads have no armour value.
            return GearPickupRules.armourSlot(slot, armourValue(stack));
        }
        return stack.has(DataComponents.BLOCKS_ATTACKS) ? Slot.OFFHAND : Slot.NONE;
    }

    private static double armourValue(ItemStack stack) {
        double total = 0;
        for (ItemAttributeModifiers.Entry e : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (e.attribute().is(Attributes.ARMOR)) total += e.modifier().amount();
        }
        return total;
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

    private boolean wantsGear(ItemStack stack, Set<Slot> empty) {
        if (!GearPickupRules.wants(slotOf(stack), empty)) return false;
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable == null || equippable.canBeEquippedBy(guard.typeHolder());
    }

    /** Food and tipped/spectral arrows for the store; gear wins when both apply. */
    private boolean wantsStore(ItemStack stack, Set<Slot> empty) {
        if (wantsGear(stack, empty)) return false;
        boolean useful = StoreUses.FOOD.matches(stack) || StoreUses.TIPPED_ARROW.matches(stack);
        return GearPickupRules.wantsForStore(GarrisonConfig.STORE_PICKUP.get(), useful,
                useful && GuardStore.of(guard).canInsert(stack));
    }

    private boolean eligible(ItemEntity e, Set<Slot> empty, DutyZone zone) {
        // Not while it falls: there is no path to a spot in the air, and it would count as unreachable for a while.
        if (!e.isAlive() || e.hasPickUpDelay() || !(e.onGround() || e.isInWater())) return false;
        ItemStack stack = e.getItem();
        if (!wantsGear(stack, empty) && !wantsStore(stack, empty)) return false;
        // Leash and duty win: never walk out of an assigned zone for a pickup.
        return zone == null || zone.contains(e.blockPosition());
    }

    @Override
    public boolean canUse() {
        if (RetreatState.isRetreating(guard)) return false;
        if (!(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return false;
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS != 0) return false;
        if (level.getGameTime() < blockedUntil || !idle() || guard.isPatrolling()) return false;
        // The navigation finds no path for a guard in the air; that says nothing about the items.
        if (!guard.onGround() && !guard.isInWater()) return false;
        Set<Slot> empty = emptySlots();
        if (empty.isEmpty() && !GarrisonConfig.STORE_PICKUP.get()) return false;
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        long now = level.getGameTime();
        unreachable.values().removeIf(until -> until <= now);
        List<ItemEntity> near = level.getEntitiesOfClass(ItemEntity.class,
                guard.getBoundingBox().inflate(GearPickupRules.RANGE), e -> eligible(e, empty, zone));
        near.sort(Comparator.comparingDouble(guard::distanceToSqr));
        ItemEntity found = null;
        for (ItemEntity e : near) {
            if (unreachable.containsKey(e.getUUID())) continue;
            double d = guard.distanceToSqr(e);
            if (GearPickupRules.inRange(d) && (GearPickupRules.closeEnough(d) || reachable(e))) {
                found = e;
                break;
            }
            markUnreachable(e, now);
        }
        if (found == null) return false;
        item = found;
        forStore = !wantsGear(item.getItem(), empty);
        slot = forStore ? Slot.NONE : slotOf(item.getItem());
        return true;
    }

    /** A path that ends at the item, not just somewhere near it. */
    private boolean reachable(ItemEntity e) {
        Path path = guard.getNavigation().createPath(e, 0);
        if (path == null) return false;
        if (path.canReach()) return true;
        return path.getEndNode() != null && GearPickupRules.closeEnough(e.distanceToSqr(path.getEndNode().asVec3().add(0.5, 0, 0.5)));
    }

    private void markUnreachable(ItemEntity e, long now) {
        if (unreachable.size() >= UNREACHABLE_CAP) unreachable.clear();
        unreachable.put(e.getUUID(), now + UNREACHABLE_TICKS);
    }

    @Override
    public boolean canContinueToUse() {
        if (item == null || !item.isAlive() || !idle() || ticks >= TIMEOUT_TICKS) return false;
        if (forStore) return GarrisonConfig.STORE_PICKUP.get() && GuardStore.of(guard).canInsert(item.getItem());
        return guard.getItemBySlot(equipmentSlot(slot)).isEmpty();
    }

    @Override
    public void start() {
        ticks = 0;
        // A path was found at canUse; a refusal here (already at the last node) is left to the timeout.
        guard.getNavigation().moveTo(item, SPEED);
    }

    @Override
    public void tick() {
        ticks++;
        guard.getLookControl().setLookAt(item);
        if (GearPickupRules.closeEnough(guard.distanceToSqr(item))) {
            take();
        } else if (guard.getNavigation().isDone() && ticks % REPATH_TICKS == 0) {
            guard.getNavigation().moveTo(item, SPEED);
        }
    }

    private void takeForStore() {
        ItemStack stack = item.getItem();
        ItemStack remainder = GuardStore.of(guard).insert(stack.copy());
        int taken = stack.getCount() - remainder.getCount();
        if (taken <= 0) {
            // Nothing fitted after all: block a retry instead of standing there.
            if (guard.level() instanceof ServerLevel level) blockedUntil = level.getGameTime() + FAILED_RETRY_TICKS;
            item = null;
            return;
        }
        guard.onItemPickup(item);
        guard.take(item, taken);
        stack.setCount(remainder.getCount());
        if (stack.isEmpty()) item.discard();
        item = null;
    }

    private void take() {
        if (forStore) {
            takeForStore();
            return;
        }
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
