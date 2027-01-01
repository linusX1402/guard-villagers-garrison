package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.OwnershipService;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.AccessView;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardClosedPayload;
import io.github.linusx1402.garrison.network.BoardPromptAnswerPayload;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.network.PersonalAction;
import io.github.linusx1402.garrison.network.PersonalActionPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.rules.ClaimState;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Multiplayer expansion (M2-S2): claiming, transfer, the whitelist and blacklist, the access view of the board snapshot
 * and the desk refusal for blacklisted players. Every rule is checked through the server entry points.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class OwnershipGameTests {
    private static final int Z = -140_000;
    private static final String KEY = "message.guardvillagersgarrison.ownership.";
    private static final String NET = "message.guardvillagersgarrison.net.";

    private OwnershipGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "ownership_claim_rules", 100, -90_000, Z, OwnershipGameTests::claimRules);
        M3aArena.register(event, "ownership_claim_creative_and_packet", 100, -92_000, Z, OwnershipGameTests::claimCreativeAndPacket);
        M3aArena.register(event, "ownership_transfer", 100, -94_000, Z, OwnershipGameTests::transfer);
        M3aArena.register(event, "ownership_lists", 100, -96_000, Z, OwnershipGameTests::lists);
        M3aArena.register(event, "ownership_list_edits_owner_only", 100, -98_000, Z, OwnershipGameTests::listEditsOwnerOnly);
        M3aArena.register(event, "ownership_blacklisted_desk", 100, -100_000, Z, OwnershipGameTests::blacklistedDesk);
        M3aArena.register(event, "ownership_access_view", 100, -102_000, Z, OwnershipGameTests::accessView);
        M3aArena.register(event, "ownership_list_owner_column", 100, -104_000, Z, OwnershipGameTests::listOwnerColumn);
        M3aArena.register(event, "ownership_players_card_hidden", 100, -106_000, Z, OwnershipGameTests::playersCardHidden);
        M3aArena.register(event, "ownership_abandon_open", 100, -108_000, Z, OwnershipGameTests::abandonOpen);
        M3aArena.register(event, "ownership_abandon_whitelist", 100, -110_000, Z, OwnershipGameTests::abandonWhitelist);
        M3aArena.register(event, "ownership_abandon_refused_and_packet", 100, -112_000, Z, OwnershipGameTests::abandonRefusedAndPacket);
        M3aArena.register(event, "ownership_dissolve_rules", 100, -114_000, Z, OwnershipGameTests::dissolveRules);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static BlockPos board(M3aArena a, Settlement s, BlockPos pos) {
        a.level.setBlock(pos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), pos, s.id());
        a.onRelease(() -> a.level.removeBlock(pos, false));
        return pos;
    }

    private static ServerPlayer player(M3aArena a, BlockPos near, boolean rank, GameType mode, List<CustomPacketPayload> inbox) {
        ServerPlayer p;
        if (mode == GameType.SURVIVAL) {
            // The in-level mock is always creative (pays and is checked as creative); only the free one can be a survival player.
            p = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
            p.setPos(near.getX() + 1.5, near.getY(), near.getZ() + 0.5);
            if (rank) a.data().updateStanding(p.getUUID(), s -> s.withCommander(true));
        } else {
            p = a.player(near, rank);
            p.setGameMode(mode);
        }
        p.getInventory().clearContent();
        if (inbox != null) GarrisonNetwork.intercept(p.getUUID(), inbox::add);
        return p;
    }

    private static void give(ServerPlayer p, int emeralds) {
        if (emeralds > 0) p.getInventory().add(new ItemStack(Items.EMERALD, emeralds));
    }

    private static void own(M3aArena a, Settlement s, UUID owner) {
        a.data().setAccess(s.id(), a.data().access(s.id()).withOwner(Optional.of(owner)));
    }

    private static SettlementAccess access(M3aArena a, Settlement s) {
        return a.data().access(s.id());
    }

    private static String key(Component message) {
        return message != null && message.getContents() instanceof TranslatableContents t ? t.getKey() : "?";
    }

    private static String refusal(io.github.linusx1402.garrison.command.GuardOrders.Result r) {
        return r.success() ? "ok" : key(r.refusal());
    }

    private static String lastResult(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) {
            if (inbox.get(i) instanceof ActionResultPayload r) return r.success() ? "ok" : key(r.message());
        }
        return "none";
    }

    private static BoardViewPayload lastView(List<CustomPacketPayload> inbox) {
        for (int i = inbox.size() - 1; i >= 0; i--) if (inbox.get(i) instanceof BoardViewPayload v) return v;
        return null;
    }

    private static boolean sawClose(List<CustomPacketPayload> inbox) {
        return inbox.stream().anyMatch(p -> p instanceof BoardClosedPayload);
    }

    /** A player the world knows by name only (offline): a standing with a last known name, optionally the rank. */
    private static UUID known(M3aArena a, String name, boolean rank) {
        UUID id = UUID.randomUUID();
        a.data().updateStanding(id, s -> s.withLastKnownName(name).withCommander(rank));
        return id;
    }

    // ---- claim ----------------------------------------------------------------------------------------------

    private static void claimRules(M3aArena a) {
        int price = GarrisonConfig.CLAIM_PRICE.get();
        int limit = GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos near = a.ground(1, 1);

        ServerPlayer noRank = player(a, near, false, GameType.SURVIVAL, null);
        give(noRank, price + 5);
        a.check((KEY + "claim_no_rank").equals(refusal(OwnershipService.claim(noRank, s))), "no rank is refused");
        a.check(access(a, s).owner().isEmpty() && Recruiting.emeralds(noRank) == price + 5, "no rank: still unowned and unpaid");
        a.check(OwnershipService.claimState(noRank, s.id()) == ClaimState.NO_RANK, "claim state NO_RANK");

        ServerPlayer poor = player(a, near, true, GameType.SURVIVAL, null);
        give(poor, price - 1);
        a.check((KEY + "claim_emeralds").equals(refusal(OwnershipService.claim(poor, s))), "too few emeralds are refused");
        a.check(access(a, s).owner().isEmpty() && Recruiting.emeralds(poor) == price - 1, "too few: unowned and nothing taken");
        a.check(OwnershipService.claimState(poor, s.id()) == ClaimState.NO_EMERALDS, "claim state NO_EMERALDS");

        ServerPlayer first = player(a, near, true, GameType.SURVIVAL, null);
        give(first, price + 5);
        a.check(OwnershipService.claimState(first, s.id()) == ClaimState.OK, "claim state OK");
        a.check(OwnershipService.claim(first, s).success(), "a commander with the price claims");
        a.check(access(a, s).owner().equals(Optional.of(first.getUUID())), "the claimer owns it");
        a.check(Recruiting.emeralds(first) == 5, "exactly the price was taken: " + Recruiting.emeralds(first));

        // A second claimer is refused and pays nothing, as is the owner claiming again.
        ServerPlayer second = player(a, near, true, GameType.SURVIVAL, null);
        give(second, price + 5);
        a.check((KEY + "claim_owned").equals(refusal(OwnershipService.claim(second, s))), "a second claim is refused");
        a.check(Recruiting.emeralds(second) == price + 5 && access(a, s).owner().equals(Optional.of(first.getUUID())), "unpaid, owner unchanged");
        a.check(OwnershipService.claimState(second, s.id()) == ClaimState.OWNED, "claim state OWNED");
        give(first, price);
        a.check(!OwnershipService.claim(first, s).success() && Recruiting.emeralds(first) == price + 5, "the owner cannot pay twice");

        // The limit counts every owned settlement and refuses before anything is taken.
        ServerPlayer rich = player(a, near, true, GameType.SURVIVAL, null);
        give(rich, price + 5);
        for (int i = 0; i < limit; i++) own(a, settlement(a, a.ground(200 + 200 * i, 200)), rich.getUUID());
        Settlement fresh = settlement(a, a.ground(0, 400));
        a.check((KEY + "claim_limit").equals(refusal(OwnershipService.claim(rich, fresh))), "at the limit a claim is refused");
        a.check(access(a, fresh).owner().isEmpty() && Recruiting.emeralds(rich) == price + 5, "at the limit: nothing taken");
        a.check(OwnershipService.claimState(rich, fresh.id()) == ClaimState.LIMIT, "claim state LIMIT");
        a.finish();
    }

    private static void claimCreativeAndPacket(M3aArena a) {
        int price = GarrisonConfig.CLAIM_PRICE.get();
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        List<CustomPacketPayload> inbox = new ArrayList<>();
        ServerPlayer creative = player(a, a.ground(1, 1), true, GameType.CREATIVE, inbox);
        a.check(OwnershipService.price(creative) == 0 && OwnershipService.claimState(creative, s.id()) == ClaimState.OK, "creative pays nothing");

        // Through the packet: the answer is a fresh view that names the owner and no longer offers a claim.
        ServerHandlers.onBoardAction(creative, new BoardActionPayload(boardPos, new BoardAction.Claim()));
        a.check("ok".equals(lastResult(inbox)), "the claim packet succeeds: " + lastResult(inbox));
        a.check(access(a, s).owner().equals(Optional.of(creative.getUUID())) && Recruiting.emeralds(creative) == 0, "owned, nothing taken");
        BoardViewPayload view = lastView(inbox);
        a.check(view != null && view.snapshot().access().viewerIsOwner() && view.snapshot().access().claim() == ClaimState.OWNED
                && view.snapshot().access().price() == 0, "the view shows the owner");

        // A stranger's packet is refused and changes nothing.
        List<CustomPacketPayload> inbox2 = new ArrayList<>();
        ServerPlayer late = player(a, a.ground(2, 1), true, GameType.SURVIVAL, inbox2);
        give(late, price);
        ServerHandlers.onBoardAction(late, new BoardActionPayload(boardPos, new BoardAction.Claim()));
        a.check((KEY + "claim_owned").equals(lastResult(inbox2)) && Recruiting.emeralds(late) == price, "a late claim packet is refused and unpaid");
        a.finish();
    }

    // ---- transfer -------------------------------------------------------------------------------------------

    private static void transfer(M3aArena a) {
        int limit = GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        own(a, s, owner.getUUID());
        UUID heir = known(a, "HeirT", true);
        UUID stranger = known(a, "StrangerT", true);
        UUID noRank = known(a, "PlainT", false);
        UUID full = known(a, "FullT", true);
        for (UUID id : new UUID[] {heir, noRank, full}) a.data().setAccess(s.id(), access(a, s).withWhitelisted(id));
        for (int i = 0; i < limit; i++) own(a, settlement(a, a.ground(200 + 200 * i, 200)), full);

        a.check((KEY + "transfer_not_whitelisted").equals(refusal(OwnershipService.transfer(owner, s, stranger))), "not whitelisted is refused");
        a.check((KEY + "transfer_no_rank").equals(refusal(OwnershipService.transfer(owner, s, noRank))), "without the rank is refused");
        a.check((KEY + "transfer_limit").equals(refusal(OwnershipService.transfer(owner, s, full))), "at the limit is refused");
        a.check(access(a, s).owner().equals(Optional.of(owner.getUUID())), "refusals change nothing");

        ServerPlayer manager = player(a, a.ground(2, 1), true, GameType.SURVIVAL, null);
        a.data().setAccess(s.id(), access(a, s).withWhitelisted(manager.getUUID()));
        a.check((KEY + "only_owner").equals(refusal(OwnershipService.transfer(manager, s, heir))), "a whitelisted manager cannot transfer");
        a.check(access(a, s).owner().equals(Optional.of(owner.getUUID())), "still the owner's");

        a.check(OwnershipService.transfer(owner, s, heir).success(), "owner hands over to an offline whitelisted commander");
        SettlementAccess after = access(a, s);
        a.check(after.owner().equals(Optional.of(heir)), "the heir owns it");
        a.check(!after.whitelist().contains(heir) && after.whitelist().contains(owner.getUUID()), "heir left the whitelist, old owner joined it");
        a.check(a.data().ownedCount(heir) == 1 && a.data().ownedCount(owner.getUUID()) == 0, "owned counts follow");
        a.check((KEY + "only_owner").equals(refusal(OwnershipService.transfer(owner, s, manager.getUUID()))), "the old owner may not transfer again");
        a.check(a.data().ownedCount(owner.getUUID()) == 0, "and the old owner can claim or found again (count freed)");
        a.finish();
    }

    // ---- lists ----------------------------------------------------------------------------------------------

    private static void lists(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        a.data().updateStanding(owner.getUUID(), st -> st.withLastKnownName("BossL"));
        UUID ghost = known(a, "GhostL", false);
        UUID twinA = known(a, "TwinL", false);
        UUID twinB = known(a, "TwinL", false);

        // Unowned settlements have no lists.
        a.check((KEY + "not_owned").equals(refusal(OwnershipService.addToList(owner, s, "GhostL", false))), "an unowned settlement has no lists");
        a.check((KEY + "not_owned").equals(refusal(OwnershipService.removeFromList(owner, s, ghost, false))), "nor can they be edited");
        own(a, s, owner.getUUID());

        a.check(OwnershipService.addToList(owner, s, "ghostL", false).success(), "an offline known name goes on the whitelist (any case)");
        a.check(access(a, s).whitelist().contains(ghost), "whitelisted");
        a.check((KEY + "already").equals(refusal(OwnershipService.addToList(owner, s, "GhostL", false))), "twice is refused");
        a.check((KEY + "unknown_player").equals(refusal(OwnershipService.addToList(owner, s, "Nobody", false))), "an unknown name is refused");
        a.check((KEY + "bad_name").equals(refusal(OwnershipService.addToList(owner, s, "  ", false))), "a blank name is refused");
        a.check((KEY + "ambiguous").equals(refusal(OwnershipService.addToList(owner, s, "TwinL", true))), "an ambiguous name is refused");
        a.check((KEY + "self").equals(refusal(OwnershipService.addToList(owner, s, "BossL", true))), "the owner cannot list themselves");
        a.check(access(a, s).blacklist().isEmpty() && access(a, s).whitelist().size() == 1, "refusals changed nothing");

        // Adding to one list removes from the other, both ways.
        a.check(OwnershipService.addToList(owner, s, "GhostL", true).success(), "blacklisting a whitelisted player works");
        a.check(access(a, s).blacklist().contains(ghost) && !access(a, s).whitelist().contains(ghost), "moved to the blacklist");
        a.check(OwnershipService.addToList(owner, s, "GhostL", false).success() && access(a, s).whitelist().contains(ghost)
                && !access(a, s).blacklist().contains(ghost), "and back to the whitelist");

        // Removing.
        a.check((KEY + "not_listed").equals(refusal(OwnershipService.removeFromList(owner, s, ghost, true))), "removing from the wrong list is refused");
        a.check(OwnershipService.removeFromList(owner, s, ghost, false).success() && !access(a, s).whitelist().contains(ghost), "removal works");

        // The cap: a full list refuses (the model returns the same object, the service says why).
        List<UUID> fill = new ArrayList<>();
        for (int i = 0; i < NetLimits.TRUSTED_PLAYERS; i++) fill.add(UUID.randomUUID());
        SettlementAccess filled = access(a, s);
        for (UUID id : fill) filled = filled.withWhitelisted(id);
        a.data().setAccess(s.id(), filled);
        a.check((KEY + "full").equals(refusal(OwnershipService.addToList(owner, s, "GhostL", false))), "a full whitelist refuses");
        a.check(!access(a, s).whitelist().contains(ghost) && access(a, s).whitelist().size() == NetLimits.TRUSTED_PLAYERS, "and stays as it was");
        a.check(OwnershipService.addToList(owner, s, "GhostL", true).success(), "the other list is separate");
        a.check(twinA != null && twinB != null, "twins exist");
        a.finish();
    }

    private static void listEditsOwnerOnly(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        ServerPlayer manager = player(a, a.ground(2, 1), true, GameType.SURVIVAL, null);
        ServerPlayer stranger = player(a, a.ground(3, 1), true, GameType.SURVIVAL, null);
        UUID ghost = known(a, "GhostE", false);
        UUID banned = known(a, "BannedE", false);
        own(a, s, owner.getUUID());
        a.data().setAccess(s.id(), access(a, s).withWhitelisted(manager.getUUID()).withBlacklisted(banned));
        SettlementAccess before = access(a, s);

        for (ServerPlayer p : new ServerPlayer[] {manager, stranger}) {
            a.check((KEY + "only_owner").equals(refusal(OwnershipService.addToList(p, s, "GhostE", false))), "add to whitelist: owner only");
            a.check((KEY + "only_owner").equals(refusal(OwnershipService.addToList(p, s, "GhostE", true))), "add to blacklist: owner only");
            a.check((KEY + "only_owner").equals(refusal(OwnershipService.removeFromList(p, s, banned, true))), "remove from blacklist: owner only");
            a.check((KEY + "only_owner").equals(refusal(OwnershipService.removeFromList(p, s, manager.getUUID(), false))), "remove from whitelist: owner only");
        }
        a.check(access(a, s).equals(before) && !access(a, s).whitelist().contains(ghost), "the lists are untouched");

        // The same through the board packet: a manager's edit is refused.
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        List<CustomPacketPayload> inbox = new ArrayList<>();
        GarrisonNetwork.intercept(manager.getUUID(), inbox::add);
        ServerHandlers.onBoardAction(manager, new BoardActionPayload(boardPos, new BoardAction.ListAdd("GhostE", true)));
        a.check((KEY + "only_owner").equals(lastResult(inbox)) && access(a, s).equals(before), "a manager's packet is refused");
        a.finish();
    }

    // ---- blacklisted desk -----------------------------------------------------------------------------------

    private static void blacklistedDesk(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        List<CustomPacketPayload> ownerBox = new ArrayList<>();
        List<CustomPacketPayload> box = new ArrayList<>();
        ServerPlayer owner = player(a, a.ground(1, 1), true, GameType.CREATIVE, ownerBox);
        ServerPlayer banned = player(a, a.ground(2, 1), true, GameType.CREATIVE, box);
        a.data().updateStanding(banned.getUUID(), st -> st.withLastKnownName("BannedD"));
        own(a, s, owner.getUUID());

        // Before: the desk works and is tracked as open.
        ServerHandlers.openBoard(banned, boardPos);
        a.check(lastView(box) != null && lastView(box).open(), "an ordinary player opens the desk");

        // Blacklisting closes the open desk at once.
        box.clear();
        ServerHandlers.onBoardAction(owner, new BoardActionPayload(boardPos, new BoardAction.ListAdd("BannedD", true)));
        a.check("ok".equals(lastResult(ownerBox)) && access(a, s).blacklist().contains(banned.getUUID()), "the owner blacklists them: " + lastResult(ownerBox));
        a.check(sawClose(box), "their open desk was closed");

        // Every desk path is refused.
        String refused = NET + "blacklisted";
        box.clear();
        ServerHandlers.openBoard(banned, boardPos);
        a.check(refused.equals(lastResult(box)) && lastView(box) == null, "open is refused");
        for (BoardAction action : List.of(new BoardAction.Refresh(), new BoardAction.CreateTerritory("North"), new BoardAction.MoveIn(1),
                new BoardAction.AddTrust("GhostD"), new BoardAction.Claim(), new BoardAction.ListAdd("GhostD", false))) {
            box.clear();
            ServerHandlers.onBoardAction(banned, new BoardActionPayload(boardPos, action));
            a.check(refused.equals(lastResult(box)) && lastView(box) == null, action.getClass().getSimpleName() + " is refused");
        }
        box.clear();
        ServerHandlers.onPromptAnswer(banned, new BoardPromptAnswerPayload(boardPos, Optional.empty(), false, "Mine"));
        a.check(refused.equals(lastResult(box)) && lastView(box) == null, "a prompt answer on a bound desk is refused");
        box.clear();
        ServerHandlers.onPersonalAction(banned, new PersonalActionPayload(new PersonalAction.MoveIn(UUID.randomUUID(), boardPos)));
        a.check(refused.equals(lastResult(box)), "moving a guard in through the personal screen is refused: " + lastResult(box));
        a.check(access(a, s).owner().equals(Optional.of(owner.getUUID())) && a.data().territoriesOf(s.id()).isEmpty(), "nothing changed");

        // Taken off the list they can use it again.
        a.check(OwnershipService.removeFromList(owner, s, banned.getUUID(), true).success(), "removed from the blacklist");
        box.clear();
        ServerHandlers.openBoard(banned, boardPos);
        a.check(lastView(box) != null, "the desk opens again");
        a.finish();
    }

    // ---- access view ----------------------------------------------------------------------------------------

    private static void accessView(M3aArena a) {
        int limit = GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        ServerPlayer manager = player(a, a.ground(2, 1), true, GameType.SURVIVAL, null);
        ServerPlayer stranger = player(a, a.ground(3, 1), true, GameType.SURVIVAL, null);
        a.data().updateStanding(owner.getUUID(), st -> st.withLastKnownName("BossV"));
        UUID heir = known(a, "HeirV", true);
        UUID plain = known(a, "PlainV", false);
        UUID banned = known(a, "BannedV", false);

        AccessView open = SnapshotFactory.board(stranger, a.level, s).access();
        a.check(open.ownerName().isEmpty() && !open.viewerIsOwner() && open.whitelist().isEmpty() && open.claim() == ClaimState.NO_EMERALDS, "unowned: no owner, no lists, claim state for the viewer");
        a.check(open.viewerManages(), "unowned: a commander manages");

        own(a, s, owner.getUUID());
        a.data().setAccess(s.id(), access(a, s).withWhitelisted(manager.getUUID()).withWhitelisted(heir).withWhitelisted(plain).withBlacklisted(banned));
        AccessView mine = SnapshotFactory.board(owner, a.level, s).access();
        a.check("BossV".equals(mine.ownerName()) && mine.viewerIsOwner() && mine.viewerManages() && mine.mayRename(), "owner view");
        a.check(mine.claim() == ClaimState.OWNED, "owned: no claim");
        a.check(mine.whitelist().size() == 3 && mine.blacklist().size() == 1 && "BannedV".equals(mine.blacklist().get(0).name()), "owner sees both lists with names");
        a.check(mine.transferTargets().stream().anyMatch(e -> e.player().equals(heir)) && mine.transferTargets().stream().noneMatch(e -> e.player().equals(plain)),
                "transfer targets are whitelisted commanders below the limit");
        for (int i = 0; i < limit; i++) own(a, settlement(a, a.ground(200 + 200 * i, 200)), heir);
        a.check(SnapshotFactory.board(owner, a.level, s).access().transferTargets().stream().noneMatch(e -> e.player().equals(heir)), "a target at the limit drops out");

        AccessView manager1 = SnapshotFactory.board(manager, a.level, s).access();
        a.check(manager1.viewerManages() && !manager1.viewerIsOwner() && !manager1.mayRename() && manager1.whitelist().size() == 3
                && manager1.addable().isEmpty() && manager1.transferTargets().isEmpty(), "a whitelisted player manages and reads the lists, nothing more");
        AccessView outsider = SnapshotFactory.board(stranger, a.level, s).access();
        a.check(!outsider.viewerManages() && outsider.whitelist().isEmpty() && outsider.blacklist().isEmpty() && "BossV".equals(outsider.ownerName()),
                "a stranger sees the owner only");

        // Removing a manager from the whitelist changes what their next view says.
        a.check(OwnershipService.removeFromList(owner, s, manager.getUUID(), false).success(), "whitelist removal");
        a.check(!SnapshotFactory.board(manager, a.level, s).access().viewerManages(), "their views no longer say they manage");
        a.finish();
    }

    /** The owner column of `/garrison settlement list`: the owner's last known name, the UUID text without one, "nobody" without an owner. */
    private static void listOwnerColumn(M3aArena a) {
        Settlement owned = settlement(a, a.ground(0, 0));
        Settlement unowned = settlement(a, a.ground(40, 0));
        a.data().setCustomName(owned.id(), "OwnedColumnTown");
        a.data().setCustomName(unowned.id(), "OpenColumnTown");
        own(a, owned, known(a, "ColumnBoss", true));

        List<Component> output = new ArrayList<>();
        CommandSourceStack console = a.level.getServer().createCommandSourceStack().withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        }).withLevel(a.level);

        runList(a, console);
        Component ownedOwner = ownerArgOf(output, "OwnedColumnTown");
        Component unownedOwner = ownerArgOf(output, "OpenColumnTown");
        a.check(ownedOwner != null && "ColumnBoss".equals(ownedOwner.getString()), "owned entry names its owner: " + ownedOwner);
        a.check(unownedOwner != null && "commands.guardvillagersgarrison.settlement.owner.none".equals(key(unownedOwner)), "unowned entry says nobody: " + unownedOwner);

        UUID nameless = UUID.randomUUID();
        own(a, unowned, nameless);
        output.clear();
        runList(a, console);
        Component fallback = ownerArgOf(output, "OpenColumnTown");
        a.check(fallback != null && nameless.toString().equals(fallback.getString()), "an owner without a known name shows the UUID: " + fallback);
        a.finish();
    }

    private static void runList(M3aArena a, CommandSourceStack console) {
        try {
            a.level.getServer().getCommands().parseBox().parse("garrison settlement list", ParseContext.of(console)).unpack()
                    .executeAll(console, (context, success, result) -> {});
        } catch (CommandSyntaxException e) {
            a.check(false, "list command failed: " + e.getMessage());
        }
    }

    /** The owner argument (index 8) of the list entry whose name argument (index 0) contains the given text. */
    private static Component ownerArgOf(List<Component> output, String name) {
        for (Component line : output) {
            if (!(line.getContents() instanceof TranslatableContents t) || !t.getKey().endsWith("settlement.list.entry") || t.getArgs().length <= 8) continue;
            Object first = t.getArgs()[0];
            if (!(first instanceof Component c ? c.getString() : String.valueOf(first)).contains(name)) continue;
            return t.getArgs()[8] instanceof Component c ? c : Component.literal(String.valueOf(t.getArgs()[8]));
        }
        return null;
    }

    /** The Players card is hidden for an unowned settlement: the snapshot the server sends decides it, the client rule reads it. */
    private static void playersCardHidden(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer viewer = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        ClaimState open = SnapshotFactory.board(viewer, a.level, s).access().claim();
        a.check(open != ClaimState.OWNED && !ClaimState.hasPlayersPage(open), "unowned: no Players page, claim " + open);

        own(a, s, viewer.getUUID());
        ClaimState mine = SnapshotFactory.board(viewer, a.level, s).access().claim();
        a.check(mine == ClaimState.OWNED && ClaimState.hasPlayersPage(mine), "owned: Players page, claim " + mine);
        a.finish();
    }

    // ---- abandon --------------------------------------------------------------------------------------------

    private static Settlement kindOf(M3aArena a, SettlementKind kind, BlockPos centre) {
        Settlement s = a.data().registerSettlement(kind, a.level.dimension(), centre);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    /** No whitelist: abandoning leaves an open settlement (blacklist cleared) that a stranger with the rank claims for the price. */
    private static void abandonOpen(M3aArena a) {
        int price = GarrisonConfig.CLAIM_PRICE.get();
        int i = 0;
        for (SettlementKind kind : SettlementKind.values()) {
            Settlement s = kindOf(a, kind, a.ground(300 * i++, 0));
            BlockPos near = a.ground(300 * (i - 1) + 1, 1);
            ServerPlayer owner = player(a, near, true, GameType.SURVIVAL, null);
            ServerPlayer stranger = player(a, near, true, GameType.SURVIVAL, null);
            UUID banned = known(a, "Banned" + kind.ordinal(), false);
            own(a, s, owner.getUUID());
            a.data().setAccess(s.id(), access(a, s).withBlacklisted(banned));
            String name = a.data().name(s.id());
            a.check(OwnershipService.abandon(owner, s).success(), kind + ": the owner abandons");
            a.check(access(a, s).equals(SettlementAccess.NONE), kind + ": no owner, both lists empty: " + access(a, s));
            a.check(a.data().settlement(s.id()).isPresent() && name.equals(a.data().name(s.id())), kind + ": the settlement and its name stay");
            give(stranger, price + 3);
            a.check(OwnershipService.claimState(stranger, s.id()) == ClaimState.OK, kind + ": a stranger with the rank may claim");
            a.check(OwnershipService.claim(stranger, s).success() && Recruiting.emeralds(stranger) == 3, kind + ": claim pays the normal price");
            a.check(access(a, s).owner().equals(Optional.of(stranger.getUUID())), kind + ": the claimer owns it");
            a.check((KEY + "not_owned").equals(refusal(OwnershipService.abandon(owner, s))) || (KEY + "only_owner").equals(refusal(OwnershipService.abandon(owner, s))),
                    kind + ": the former owner can't abandon it again");
        }
        a.finish();
    }

    /** With a whitelist: only those players manage and claim, the lists stay, the claimer leaves the whitelist. */
    private static void abandonWhitelist(M3aArena a) {
        int price = GarrisonConfig.CLAIM_PRICE.get();
        int i = 0;
        for (SettlementKind kind : SettlementKind.values()) {
            Settlement s = kindOf(a, kind, a.ground(300 * i++, 0));
            BlockPos near = a.ground(300 * (i - 1) + 1, 1);
            ServerPlayer owner = player(a, near, true, GameType.SURVIVAL, null);
            ServerPlayer listed = player(a, near, true, GameType.SURVIVAL, null);
            ServerPlayer stranger = player(a, near, true, GameType.SURVIVAL, null);
            UUID banned = known(a, "Banned" + kind.ordinal(), false);
            own(a, s, owner.getUUID());
            a.data().setAccess(s.id(), access(a, s).withWhitelisted(listed.getUUID()).withBlacklisted(banned));
            a.check(OwnershipService.abandon(owner, s).success(), kind + ": abandoned");
            SettlementAccess left = access(a, s);
            a.check(left.owner().isEmpty() && left.whitelist().contains(listed.getUUID()) && left.blacklist().contains(banned),
                    kind + ": no owner, both lists stay: " + left);
            a.check(a.data().settlement(s.id()).isPresent(), kind + ": settlement stays");
            a.check(Authority.manages(listed, s.id()) && !Authority.manages(stranger, s.id()) && !Authority.manages(owner, s.id()),
                    kind + ": only the whitelisted player manages, not a ranked stranger or the former owner");
            a.check(!Authority.mayUseGuardSlots(stranger, s.id()) && Authority.mayUseGuardSlots(listed, s.id()), kind + ": guard slots follow the whitelist");
            give(stranger, price + 3);
            a.check(OwnershipService.claimState(stranger, s.id()) == ClaimState.WHITELIST_ONLY, kind + ": stranger state WHITELIST_ONLY");
            a.check((KEY + "claim_whitelist_only").equals(refusal(OwnershipService.claim(stranger, s))) && Recruiting.emeralds(stranger) == price + 3,
                    kind + ": stranger's claim is refused and unpaid");
            a.check(access(a, s).owner().isEmpty(), kind + ": still unowned");
            give(listed, price + 3);
            a.check(OwnershipService.claimState(listed, s.id()) == ClaimState.OK, kind + ": the whitelisted player may claim");
            a.check(OwnershipService.claim(listed, s).success() && Recruiting.emeralds(listed) == 3, kind + ": claims at the normal price");
            SettlementAccess claimed = access(a, s);
            a.check(claimed.owner().equals(Optional.of(listed.getUUID())) && !claimed.whitelist().contains(listed.getUUID())
                    && claimed.blacklist().contains(banned), kind + ": claimer owns it, left the whitelist, blacklist stays: " + claimed);
        }
        a.finish();
    }

    /** Non-owners are refused; the board action does the same and the answer shows the new state. */
    private static void abandonRefusedAndPacket(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer owner = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        ServerPlayer other = player(a, a.ground(1, 1), true, GameType.SURVIVAL, null);
        List<CustomPacketPayload> ownerBox = new ArrayList<>();
        List<CustomPacketPayload> otherBox = new ArrayList<>();
        GarrisonNetwork.intercept(owner.getUUID(), ownerBox::add);
        GarrisonNetwork.intercept(other.getUUID(), otherBox::add);
        own(a, s, owner.getUUID());
        a.data().setAccess(s.id(), access(a, s).withWhitelisted(other.getUUID()));
        a.check((KEY + "only_owner").equals(refusal(OwnershipService.abandon(other, s))), "a whitelisted player cannot abandon");
        ServerHandlers.onBoardAction(other, new BoardActionPayload(boardPos, new BoardAction.Abandon()));
        a.check((KEY + "only_owner").equals(lastResult(otherBox)) && access(a, s).owner().equals(Optional.of(owner.getUUID())),
                "the packet of a non-owner is refused: " + lastResult(otherBox));
        ServerHandlers.onBoardAction(owner, new BoardActionPayload(boardPos, new BoardAction.Abandon()));
        a.check("ok".equals(lastResult(ownerBox)) && access(a, s).owner().isEmpty(), "the owner's packet abandons: " + lastResult(ownerBox));
        BoardViewPayload view = lastView(ownerBox);
        a.check(view != null && view.snapshot().access().claim() == ClaimState.WHITELIST_ONLY && !view.snapshot().access().viewerIsOwner(),
                "the answer shows the former owner as a stranger of an abandoned settlement");
        ServerHandlers.onBoardAction(owner, new BoardActionPayload(boardPos, new BoardAction.Abandon()));
        a.check(!"ok".equals(lastResult(ownerBox)), "abandoning twice is refused");
        a.finish();
    }

    // ---- dissolve -------------------------------------------------------------------------------------------

    private static final String S = "message.guardvillagersgarrison.settlement.";

    /** Tries the board's dissolve as {@code p}; "ok" or the refusal key. A successful dissolve removes the settlement. */
    private static String dissolve(ServerPlayer p, Settlement s) {
        return refusal(io.github.linusx1402.garrison.command.SettlementService.dissolve(p, s, s.id(), d -> { }));
    }

    /**
     * Who may dissolve from the desk: the owner only when owned; unowned village: commander rank; unowned with a whitelist:
     * only whitelisted players with rank and room; unowned player settlement: nobody (claim it first).
     */
    private static void dissolveRules(M3aArena a) {
        int n = 0;
        BlockPos near = a.ground(1, 1);
        ServerPlayer ranked = player(a, near, true, GameType.SURVIVAL, null);
        ServerPlayer plain = player(a, near, false, GameType.SURVIVAL, null);
        ServerPlayer listed = player(a, near, true, GameType.SURVIVAL, null);
        ServerPlayer listedNoRank = player(a, near, false, GameType.SURVIVAL, null);

        Settlement village = kindOf(a, SettlementKind.VILLAGE, a.ground(300 * n++, 0));
        a.check((S + "dissolve_needs_rank").equals(dissolve(plain, village)) && a.data().settlement(village.id()).isPresent(), "unowned village: no rank, refused");
        a.check("ok".equals(dissolve(ranked, village)) && a.data().settlement(village.id()).isEmpty(), "unowned village: a commander dissolves it");

        Settlement listedVillage = kindOf(a, SettlementKind.VILLAGE, a.ground(300 * n++, 0));
        a.data().setAccess(listedVillage.id(), new SettlementAccess(Optional.empty(), new java.util.LinkedHashSet<>(List.of(listed.getUUID(), listedNoRank.getUUID())), java.util.Set.of()));
        a.check((S + "dissolve_only_whitelisted").equals(dissolve(ranked, listedVillage)), "village with whitelist: a commander who is not listed is refused");
        a.check((S + "dissolve_only_whitelisted").equals(dissolve(listedNoRank, listedVillage)), "village with whitelist: listed without rank is refused");
        int limit = GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get();
        for (int i = 0; i < limit; i++) own(a, kindOf(a, SettlementKind.BOARD, a.ground(300 * n++, 0)), listed.getUUID());
        a.check((S + "dissolve_only_whitelisted").equals(dissolve(listed, listedVillage)), "village with whitelist: listed with rank but no room is refused");
        a.data().settlements().stream().filter(s -> a.data().access(s.id()).owner().equals(Optional.of(listed.getUUID())))
                .findFirst().ifPresent(s -> a.data().removeSettlement(s.id()));
        a.check("ok".equals(dissolve(listed, listedVillage)) && a.data().settlement(listedVillage.id()).isEmpty(), "village with whitelist: listed, rank and room dissolve it");

        Settlement board = kindOf(a, SettlementKind.BOARD, a.ground(300 * n++, 0));
        a.check((S + "dissolve_claim_first").equals(dissolve(ranked, board)) && a.data().settlement(board.id()).isPresent(), "unowned player settlement: claim it first");
        Settlement listedBoard = kindOf(a, SettlementKind.BOARD, a.ground(300 * n++, 0));
        a.data().setAccess(listedBoard.id(), new SettlementAccess(Optional.empty(), new java.util.LinkedHashSet<>(List.of(listedNoRank.getUUID(), listed.getUUID())), java.util.Set.of()));
        a.check((S + "dissolve_only_whitelisted").equals(dissolve(ranked, listedBoard)), "player settlement with whitelist: a stranger is refused");

        Settlement mine = kindOf(a, SettlementKind.BOARD, a.ground(300 * n++, 0));
        own(a, mine, ranked.getUUID());
        a.data().setAccess(mine.id(), access(a, mine).withWhitelisted(listed.getUUID()));
        a.check((S + "dissolve_only_owner").equals(dissolve(listed, mine)) && (S + "dissolve_only_owner").equals(dissolve(plain, mine)), "owned: only the owner");
        a.check("ok".equals(dissolve(ranked, mine)) && a.data().settlement(mine.id()).isEmpty(), "owned: the owner dissolves it");
        a.finish();
    }
}
