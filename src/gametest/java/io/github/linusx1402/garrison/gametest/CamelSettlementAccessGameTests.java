package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.PlayerRiderEvents;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.rules.RecruitRules;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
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

/** The settlement owner, whitelist and blacklist hold for BOTH guards of a camel: nobody gets at one through the other. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelSettlementAccessGameTests {
    private CamelSettlementAccessGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "camel_access_release_needs_both_guards", 100, CamelSettlementAccessGameTests::release);
        GameTestArena.register(event, "camel_access_swap_seats_needs_both_guards", 100, CamelSettlementAccessGameTests::swap);
        GameTestArena.register(event, "camel_access_ride_follows_blacklist", 100, CamelSettlementAccessGameTests::ride);
        GameTestArena.register(event, "camel_access_take_out_counts_per_owner", 100, CamelSettlementAccessGameTests::takeOut);
        GameTestArena.register(event, "camel_access_pair_recruit_needs_both_villages", 100, CamelSettlementAccessGameTests::recruit);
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

    private static Guard seat(GameTestArena a, Camel camel, GuardDuty duty, int x, boolean gunner) {
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(x, 3), g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            g.setNoAi(true);
        });
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, gunner));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
        Rosters.update(guard);
        return guard;
    }

    private static GuardDuty member(GameTestArena a, Settlement s, UUID owner) {
        return Memberships.joined(GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.HOME), s.id(),
                Rosters.now(a.level.getServer()));
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static Settlement owned(GameTestArena a, SettlementKind kind, UUID owner) {
        Settlement s = a.data().registerSettlement(kind, a.level.dimension(), a.at(0, kind == SettlementKind.VILLAGE ? 12 : 0), 1);
        a.data().setAccess(s.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)));
        return s;
    }

    /** A blacklisted player may release their own guard, but not the other member sharing its camel: nothing is released. */
    private static void release(GameTestArena a) {
        ServerPlayer banned = player(a);
        UUID other = UUID.randomUUID();
        Settlement s = owned(a, SettlementKind.BOARD, UUID.randomUUID());
        try {
            a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(banned.getUUID()));
            Camel camel = camel(a);
            Guard mine = seat(a, camel, member(a, s, banned.getUUID()), 2, false);
            Guard theirs = seat(a, camel, member(a, s, other), 3, true);
            a.check((Authority.allowed(banned, mine) & Order.RELEASE.bit()) != 0, "control: alone, the banned player may release their own guard");
            a.check(Authority.allowed(banned, theirs) == 0, "control: the banned player has no right on the other guard");
            a.check(!GuardOrders.release(banned, mine).success(), "releasing one rider of a pair needs the right on both");
            a.check(duty(mine).owner().equals(Optional.of(banned.getUUID())) && duty(theirs).owner().equals(Optional.of(other)),
                    "nobody was released");
        } finally {
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    /** The blacklisted player owns both riders, still may not swap their seats; the settlement owner may. */
    private static void swap(GameTestArena a) {
        ServerPlayer banned = player(a);
        ServerPlayer manager = player(a);
        Settlement s = owned(a, SettlementKind.BOARD, manager.getUUID());
        try {
            a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(banned.getUUID()));
            Camel camel = camel(a);
            Guard front = seat(a, camel, member(a, s, banned.getUUID()), 2, false);
            Guard back = seat(a, camel, member(a, s, banned.getUUID()), 3, true);
            a.check(!GuardOrders.swapSeats(banned, back).success(), "a blacklisted player cannot swap seats, even of their own guards");
            a.check(Seats.driverOf(front) == front, "the front guard still drives");
            a.check(GuardOrders.swapSeats(manager, back).success(), "control: the settlement owner may swap");
            a.check(Seats.driverOf(back) == back, "the seats changed");
        } finally {
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    /** Sitting on a camel with two members needs the right on both: a whitelisted player may, once blacklisted may not. */
    private static void ride(GameTestArena a) {
        ServerPlayer friend = player(a);
        Settlement s = owned(a, SettlementKind.BOARD, UUID.randomUUID());
        try {
            a.data().setAccess(s.id(), a.data().access(s.id()).withWhitelisted(friend.getUUID()));
            Camel camel = camel(a);
            seat(a, camel, member(a, s, UUID.randomUUID()), 2, false);
            seat(a, camel, member(a, s, UUID.randomUUID()), 3, true);
            a.check(PlayerRiderEvents.mayRideWith(friend, camel), "control: a whitelisted player may ride with the pair");
            a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(friend.getUUID()));
            a.check(!PlayerRiderEvents.mayRideWith(friend, camel), "a blacklisted player may not");
        } finally {
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    /** A pair of two players taken out by the manager: each guard goes back to its own player and needs one slot of that player. */
    private static void takeOut(GameTestArena a) {
        ServerPlayer manager = player(a);
        UUID one = UUID.randomUUID();
        UUID two = UUID.randomUUID();
        Settlement s = owned(a, SettlementKind.BOARD, manager.getUUID());
        int cap = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        boolean remove = GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.get();
        try {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(1);
            GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.set(false);
            Camel camel = camel(a);
            Guard front = seat(a, camel, member(a, s, one), 2, false);
            Guard back = seat(a, camel, member(a, s, two), 3, true);
            a.check(!Moving.moveOut(manager, front, a.level, s).success(), "control: managers may not remove guards");
            GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.set(true);
            a.check(Moving.takeOutOffer(manager, front, a.data()).reason() == io.github.linusx1402.garrison.rules.MoveRules.Reason.OK, "the card offers it");
            a.check(Moving.moveOut(manager, front, a.level, s).success(), "one free slot for each player is enough");
            a.check(!Memberships.isMemberOf(duty(front), s.id()) && !Memberships.isMemberOf(duty(back), s.id()), "both left");
            a.check(duty(front).owner().equals(Optional.of(one)) && duty(back).owner().equals(Optional.of(two)), "each stays with its own player");
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(cap);
            GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.set(remove);
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    /** Recruiting a pair from two villages: the player must manage BOTH, else the card says not a manager. */
    private static void recruit(GameTestArena a) {
        ServerPlayer player = player(a);
        a.data().updateStanding(player.getUUID(), st -> st.withCommander(true));
        double reputation = GarrisonConfig.RECRUIT_MIN_REPUTATION.get();
        Settlement open = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(0, 0), 1);
        Settlement closed = owned(a, SettlementKind.VILLAGE, UUID.randomUUID());
        try {
            GarrisonConfig.RECRUIT_MIN_REPUTATION.set(0.0);
            Camel camel = camel(a);
            Guard first = seat(a, camel, Memberships.joined(GuardDuty.UNASSIGNED, open.id(), Rosters.now(a.level.getServer())), 2, false);
            seat(a, camel, Memberships.joined(GuardDuty.UNASSIGNED, closed.id(), Rosters.now(a.level.getServer())), 3, true);
            a.check(Recruiting.offer(player, first).reason() == RecruitRules.Reason.NOT_MANAGER,
                    "the second guard's village is owned by someone else: " + Recruiting.offer(player, first).reason());
            a.data().setAccess(closed.id(), a.data().access(closed.id()).withWhitelisted(player.getUUID()));
            a.check(Recruiting.offer(player, first).reason() != RecruitRules.Reason.NOT_MANAGER, "control: whitelisted, no manager refusal");
        } finally {
            GarrisonConfig.RECRUIT_MIN_REPUTATION.set(reputation);
            a.data().removeSettlement(open.id());
            a.data().removeSettlement(closed.id());
        }
        a.succeed();
    }
}
