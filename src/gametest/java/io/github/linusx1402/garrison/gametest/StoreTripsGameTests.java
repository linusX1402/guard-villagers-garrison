package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.GuardFoodGameTests.villager;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Food and tipped arrows go into the store: for shield guards too, never with a full store, fletchers only for ranged guards. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StoreTripsGameTests {
    private static final int X = -240_000;
    private static final int Z = -240_000;
    private static final int STEP = 2_000;
    private static final int WAIT = 260;

    private StoreTripsGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_trips_bread_into_store_shield_guard", 400, X, Z, StoreTripsGameTests::breadShield);
        M3aArena.register(event, "store_trips_full_store_no_gift", 400, X - STEP, Z, StoreTripsGameTests::fullStore);
        M3aArena.register(event, "store_trips_fletcher_gives_arrows_to_bow_guard", 400, X - 2 * STEP, Z, StoreTripsGameTests::fletcherGives);
        M3aArena.register(event, "store_trips_fletcher_ignores_melee", 400, X - 3 * STEP, Z, StoreTripsGameTests::fletcherMelee);
        M3aArena.register(event, "store_trips_arrows_cooldown_separate_from_food", 400, X - 4 * STEP, Z, StoreTripsGameTests::separateCooldowns);
        M3aArena.register(event, "store_trips_fletcher_config_zero_no_trip", 400, X - 5 * STEP, Z, StoreTripsGameTests::configZero);
        M3aArena.register(event, "store_trips_skips_failed_supplier", 1500, X - 6 * STEP, Z, StoreTripsGameTests::skipsFailedSupplier);
        M3aArena.register(event, "store_trips_arrow_amount_reached", 400, X - 7 * STEP, Z, StoreTripsGameTests::arrowAmountReached);
    }

    /** Only the trip goal may move the guard: an idle stroll could end next to the villager. */
    private static void onlyTripGoal(Guard guard) {
        guard.goalSelector.removeAllGoals(goal -> !goal.getClass().getSimpleName().equals("GuardFoodGoal"));
    }

    private static void breadShield(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            ItemStack held = store.getItem(0);
            a.check(held.is(Items.BREAD) && held.getCount() == 3, "3 bread in the store, has " + held);
            a.check(guard.getOffhandItem().is(Items.SHIELD), "the shield stays in the off hand, has " + guard.getOffhandItem());
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) > 0L, "the food cooldown is set");
            a.finish();
        });
    }

    private static void fullStore(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        GuardStore store = GuardStore.of(guard);
        store.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        store.setItem(1, new ItemStack(Items.DIRT, 64));
        store.setItem(2, new ItemStack(Items.STONE, 64));
        store.setItem(3, new ItemStack(Items.SAND, 64));
        onlyTripGoal(guard);
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            a.check(store.find(StoreUses.FOOD) < 0, "no food in the full store");
            a.check(store.getItem(0).getCount() == 64 && store.getItem(3).is(Items.SAND), "the store is unchanged");
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) == 0L, "no cooldown was set");
            a.check(guard.distanceToSqr(farmer) > 16, "the guard did not walk to the farmer");
            a.finish();
        });
    }

    private static Guard bowGuard(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        return guard;
    }

    private static void fletcherGives(M3aArena a) {
        Guard guard = bowGuard(a);
        villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            int slot = store.find(StoreUses.TIPPED_ARROW);
            a.check(slot >= 0, "tipped arrows in the store");
            int total = 0;
            for (int i = 0; i < GuardStore.SIZE; i++) if (StoreUses.TIPPED_ARROW.matches(store.getItem(i))) total += store.getItem(i).getCount();
            a.check(total >= 1 && total <= GarrisonConfig.FLETCHER_ARROWS_PER_DAY.get(), "1 to 4 arrows given, has " + total);
            a.check(guard.getData(ModAttachments.ARROWS_READY_AT) > 0L, "the arrow cooldown is set");
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) == 0L, "the food cooldown is untouched");
            a.finish();
        });
    }

    private static void fletcherMelee(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        onlyTripGoal(guard);
        Villager fletcher = villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        a.later(WAIT, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "nothing in the store");
            a.check(guard.getData(ModAttachments.ARROWS_READY_AT) == 0L, "no cooldown was set");
            a.check(guard.distanceToSqr(fletcher) > 16, "the guard did not walk to the fletcher");
            a.finish();
        });
    }

    private static void separateCooldowns(M3aArena a) {
        Guard guard = bowGuard(a);
        long blocked = a.level.getGameTime() + 24_000L;
        guard.setData(ModAttachments.ARROWS_READY_AT, blocked);
        villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        villager(a, a.ground(7, 3), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            a.check(store.find(StoreUses.FOOD) >= 0, "the guard got bread although the arrows are on cooldown");
            a.check(store.find(StoreUses.TIPPED_ARROW) < 0, "no arrows during their cooldown");
            a.check(guard.getData(ModAttachments.ARROWS_READY_AT) == blocked, "the arrow cooldown is unchanged");
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) > 0L, "the food cooldown is set");
            a.finish();
        });
    }

    private static void skipsFailedSupplier(M3aArena a) {
        Guard guard = bowGuard(a);
        onlyTripGoal(guard);
        net.minecraft.core.BlockPos spot = a.ground(5, 0);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 2; dy++) {
            if (dx == 0 && dz == 0 && dy >= 0 && dy <= 1) continue;
            a.level.setBlockAndUpdate(spot.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
        villager(a, spot, VillagerProfession.FLETCHER);
        villager(a, a.ground(-9, 0), VillagerProfession.FARMER);
        a.later(1300, () -> {
            a.check(GuardStore.of(guard).find(StoreUses.FOOD) >= 0, "the guard went on to the reachable farmer after the walled-in fletcher failed");
            a.finish();
        });
    }

    private static void arrowAmountReached(M3aArena a) {
        int before = GarrisonConfig.FLETCHER_ARROWS_PER_DAY.get();
        GarrisonConfig.FLETCHER_ARROWS_PER_DAY.set(12);
        a.onRelease(() -> GarrisonConfig.FLETCHER_ARROWS_PER_DAY.set(before));
        Guard guard = bowGuard(a);
        villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        a.later(WAIT, () -> {
            GuardStore store = GuardStore.of(guard);
            int total = 0;
            for (int i = 0; i < GuardStore.SIZE; i++) if (StoreUses.TIPPED_ARROW.matches(store.getItem(i))) total += store.getItem(i).getCount();
            a.check(total == 12, "exactly 12 arrows after several rolls, has " + total);
            a.finish();
        });
    }

    private static void configZero(M3aArena a) {
        int before = GarrisonConfig.FLETCHER_ARROWS_PER_DAY.get();
        GarrisonConfig.FLETCHER_ARROWS_PER_DAY.set(0);
        a.onRelease(() -> GarrisonConfig.FLETCHER_ARROWS_PER_DAY.set(before));
        Guard guard = bowGuard(a);
        onlyTripGoal(guard);
        Villager fletcher = villager(a, a.ground(6, 0), VillagerProfession.FLETCHER);
        a.later(WAIT, () -> {
            a.check(GuardStore.of(guard).isEmpty(), "nothing in the store");
            a.check(guard.getData(ModAttachments.ARROWS_READY_AT) == 0L, "no cooldown was set");
            a.check(guard.distanceToSqr(fletcher) > 16, "the guard did not walk to the fletcher");
            a.finish();
        });
    }
}
