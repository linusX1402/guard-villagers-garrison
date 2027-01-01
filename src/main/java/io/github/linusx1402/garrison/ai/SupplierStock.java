package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.FoodRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.SimpleContainer;
import org.jspecify.annotations.Nullable;

/**
 * What a villager can give a guard: food it sells (a free copy, its trades stay untouched) or carries in its inventory
 * (really taken out), and the tipped arrows it sells. Items it only buys never count. Reading the offers of a villager
 * nobody has traded with yet makes vanilla create them, as the first trade would; call this only for villagers with
 * the profession in question.
 */
final class SupplierStock {
    private SupplierStock() {}

    /** One kind of food on offer: a template stack of one item, and whether it is sold (else carried). */
    private record Choice(ItemStack sample, boolean sold) {}

    /** True when the villager sells or carries food for a guard: food a guard can eat, but nothing raw. */
    static boolean hasFood(Villager villager) {
        return bestFood(villager) != null;
    }

    private static @Nullable Choice bestFood(Villager villager) {
        Choice best = null;
        for (MerchantOffer offer : villager.getOffers()) {
            best = better(best, offer.getResult(), true);
        }
        SimpleContainer inventory = villager.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            best = better(best, inventory.getItem(i), false);
        }
        return best;
    }

    private static @Nullable Choice better(@Nullable Choice best, ItemStack stack, boolean sold) {
        if (stack.isEmpty() || !StoreUses.FOOD.matches(stack) || stack.is(StoreUses.NEVER_GIVEN)) return best;
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null) return best;
        if (best != null) {
            FoodProperties old = best.sample().get(DataComponents.FOOD);
            if (old != null && !FoodRules.betterFood(food.nutrition(), food.saturation(), sold, old.nutrition(), old.saturation(), best.sold())) {
                return best;
            }
        }
        return new Choice(stack.copyWithCount(1), sold);
    }

    /**
     * Puts up to {@link FoodRules#COUNT} of the best food into the store and, for carried food, takes exactly what went
     * in out of the villager. Returns how many items went into the store (0: nothing suitable or no room).
     */
    static int giveFood(Villager villager, GuardStore store) {
        Choice best = bestFood(villager);
        if (best == null) return 0;
        if (best.sold()) {
            ItemStack gift = best.sample().copyWithCount(Math.min(FoodRules.COUNT, best.sample().getMaxStackSize()));
            return gift.getCount() - store.insert(gift).getCount();
        }
        SimpleContainer inventory = villager.getInventory();
        int moved = 0;
        for (int i = 0; i < inventory.getContainerSize() && moved < FoodRules.COUNT; i++) {
            ItemStack slot = inventory.getItem(i);
            if (slot.isEmpty() || !ItemStack.isSameItemSameComponents(slot, best.sample())) continue;
            int amount = Math.min(FoodRules.COUNT - moved, slot.getCount());
            int inserted = amount - store.insert(slot.copyWithCount(amount)).getCount();
            if (inserted <= 0) break;
            slot.shrink(inserted);
            if (slot.isEmpty()) inventory.setItem(i, ItemStack.EMPTY);
            moved += inserted;
        }
        if (moved > 0) inventory.setChanged();
        return moved;
    }

    /** One tipped arrow kind the villager sells (a random one when it sells several), or null when it sells none. */
    static @Nullable ItemStack soldTippedArrow(Villager villager, RandomSource random) {
        List<ItemStack> kinds = new ArrayList<>();
        for (MerchantOffer offer : villager.getOffers()) {
            ItemStack result = offer.getResult();
            if (result.is(Items.TIPPED_ARROW)) kinds.add(result);
        }
        return kinds.isEmpty() ? null : kinds.get(random.nextInt(kinds.size())).copyWithCount(1);
    }
}
