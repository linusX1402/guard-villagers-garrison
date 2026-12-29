package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.rules.UpgradeCost.CostEntry;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Counts and takes an upgrade cost from a player's inventory (every slot, offhand and armour included). */
public final class UpgradeInventory {
    private UpgradeInventory() {}

    /** Whether {@code stack} counts for {@code entry}: the item itself, or any item of the tag. */
    public static boolean matches(CostEntry entry, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (entry.tag()) return stack.is(TagKey.create(Registries.ITEM, entry.id()));
        if (!BuiltInRegistries.ITEM.containsKey(entry.id())) return false;
        Item item = BuiltInRegistries.ITEM.getValue(entry.id());
        return stack.is(item);
    }

    /** The split of the inventory over the cost: {@code [entry][slot]}. One split serves counting and taking. */
    private static int[][] split(Inventory inv, UpgradeCost cost) {
        List<CostEntry> entries = cost.entries();
        int size = inv.getContainerSize();
        int[] need = new int[entries.size()];
        for (int i = 0; i < need.length; i++) need[i] = entries.get(i).count();
        int[] stacks = new int[size];
        for (int j = 0; j < size; j++) stacks[j] = inv.getItem(j).getCount();
        return UpgradeAllocation.allocate(need, stacks, (i, j) -> matches(entries.get(i), inv.getItem(j)));
    }

    private static int sum(int[] row) {
        int t = 0;
        for (int v : row) t += v;
        return t;
    }

    /** How many of each entry the player can pay, never more than the entry asks and no stack counted for two entries. */
    public static Map<CostEntry, Integer> countAll(ServerPlayer player, UpgradeCost cost) {
        int[][] split = split(player.getInventory(), cost);
        Map<CostEntry, Integer> have = new LinkedHashMap<>();
        for (int i = 0; i < split.length; i++) have.put(cost.entries().get(i), sum(split[i]));
        return have;
    }

    /** How many items of {@code entry} the player holds, ignoring the other entries of a cost. */
    public static int countOf(ServerPlayer player, CostEntry entry) {
        Inventory inv = player.getInventory();
        int n = 0;
        for (int j = 0; j < inv.getContainerSize(); j++) {
            ItemStack stack = inv.getItem(j);
            if (matches(entry, stack)) n += stack.getCount();
        }
        return n;
    }

    /** Takes the whole cost, or nothing (false) when any entry is short. */
    public static boolean takeAll(ServerPlayer player, UpgradeCost cost) {
        Inventory inv = player.getInventory();
        int[][] split = split(inv, cost);
        for (int i = 0; i < split.length; i++) {
            if (sum(split[i]) < cost.entries().get(i).count()) return false;
        }
        for (int[] row : split) {
            for (int j = 0; j < row.length; j++) {
                if (row[j] > 0) inv.getItem(j).shrink(row[j]);
            }
        }
        inv.setChanged();
        return true;
    }
}
