package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.LootParams;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.loot_tables.GuardLootTables;

/** Armoury guards roll 3% diamond per armour slot (barracks and towers never); village guards roll 30% leather/copper/chainmail/iron. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ArmouryGearGameTests {
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private ArmouryGearGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "armoury_gear_diamond", ArmouryGearGameTests::diamond);
        register(event, "village_gear_armour_split", ArmouryGearGameTests::villageSplit);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true), body));
    }

    private static Guard fresh(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(guard != null, "guard did not spawn");
        return guard;
    }

    private static boolean isDiamondArmour(ItemStack stack) {
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return path.startsWith("diamond_");
    }

    private static void diamond(GameTestHelper helper) {
        int guards = 400, armouryDiamond = 0, barracksDiamond = 0;
        for (int seed = 0; seed < guards; seed++) {
            Guard armoury = fresh(helper);
            GuardSpawns.applyBuildingGear(armoury, helper.getLevel(), seed * 7919L + 13, true);
            Guard barracks = fresh(helper);
            GuardSpawns.applyBuildingGear(barracks, helper.getLevel(), seed * 7919L + 13, false);
            for (EquipmentSlot slot : ARMOUR) {
                if (isDiamondArmour(armoury.getItemBySlot(slot))) armouryDiamond++;
                if (isDiamondArmour(barracks.getItemBySlot(slot))) barracksDiamond++;
            }
            helper.assertTrue(!isDiamondArmour(armoury.getMainHandItem()), "diamond weapon on seed " + seed);
        }
        double fraction = armouryDiamond / (double) (guards * ARMOUR.length);
        helper.assertTrue(fraction >= 0.018 && fraction <= 0.045, "armoury diamond fraction " + fraction + " (" + armouryDiamond + " slots)");
        helper.assertTrue(barracksDiamond == 0, "barracks guards rolled " + barracksDiamond + " diamond pieces");
        helper.succeed();
    }

    private static void villageSplit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE,
                Identifier.fromNamespaceAndPath("guardvillagers", "entities/guard_armor"));
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        helper.assertTrue(table != LootTable.EMPTY, "guard_armor table did not load");
        int guards = 1000, filled = 0, leather = 0, copper = 0, chain = 0, iron = 0, other = 0;
        for (int seed = 0; seed < guards; seed++) {
            Guard guard = fresh(helper);
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, guard).create(GuardLootTables.SLOT);
            table.getRandomItems(params, seed * 7919L + 13);
            ItemStack piece = guard.getItemBySlot(EquipmentSlot.CHEST);
            if (piece.isEmpty()) continue;
            filled++;
            String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(piece.getItem()).getPath();
            if (path.startsWith("leather_")) leather++;
            else if (path.startsWith("copper_")) copper++;
            else if (path.startsWith("chainmail_")) chain++;
            else if (path.startsWith("iron_")) iron++;
            else other++;
        }
        double fraction = filled / (double) guards;
        helper.assertTrue(fraction >= 0.25 && fraction <= 0.35, "chest armour fraction " + fraction);
        helper.assertTrue(other == 0, other + " pieces of an unexpected material");
        helper.assertTrue(share(leather, filled, 0.35) && share(copper, filled, 0.30) && share(chain, filled, 0.25) && share(iron, filled, 0.10),
                "material split leather " + leather + " copper " + copper + " chainmail " + chain + " iron " + iron + " of " + filled);
        helper.succeed();
    }

    private static boolean share(int count, int total, double expected) {
        return Math.abs(count / (double) total - expected) <= 0.10;
    }
}
