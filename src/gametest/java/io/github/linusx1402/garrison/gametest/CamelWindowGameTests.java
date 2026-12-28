package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The two-rider state machine (Round 2): the driver's unseat window, orders to a steering gunner, who may sit behind whom
 * (the same settlement, owners may differ) and what a hand-over keeps. Every duty a test waits on is a STAY, which lasts.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelWindowGameTests {
    private CamelWindowGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mount_order_in_window_restores_driver", 400, CamelWindowGameTests::mountOrderInWindow);
        GameTestArena.register(event, "unseated_gunner_returns_to_back_seat", 400, CamelWindowGameTests::gunnerReturns);
        GameTestArena.register(event, "order_to_steering_gunner_reaches_driver", 100, CamelWindowGameTests::orderReachesDriver);
        GameTestArena.register(event, "release_in_window_releases_both", 100, CamelWindowGameTests::releaseBoth);
        GameTestArena.register(event, "dismount_order_in_window_hands_over", 100, CamelWindowGameTests::dismountInWindow);
        GameTestArena.register(event, "back_seat_needs_same_settlement", 100, CamelWindowGameTests::sameSettlement);
        GameTestArena.register(event, "hand_over_keeps_owner_and_settlement", 100, CamelWindowGameTests::handOverKeeps);
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Camel camel(GameTestArena a, int x, int z, ServerPlayer owner) {
        return a.spawn(EntityTypes.CAMEL, a.at(x, z), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setOwner(owner);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    private static GuardDuty stayDuty(GameTestArena a, UUID owner) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.STAY)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.at(6, 2))));
    }

    private static Guard guard(GameTestArena a, int x, int z, GuardDuty duty, boolean ai) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(x, z), g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            if (!ai) g.setNoAi(true);
        });
    }

    private static void seat(GameTestArena a, Guard guard, Camel camel, boolean gunner) {
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, gunner));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
    }

    private static boolean stays(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.STAY;
    }

    /** A driver with a STAY duty and a gunner without one on a camel; the driver is then unseated, the gunner steers. */
    private static Guard[] unseatedDriver(GameTestArena a, ServerPlayer player, Camel camel, boolean driverAi) {
        Guard driver = guard(a, 2, 3, stayDuty(a, player.getUUID()), driverAi);
        Guard gunner = guard(a, 3, 3, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME), false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        driver.stopRiding();
        a.check(camel.getFirstPassenger() == gunner && Seats.steersForDriver(gunner), "the gunner steers for the driver");
        a.check(Seats.expectedBack(driver, camel), "the driver is expected back");
        return new Guard[] {driver, gunner};
    }

    private static void mountOrderInWindow(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, true);
        a.check(GuardOrders.mountHorse(player, g[0], camel.getUUID()).success(), "a Mount order to the absent driver is accepted");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(g[0].getVehicle() == camel && camel.getFirstPassenger() == g[0], "the driver gets the front seat back");
            a.helper.assertTrue(camel.getPassengers().size() == 2 && camel.getPassengers().get(1) == g[1], "the gunner sits behind");
        }).thenExecute(() -> {
            a.check(!Mounts.link(g[0]).gunner() && Mounts.link(g[1]).gunner(), "the flags are right again");
            a.check(stays(g[0]) && !stays(g[1]), "the duty is the driver's, as for a remount");
            a.succeed();
        });
    }

    private static void gunnerReturns(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard driver = guard(a, 2, 3, stayDuty(a, player.getUUID()), false);
        Guard gunner = guard(a, 3, 3, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME), true);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        gunner.stopRiding();
        a.check(Mounts.link(gunner).unseatedAt() > 0 && camel.getFirstPassenger() == driver, "the unseat of the back seat is recorded, the driver stays");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(gunner.getVehicle() == camel, "the gunner is back on");
            a.helper.assertTrue(camel.getPassengers().equals(List.of(driver, gunner)), "behind the driver");
        }).thenExecute(() -> {
            a.check(Mounts.link(gunner).gunner() && Mounts.link(gunner).unseatedAt() == 0L, "back-seat link, window closed");
            a.check(stays(driver) && !stays(gunner), "no duty moved");
            a.succeed();
        });
    }

    private static void orderReachesDriver(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, false);
        BlockPos spot = a.at(10, 10);
        GuardOrders.Result result = GuardOrders.stay(player, g[1], spot);
        a.check(result.success(), "the order to the steering gunner is accepted");
        GuardDuty driverDuty = g[0].getData(ModAttachments.GUARD_DUTY);
        a.check(driverDuty.role() == GuardRole.STAY && driverDuty.home().map(h -> h.pos().equals(spot)).orElse(false),
                "the absent driver got it, got " + driverDuty);
        GuardDuty gunnerDuty = g[1].getData(ModAttachments.GUARD_DUTY);
        a.check(gunnerDuty.role() != GuardRole.STAY && gunnerDuty.home().isEmpty(), "the steering gunner took none, got " + gunnerDuty);
        a.succeed();
    }

    private static void releaseBoth(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, false);
        a.check(GuardOrders.release(player, g[1]).success(), "release is accepted");
        a.check(g[0].getData(ModAttachments.GUARD_DUTY).owner().isEmpty(), "the absent driver is released");
        a.check(g[1].getData(ModAttachments.GUARD_DUTY).owner().isEmpty(), "the steering gunner is released");
        a.check(!stays(g[0]), "the driver's duty ended");
        a.succeed();
    }

    private static void dismountInWindow(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, false);
        a.check(GuardOrders.dismount(player, g[0]).success(), "dismount is accepted for the driver on foot");
        MountLink link = Mounts.link(g[1]);
        a.check(camel.getFirstPassenger() == g[1] && !link.gunner() && link.wantsMount(), "the gunner drives at once, got " + link);
        a.check(stays(g[1]) && !stays(g[0]), "with the duty");
        a.check(!Mounts.link(g[0]).wantsMount(), "the driver does not want back on");
        a.succeed();
    }

    private static Settlement settlement(GameTestArena a, ServerPlayer commander) {
        a.data().updateStanding(commander.getUUID(), s -> s.withCommander(true));
        return a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.at(0, 0), 1);
    }

    private static GuardDuty member(Settlement s, UUID owner) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L)).withCommander(Optional.of(owner));
    }

    private static String refusal(GuardOrders.Result result) {
        return result.refusal() == null ? "" : ((TranslatableContents) result.refusal().getContents()).getKey();
    }

    private static void sameSettlement(GameTestArena a) {
        ServerPlayer player = player(a);
        Settlement s = settlement(a, player);
        // Two members with different owners in one settlement: allowed.
        Camel c1 = camel(a, 6, 2, player);
        // The player may command both: one is his own, the other one's owner trusts him.
        UUID friend = UUID.randomUUID();
        a.data().updateStanding(friend, st -> st.withTrusted(player.getUUID(), true));
        seat(a, guard(a, 2, 4, member(s, friend), false), c1, false);
        Guard other = guard(a, 2, 2, member(s, player.getUUID()), false);
        a.check(GuardOrders.mountHorse(player, other, c1.getUUID()).success(), "a member of the same settlement may sit behind, whoever owns it");
        a.check(DutyState.of(other).mountTarget() != null, "and walks to the camel");
        // A member and a personal guard of the player: refused.
        Camel c2 = camel(a, 6, 6, player);
        seat(a, guard(a, 2, 6, member(s, player.getUUID()), false), c2, false);
        Guard personal = guard(a, 2, 7, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())), false);
        String r2 = refusal(GuardOrders.mountHorse(player, personal, c2.getUUID()));
        a.check(r2.endsWith("order.horse_other_rider"), "a personal guard may not join a member, got " + r2);
        a.check(DutyState.of(personal).mountTarget() == null, "no walk was ordered");
        // Two personal guards of different owners: refused (the player cannot command the other owner's guard).
        Camel c3 = camel(a, 6, 10, player);
        seat(a, guard(a, 2, 10, GuardDuty.UNASSIGNED.withCommander(Optional.of(UUID.randomUUID())), false), c3, false);
        Guard mine = guard(a, 2, 11, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())), false);
        GuardOrders.Result r3 = GuardOrders.mountHorse(player, mine, c3.getUUID());
        a.check(!r3.success() && DutyState.of(mine).mountTarget() == null, "personal guards of different owners do not share a camel, got " + refusal(r3));
        a.succeed();
    }

    private static void handOverKeeps(GameTestArena a) {
        ServerPlayer player = player(a);
        Settlement s = settlement(a, player);
        Camel camel = camel(a, 6, 2, player);
        UUID ownerA = player.getUUID();
        UUID ownerB = UUID.randomUUID();
        Guard driver = guard(a, 2, 3, member(s, ownerA).withRole(GuardRole.STAY)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.at(6, 2)))), false);
        Guard gunner = guard(a, 3, 3, member(s, ownerB), false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        a.check(GuardOrders.dismount(player, driver).success(), "the driver is ordered off");
        GuardDuty taker = gunner.getData(ModAttachments.GUARD_DUTY);
        a.check(taker.role() == GuardRole.STAY, "the settlement duty passed to the fellow member, got " + taker);
        a.check(taker.owner().equals(Optional.of(ownerB)) && taker.membership().settlement().equals(Optional.of(s.id())),
                "the receiver keeps its own owner and settlement, got " + taker);
        GuardDuty giver = driver.getData(ModAttachments.GUARD_DUTY);
        a.check(giver.owner().equals(Optional.of(ownerA)) && giver.membership().settlement().equals(Optional.of(s.id())),
                "the giver keeps its own owner and settlement, got " + giver);
        a.succeed();
    }
}
