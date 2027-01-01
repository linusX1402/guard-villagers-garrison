package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardHorns;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The goat horn a new guard may carry (10% by default), in a free pouch slot, never over other items. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HornSpawnGameTests {
    private HornSpawnGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "horn_spawn_chance");
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true), HornSpawnGameTests::chance));
        Identifier path = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "horn_spawn_worldgen_path");
        event.registerTest(path, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(path), Identifier.withDefaultNamespace("empty"), 400, 1, true), HornSpawnGameTests::worldgenPath));
    }

    private static Guard fresh(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(guard != null, "guard did not spawn");
        return guard;
    }

    private static void chance(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        RandomSource random = RandomSource.create(7);
        for (int i = 0; i < 100; i++) {
            Guard none = fresh(helper), all = fresh(helper);
            helper.assertTrue(!GuardHorns.rollSpawn(none, access, random, 0.0) && GuardHorns.find(none) == null, "horn at chance 0");
            helper.assertTrue(GuardHorns.rollSpawn(all, access, random, 1.0), "no horn at chance 1");
            ItemStack horn = GuardHorns.find(all);
            helper.assertTrue(horn != null && horn.has(net.minecraft.core.component.DataComponents.INSTRUMENT), "horn without an instrument");
            helper.assertTrue(!GuardHorns.rollSpawn(all, access, random, 1.0), "second horn");
        }
        // Ponder, seek and sing are common (about 22% each); the rare share (35%) goes to the kinds of the village type only.
        for (var type : java.util.List.of(net.minecraft.world.entity.npc.villager.VillagerType.SAVANNA, net.minecraft.world.entity.npc.villager.VillagerType.TAIGA,
                net.minecraft.world.entity.npc.villager.VillagerType.PLAINS)) {
            java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.item.Instrument>, Integer> kinds = new java.util.HashMap<>();
            for (int i = 0; i < 2000; i++) {
                Guard g = fresh(helper);
                GuardHorns.rollSpawn(g, access, random, 1.0, type);
                kinds.merge(GuardHorns.find(g).get(net.minecraft.core.component.DataComponents.INSTRUMENT).instrument().unwrapKey().orElseThrow(), 1, Integer::sum);
            }
            var rare = GuardHorns.rareFor(type);
            for (var key : GuardHorns.COMMON_HORNS) helper.assertTrue(kinds.getOrDefault(key, 0) >= 350 && kinds.get(key) <= 520, type + " " + key + ": " + kinds);
            for (var key : GuardHorns.RARE_HORNS) {
                int n = kinds.getOrDefault(key, 0);
                if (rare.contains(key)) helper.assertTrue(n >= 0.35 * 2000 / rare.size() * 0.75 && n <= 0.35 * 2000 / rare.size() * 1.25, type + " " + key + ": " + kinds);
                else helper.assertTrue(n == 0, type + " got a rare horn of another type: " + key);
            }
        }
        // A full pouch is never touched.
        Guard full = fresh(helper);
        GuardStore store = GuardStore.of(full);
        for (int i = 0; i < GuardStore.SIZE; i++) store.setItem(i, new ItemStack(Items.BREAD));
        helper.assertTrue(!GuardHorns.rollSpawn(full, access, random, 1.0), "horn into a full pouch");
        for (int i = 0; i < GuardStore.SIZE; i++) helper.assertTrue(store.getItem(i).is(Items.BREAD), "pouch item replaced");
        helper.succeed();
    }

    /** The real spawn route rolls the configured chance: about 10% of 300 guards, so some but not most. */
    private static void worldgenPath(GameTestHelper helper) {
        int horns = 0, total = 300;
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        for (int i = 0; i < total; i++) {
            Guard guard = GuardSpawns.spawn(helper.getLevel(), pos, RandomSource.create(i), false);
            helper.assertTrue(guard != null, "no guard");
            if (GuardHorns.find(guard) != null) horns++;
            guard.discard();
        }
        helper.assertTrue(horns >= 12 && horns <= 55, "horns " + horns + " of " + total);
        helper.succeed();
    }
}
