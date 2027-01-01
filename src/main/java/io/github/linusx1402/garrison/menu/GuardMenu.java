package io.github.linusx1402.garrison.menu;

import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.store.StoreUses;
import io.github.linusx1402.garrison.command.GuardAccess;
import io.github.linusx1402.garrison.network.GuardOrdersSnapshot;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.registry.ModMenus;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The guard screen's container: the guard's six equipment slots plus the player's inventory. It has no container of its
 * own, so nothing can be lost or duplicated on close; the gear slots are backed by the guard's own inventory and write
 * through to {@code Guard.setItemSlot} like the base mod's screen did.
 * <p>
 * Edit access is decided on the SERVER on every click ({@link #canEdit}): the server menu asks
 * {@link GuardAccess#mayEditGear} live, so a stale or forged client flag changes nothing. The {@code editable} flag the
 * client reads from the open packet is only used to grey the slots on the client. Every click path of
 * {@link AbstractContainerMenu#clicked} (pickup, place, shift-click, hotbar and offhand swap, drag, double-click collect,
 * drop key, bundles) goes through {@link Slot#mayPickup} or {@link Slot#mayPlace}, which {@link GearSlot} overrides.
 */
public final class GuardMenu extends AbstractContainerMenu {
    /** Gear slots come first in the menu: head, chest, legs, feet, main hand, off hand. */
    public static final int GEAR_SLOTS = 6;
    /** Index of the main hand in {@link #GEAR}. */
    private static final int MAIN_HAND = 4;
    private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    /** The guard's pouch: four slots after the gear. */
    public static final int STORE_SLOTS = 4;
    public static final int STORE_START = GEAR_SLOTS;
    private static final int INVENTORY_START = STORE_START + STORE_SLOTS;
    private static final int HOTBAR_START = INVENTORY_START + 27;
    private static final int END = HOTBAR_START + 9;
    private static final int RECHECK_TICKS = 20;

    private final int guardId;
    @Nullable
    private final Guard guard;
    private final GuardOrdersSnapshot snapshot;
    /** What the server said at open time; on the client it only greys the slots. */
    private final boolean editable;
    private long nextRecheck;
    /** Server value, synced: 1 while the viewer may edit the gear (a recruit from the screen flips it live). */
    private final DataSlot editState = DataSlot.standalone();
    /** 1 while the guard eats with its main hand; the server decides from the guard itself, the client from this synced value. */
    private final DataSlot mealLock = DataSlot.standalone();
    /** The viewer has had edit access at some point; losing it afterwards closes the screen. */
    private boolean hadAccess;

    /** Server side. */
    public GuardMenu(int containerId, Inventory inventory, Guard guard, boolean editable, GuardOrdersSnapshot snapshot) {
        super(ModMenus.GUARD.get(), containerId);
        this.guardId = guard.getId();
        this.guard = guard;
        this.snapshot = snapshot;
        this.editable = editable;
        initEdit(editable);
        addSlots(inventory, guard.guardInventory, GuardStore.of(guard));
    }

    /** Client side: reads the open packet's extra data. */
    public static GuardMenu client(int containerId, Inventory inventory, RegistryFriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean editable = buf.readBoolean();
        GuardOrdersSnapshot snapshot = GuardOrdersSnapshot.STREAM_CODEC.decode(buf);
        Entity entity = inventory.player.level().getEntity(id);
        return new GuardMenu(containerId, inventory, entity instanceof Guard g ? g : null, id, editable, snapshot);
    }

    public static void write(RegistryFriendlyByteBuf buf, Guard guard, boolean editable, GuardOrdersSnapshot snapshot) {
        buf.writeVarInt(guard.getId());
        buf.writeBoolean(editable);
        GuardOrdersSnapshot.STREAM_CODEC.encode(buf, snapshot);
    }

    private GuardMenu(int containerId, Inventory inventory, @Nullable Guard guard, int guardId, boolean editable, GuardOrdersSnapshot snapshot) {
        super(ModMenus.GUARD.get(), containerId);
        this.guardId = guardId;
        this.guard = guard;
        this.snapshot = snapshot;
        this.editable = editable;
        initEdit(editable);
        // The guard may not be loaded on the client: the slots then show whatever the server sends into a dummy.
        // The pouch is a server attachment that is never synced: the client always holds a local container the slot packets fill.
        addSlots(inventory, guard != null ? guard.guardInventory : new SimpleContainer(GEAR_SLOTS), new SimpleContainer(STORE_SLOTS));
    }

    private void initEdit(boolean editable) {
        this.hadAccess = editable;
        this.editState.set(editable ? 1 : 0);
        addDataSlot(editState);
        addDataSlot(mealLock);
    }

    private void addSlots(Inventory inventory, Container guardInventory, Container store) {
        // Armour column left, hands to its right; the screen draws the frames at the same spots.
        int[][] at = {{0, 0}, {0, 18}, {0, 36}, {0, 54}, {144, 18}, {144, 36}};
        for (int i = 0; i < GEAR_SLOTS; i++) {
            addSlot(new GearSlot(guardInventory, Guard.slotToInventoryIndex(GEAR[i]), GEAR_X + at[i][0], GEAR_Y + at[i][1], GEAR[i]));
        }
        for (int i = 0; i < STORE_SLOTS; i++) addSlot(new StoreSlot(store, i, INV_X + i * 18, STORE_Y));
        addInventoryExtendedSlots(inventory, INV_X, INV_Y);
        addInventoryHotbarSlots(inventory, INV_X, INV_Y + 58);
    }

    /** Slot positions relative to the screen's image origin; shared with the screen's frame drawing. */
    public static final int GEAR_X = 8;
    public static final int GEAR_Y = 31;
    public static final int INV_X = 8;
    public static final int STORE_Y = GEAR_Y + 72 + 14;
    public static final int INV_Y = STORE_Y + 18 + 14;

    /** The synced edit flag itself (what the client holds); {@link #editableFor} is the same on a client. */
    public boolean syncedEditable() {
        return editState.get() == 1;
    }

    /** The guard this menu shows, on the server (null on a client that has not loaded it). */
    public @Nullable Guard guard() {
        return guard;
    }

    public int guardId() {
        return guardId;
    }

    public GuardOrdersSnapshot snapshot() {
        return snapshot;
    }

    /** What to draw: the open-time flag on the client, the live decision on the server. */
    public boolean editableFor(Player player) {
        return canEdit(player);
    }

    /** The one decision for every gear click. On the server it is live and ignores the client's flag entirely. */
    private boolean canEdit(Player player) {
        if (player instanceof ServerPlayer serverPlayer) return guard != null && GuardAccess.mayEditGear(serverPlayer, guard);
        return editState.get() == 1;
    }

    /**
     * The main hand holds the meal while the guard eats: nobody changes it, and nothing can be put in it. The meal
     * attachment is not synced, so the client goes by the data slot even when it knows the guard.
     */
    private boolean mainHandLocked() {
        return guard != null && !guard.level().isClientSide() ? MainHandMeal.isEating(guard) : mealLock.get() == 1;
    }

    private final class GearSlot extends Slot {
        private final EquipmentSlot equipment;

        GearSlot(Container container, int index, int x, int y, EquipmentSlot equipment) {
            super(container, index, x, y, Slot.Section.EQUIPMENT);
            this.equipment = equipment;
        }

        private boolean isArmour() {
            return equipment.isArmor();
        }

        /** The same empty-slot sprites as the player inventory: one per armour piece, the shield for the off hand. */
        @Override
        public @Nullable Identifier getNoItemIcon() {
            return switch (equipment) {
                case HEAD -> InventoryMenu.EMPTY_ARMOR_SLOT_HELMET;
                case CHEST -> InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE;
                case LEGS -> InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS;
                case FEET -> InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS;
                case OFFHAND -> InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
                default -> null;
            };
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            Player viewer = viewer();
            if (equipment == EquipmentSlot.MAINHAND && mainHandLocked()) return false;
            if (viewer == null || !canEdit(viewer)) return false;
            if (guard == null) return false;
            return !isArmour() || stack.canEquip(equipment, guard);
        }

        @Override
        public boolean mayPickup(Player player) {
            return canEdit(player) && !(equipment == EquipmentSlot.MAINHAND && mainHandLocked());
        }

        @Override
        public boolean allowModification(Player player) {
            return canEdit(player) && !(equipment == EquipmentSlot.MAINHAND && mainHandLocked()) && super.allowModification(player);
        }

        @Override
        public int getMaxStackSize() {
            return isArmour() ? 1 : super.getMaxStackSize();
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return isArmour() ? 1 : super.getMaxStackSize(stack);
        }

        @Override
        public void set(ItemStack stack) {
            super.set(stack);
            syncToGuard();
        }

        /** Partial takes split the stack in place and never call set; drops and collects never call setChanged. */
        @Override
        public ItemStack remove(int amount) {
            ItemStack taken = super.remove(amount);
            syncToGuard();
            return taken;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            syncToGuard();
        }

        /** The guard keeps gear twice (its inventory and vanilla's equipment map); after a reload they are separate copies. */
        private void syncToGuard() {
            if (guard != null && !guard.level().isClientSide()) guard.setItemSlot(equipment, getItem());
        }
    }

    /** A pouch slot: any item, but only for someone who may edit, exactly like the gear slots. */
    private final class StoreSlot extends Slot {
        StoreSlot(Container container, int index, int x, int y) {
            super(container, index, x, y, Slot.Section.CONTAINER);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            Player viewer = viewer();
            return viewer != null && canEdit(viewer);
        }

        @Override
        public boolean mayPickup(Player player) {
            return canEdit(player);
        }

        @Override
        public boolean allowModification(Player player) {
            return canEdit(player) && super.allowModification(player);
        }
    }

    /** The player who owns this menu's inventory slots (mayPlace has no player argument). */
    private @Nullable Player viewer() {
        return slots.size() > INVENTORY_START && slots.get(INVENTORY_START).container instanceof Inventory inv ? inv.player : null;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved;
        if (index < GEAR_SLOTS) {
            // Gear to the inventory: only for someone who may edit.
            if (!canEdit(player)) return ItemStack.EMPTY;
            if (GEAR[index] == EquipmentSlot.MAINHAND && mainHandLocked()) return ItemStack.EMPTY;
            moved = moveItemStackTo(stack, INVENTORY_START, END, true);
        } else if (index < INVENTORY_START) {
            // Pouch to the inventory: only for someone who may edit.
            if (!canEdit(player)) return ItemStack.EMPTY;
            moved = moveItemStackTo(stack, INVENTORY_START, END, true);
        } else {
            // Inventory to gear when allowed (a shield tries the off hand first), then the pouch; otherwise within the inventory.
            moved = canEdit(player) && (pouchFirst(stack) && moveItemStackTo(stack, STORE_START, INVENTORY_START, false) || moveToGear(stack) || moveItemStackTo(stack, STORE_START, INVENTORY_START, false));
            if (!moved) {
                moved = index < HOTBAR_START ? moveItemStackTo(stack, HOTBAR_START, END, false)
                        : moveItemStackTo(stack, INVENTORY_START, HOTBAR_START, false);
            }
        }
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    /** Arrows, food and healing potions go to the pouch before any hand slot, which would take them as gear. */
    private static boolean pouchFirst(ItemStack stack) {
        return StoreUses.TIPPED_ARROW.matches(stack) || StoreUses.FOOD.matches(stack) || StoreUses.HEALING_POTION.matches(stack)
                || StoreUses.COMBAT_POTION.matches(stack) || StoreUses.FIRE_RESISTANCE_POTION.matches(stack)
                || stack.has(DataComponents.DEATH_PROTECTION);
    }

    private boolean moveToGear(ItemStack stack) {
        if (stack.is(Items.SHIELD) && moveItemStackTo(stack, GEAR_SLOTS - 1, GEAR_SLOTS, false)) return true;
        // Vanilla merges into an equal stack without asking mayPlace, so a locked main hand is left out of the range.
        if (mainHandLocked()) return moveItemStackTo(stack, 0, MAIN_HAND, false) || moveItemStackTo(stack, MAIN_HAND + 1, GEAR_SLOTS, false);
        return moveItemStackTo(stack, 0, GEAR_SLOTS, false);
    }

    @Override
    public boolean stillValid(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return true;
        if (guard == null || !guard.isAlive() || guard.isRemoved() || guard.level() != serverPlayer.level()) return false;
        if (serverPlayer.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH) return false;
        mealLock.set(MainHandMeal.isEating(guard) ? 1 : 0);
        long now = serverPlayer.level().getGameTime();
        if (now >= nextRecheck) {
            nextRecheck = now + RECHECK_TICKS;
            boolean live = GuardAccess.mayEditGear(serverPlayer, guard);
            editState.set(live ? 1 : 0);
            if (live) hadAccess = true;
            // Trust removed (or the guard changed hands) while the screen was open: close it rather than let it lie.
            else if (hadAccess) return false;
        }
        return true;
    }
}
