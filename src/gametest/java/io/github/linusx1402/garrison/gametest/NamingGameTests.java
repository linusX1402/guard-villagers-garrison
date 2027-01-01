package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.naming.GuardNames;
import io.github.linusx1402.garrison.naming.GuardNaming;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Generated guard names: first name for ordinary guards, with epithet for building guards, never over an existing name. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class NamingGameTests {
    /** The server ticks as fast as it can, so loading the own area takes many ticks; the waits are bounded by this. */
    private static final int TIMEOUT = 20_000;
    private static final int TICKED = GuardNaming.NAME_DELAY_TICKS + 5;

    private NamingGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "naming_village_guard", g -> {}, NamingGameTests::village);
        register(event, "naming_building_guard", g -> GuardSpawns.applyBuildingGear(g, (net.minecraft.server.level.ServerLevel) g.level(), 4242L), NamingGameTests::building);
        register(event, "naming_existing_name_kept", g -> g.setCustomName(Component.literal("Custom")), NamingGameTests::kept);
        register(event, "naming_generated_name_keeps_stored_gender", g -> io.github.linusx1402.garrison.naming.GuardGenders.set(g, io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL), NamingGameTests::keepsGender);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<Guard> setup, BiConsumer<GameTestHelper, Guard> check) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), TIMEOUT + 400, 1, true),
                helper -> inArea(helper, setup, check)));
    }

    /**
     * Own force-loaded area: other tests force and release chunks too, and the flag is not counted per caller. The guard spawns
     * once the area ticks entities; the check runs after the guard itself has ticked past the naming delay.
     */
    private static void inArea(GameTestHelper helper, Consumer<Guard> setup, BiConsumer<GameTestHelper, Guard> check) {
        TickingArea area = new TickingArea(helper);
        Guard[] holder = new Guard[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(area.ready()), "chunks tick"))
                .thenExecute(() -> {
                    area.floor();
                    Guard guard = GuardEntityType.GUARD.get().create(area.level, EntitySpawnReason.COMMAND);
                    helper.assertTrue(guard != null, "guard did not spawn");
                    guard.snapTo(area.centre.getX() + 0.5, area.centre.getY(), area.centre.getZ() + 0.5);
                    guard.setPersistenceRequired();
                    setup.accept(guard);
                    area.level.addFreshEntity(guard);
                    holder[0] = guard;
                    helper.assertTrue(!guard.hasCustomName() || guard.getCustomName().getString().equals("Custom"), "named before the delay");
                })
                .thenWaitUntil(() -> helper.assertTrue(holder[0].tickCount >= TICKED, "guard has not ticked past the delay yet: ticks=" + holder[0].tickCount))
                .thenExecute(() -> {
                    try {
                        check.accept(helper, holder[0]);
                    } finally {
                        holder[0].discard();
                        area.release();
                    }
                })
                .thenSucceed();
    }

    /** The test world's own biome decides the style of these stray guards. */
    private static io.github.linusx1402.garrison.naming.NameStyle styleHere(Guard guard) {
        return io.github.linusx1402.garrison.naming.NameStyles.at((net.minecraft.server.level.ServerLevel) guard.level(), guard.blockPosition());
    }

    private static void village(GameTestHelper helper, Guard guard) {
        helper.assertTrue(guard.hasCustomName(), "no name after the delay");
        String name = guard.getCustomName().getString();
        helper.assertTrue(name.equals(GuardNames.firstName(GuardNames.seedOf(guard.getUUID()), styleHere(guard))), "not a plain first name: " + name);
        helper.assertTrue(!name.contains(" "), "village guard has an epithet: " + name);
    }

    private static void building(GameTestHelper helper, Guard guard) {
        helper.assertTrue(guard.hasCustomName(), "no name after the delay; alive=" + guard.isAlive() + " ticks=" + guard.tickCount + " tags=" + guard.entityTags());
        String name = guard.getCustomName().getString();
        helper.assertTrue(name.equals(GuardNames.withEpithet(GuardNames.seedOf(guard.getUUID()), styleHere(guard))), "no epithet name: " + name);
        helper.assertTrue(name.contains(" "), "building guard has no epithet: " + name);
    }

    /** S1: the player picked They and cleared the name; the generated name must not turn the gender into his or her. */
    private static void keepsGender(GameTestHelper helper, Guard guard) {
        helper.assertTrue(guard.hasCustomName(), "no generated name after the delay");
        helper.assertTrue(guard.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_GENDER).equals(java.util.Optional.of(io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL)),
                "the stored They was replaced: " + guard.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_GENDER) + " for " + guard.getCustomName().getString());
    }

    private static void kept(GameTestHelper helper, Guard guard) {
        helper.assertTrue("Custom".equals(guard.getCustomName().getString()), "name was overwritten: " + guard.getCustomName().getString());
    }
}
