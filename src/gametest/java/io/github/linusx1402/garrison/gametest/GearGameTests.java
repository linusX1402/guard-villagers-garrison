package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.RangedOffhand;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Spawn gear: guards with a bow or crossbow never hold a shield, melee guards keep the shield chance. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GearGameTests {
    private static final int GUARDS = 200;

    private GearGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "gear_building_ranged_offhand", GearGameTests::buildingGuards);
        register(event, "gear_village_ranged_offhand", GearGameTests::villageGuards);
    }

    private static void register(RegisterGameTestsEvent event, String name, java.util.function.Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true), body));
    }

    private static Guard fresh(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(guard != null, "guard did not spawn");
        return guard;
    }

    /** True when the inventory copy of the offhand agrees with the equipment slot (the base mod mirrors it into slot 5). */
    private static boolean mirrored(Guard guard) {
        for (int i = 0; i < guard.guardInventory.getContainerSize(); i++)
            if (guard.guardInventory.getItem(i).is(Items.SHIELD) && !guard.getOffhandItem().is(Items.SHIELD)
                    && !guard.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.SHIELD)) return false;
        return true;
    }

    private static void buildingGuards(GameTestHelper helper) {
        int rangedShield = 0, rangedFood = 0, meleeShield = 0, ranged = 0, unmirrored = 0;
        for (int seed = 0; seed < GUARDS; seed++) {
            Guard guard = fresh(helper);
            GuardSpawns.applyBuildingGear(guard, helper.getLevel(), seed * 7919L + 13);
            boolean shield = guard.getOffhandItem().is(Items.SHIELD);
            if (RangedOffhand.isRanged(guard.getMainHandItem())) {
                ranged++;
                if (shield) rangedShield++;
                if (!guard.getOffhandItem().isEmpty() && !shield) rangedFood++;
            } else if (shield) meleeShield++;
            if (!mirrored(guard)) unmirrored++;
        }
        helper.assertTrue(ranged > 0, "no ranged building guard in " + GUARDS + " rolls");
        helper.assertTrue(rangedShield == 0, rangedShield + " ranged building guards hold a shield");
        helper.assertTrue(rangedFood > 0 && rangedFood < ranged, "ranged guards with food: " + rangedFood + " of " + ranged);
        helper.assertTrue(meleeShield > 0, "no melee building guard kept its shield");
        helper.assertTrue(unmirrored == 0, unmirrored + " guards keep a shield in their inventory");
        helper.succeed();
    }

    private static void villageGuards(GameTestHelper helper) {
        int ranged = 0, rangedShield = 0, meleeShield = 0, unmirrored = 0;
        for (int i = 0; i < GUARDS; i++) {
            Guard guard = fresh(helper);
            guard.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
            guard.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(guard.blockPosition()),
                    EntitySpawnReason.STRUCTURE, null);
            helper.getLevel().addFreshEntity(guard);
            guard.aiStep(); // the first tick rolls the gear while spawnWithArmor is set
            boolean shield = guard.getOffhandItem().is(Items.SHIELD);
            if (RangedOffhand.isRanged(guard.getMainHandItem())) {
                ranged++;
                if (shield) rangedShield++;
            } else if (shield) meleeShield++;
            if (!mirrored(guard)) unmirrored++;
            guard.discard();
        }
        helper.assertTrue(ranged > 0, "no ranged village guard in " + GUARDS + " rolls");
        helper.assertTrue(rangedShield == 0, rangedShield + " ranged village guards hold a shield");
        helper.assertTrue(unmirrored == 0, unmirrored + " guards keep a shield in their inventory");
        helper.succeed();
    }
}
