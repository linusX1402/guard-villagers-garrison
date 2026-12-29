package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.rules.UpgradeCost;
import io.github.linusx1402.garrison.rules.UpgradeCost.CostEntry;
import io.github.linusx1402.garrison.rules.UpgradeCosts;
import io.github.linusx1402.garrison.rules.UpgradeInventory;
import io.github.linusx1402.garrison.rules.UpgradeRefusal;
import io.github.linusx1402.garrison.rules.UpgradeRules;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** Paying an upgrade cost from the inventory: all or nothing, tags, items shared between entries, creative. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class UpgradeInventoryGameTests {
    private UpgradeInventoryGameTests() {}

    private static final CostEntry EMERALD = new CostEntry(Identifier.parse("minecraft:emerald"), false, 10);
    private static final CostEntry LOGS = new CostEntry(Identifier.parse("minecraft:logs"), true, 20);
    private static final CostEntry OAK = new CostEntry(Identifier.parse("minecraft:oak_log"), false, 12);

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "upgrade_pay_takes_exactly", UpgradeInventoryGameTests::payTakesExactly);
        register(event, "upgrade_short_takes_nothing", UpgradeInventoryGameTests::shortTakesNothing);
        register(event, "upgrade_tag_two_kinds", UpgradeInventoryGameTests::tagTwoKinds);
        register(event, "upgrade_shared_stack_all_or_nothing", UpgradeInventoryGameTests::sharedStack);
        register(event, "upgrade_shared_stack_resolved", UpgradeInventoryGameTests::sharedStackResolved);
        register(event, "upgrade_creative_pays_nothing", UpgradeInventoryGameTests::creative);
        register(event, "upgrade_costs_loaded", UpgradeInventoryGameTests::costsLoaded);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), body));
    }

    private static ServerPlayer player(GameTestHelper helper, GameType type) {
        ServerPlayer p = (ServerPlayer) helper.makeMockServerPlayer(type);
        p.getInventory().clearContent();
        return p;
    }

    private static int count(ServerPlayer p, net.minecraft.world.item.Item item) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
        return n;
    }

    private static void payTakesExactly(GameTestHelper helper) {
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        p.getInventory().setItem(0, new ItemStack(Items.EMERALD, 64));
        p.getInventory().setItem(1, new ItemStack(Items.EMERALD, 5));
        p.getInventory().setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.OAK_LOG, 30));
        UpgradeCost cost = new UpgradeCost(List.of(EMERALD, LOGS));
        helper.assertTrue(UpgradeInventory.countAll(p, cost).get(EMERALD) == 10, "emeralds capped at the entry count");
        helper.assertTrue(UpgradeInventory.takeAll(p, cost), "paid");
        helper.assertTrue(count(p, Items.EMERALD) == 69 - 10, "exactly 10 emeralds gone, left " + count(p, Items.EMERALD));
        helper.assertTrue(count(p, Items.OAK_LOG) == 10, "exactly 20 logs gone from the offhand, left " + count(p, Items.OAK_LOG));
        helper.succeed();
    }

    private static void shortTakesNothing(GameTestHelper helper) {
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        p.getInventory().setItem(0, new ItemStack(Items.EMERALD, 64));
        p.getInventory().setItem(1, new ItemStack(Items.OAK_LOG, 19));
        UpgradeCost cost = new UpgradeCost(List.of(EMERALD, LOGS));
        helper.assertTrue(!UpgradeInventory.takeAll(p, cost), "19 of 20 logs is short");
        helper.assertTrue(count(p, Items.EMERALD) == 64 && count(p, Items.OAK_LOG) == 19, "nothing taken");
        helper.assertTrue(UpgradeInventory.countOf(p, LOGS) == 19, "countOf sees the 19 logs");
        helper.succeed();
    }

    private static void tagTwoKinds(GameTestHelper helper) {
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        p.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 8));
        p.getInventory().setItem(1, new ItemStack(Items.BIRCH_LOG, 12));
        p.getInventory().setItem(2, new ItemStack(Items.STONE, 64));
        UpgradeCost cost = new UpgradeCost(List.of(LOGS));
        helper.assertTrue(UpgradeInventory.countAll(p, cost).get(LOGS) == 20, "oak and birch both count");
        helper.assertTrue(UpgradeInventory.takeAll(p, cost), "paid");
        helper.assertTrue(count(p, Items.OAK_LOG) + count(p, Items.BIRCH_LOG) == 0, "all logs gone");
        helper.assertTrue(count(p, Items.STONE) == 64, "stone untouched");
        helper.succeed();
    }

    /** Tag 20 logs + oak log 12, but only 25 oak logs: the same stack must not pay both entries. */
    private static void sharedStack(GameTestHelper helper) {
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        p.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 25));
        UpgradeCost cost = new UpgradeCost(List.of(LOGS, OAK));
        var have = UpgradeInventory.countAll(p, cost);
        int total = have.get(LOGS) + have.get(OAK);
        helper.assertTrue(total == 25, "25 logs count as 25, got " + total);
        helper.assertTrue(UpgradeRules.check(SettlementLevel.OUTPOST, 500, true, have, cost, SettlementLevels.table(), false)
                .equals(Optional.of(UpgradeRefusal.COST)), "check refuses, 32 are needed");
        helper.assertTrue(!UpgradeInventory.takeAll(p, cost), "take refuses too");
        helper.assertTrue(count(p, Items.OAK_LOG) == 25, "nothing taken");
        helper.succeed();
    }

    /** Tag 20 + oak 12 with 12 oak and 20 birch: the tag must take the birch, so both entries get paid. */
    private static void sharedStackResolved(GameTestHelper helper) {
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        p.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 12));
        p.getInventory().setItem(1, new ItemStack(Items.BIRCH_LOG, 20));
        UpgradeCost cost = new UpgradeCost(List.of(LOGS, OAK));
        var have = UpgradeInventory.countAll(p, cost);
        helper.assertTrue(have.get(LOGS) == 20 && have.get(OAK) == 12, "both fully counted, got " + have);
        helper.assertTrue(UpgradeRules.check(SettlementLevel.OUTPOST, 500, true, have, cost, SettlementLevels.table(), false).isEmpty(), "check passes");
        helper.assertTrue(UpgradeInventory.takeAll(p, cost), "take agrees with the check");
        helper.assertTrue(count(p, Items.OAK_LOG) == 0 && count(p, Items.BIRCH_LOG) == 0, "all 32 logs gone");
        helper.succeed();
    }

    private static void creative(GameTestHelper helper) {
        ServerPlayer p = player(helper, GameType.CREATIVE);
        UpgradeCost cost = new UpgradeCost(List.of(EMERALD, LOGS));
        var have = UpgradeInventory.countAll(p, cost);
        helper.assertTrue(UpgradeRules.check(SettlementLevel.OUTPOST, 500, true, have, cost, SettlementLevels.table(), p.isCreative()).isEmpty(),
                "a creative player with an empty inventory passes the check");
        helper.assertTrue(UpgradeRules.check(SettlementLevel.OUTPOST, 500, true, have, cost, SettlementLevels.table(), false).isPresent(),
                "the same player in survival would not");
        helper.succeed();
    }

    private static void costsLoaded(GameTestHelper helper) {
        for (SettlementLevel l : List.of(SettlementLevel.HAMLET, SettlementLevel.VILLAGE, SettlementLevel.TOWN, SettlementLevel.CASTLE)) {
            helper.assertTrue(UpgradeCosts.costFor(l).isPresent(), "cost file for " + l.key() + " loaded");
        }
        helper.assertTrue(UpgradeCosts.costFor(SettlementLevel.OUTPOST).isEmpty(), "outpost has no cost");
        helper.assertTrue(UpgradeCosts.costFor(SettlementLevel.CASTLE).get().entries().size() == 4, "castle has 4 entries");
        helper.succeed();
    }
}
