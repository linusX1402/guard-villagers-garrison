package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModBlocks;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** The land data in the board snapshot: content, neighbours, upgrade lines, viewers who may not manage, the chunk bound. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class LandSnapshotGameTests {
    private static final int Z = -820_000;

    private LandSnapshotGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        String[] names = {"content", "viewer_without_rights", "castle_has_no_upgrade", "huge_claim_is_cut"};
        List<java.util.function.Consumer<M3aArena>> bodies = List.of(LandSnapshotGameTests::content,
                LandSnapshotGameTests::viewerWithoutRights, LandSnapshotGameTests::castle, LandSnapshotGameTests::hugeClaim);
        for (int i = 0; i < names.length; i++) {
            M3aArena.register(event, "land_snapshot_" + names[i], 100, -800_000 - 2_000 * i, Z, bodies.get(i));
        }
    }

    private record Fx(M3aArena a, Settlement s, BlockPos board, ChunkPos cc) {}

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

    private static void content(M3aArena a) {
        Fx f = fixture(a);
        GarrisonData data = a.data();
        // A neighbour 8 chunks east and one far away (125 chunks east): both are listed, the near one first.
        Settlement near = TestLand.settlement(a.level, SettlementKind.BOARD, f.board().offset(128, 0, 0), 1);
        Settlement far = TestLand.settlement(a.level, SettlementKind.BOARD, f.board().offset(2_000, 0, 0), 1);
        a.onRelease(() -> data.removeSettlement(near.id()));
        a.onRelease(() -> data.removeSettlement(far.id()));
        ServerPlayer p = a.player(f.board(), false);
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Items.EMERALD, 10));
        LandInfo land = SnapshotFactory.board(p, a.level, f.s(), f.board()).land();
        SettlementLand saved = data.land(f.s().id()).orElseThrow();
        a.check(land.level() == saved.level() && land.chunks().size() == 9, "own chunks and level: " + land);
        a.check(land.maxChunks() > 0 && land.maxGuards() > 0, "level limits are filled");
        a.check(land.deskChunk() == f.cc().pack(), "desk chunk");
        a.check(land.blockedChunks().contains(f.cc().pack()), "centre/desk chunk is blocked");
        a.check(land.blockedChunks().size() == 1, "only the centre chunk is blocked: " + land.blockedChunks());
        a.check(land.neighbours().size() == 2 && land.neighbours().get(0).chunks().size() == 9 && land.neighbours().get(1).chunks().size() == 9, "two neighbours with 9 chunks, far one too: " + land.neighbours());
        a.check(land.neighbours().get(0).name().equals(data.name(near.id())), "neighbour name");
        a.check(land.neighbours().get(1).name().equals(data.name(far.id())), "far neighbour name, nearest first");
        a.check(land.neighbours().get(1).chunks().contains(LandGeometry.of(far.center()).pack()), "far neighbour holds its centre chunk");
        a.check(land.upgrade().isPresent() && land.upgrade().get().next() == saved.level().next().orElseThrow(), "upgrade offered");
        boolean emeralds = land.upgrade().orElseThrow().costs().stream()
                .anyMatch(c -> !c.tag() && c.id().getPath().equals("emerald") && c.count() == 32 && c.have() == 10);
        a.check(emeralds, "cost line counts the emeralds the player holds: " + land.upgrade());
        a.check(land.upgrade().orElseThrow().creative(), "mock player in level is creative");
        a.finish();
    }

    private static void viewerWithoutRights(M3aArena a) {
        Fx f = fixture(a);
        a.data().setAccess(f.s().id(), a.data().access(f.s().id()).withOwner(Optional.of(java.util.UUID.randomUUID())));
        ServerPlayer p = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        p.setPos(f.board().getX() + 1.5, f.board().getY(), f.board().getZ() + 0.5);
        BoardSnapshot snap = SnapshotFactory.board(p, a.level, f.s(), f.board());
        a.check(!snap.access().viewerManages(), "viewer does not manage");
        a.check(snap.land().chunks().size() == 9 && snap.land().upgrade().isPresent(), "same land data without manage rights: " + snap.land());
        a.check(!snap.land().upgrade().orElseThrow().creative(), "survival viewer is not creative");
        a.finish();
    }

    private static void castle(M3aArena a) {
        Fx f = fixture(a);
        a.data().setLand(a.data().land(f.s().id()).orElseThrow().withLevel(SettlementLevel.CASTLE));
        ServerPlayer p = a.player(f.board(), false);
        LandInfo land = SnapshotFactory.board(p, a.level, f.s(), f.board()).land();
        a.check(land.level() == SettlementLevel.CASTLE && land.upgrade().isEmpty(), "no upgrade at Castle: " + land.upgrade());
        a.finish();
    }

    private static void hugeClaim(M3aArena a) {
        Fx f = fixture(a);
        // 33 x 33 = 1089 chunks, over the bound of the lists: the snapshot is cut to the nearest and still encodes.
        a.data().setLand(new SettlementLand(f.s().id(), SettlementLevel.CASTLE, LandGeometry.square(f.cc(), 16), false));
        ServerPlayer p = a.player(f.board(), false);
        BoardSnapshot snap = SnapshotFactory.board(p, a.level, f.s(), f.board());
        a.check(snap.land().chunks().size() == Limits.LAND_CHUNKS_MAX, "cut to the bound: " + snap.land().chunks().size());
        a.check(snap.land().chunks().contains(f.cc().pack()), "nearest chunks stay");
        net.minecraft.network.RegistryFriendlyByteBuf buf = new net.minecraft.network.RegistryFriendlyByteBuf(
                io.netty.buffer.Unpooled.buffer(), a.level.registryAccess());
        BoardSnapshot.STREAM_CODEC.encode(buf, snap);
        a.check(BoardSnapshot.STREAM_CODEC.decode(buf).land().equals(snap.land()), "encodes and decodes");
        a.finish();
    }
}
