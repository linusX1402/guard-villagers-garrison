package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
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

/** Two guards on one camel act as one: orders go to the driver, release, move and recruit take both. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelPairOrderGameTests {
    private CamelPairOrderGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "follow_on_gunner_moves_driver", 100, CamelPairOrderGameTests::follow);
        GameTestArena.register(event, "post_on_gunner_goes_to_driver", 100, CamelPairOrderGameTests::stayOnGunner);
        GameTestArena.register(event, "back_rider_shows_the_drivers_orders", 100, CamelPairOrderGameTests::backRiderView);
        GameTestArena.register(event, "release_takes_both", 100, CamelPairOrderGameTests::release);
        GameTestArena.register(event, "move_needs_two_places", 100, CamelPairOrderGameTests::move);
        GameTestArena.register(event, "pair_recruit_with_one_free_slot_refused", 100, CamelPairOrderGameTests::oneSlot);
        GameTestArena.register(event, "pair_recruit_mixed_origin", 100, CamelPairOrderGameTests::mixedOrigin);
        GameTestArena.register(event, "pair_recruit_price_has_one_surcharge", 100, CamelPairOrderGameTests::price);
        GameTestArena.register(event, "dismount_only_affects_the_ordered_guard", 100, CamelPairOrderGameTests::dismount);
        GameTestArena.register(event, "personal_row_carries_the_camel_partner", 100, CamelPairOrderGameTests::rowPartner);
        GameTestArena.register(event, "personal_row_without_partner_for_single_or_player_in_front", 300, CamelPairOrderGameTests::rowNoPartner);
    }

    private static ServerPlayer player(GameTestArena a, int emeralds) {
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        if (emeralds > 0) player.getInventory().add(new ItemStack(Items.EMERALD, emeralds));
        return player;
    }

    private static Camel camel(GameTestArena a) {
        return a.spawn(EntityTypes.CAMEL, a.at(6, 2), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    /** Driver and gunner on a camel, both with {@code duty}. */
    private static Guard[] pair(GameTestArena a, Camel camel, GuardDuty duty) {
        Guard driver = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 3), g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            g.setNoAi(true);
        });
        Guard gunner = a.spawn(GuardEntityType.GUARD.get(), a.at(3, 3), g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            g.setNoAi(true);
        });
        driver.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, false));
        a.check(driver.startRiding(camel, true, true), "the driver should get on");
        gunner.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        a.check(gunner.startRiding(camel, true, true), "the gunner should get on");
        Rosters.update(driver);
        Rosters.update(gunner);
        return new Guard[] {driver, gunner};
    }

    private static GuardDuty owned(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME);
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static io.github.linusx1402.garrison.network.PersonalRow rowOf(ServerPlayer player, Guard guard) {
        for (var r : io.github.linusx1402.garrison.network.PersonalSnapshots.of(player).personal()) if (r.guard().equals(guard.getUUID())) return r;
        throw new AssertionError("no row for " + guard.getUUID());
    }

    private static void rowPartner(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Guard[] g = pair(a, camel(a), owned(player));
        g[0].setCustomName(net.minecraft.network.chat.Component.literal("Ulf"));
        g[1].setCustomName(net.minecraft.network.chat.Component.literal("Astrid"));
        var driver = rowOf(player, g[0]);
        var gunner = rowOf(player, g[1]);
        a.check(driver.partner().equals(Optional.of(g[1].getUUID())) && driver.partnerName().equals("Astrid") && driver.partnerMayFull(),
                "the driver row names the gunner, got " + driver.partner() + " " + driver.partnerName());
        a.check(gunner.partner().equals(Optional.of(g[0].getUUID())) && gunner.partnerName().equals("Ulf") && gunner.partnerMayFull(), "the gunner row names the driver");
        var done = io.github.linusx1402.garrison.command.PersonalService.dismiss(player, g[0].getUUID());
        a.check(done.success() && done.message().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().endsWith("dismissed_pair"), "the result names both guards, got " + done.message());
        a.check(duty(g[0]).owner().isEmpty() && duty(g[1]).owner().isEmpty(), "and both are gone");
        a.succeed();
    }

    private static void rowNoPartner(GameTestArena a) {
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayerInLevel();
        player.tickCount = 1;
        player.setPos(a.centre.getX() + 4.5, a.centre.getY(), a.centre.getZ() + 2.5);
        Camel camel = a.spawn(EntityTypes.CAMEL, a.at(6, 2), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setOwner(player);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        Guard single = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 3), g -> {
            g.setData(ModAttachments.GUARD_DUTY, owned(player));
            g.setNoAi(true);
        });
        single.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, false));
        a.check(single.startRiding(camel, true, true), "the guard gets on");
        Rosters.update(single);
        a.check(rowOf(player, single).partner().isEmpty() && rowOf(player, single).partnerName().isEmpty(), "a single guard has no partner");
        a.check(player.startRiding(camel), "the player boards");
        a.helper.startSequence().thenWaitUntil(() -> a.helper.assertTrue(Seats.isGunner(single) && camel.getFirstPassenger() == player, "the guard is the gunner behind the player"))
                .thenExecute(() -> {
                    a.check(rowOf(player, single).partner().isEmpty(), "a camel with a player in front has no guard partner");
                    a.succeed();
                });
    }

    private static void follow(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Guard[] g = pair(a, camel(a), owned(player));
        a.check(GuardOrders.follow(player, g[1]).success(), "Follow on the gunner is accepted");
        a.check(g[0].isFollowing() && duty(g[0]).leader().equals(Optional.of(player.getUUID())), "the driver follows");
        a.check(!g[1].isFollowing(), "the gunner does not follow by itself");
        a.check(GuardOrders.stopFollowing(player, g[1]).success() && !g[0].isFollowing(), "Stop on the gunner stops the driver");
        a.succeed();
    }

    /** What the back rider shows (follow, hold position) is the driver's; Cancel stay from the back rider ends the driver's hold. */
    private static void backRiderView(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Guard[] g = pair(a, camel(a), owned(player));
        a.check(GuardOrders.follow(player, g[1]).success(), "Follow on the back rider");
        a.check(rowOf(player, g[1]).follow().unfollowOffered() && rowOf(player, g[0]).follow().unfollowOffered(), "both rows offer Unfollow");
        a.check(io.github.linusx1402.garrison.ai.FollowStates.of(g[1], player).unfollowOffered(), "the back rider's follow state is the driver's");
        a.check(GuardOrders.stopFollowing(player, g[0]).success() && !rowOf(player, g[1]).follow().unfollowOffered(), "Unfollow from the front ends it for both");
        a.check(GuardOrders.stay(player, g[1]).success(), "Stay on the back rider");
        a.check(rowOf(player, g[1]).role() == GuardRole.STAY && rowOf(player, g[0]).role() == GuardRole.STAY, "both rows show the hold");
        a.check(duty(g[1]).role() == GuardRole.HOME, "the back rider's own duty is untouched");
        a.check(GuardOrders.cancelStay(player, g[1]).success(), "Cancel stay on the back rider");
        a.check(rowOf(player, g[1]).role() == GuardRole.HOME && rowOf(player, g[0]).role() == GuardRole.HOME && duty(g[0]).role() == GuardRole.HOME,
                "the hold is over for both");
        a.succeed();
    }

    /** A post order is the same path as Stay (territory data would add nothing): it goes to the driver. */
    private static void stayOnGunner(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Guard[] g = pair(a, camel(a), owned(player));
        a.check(GuardOrders.stay(player, g[1]).success(), "Stay on the gunner is accepted");
        a.check(duty(g[0]).role() == GuardRole.STAY, "the driver stays");
        a.check(duty(g[1]).role() == GuardRole.HOME, "the gunner's duty is untouched");
        a.check(GuardOrders.cancelStay(player, g[1]).success() && duty(g[0]).role() == GuardRole.HOME, "Cancel stay on the gunner goes to the driver");
        // A player without the right on the driver is refused even when the gunner is theirs.
        ServerPlayer other = player(a, 0);
        a.check(!GuardOrders.stay(other, g[1]).success() && duty(g[0]).role() == GuardRole.HOME, "a stranger is refused");
        a.succeed();
    }

    private static void release(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Guard[] g = pair(a, camel(a), owned(player));
        a.check(GuardOrders.release(player, g[1]).success(), "release accepted");
        a.check(duty(g[0]).owner().isEmpty() && duty(g[1]).owner().isEmpty(), "both are released");
        a.succeed();
    }

    private static void move(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.at(0, 0));
        int before = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        try {
            GuardDuty member = Memberships.joined(owned(player), s.id(), Rosters.now(a.level.getServer()));
            Guard[] g = pair(a, camel(a), member);
            GarrisonConfig.PERSONAL_GUARD_CAP.set(1);
            var refused = Moving.moveOut(player, g[0], a.level, s);
            a.check(!refused.success(), "one free place is not enough for a pair");
            a.check(Memberships.isMemberOf(duty(g[0]), s.id()) && Memberships.isMemberOf(duty(g[1]), s.id()), "nobody moved");
            GarrisonConfig.PERSONAL_GUARD_CAP.set(2);
            a.check(Moving.moveOut(player, g[1], a.level, s).success(), "two places are enough");
            a.check(!Memberships.isMemberOf(duty(g[0]), s.id()) && !Memberships.isMemberOf(duty(g[1]), s.id()), "both moved out");
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(before);
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    private static void oneSlot(GameTestArena a) {
        ServerPlayer player = player(a, 60);
        int before = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        try {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(1);
            Guard[] g = pair(a, camel(a), GuardDuty.UNASSIGNED);
            Recruiting.Outcome out = Recruiting.recruit(player, g[0]);
            a.check(!out.success() && out.paid() == 0, "refused: " + out);
            a.check(duty(g[0]).owner().isEmpty() && duty(g[1]).owner().isEmpty(), "neither guard was recruited");
            a.check(player.getInventory().countItem(Items.EMERALD) == 60, "no emeralds taken");
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(before);
        }
        a.succeed();
    }

    /**
     * One rider is a member of a village, the other a stray (rule B no longer lets that pair form, so it is built by hand).
     * Recruiting is by the rules: the village member makes the pair a village target, so it needs the reputation, two free
     * slots and the price of both (base cost + stray cost) plus ONE surcharge. Both end up owned, on STAY, and the member
     * keeps its settlement as origin while the stray gets none.
     */
    private static void mixedOrigin(GameTestArena a) {
        ServerPlayer player = player(a, 200);
        int cap = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        double reputation = GarrisonConfig.RECRUIT_MIN_REPUTATION.get();
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(0, 0));
        try {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(5);
            GarrisonConfig.RECRUIT_MIN_REPUTATION.set(0.0);
            Guard[] g = pair(a, camel(a), GuardDuty.UNASSIGNED);
            g[0].setData(ModAttachments.GUARD_DUTY, Memberships.joined(GuardDuty.UNASSIGNED, s.id(), Rosters.now(a.level.getServer())));
            int expected = GarrisonConfig.RECRUIT_BASE_COST.get() + GarrisonConfig.STRAY_RECRUIT_COST.get()
                    + GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE.get();
            Recruiting.Outcome out = Recruiting.recruit(player, g[1]);
            a.check(out.success() && out.paid() == expected, "recruited for " + expected + ": " + out);
            a.check(duty(g[0]).owner().equals(Optional.of(player.getUUID())) && duty(g[1]).owner().equals(Optional.of(player.getUUID())),
                    "the player owns both");
            a.check(duty(g[0]).role() == GuardRole.STAY && duty(g[1]).role() == GuardRole.STAY, "both are on STAY");
            a.check(duty(g[0]).membership().settlement().isEmpty() && duty(g[1]).membership().settlement().isEmpty(), "neither is a member any more");
            a.check(duty(g[0]).membership().origin().equals(Optional.of(s.id())), "the member remembers its village");
            a.check(duty(g[1]).membership().origin().isEmpty(), "the stray has no origin");
            a.check(player.getInventory().countItem(Items.EMERALD) == 200 - expected, "emeralds taken once: " + expected);
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(cap);
            GarrisonConfig.RECRUIT_MIN_REPUTATION.set(reputation);
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    private static void price(GameTestArena a) {
        ServerPlayer player = player(a, 60);
        int before = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        try {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(5);
            Guard[] g = pair(a, camel(a), GuardDuty.UNASSIGNED);
            int expected = 2 * GarrisonConfig.STRAY_RECRUIT_COST.get() + GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE.get();
            a.check(Recruiting.offer(player, g[1]).cost() == expected, "the card shows both guards and one surcharge: " + expected);
            Recruiting.Outcome out = Recruiting.recruit(player, g[1]);
            a.check(out.success() && out.paid() == expected, "paid " + expected + ": " + out);
            a.check(duty(g[0]).owner().equals(Optional.of(player.getUUID())) && duty(g[1]).owner().equals(Optional.of(player.getUUID())),
                    "the player owns both");
            a.check(player.getInventory().countItem(Items.EMERALD) == 60 - expected, "emeralds taken once");
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(before);
        }
        a.succeed();
    }

    private static void dismount(GameTestArena a) {
        ServerPlayer player = player(a, 0);
        Camel camel = camel(a);
        Guard[] g = pair(a, camel, owned(player));
        a.check(GuardOrders.dismount(player, g[1]).success(), "dismount accepted");
        a.check(g[1].getVehicle() != camel, "the ordered guard got off");
        a.check(g[0].getVehicle() == camel, "the other stays on the camel");
        a.succeed();
    }
}
