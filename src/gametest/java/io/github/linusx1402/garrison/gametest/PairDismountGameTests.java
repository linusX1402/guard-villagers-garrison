package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.PairDismount;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The Dismount both order: both guards of one camel get off, the gunner first; one refusal changes nothing. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class PairDismountGameTests {
    private PairDismountGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "dismount_both_takes_both_off", 100, PairDismountGameTests::both);
        GameTestArena.register(event, "dismount_both_gunner_first_driver_keeps_duty", 100, PairDismountGameTests::gunnerFirst);
        GameTestArena.register(event, "dismount_both_refused_when_one_may_not_be_ordered", 100, PairDismountGameTests::oneDenied);
        GameTestArena.register(event, "dismount_both_refused_for_a_single_guard", 100, PairDismountGameTests::single);
    }

    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Camel camel(GameTestArena a) {
        return a.spawn(EntityTypes.CAMEL, a.at(6, 2), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    private static GuardDuty owned(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME);
    }

    private static Guard rider(GameTestArena a, Camel camel, GuardDuty duty, int x, boolean gunner) {
        Guard g = a.spawn(GuardEntityType.GUARD.get(), a.at(x, 3), e -> {
            e.setData(ModAttachments.GUARD_DUTY, duty);
            e.setNoAi(true);
        });
        g.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, gunner));
        a.check(g.startRiding(camel, true, true), "the guard should get on");
        Rosters.update(g);
        return g;
    }

    private static void both(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard driver = rider(a, camel, owned(player), 2, false);
        Guard gunner = rider(a, camel, owned(player), 3, true);
        a.check(PairDismount.dismountBoth(player, gunner).success(), "ordered from the gunner it is accepted");
        a.check(driver.getVehicle() != camel && gunner.getVehicle() != camel, "both got off");
        a.succeed();
    }

    private static void gunnerFirst(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard driver = rider(a, camel, owned(player), 2, false);
        Guard gunner = rider(a, camel, owned(player), 3, true);
        a.check(PairDismount.dismountBoth(player, driver).success(), "ordered from the driver it is accepted");
        a.check(driver.getVehicle() != camel && gunner.getVehicle() != camel, "both got off");
        // Had the driver left first, the duty would have been handed to the gunner and cleared on the driver.
        GuardDuty d = driver.getData(ModAttachments.GUARD_DUTY);
        a.check(d.role() == GuardRole.HOME && d.owner().equals(Optional.of(player.getUUID())), "the driver keeps its duty, got " + d);
        a.succeed();
    }

    private static void oneDenied(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard driver = rider(a, camel, owned(player), 2, false);
        // The gunner belongs to somebody else: the player may not give it the Mount order.
        Guard gunner = rider(a, camel, GuardDuty.UNASSIGNED.withCommander(Optional.of(java.util.UUID.randomUUID())).withRole(GuardRole.HOME), 3, true);
        a.check(!PairDismount.dismountBoth(player, driver).success(), "refused");
        a.check(driver.getVehicle() == camel && gunner.getVehicle() == camel, "nobody got off");
        a.succeed();
    }

    private static void single(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard driver = rider(a, camel, owned(player), 2, false);
        var result = PairDismount.dismountBoth(player, driver);
        a.check(!result.success(), "a single guard is refused");
        a.check(driver.getVehicle() == camel, "it stays on");
        a.succeed();
    }
}
