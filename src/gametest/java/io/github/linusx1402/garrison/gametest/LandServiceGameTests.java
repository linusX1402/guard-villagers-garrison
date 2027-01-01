package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.LandService;
import io.github.linusx1402.garrison.command.LandService.LandResult;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.LandSnapshots;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.rules.LandRules.LandBatch;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.settlement.Caps;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Claiming, releasing and upgrading through {@link LandService}. The arenas are not chunk aligned, so every chunk below is
 * computed from the settlement's centre chunk, and the desk stands on the centre block (so in the centre chunk).
 * Land is set with {@link TestLand}: the settlement owns the 3x3 chunks around its centre unless a test says otherwise.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class LandServiceGameTests {
    private static final int Z = -800_000;

    private LandServiceGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        String[] names = {"claim_ok", "claim_not_connected", "claim_in_padding", "release_blocked_by_area", "release_centre",
                "batch_atomic", "non_manager_refused", "unowned_refused", "upgrade_needs_reputation",
                "upgrade_takes_cost_and_raises_cap", "upgrade_creative_free", "upgrade_castle_refused", "over_limit_release_not_claim",
                "release_second_desk_refused", "upgrade_pending_refused"};
        List<java.util.function.Consumer<M3aArena>> bodies = List.of(LandServiceGameTests::claimOk, LandServiceGameTests::claimNotConnected,
                LandServiceGameTests::claimInPadding, LandServiceGameTests::releaseBlockedByArea, LandServiceGameTests::releaseCentre,
                LandServiceGameTests::batchAtomic, LandServiceGameTests::nonManagerRefused, LandServiceGameTests::unownedRefused,
                LandServiceGameTests::upgradeNeedsReputation, LandServiceGameTests::upgradeTakesCost, LandServiceGameTests::upgradeCreative,
                LandServiceGameTests::upgradeCastle, LandServiceGameTests::overLimit,
                LandServiceGameTests::releaseSecondDesk, LandServiceGameTests::upgradePending);
        for (int i = 0; i < names.length; i++) {
            M3aArena.register(event, "land_service_" + names[i], 100, -800_000 - 2_000 * i, Z, bodies.get(i));
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    /** A settlement with a desk on its centre block and land of radius 1 (3x3 chunks). */
    private record Fx(M3aArena a, Settlement s, BlockPos board, ChunkPos cc) {
        GarrisonData data() {
            return a.data();
        }

        SettlementLand land() {
            return data().land(s.id()).orElseThrow();
        }

        ChunkPos at(int dx, int dz) {
            return new ChunkPos(cc.x() + dx, cc.z() + dz);
        }
    }

    private static Fx fixture(M3aArena a) {
        BlockPos centre = a.ground(0, 0);
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        TestLand.give(a.data(), s, 1);
        a.level.setBlock(centre, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), centre, s.id());
        a.onRelease(() -> a.level.removeBlock(centre, false));
        return new Fx(a, s, centre, LandGeometry.of(centre));
    }

    /** Survival player next to the desk; {@code rank} makes them a commander, and the owner when there is none. */
    private static ServerPlayer survival(Fx f, boolean rank) {
        ServerPlayer p = (ServerPlayer) f.a().helper.makeMockServerPlayer(GameType.SURVIVAL);
        p.setPos(f.board().getX() + 1.5, f.board().getY(), f.board().getZ() + 0.5);
        if (rank) f.data().updateStanding(p.getUUID(), st -> st.withCommander(true));
        if (rank && f.data().access(f.s().id()).owner().isEmpty()) own(f, p.getUUID());
        p.getInventory().clearContent();
        return p;
    }

    /** The in-level mock is always creative. */
    private static ServerPlayer creative(Fx f, boolean rank) {
        ServerPlayer p = f.a().player(f.board(), rank);
        if (rank && f.data().access(f.s().id()).owner().isEmpty()) own(f, p.getUUID());
        p.getInventory().clearContent();
        return p;
    }

    private static void own(Fx f, UUID owner) {
        f.data().setAccess(f.s().id(), f.data().access(f.s().id()).withOwner(Optional.of(owner)));
    }

    private static LandBatch claim(ChunkPos... c) {
        return new LandBatch(Set.of(c), Set.of());
    }

    private static LandBatch release(ChunkPos... c) {
        return new LandBatch(Set.of(), Set.of(c));
    }

    private static void is(M3aArena a, LandResult r, boolean ok, String key) {
        a.check(r.ok() == ok && r.key().equals(key), "expected " + (ok ? "ok " : "refusal ") + key + " but got " + r);
    }

    private static int count(ServerPlayer p, Item item) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
        return n;
    }

    /** The full price of the Hamlet level (default files: 32 emeralds, 64 logs, 64 cobblestone). */
    private static void giveHamletCost(ServerPlayer p) {
        p.getInventory().add(new ItemStack(Items.EMERALD, 32));
        p.getInventory().add(new ItemStack(Items.OAK_LOG, 64));
        p.getInventory().add(new ItemStack(Items.COBBLESTONE, 64));
    }

    private static void enoughReputation(Fx f, ServerPlayer p, SettlementLevel target) {
        double needed = SettlementLevels.spec(target).reputation();
        f.data().updateStanding(p.getUUID(), st -> st.withReputation(needed + 1));
    }

    // ---- claim and release ----------------------------------------------------------------------------------

    private static void claimOk(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = survival(f, true);
        int before = f.land().chunks().size();
        is(a, LandService.apply(p, f.board(), claim(f.at(2, 0))), true, "land.applied");
        a.check(f.land().chunks().size() == before + 1 && f.land().contains(f.at(2, 0)), "the chunk next to the land is ours now");
        a.check(f.land().level() == SettlementLevel.OUTPOST, "the level did not change");
        // And released again.
        is(a, LandService.apply(p, f.board(), release(f.at(2, 0))), true, "land.applied");
        a.check(f.land().chunks().size() == before && !f.land().contains(f.at(2, 0)), "released again");
        a.finish();
    }

    private static void claimNotConnected(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = survival(f, true);
        Set<ChunkPos> before = Set.copyOf(f.land().chunks());
        is(a, LandService.apply(p, f.board(), claim(f.at(4, 0))), false, "land.not_connected");
        a.check(f.land().chunks().equals(before), "nothing changed");
        a.finish();
    }

    private static void claimInPadding(M3aArena a) {
        Fx f = fixture(a);
        // Another settlement with one chunk three east of the centre: chunk +2 is in its padding.
        BlockPos otherCentre = new BlockPos(f.at(3, 0).getMiddleBlockX(), 64, f.at(3, 0).getMiddleBlockZ());
        Settlement other = f.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), otherCentre);
        a.onRelease(() -> f.data().removeSettlement(other.id()));
        TestLand.give(f.data(), other, 0);
        ServerPlayer p = survival(f, true);
        Set<ChunkPos> before = Set.copyOf(f.land().chunks());
        is(a, LandService.apply(p, f.board(), claim(f.at(2, 0))), false, "land.taken");
        a.check(f.land().chunks().equals(before), "nothing changed");
        a.finish();
    }

    private static void releaseBlockedByArea(M3aArena a) {
        Fx f = fixture(a);
        ChunkPos east = f.at(1, 0);
        Territory t = Territory.create(UUID.randomUUID(), "Test", f.s().id()).withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                RectArea.of(east.getMinBlockX() + 2, f.board().getY(), east.getMinBlockZ() + 2,
                        east.getMinBlockX() + 5, f.board().getY() + 3, east.getMinBlockZ() + 5), "Gate")));
        f.data().putTerritory(t);
        ServerPlayer p = survival(f, true);
        LandResult r = LandService.apply(p, f.board(), release(east));
        is(a, r, false, "land.blocked");
        a.check(r.args().equals(List.of("Gate")), "the message names the area: " + r.args());
        a.check(f.land().contains(east), "the chunk is still ours");
        a.finish();
    }

    private static void releaseCentre(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = survival(f, true);
        is(a, LandService.apply(p, f.board(), release(f.cc())), false, "land.centre");
        a.check(f.land().contains(f.cc()), "the centre chunk is still ours");
        a.finish();
    }

    private static void batchAtomic(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = survival(f, true);
        Set<ChunkPos> before = Set.copyOf(f.land().chunks());
        // One good chunk and one that is not connected: nothing at all is applied.
        is(a, LandService.apply(p, f.board(), claim(f.at(2, 0), f.at(9, 9))), false, "land.not_connected");
        a.check(f.land().chunks().equals(before), "the good chunk was not applied either");
        // A good claim next to a release of the centre chunk: nothing is applied.
        LandResult r = LandService.apply(p, f.board(), new LandBatch(Set.of(f.at(2, 0)), Set.of(f.cc())));
        is(a, r, false, "land.centre");
        a.check(f.land().chunks().equals(before), "still unchanged");
        a.finish();
    }

    // ---- who may ----------------------------------------------------------------------------------------------

    private static void nonManagerRefused(M3aArena a) {
        Fx f = fixture(a);
        own(f, UUID.randomUUID());
        ServerPlayer stranger = survival(f, true);
        Set<ChunkPos> before = Set.copyOf(f.land().chunks());
        is(a, LandService.apply(stranger, f.board(), claim(f.at(2, 0))), false, "land.not_manager");
        a.check(f.land().chunks().equals(before), "nothing changed");
        giveHamletCost(stranger);
        enoughReputation(f, stranger, SettlementLevel.HAMLET);
        is(a, LandService.upgrade(stranger, f.board()), false, "land.not_manager");
        a.check(f.land().level() == SettlementLevel.OUTPOST && count(stranger, Items.EMERALD) == 32, "no upgrade, nothing taken");
        // Too far from the desk.
        ServerPlayer manager = survival(f, true);
        own(f, manager.getUUID());
        manager.setPos(f.board().getX() + 40.5, f.board().getY(), f.board().getZ() + 0.5);
        is(a, LandService.apply(manager, f.board(), claim(f.at(2, 0))), false, "net.too_far");
        a.check(f.land().chunks().equals(before), "a far player changes nothing");
        a.finish();
    }

    /** Nobody changes the land or the level of a settlement without an owner, such as a natural village. */
    private static void unownedRefused(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer commander = survival(f, true);
        f.data().setAccess(f.s().id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE);
        Set<ChunkPos> before = Set.copyOf(f.land().chunks());
        is(a, LandService.apply(commander, f.board(), claim(f.at(2, 0))), false, "land.unowned");
        giveHamletCost(commander);
        enoughReputation(f, commander, SettlementLevel.HAMLET);
        is(a, LandService.upgrade(commander, f.board()), false, "land.unowned");
        a.check(f.land().chunks().equals(before) && f.land().level() == SettlementLevel.OUTPOST, "nothing changed");
        own(f, commander.getUUID());
        is(a, LandService.apply(commander, f.board(), claim(f.at(2, 0))), true, "land.applied");
        // The whitelist decides for everyone but the owner, whatever their rank.
        ServerPlayer friend = survival(f, false);
        is(a, LandService.apply(friend, f.board(), release(f.at(2, 0))), false, "land.not_manager");
        f.data().setAccess(f.s().id(), f.data().access(f.s().id()).withWhitelisted(friend.getUUID()));
        is(a, LandService.apply(friend, f.board(), release(f.at(2, 0))), true, "land.applied");
        a.finish();
    }

    // ---- upgrades ---------------------------------------------------------------------------------------------

    private static void upgradeNeedsReputation(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = survival(f, true);
        giveHamletCost(p);
        LandResult r = LandService.upgrade(p, f.board());
        is(a, r, false, "land.upgrade_reputation");
        a.check(r.args().size() == 1, "the message says how much is needed: " + r.args());
        a.check(f.land().level() == SettlementLevel.OUTPOST && count(p, Items.EMERALD) == 32 && count(p, Items.COBBLESTONE) == 64,
                "level unchanged and nothing taken");
        a.finish();
    }

    private static void upgradeTakesCost(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = survival(f, true);
        giveHamletCost(p);
        p.getInventory().add(new ItemStack(Items.EMERALD, 5));
        enoughReputation(f, p, SettlementLevel.HAMLET);
        int capBefore = SettlementCaps.capFor(f.data(), f.s());
        is(a, LandService.upgrade(p, f.board()), true, "land.upgraded");
        a.check(f.land().level() == SettlementLevel.HAMLET, "next level");
        a.check(count(p, Items.EMERALD) == 5 && count(p, Items.OAK_LOG) == 0 && count(p, Items.COBBLESTONE) == 0,
                "exactly the price was taken: " + count(p, Items.EMERALD) + "/" + count(p, Items.OAK_LOG) + "/" + count(p, Items.COBBLESTONE));
        a.check(SettlementCaps.capFor(f.data(), f.s()) > capBefore, "the guard cap rose with the level");
        a.check(Caps.settlementRoom(f.data(), f.s()), "an empty settlement has room");
        // Short on the next level: refused, nothing taken.
        enoughReputation(f, p, SettlementLevel.VILLAGE);
        p.getInventory().add(new ItemStack(Items.EMERALD, 64));
        is(a, LandService.upgrade(p, f.board()), false, "land.upgrade_cost");
        a.check(f.land().level() == SettlementLevel.HAMLET && count(p, Items.EMERALD) == 69, "still Hamlet, emeralds kept");
        a.finish();
    }

    private static void upgradeCreative(M3aArena a) {
        Fx f = fixture(a);
        ServerPlayer p = creative(f, true);
        a.check(p.isCreative(), "the in-level mock is creative");
        enoughReputation(f, p, SettlementLevel.HAMLET);
        is(a, LandService.upgrade(p, f.board()), true, "land.upgraded");
        a.check(f.land().level() == SettlementLevel.HAMLET, "creative pays nothing and upgrades");
        // Reputation still counts for creative players.
        f.data().updateStanding(p.getUUID(), st -> st.withReputation(0));
        is(a, LandService.upgrade(p, f.board()), false, "land.upgrade_reputation");
        a.finish();
    }

    private static void upgradeCastle(M3aArena a) {
        Fx f = fixture(a);
        f.data().setLand(f.land().withLevel(SettlementLevel.CASTLE));
        ServerPlayer p = creative(f, true);
        enoughReputation(f, p, SettlementLevel.CASTLE);
        is(a, LandService.upgrade(p, f.board()), false, "land.upgrade_max");
        a.check(f.land().level() == SettlementLevel.CASTLE, "still Castle");
        a.finish();
    }

    private static void releaseSecondDesk(M3aArena a) {
        Fx f = fixture(a);
        ChunkPos east = f.at(1, 0);
        BlockPos second = new BlockPos(east.getMiddleBlockX(), f.board().getY(), east.getMiddleBlockZ()); // a desk nobody has used: no saved binding
        a.level.setBlock(second, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.onRelease(() -> a.level.removeBlock(second, false));
        ServerPlayer p = survival(f, true);
        is(a, LandService.apply(p, f.board(), release(east)), false, "land.desk");
        a.check(f.land().contains(east), "the chunk is still ours");
        a.check(LandSnapshots.of(p, f.data(), f.s(), f.board()).blockedChunks().contains(east.pack()), "the snapshot lists it as blocked");
        a.finish();
    }

    private static void upgradePending(M3aArena a) {
        Fx f = fixture(a);
        f.data().setLand(new SettlementLand(f.s().id(), SettlementLevel.OUTPOST, f.land().chunks(), true));
        ServerPlayer p = survival(f, true);
        giveHamletCost(p);
        enoughReputation(f, p, SettlementLevel.HAMLET);
        is(a, LandService.upgrade(p, f.board()), false, "land.upgrade_pending");
        a.check(f.land().level() == SettlementLevel.OUTPOST && count(p, Items.EMERALD) == 32, "level unchanged and nothing taken");
        a.finish();
    }

    // ---- over the limit ---------------------------------------------------------------------------------------

    private static void overLimit(M3aArena a) {
        Fx f = fixture(a);
        // 5x5 chunks at Outpost: more than its limit (default 16).
        Set<ChunkPos> big = LandGeometry.square(f.cc(), 2);
        a.check(big.size() > SettlementLevels.spec(SettlementLevel.OUTPOST).maxChunks(), "the test land is over the Outpost limit");
        f.data().setLand(new SettlementLand(f.s().id(), SettlementLevel.OUTPOST, big, false));
        ServerPlayer p = survival(f, true);
        is(a, LandService.apply(p, f.board(), claim(f.at(3, 0))), false, "land.too_many");
        is(a, LandService.apply(p, f.board(), release(f.at(2, 2))), true, "land.applied");
        a.check(f.land().chunks().size() == big.size() - 1, "the over-limit settlement released a chunk");
        a.finish();
    }
}
