package io.github.linusx1402.garrison.store;

import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The four extra slots of a guard. The stacks are live and mutable: a menu slot edits them in place and the
 * attachment writes whatever is there at save time, so {@link #setChanged()} does nothing. Server side only.
 */
public final class GuardStore implements Container {
    public static final int SIZE = 4;
    private static final Logger LOGGER = LoggerFactory.getLogger(GuardStore.class);

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    public GuardStore() {}

    public static GuardStore of(Guard guard) {
        return guard.getData(ModAttachments.GUARD_STORE);
    }

    /**
     * Merges into equal stacks first, then empty slots. Returns the REMAINDER (empty when everything fit).
     * The argument is never changed and the store keeps copies: the caller decides what to shrink.
     */
    public ItemStack insert(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack rest = stack.copy();
        for (int i = 0; i < SIZE && !rest.isEmpty(); i++) {
            ItemStack in = items.get(i);
            if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, rest)) {
                int room = in.getMaxStackSize() - in.getCount();
                if (room > 0) {
                    int moved = Math.min(room, rest.getCount());
                    in.grow(moved);
                    rest.shrink(moved);
                }
            }
        }
        for (int i = 0; i < SIZE && !rest.isEmpty(); i++) {
            if (items.get(i).isEmpty()) {
                int moved = Math.min(rest.getMaxStackSize(), rest.getCount());
                items.set(i, rest.copyWithCount(moved));
                rest.shrink(moved);
            }
        }
        return rest;
    }

    /** Room for at least one item of this stack. */
    public boolean canInsert(ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (ItemStack in : items) {
            if (in.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) return true;
        }
        return false;
    }

    /** First slot whose stack matches the use, or -1. */
    public int find(StoreUse use) {
        for (int i = 0; i < SIZE; i++) if (use.matches(items.get(i))) return i;
        return -1;
    }

    /** Removes one item; returns a count-1 copy, EMPTY if the slot is empty or out of range. */
    public ItemStack takeOne(int slot) {
        if (slot < 0 || slot >= SIZE || items.get(slot).isEmpty()) return ItemStack.EMPTY;
        ItemStack one = items.get(slot).copyWithCount(1);
        items.get(slot).shrink(1);
        if (items.get(slot).isEmpty()) items.set(slot, ItemStack.EMPTY);
        return one;
    }

    /** Removes and returns the whole stack. */
    public ItemStack takeAll(int slot) {
        if (slot < 0 || slot >= SIZE) return ItemStack.EMPTY;
        ItemStack all = items.get(slot);
        items.set(slot, ItemStack.EMPTY);
        return all;
    }

    /** Removes and returns all non-empty stacks (the death drop). */
    public List<ItemStack> drainAll() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            ItemStack s = items.get(i);
            if (!s.isEmpty()) out.add(s);
            items.set(i, ItemStack.EMPTY);
        }
        return out;
    }

    @Override public int getContainerSize() { return SIZE; }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < SIZE ? items.get(slot) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= SIZE) return ItemStack.EMPTY;
        return ContainerHelper.removeItem(items, slot, amount);
    }
    @Override public ItemStack removeItemNoUpdate(int slot) { return takeAll(slot); }
    @Override public void setItem(int slot, ItemStack stack) { if (slot >= 0 && slot < SIZE) items.set(slot, stack); }
    @Override public void setChanged() {}
    @Override public boolean stillValid(Player player) { return true; }
    @Override public void clearContent() { items.replaceAll(s -> ItemStack.EMPTY); }

    /** Reads each slot on its own: one bad item loses only that slot. Writes nothing for an empty store. Never throws. */
    public static final class Serializer implements IAttachmentSerializer<GuardStore> {
        private static final String[] KEYS = {"s0", "s1", "s2", "s3"};

        @Override
        public GuardStore read(IAttachmentHolder holder, ValueInput input) {
            GuardStore store = new GuardStore();
            for (int i = 0; i < SIZE; i++) {
                try {
                    ItemStack s = input.read(KEYS[i], ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
                    store.items.set(i, s.isEmpty() ? ItemStack.EMPTY : s);
                } catch (RuntimeException e) {
                    LOGGER.warn("Unreadable store slot {} on {}; slot emptied", i, holder, e);
                }
            }
            return store;
        }

        @Override
        public boolean write(GuardStore store, ValueOutput output) {
            boolean any = false;
            for (int i = 0; i < SIZE; i++) {
                ItemStack s = store.items.get(i);
                if (s.isEmpty()) continue;
                output.store(KEYS[i], ItemStack.OPTIONAL_CODEC, s);
                any = true;
            }
            return any;
        }
    }
}
