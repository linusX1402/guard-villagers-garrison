package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.network.GuardVitals;
import io.github.linusx1402.garrison.network.GuardVitalsPayload;
import io.github.linusx1402.garrison.network.VitalsSync;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The vitals payload for an open guard screen: effects, absorption and heart style as the guard has them. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class VitalsSyncGameTests {
    private VitalsSyncGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "vitals_payload_of_open_menu", 60, VitalsSyncGameTests::payloadOfOpenMenu);
        register(event, "vitals_sent_on_every_open", 60, VitalsSyncGameTests::sentOnEveryOpen);
    }

    /** Open A, open B, close, open B again: one payload for each open, none while closed. */
    @SuppressWarnings("deprecation")
    private static void sentOnEveryOpen(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        java.util.List<Integer> got = new java.util.ArrayList<>();
        GarrisonNetwork.intercept(player.getUUID(), p -> {
            if (p instanceof GuardVitalsPayload v) got.add(v.guardId());
        });
        Guard a = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Guard b = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(1, 1, 2));
        VitalsSync.check(player);
        helper.assertTrue(got.isEmpty(), "nothing without an open screen: " + got);
        GuardScreens.open(player, a);
        VitalsSync.check(player);
        VitalsSync.check(player);
        GuardScreens.open(player, b);
        VitalsSync.check(player);
        player.closeContainer();
        GuardScreens.open(player, b);
        VitalsSync.check(player);
        player.closeContainer();
        VitalsSync.check(player);
        helper.assertTrue(got.equals(java.util.List.of(a.getId(), b.getId(), b.getId())), "one payload per open: " + got);
        helper.succeed();
    }

    private static void register(RegisterGameTestsEvent event, String name, int ticks, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks, 1, true), body));
    }

    @SuppressWarnings("deprecation")
    private static void payloadOfOpenMenu(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        GarrisonNetwork.intercept(player.getUUID(), p -> {}); // a mock player opens menus only when captured
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        guard.setPersistenceRequired();
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(java.util.Optional.of(player.getUUID())));
        guard.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 600, 1));
        guard.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 40, 0));
        guard.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0, false, false, false));
        guard.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_ABSORPTION).setBaseValue(4); // the cap, 0 without the effect
        guard.setAbsorptionAmount(4F);
        GuardScreens.open(player, guard);
        helper.assertTrue(player.containerMenu instanceof GuardMenu menu && menu.guard() == guard, "the guard screen is open");

        GuardVitalsPayload payload = VitalsSync.build(guard);
        helper.assertTrue(payload.guardId() == guard.getId(), "payload names the guard");
        helper.assertTrue(payload.absorption() == 4F, "absorption " + payload.absorption());
        helper.assertTrue(payload.heartStyle() == GuardVitals.POISON, "poisoned heart style " + payload.heartStyle());
        helper.assertTrue(payload.effects().size() == 2, "the effect without icon is left out: " + payload.effects());
        helper.assertTrue(payload.effects().get(0).effect().getPath().equals("fire_resistance")
                && payload.effects().get(1).effect().getPath().equals("strength"), "sorted by id: " + payload.effects());
        helper.assertTrue(payload.effects().get(1).amplifier() == 1 && payload.effects().get(1).ticksLeft() <= 600
                && payload.effects().get(1).ticksLeft() > 590, "amplifier and time left: " + payload.effects());
        helper.succeed();
    }
}
