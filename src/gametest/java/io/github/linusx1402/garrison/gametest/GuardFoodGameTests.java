package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard whose store holds no food gets food from a farmer or fisherman nearby, once a day, and only when it needs it. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardFoodGameTests {
    private static final int Z = -150_000;
    private static final int WAIT = 260;

    private GuardFoodGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "food_farmer_gives_bread", 400, -90_000, Z, a -> gives(a, VillagerProfession.FARMER, true));
        M3aArena.register(event, "food_fisherman_gives_fish", 400, -92_000, Z, a -> gives(a, VillagerProfession.FISHERMAN, false));
        M3aArena.register(event, "food_guard_with_food_stays", 400, -94_000, Z, GuardFoodGameTests::hasFood);
        M3aArena.register(event, "food_cooldown_holds", 400, -96_000, Z, GuardFoodGameTests::cooldown);
    }

    static Villager villager(M3aArena a, BlockPos pos, ResourceKey<VillagerProfession> profession) {
        Villager villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        villager.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        villager.setVillagerData(villager.getVillagerData().withProfession(a.level.registryAccess(), profession));
        // Suppliers only give what they sell or carry: a farmer sells bread, a fisherman cooked cod, unless a test sets its own offers.
        if (profession == VillagerProfession.FARMER) sells(villager, new ItemStack(Items.BREAD, 6));
        if (profession == VillagerProfession.FISHERMAN) sells(villager, new ItemStack(Items.COOKED_COD, 6));
        villager.setNoAi(true);
        villager.setPersistenceRequired();
        a.level.addFreshEntity(villager);
        a.track(villager);
        return villager;
    }

    /** Replaces the villager's offers with one trade per result (each for one emerald). */
    static void sells(Villager villager, ItemStack... results) {
        MerchantOffers offers = new MerchantOffers();
        for (ItemStack result : results) offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), result, 12, 1, 0.05F));
        villager.setOffers(offers);
    }

    private static void gives(M3aArena a, ResourceKey<VillagerProfession> profession, boolean bread) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        villager(a, a.ground(6, 0), profession);
        a.check(GuardStore.of(guard).isEmpty(), "starts with an empty store");
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            ItemStack held = store.getItem(0);
            boolean ok = bread ? held.is(Items.BREAD) : held.is(Items.COOKED_COD) || held.is(Items.COOKED_SALMON);
            a.check(ok && held.getCount() == 3, "the store holds 3 " + (bread ? "bread" : "cooked fish") + ", has " + held);
            a.check(guard.getOffhandItem().isEmpty(), "the off hand stays empty, has " + guard.getOffhandItem());
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) > 0L, "the cooldown is set");
            a.finish();
        });
    }

    private static void hasFood(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        GuardStore.of(guard).insert(new ItemStack(Items.COOKED_BEEF));
        // Only the food goal may move it: an idle stroll could end next to the farmer.
        guard.goalSelector.removeAllGoals(goal -> !goal.getClass().getSimpleName().equals("GuardFoodGoal"));
        a.check(guard.goalSelector.getAvailableGoals().size() == 1, "the guard has the food goal");
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            ItemStack held = GuardStore.of(guard).getItem(0);
            a.check(held.is(Items.COOKED_BEEF) && held.getCount() == 1 && GuardStore.of(guard).find(StoreUses.FOOD) == 0, "the food stays as it was");
            a.check(guard.distanceToSqr(farmer) > 16, "the guard did not walk to the farmer");
            a.finish();
        });
    }

    private static void cooldown(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setData(ModAttachments.FOOD_READY_AT, a.level.getGameTime() + 24_000L);
        villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "no food during the cooldown, has " + GuardStore.of(guard).getItem(0));
            a.finish();
        });
    }
}
