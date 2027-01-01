package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.GuardFoodGameTests.sells;
import static io.github.linusx1402.garrison.gametest.GuardFoodGameTests.villager;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Villagers only give what they sell or carry: the best food of both, tipped arrows of the kind a fletcher sells. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SupplierStockGameTests {
    private static final int X = -300_000;
    private static final int Z = -400_000;
    private static final int STEP = 2_000;
    private static final int WAIT = 260;

    private SupplierStockGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        String[] names = {"farmer_sells_bread_gives_bread_and_trade_unchanged", "farmer_only_buying_gives_nothing", "farmer_prefers_bread_over_carrots",
                "farmer_carried_better_than_sold", "farmer_carried_carrots_are_removed", "partly_full_pouch_takes_only_what_fits",
                "fisherman_without_fish_is_skipped_for_farther_farmer", "fletcher_with_tipped_trade_gives_only_that_kind",
                "fletcher_without_it_uses_biome_table", "sold_food_is_not_harmful_food",
                "raw_food_is_never_given", "thrown_food_is_never_raw"};
        java.util.function.Consumer<M3aArena>[] bodies = bodies();
        for (int i = 0; i < names.length; i++) {
            M3aArena.register(event, "store_supply_" + names[i], 400, X - i * STEP, Z, bodies[i]);
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.function.Consumer<M3aArena>[] bodies() {
        return new java.util.function.Consumer[] {
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::soldBread,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::onlyBuying,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::breadOverCarrots,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::carriedBetterThanSold,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::carriedRemoved,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::partlyFull,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::fishermanSkipped,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::fletcherTipped,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::fletcherBiome,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::harmfulNotGiven,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::rawNotGiven,
                (java.util.function.Consumer<M3aArena>) SupplierStockGameTests::rawNotThrown};
    }

    private static Guard tripGuard(M3aArena a, boolean bow) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        if (bow) guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        // Only the trip goal may move it: an idle stroll could end next to the villager.
        guard.goalSelector.removeAllGoals(goal -> !goal.getClass().getSimpleName().equals("GuardFoodGoal"));
        return guard;
    }

    private static int count(GuardStore store, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < GuardStore.SIZE; i++) if (store.getItem(i).is(item)) n += store.getItem(i).getCount();
        return n;
    }

    private static int count(Villager v, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < v.getInventory().getContainerSize(); i++) if (v.getInventory().getItem(i).is(item)) n += v.getInventory().getItem(i).getCount();
        return n;
    }

    private static MerchantOffer buying(net.minecraft.world.item.Item cost) {
        return new MerchantOffer(new ItemCost(cost, 20), new ItemStack(Items.EMERALD), 12, 1, 0.05F);
    }

    private static void soldBread(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        sells(farmer, new ItemStack(Items.BREAD, 6));
        MerchantOffer offer = farmer.getOffers().get(0);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(count(store, Items.BREAD) == 3, "3 bread in the store, has " + store.getItem(0));
            MerchantOffer after = farmer.getOffers().get(0);
            a.check(after.getUses() == 0 && after.getMaxUses() == 12 && after.getResult().getCount() == 6 && after.getResult().is(Items.BREAD),
                    "the trade is unchanged: uses " + after.getUses() + ", max " + after.getMaxUses() + ", result " + after.getResult());
            a.check(farmer.getOffers().size() == 1 && after == offer, "the offers are the same");
            a.check(farmer.getInventory().isEmpty(), "the farmer's inventory is untouched");
            a.finish();
        });
    }

    private static void onlyBuying(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        MerchantOffers offers = new MerchantOffers();
        offers.add(new MerchantOffer(new ItemCost(Items.BREAD, 20), new ItemStack(Items.EMERALD), 12, 1, 0.05F));
        farmer.setOffers(offers);
        a.later(WAIT, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "nothing in the store, has " + GuardStore.of(guard).getItem(0));
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) == 0L, "no cooldown was set");
            a.check(guard.distanceToSqr(farmer) > 16, "the guard did not walk to the farmer");
            a.finish();
        });
    }

    private static void breadOverCarrots(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        sells(farmer, new ItemStack(Items.CARROT, 12), new ItemStack(Items.BREAD, 6));
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(count(store, Items.BREAD) == 3 && count(store, Items.CARROT) == 0, "3 bread and no carrots, has " + store.getItem(0));
            a.finish();
        });
    }

    private static void carriedBetterThanSold(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        sells(farmer, new ItemStack(Items.COOKIE, 8));
        farmer.getInventory().addItem(new ItemStack(Items.BREAD, 5));
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(count(store, Items.BREAD) == 3 && count(store, Items.COOKIE) == 0, "3 bread and no cookies, has " + store.getItem(0));
            a.check(count(farmer, Items.BREAD) == 2, "the farmer keeps 2 of its 5 loaves, has " + count(farmer, Items.BREAD));
            a.finish();
        });
    }

    private static void carriedRemoved(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        MerchantOffers offers = new MerchantOffers();
        offers.add(buying(Items.WHEAT));
        farmer.setOffers(offers);
        farmer.getInventory().setItem(0, new ItemStack(Items.CARROT, 2));
        farmer.getInventory().setItem(1, new ItemStack(Items.CARROT, 2));
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            int in = count(store, Items.CARROT);
            int left = count(farmer, Items.CARROT);
            a.check(in == 3, "3 carrots in the store, has " + in);
            a.check(in + left == 4, "no carrot lost or duplicated: store " + in + " + farmer " + left);
            a.finish();
        });
    }

    private static void partlyFull(M3aArena a) {
        Guard guard = tripGuard(a, false);
        GuardStore.of(guard).insert(new ItemStack(Items.COBBLESTONE, 64));
        GuardStore.of(guard).insert(new ItemStack(Items.DIRT, 64));
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        MerchantOffers offers = new MerchantOffers();
        offers.add(buying(Items.WHEAT));
        farmer.setOffers(offers);
        // Beetroot soup does not stack: three of them need three slots, the store has two.
        for (int i = 0; i < 3; i++) farmer.getInventory().setItem(i, new ItemStack(Items.BEETROOT_SOUP));
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            int in = count(store, Items.BEETROOT_SOUP);
            int left = count(farmer, Items.BEETROOT_SOUP);
            a.check(in == 2, "2 soups fitted, store has " + in);
            a.check(left == 1, "1 soup stays with the farmer, has " + left);
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) > 0L, "the food cooldown is set");
            a.finish();
        });
    }

    private static void fishermanSkipped(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager fisherman = villager(a, a.ground(4, 0), VillagerProfession.FISHERMAN);
        MerchantOffers offers = new MerchantOffers();
        offers.add(buying(Items.COD));
        fisherman.setOffers(offers);
        villager(a, a.ground(-9, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(count(store, Items.BREAD) == 3, "the guard took bread from the farther farmer, has " + store.getItem(0));
            a.check(guard.distanceToSqr(fisherman) > 4, "the guard did not stay at the fisherman");
            a.finish();
        });
    }

    private static ItemStack tipped(net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion, int count) {
        ItemStack stack = new ItemStack(Items.TIPPED_ARROW, count);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        return stack;
    }

    private static void fletcherTipped(M3aArena a) {
        Guard guard = tripGuard(a, true);
        Villager fletcher = villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        MerchantOffers offers = new MerchantOffers();
        // Sold out (uses == maxUses): it still gives them.
        offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), Optional.empty(), tipped(Potions.POISON, 5), 12, 12, 1, 0.05F));
        fletcher.setOffers(offers);
        ItemStack expected = tipped(Potions.POISON, 1);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            int total = 0;
            boolean allPoison = true;
            for (int i = 0; i < GuardStore.SIZE; i++) {
                ItemStack s = store.getItem(i);
                if (!StoreUses.TIPPED_ARROW.matches(s)) continue;
                total += s.getCount();
                allPoison &= ItemStack.isSameItemSameComponents(s, expected);
            }
            a.check(total == 4 && allPoison, "4 poison arrows only, total " + total + ", all poison " + allPoison);
            a.check(fletcher.getOffers().get(0).getUses() == 12, "the trade stays sold out");
            a.finish();
        });
    }

    private static void fletcherBiome(M3aArena a) {
        Guard guard = tripGuard(a, true);
        Villager fletcher = villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        MerchantOffers offers = new MerchantOffers();
        offers.add(buying(Items.FLINT));
        fletcher.setOffers(offers);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(store.find(StoreUses.TIPPED_ARROW) >= 0, "arrows from the biome table, has " + store.getItem(0));
            a.check(guard.getData(ModAttachments.ARROWS_READY_AT) > 0L, "the arrow cooldown is set");
            a.finish();
        });
    }

    private static void harmfulNotGiven(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        sells(farmer, new ItemStack(Items.SUSPICIOUS_STEW, 1), new ItemStack(Items.SPIDER_EYE, 1));
        a.later(WAIT, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "nothing in the store, has " + GuardStore.of(guard).getItem(0));
            a.check(guard.distanceToSqr(farmer) > 16, "the guard did not walk to the farmer");
            a.finish();
        });
    }

    /** Raw potato and beetroot, raw meat and raw fish stay with the villager, sold or carried; the carrots are given. */
    private static void rawNotGiven(M3aArena a) {
        Guard guard = tripGuard(a, false);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        sells(farmer, new ItemStack(Items.BEEF, 4), new ItemStack(Items.COD, 4));
        var inventory = farmer.getInventory();
        inventory.setItem(0, new ItemStack(Items.POTATO, 20));
        inventory.setItem(1, new ItemStack(Items.BEETROOT, 20));
        inventory.setItem(2, new ItemStack(Items.POISONOUS_POTATO, 5));
        inventory.setItem(3, new ItemStack(Items.CARROT, 10));
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(count(store, Items.CARROT) == 3, "3 carrots in the store, has " + store.getItem(0));
            a.check(count(farmer, Items.POTATO) == 20 && count(farmer, Items.BEETROOT) == 20 && count(farmer, Items.POISONOUS_POTATO) == 5, "the raw food stays");
            a.finish();
        });
    }

    /** The base mod's own gift, half a stack thrown while gossiping: never raw potatoes or beetroot. */
    private static void rawNotThrown(M3aArena a) {
        Guard guard = a.guard(a.ground(1, 0), GuardDuty.UNASSIGNED, true);
        Villager villager = villager(a, a.ground(0, 0), VillagerProfession.FARMER);
        villager.setNoAi(true);
        var inventory = villager.getInventory();
        inventory.setItem(0, new ItemStack(Items.POTATO, 64));
        inventory.setItem(1, new ItemStack(Items.BEETROOT, 64));
        gossip(a, villager, guard);
        a.check(count(villager, Items.POTATO) == 64 && count(villager, Items.BEETROOT) == 64, "raw food stays: " + inventory);
        inventory.setItem(2, new ItemStack(Items.CARROT, 64));
        gossip(a, villager, guard);
        a.check(count(villager, Items.POTATO) == 64 && count(villager, Items.BEETROOT) == 64, "raw food still stays: " + inventory);
        a.check(count(villager, Items.CARROT) == 32, "half of the carrots are thrown: " + inventory);
        a.finish();
    }

    private static void gossip(M3aArena a, Villager villager, Guard guard) {
        var brain = villager.getBrain();
        brain.setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.INTERACTION_TARGET, guard);
        brain.setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
                new net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities(a.level, villager, java.util.List.of(guard)));
        var task = new tallestegg.guardvillagers.common.entities.ai.tasks.ShareGossipWithGuard();
        long now = a.level.getGameTime();
        a.check(task.tryStart(a.level, villager, now), "the gossip starts");
        task.tickOrStop(a.level, villager, now + 1);
    }
}
