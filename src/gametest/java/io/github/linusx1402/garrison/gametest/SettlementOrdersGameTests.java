package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.rules.RecruitRules;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guard orders follow the settlement rule (multiplayer M1-S3): owner, whitelist, strangers, the guard's own player. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SettlementOrdersGameTests {
    private static final int Z = -124_000;
    private static final int ALL = CommandPolicy.SIMPLE_ORDERS | CommandPolicy.FULL_ORDERS;
    private static final int NO_CAMP = ALL & ~Order.CAMP.bit();
    private static final int NO_CAMP_RELEASE = NO_CAMP & ~Order.RELEASE.bit();

    private SettlementOrdersGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "ownership_orders_per_role", 100, -110_000, Z, SettlementOrdersGameTests::perRole);
        M3aArena.register(event, "ownership_take_out_config", 100, -112_000, Z, SettlementOrdersGameTests::takeOutConfig);
        M3aArena.register(event, "ownership_move_in_and_recruit", 100, -114_000, Z, SettlementOrdersGameTests::moveInAndRecruit);
        M3aArena.register(event, "ownership_unowned_trust_gives_nothing", 100, -116_000, Z, SettlementOrdersGameTests::unownedTrust);
        M3aArena.register(event, "ownership_take_out_at_guard", 100, -118_000, Z, SettlementOrdersGameTests::takeOutAtGuard);
    }

    private static Settlement owned(M3aArena a, ServerPlayer owner, ServerPlayer... whitelisted) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        SettlementAccess access = SettlementAccess.NONE.withOwner(Optional.of(owner.getUUID()));
        for (ServerPlayer w : whitelisted) access = access.withWhitelisted(w.getUUID());
        a.data().setAccess(s.id(), access);
        return s;
    }

    private static Guard member(M3aArena a, BlockPos pos, Settlement s, ServerPlayer guardOwner) {
        GuardDuty duty = GuardDuty.UNASSIGNED.withCommander(Optional.of(guardOwner.getUUID()))
                .withMembership(Membership.NONE.joined(s.id(), 1L));
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

    private static String key(GuardOrders.Result r) {
        if (r.success()) return "ok";
        return r.refusal().getContents() instanceof TranslatableContents tc ? tc.getKey().replaceAll(".*\\.", "") : r.refusal().getString();
    }

    private static void config(M3aArena a, boolean mayRemove) {
        boolean before = GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.get();
        GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.set(mayRemove);
        a.onRelease(() -> GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS.set(before));
    }

    /** Owner and whitelisted manage without rank; a stranger commander and the guard's own non-manager do not. */
    private static void perRole(M3aArena a) {
        config(a, false);
        ServerPlayer owner = a.player(a.ground(1, 1), false);
        ServerPlayer friend = a.player(a.ground(1, 2), false);
        ServerPlayer stranger = a.player(a.ground(1, 3), true);
        ServerPlayer mover = a.player(a.ground(1, 4), true);
        ServerPlayer banned = a.player(a.ground(1, 5), true);
        Settlement s = owned(a, owner, friend);
        a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(banned.getUUID()));
        a.data().updateStanding(mover.getUUID(), st -> st.withTrusted(stranger.getUUID(), true));
        Guard moved = member(a, a.ground(4, 2), s, mover);
        Guard bannedGuard = member(a, a.ground(4, 3), s, banned);
        a.check(Authority.allowed(owner, moved) == NO_CAMP_RELEASE, "owner without rank: everything but camp and release");
        a.check(Authority.allowed(friend, moved) == NO_CAMP_RELEASE, "whitelisted without rank: the same");
        a.check(Authority.allowed(stranger, moved) == 0, "a stranger commander, even trusted by the guard's player: nothing");
        a.check(Authority.allowed(mover, moved) == Order.RELEASE.bit(), "the guard's own player, not a manager: release only");
        a.check(Authority.allowed(banned, bannedGuard) == Order.RELEASE.bit(), "blacklisted own player: release, no other order");
        a.check(Authority.mayTakeOut(mover, moved) && Authority.mayTakeOut(banned, bannedGuard), "own players may take out");
        a.check(!Authority.mayTakeOut(owner, moved) && !Authority.mayTakeOut(stranger, moved), "managers not with the config off");
        a.check(key(GuardOrders.release(owner, moved)).equals("denied"), "release by the owner refused: " + key(GuardOrders.release(owner, moved)));
        a.check(key(GuardOrders.stay(owner, moved)).equals("ok"), "stay by the owner works");
        a.check(key(GuardOrders.stay(mover, moved)).equals("denied"), "stay by the own non-manager is refused");
        a.finish();
    }

    /** With the config on, managers release and take out; the guard goes back to its own player. */
    private static void takeOutConfig(M3aArena a) {
        config(a, true);
        ServerPlayer owner = a.player(a.ground(1, 1), false);
        ServerPlayer mover = a.player(a.ground(1, 2), false);
        Settlement s = owned(a, owner);
        Guard moved = member(a, a.ground(4, 2), s, mover);
        a.check((Authority.allowed(owner, moved) & Order.RELEASE.bit()) != 0, "owner may release with the config on");
        a.check(Authority.mayTakeOut(owner, moved), "owner may take out with the config on");
        a.check(key(Moving.moveOut(owner, moved, a.level, s)).equals("ok"), "the owner takes the guard out");
        a.check(duty(moved).owner().equals(Optional.of(mover.getUUID())), "it belongs to its own player, not the clicker: " + duty(moved));
        a.check(duty(moved).membership().settlement().isEmpty(), "and left the settlement");
        a.finish();
    }

    /** An owned settlement takes guards and recruits from its managers only. */
    private static void moveInAndRecruit(M3aArena a) {
        config(a, false);
        ServerPlayer owner = a.player(a.ground(1, 1), false);
        ServerPlayer stranger = a.player(a.ground(1, 2), true);
        Settlement s = owned(a, owner);
        BlockPos board = s.center();
        GuardDuty personal = GuardDuty.UNASSIGNED.withCommander(Optional.of(stranger.getUUID()));
        Guard strangers = a.guard(a.ground(2, 2), personal, true);
        Rosters.update(strangers);
        a.check(key(Moving.moveIn(stranger, strangers, a.level, board, s)).equals("move_not_manager"), "a stranger cannot move in");
        a.check(Moving.offer(stranger, strangers, a.level, board, s).reason() == io.github.linusx1402.garrison.rules.MoveRules.Reason.NOT_MANAGER,
                "the card says why");
        Guard owners = a.guard(a.ground(2, 3), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), true);
        Rosters.update(owners);
        a.check(key(Moving.moveIn(owner, owners, a.level, board, s)).equals("ok"), "the owner moves in without rank");
        Guard village = a.guard(a.ground(3, 3), GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L)), true);
        Rosters.update(village);
        a.check(Recruiting.offer(stranger, village).reason() == RecruitRules.Reason.NOT_MANAGER, "a stranger cannot recruit its village guard");
        a.check(Recruiting.recruit(stranger, village).result().refusal() != null
                && duty(village).owner().isEmpty(), "and the refusal changes nothing");
        a.finish();
    }

    /** In an unowned settlement personal trust no longer gives orders over a member; a commander manages. */
    private static void unownedTrust(M3aArena a) {
        config(a, false);
        ServerPlayer mover = a.player(a.ground(1, 1), true);
        ServerPlayer trustedNoRank = a.player(a.ground(1, 2), false);
        ServerPlayer commander = a.player(a.ground(1, 3), true);
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        a.data().updateStanding(mover.getUUID(), st -> st.withTrusted(trustedNoRank.getUUID(), true));
        Guard moved = member(a, a.ground(4, 2), s, mover);
        a.check(Authority.allowed(trustedNoRank, moved) == 0, "trusted without rank: nothing");
        a.check(Authority.allowed(commander, moved) == NO_CAMP_RELEASE, "a commander manages an unowned settlement");
        a.check(Authority.allowed(mover, moved) == NO_CAMP, "the own player with the rank: everything but camp");
        a.finish();
    }

    private static void send(ServerPlayer p, Guard g, GuardAction action) {
        ServerHandlers.onGuardAction(p, new GuardActionPayload(g.getId(), Optional.empty(), action));
    }

    /** At the guard itself: a blacklisted own player without rank takes out and releases; a manager only with the config. */
    private static void takeOutAtGuard(M3aArena a) {
        config(a, false);
        ServerPlayer owner = a.player(a.ground(1, 1), false);
        ServerPlayer banned = a.player(a.ground(1, 2), false);
        ServerPlayer mover = a.player(a.ground(1, 3), false);
        Settlement s = owned(a, owner);
        a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(banned.getUUID()));
        Guard bannedOne = member(a, a.ground(3, 2), s, banned);
        Guard bannedTwo = member(a, a.ground(3, 3), s, banned);
        Guard moved = member(a, a.ground(3, 4), s, mover);
        a.check(Moving.takeOutOffer(banned, bannedOne, a.data()).shown(), "the offer is made to the blacklisted own player");
        a.check(!Moving.takeOutOffer(owner, moved, a.data()).shown(), "no offer to the owner with the config off");
        send(banned, bannedOne, new GuardAction.MoveOut());
        a.check(duty(bannedOne).membership().settlement().isEmpty() && duty(bannedOne).owner().equals(Optional.of(banned.getUUID())),
                "blacklisted without rank takes out: personal guard of the same player: " + duty(bannedOne));
        send(banned, bannedTwo, new GuardAction.Release());
        a.check(duty(bannedTwo).owner().isEmpty() && duty(bannedTwo).membership().settlement().equals(Optional.of(s.id())),
                "and releases: an unowned member of the same settlement (release rule, no origin): " + duty(bannedTwo));
        send(owner, moved, new GuardAction.MoveOut());
        a.check(duty(moved).membership().settlement().isPresent(), "the owner cannot take out another player's guard with the config off");
        config(a, true);
        a.check(Moving.takeOutOffer(owner, moved, a.data()).shown(), "the offer shows with the config on");
        send(owner, moved, new GuardAction.MoveOut());
        a.check(duty(moved).membership().settlement().isEmpty() && duty(moved).owner().equals(Optional.of(mover.getUUID())),
                "with the config on the guard goes back to its own player: " + duty(moved));
        a.finish();
    }
}
