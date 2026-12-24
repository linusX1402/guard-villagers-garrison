package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.naming.GuardNames;
import io.github.linusx1402.garrison.naming.GuardNaming;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Generated guard names: first name for ordinary guards, with epithet for building guards, never over an existing name. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class NamingGameTests {
    private static final int WAIT = GuardNaming.NAME_DELAY_TICKS + 60;

    private NamingGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "naming_village_guard", NamingGameTests::village);
        register(event, "naming_building_guard", NamingGameTests::building);
        register(event, "naming_existing_name_kept", NamingGameTests::kept);
    }

    private static void register(RegisterGameTestsEvent event, String name, java.util.function.Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), WAIT + 40, 1, true), body));
    }

    private static Guard spawn(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(guard != null, "guard did not spawn");
        guard.snapTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        // No player is near the empty test spot, so its chunk would not tick entities; force it and release it afterwards.
        int cx = guard.blockPosition().getX() >> 4;
        int cz = guard.blockPosition().getZ() >> 4;
        helper.getLevel().setChunkForced(cx, cz, true);
        helper.runAfterDelay(WAIT + 10, () -> helper.getLevel().setChunkForced(cx, cz, false));
        return guard;
    }

    private static void village(GameTestHelper helper) {
        Guard guard = spawn(helper);
        helper.getLevel().addFreshEntity(guard);
        helper.assertTrue(!guard.hasCustomName(), "named before the delay");
        helper.runAfterDelay(WAIT, () -> {
            helper.assertTrue(guard.hasCustomName(), "no name after the delay");
            String name = guard.getCustomName().getString();
            helper.assertTrue(name.equals(GuardNames.firstName(GuardNames.seedOf(guard.getUUID()))), "not a plain first name: " + name);
            helper.assertTrue(!name.contains(" "), "village guard has an epithet: " + name);
            helper.succeed();
        });
    }

    private static void building(GameTestHelper helper) {
        Guard guard = spawn(helper);
        GuardSpawns.applyBuildingGear(guard, helper.getLevel(), 4242L);
        helper.getLevel().addFreshEntity(guard);
        helper.runAfterDelay(WAIT, () -> {
            helper.assertTrue(guard.hasCustomName(), "no name after the delay; alive=" + guard.isAlive() + " ticks=" + guard.tickCount + " tags=" + guard.entityTags());
            String name = guard.getCustomName().getString();
            helper.assertTrue(name.equals(GuardNames.withEpithet(GuardNames.seedOf(guard.getUUID()))), "no epithet name: " + name);
            helper.assertTrue(name.contains(" "), "building guard has no epithet: " + name);
            helper.succeed();
        });
    }

    private static void kept(GameTestHelper helper) {
        Guard guard = spawn(helper);
        guard.setCustomName(Component.literal("Custom"));
        helper.getLevel().addFreshEntity(guard);
        helper.runAfterDelay(WAIT, () -> {
            helper.assertTrue("Custom".equals(guard.getCustomName().getString()), "name was overwritten: " + guard.getCustomName().getString());
            helper.succeed();
        });
    }
}
