package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.LogEntry;
import io.github.linusx1402.garrison.model.LogKind;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.reputation.RankProgress;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

class PayloadCodecTest {
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Item holders have no default components in a plain unit test; an empty map is enough to build stacks.
        net.minecraft.core.registries.BuiltInRegistries.ITEM.listElements()
                .forEach(h -> h.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY));
    }

    private static RegistryFriendlyByteBuf reg() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY));
    }

    private static <T> T roundTripReg(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buf = reg();
        codec.encode(buf, value);
        T out = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "all bytes consumed");
        return out;
    }

    private static GuardEquipment armed() {
        return new GuardEquipment("plains", new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_CHESTPLATE),
                ItemStack.EMPTY, new ItemStack(Items.IRON_BOOTS), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD));
    }

    @Test
    void guardEquipmentRoundTrips() {
        GuardEquipment full = armed();
        GuardEquipment back = roundTripReg(GuardEquipment.STREAM_CODEC, full);
        assertEquals(full, back);
        assertTrue(back.legs().isEmpty(), "empty slot stays empty");
        assertTrue(back.chest().is(Items.IRON_CHESTPLATE) && back.mainHand().is(Items.IRON_SWORD) && back.offHand().is(Items.SHIELD));
        assertEquals("plains", back.variant());
        GuardEquipment bare = roundTripReg(GuardEquipment.STREAM_CODEC, GuardEquipment.EMPTY);
        assertEquals(GuardEquipment.EMPTY, bare);
        assertTrue(bare.stacks().stream().allMatch(ItemStack::isEmpty));
        assertNotEquals(full, bare);
    }

    private static <T> T roundTrip(StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf buf = Unpooled.buffer();
        codec.encode(buf, value);
        T out = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "all bytes consumed");
        return out;
    }

    private static Territory territory(int n) {
        return new Territory(UUID.randomUUID(), "T" + n, A,
                List.of(new AreaEntry(A, RectArea.of(0, 60, 0, 10, 70, 10)), new AreaEntry(B, CircleArea.of(5, 5, 12, 60, 70))),
                List.of(new Post(A, new BlockPos(1, 64, 1), "Gate")),
                List.of(new io.github.linusx1402.garrison.model.PatrolRoute(A, "Wall", List.of(new BlockPos(2, 64, 2), new BlockPos(5, 64, 2)), Optional.of(0))));
    }

    @Test
    void boardPromptPayloadsRoundTrip() {
        BoardPromptPayload prompt = new BoardPromptPayload(new BlockPos(150, -3, 7), Optional.of(A), "Ä".repeat(32),
                io.github.linusx1402.garrison.rules.FoundState.OK, 3);
        assertEquals(prompt, roundTrip(BoardPromptPayload.STREAM_CODEC, prompt));
        for (var state : io.github.linusx1402.garrison.rules.FoundState.values()) {
            BoardPromptPayload plain = new BoardPromptPayload(BlockPos.ZERO, Optional.empty(), "", state, 0);
            assertEquals(plain, roundTrip(BoardPromptPayload.STREAM_CODEC, plain));
        }
        for (boolean join : new boolean[] {true, false}) {
            for (Optional<UUID> candidate : List.of(Optional.of(A), Optional.<UUID>empty())) {
                BoardPromptAnswerPayload answer = new BoardPromptAnswerPayload(new BlockPos(-1, 64, 2), candidate, join, "Hohenbrück");
                assertEquals(answer, roundTrip(BoardPromptAnswerPayload.STREAM_CODEC, answer));
            }
        }
        BoardClosedPayload closed = new BoardClosedPayload(new BlockPos(-5, 70, 12));
        assertEquals(closed, roundTrip(BoardClosedPayload.STREAM_CODEC, closed));
    }

    @Test
    void boardActionsRoundTrip() {
        for (BoardAction a : List.of(new BoardAction.ConfirmRank(), new BoardAction.CreateTerritory("North"),
                new BoardAction.RenameTerritory(A, "x".repeat(32)), new BoardAction.DeleteTerritory(A),
                new BoardAction.SelectTerritory(B), new BoardAction.AddTrust("Steve"), new BoardAction.RemoveTrust(A),
                new BoardAction.Refresh(), new BoardAction.RenameSettlement("Weißenfels"), new BoardAction.RenameSettlement(""),
                new BoardAction.DissolveSettlement(B), new BoardAction.MoveIn(42), new BoardAction.MoveOut(-7), new BoardAction.MoveIn(Integer.MAX_VALUE), new BoardAction.UnassignOffline(A),
                new BoardAction.Claim(), new BoardAction.Transfer(B), new BoardAction.ListAdd("Steve", false), new BoardAction.ListAdd("Alex", true),
                new BoardAction.ListRemove(A, false), new BoardAction.ListRemove(B, true))) {
            assertEquals(new BoardActionPayload(new BlockPos(1, -2, 3), a),
                    roundTrip(BoardActionPayload.STREAM_CODEC, new BoardActionPayload(new BlockPos(1, -2, 3), a)));
        }
    }

    @Test
    void guardActionsRoundTrip() {
        for (GuardAction a : List.of(new GuardAction.Follow(), new GuardAction.StopFollowing(), new GuardAction.Stay(),
                new GuardAction.SetHome(), new GuardAction.Assign(A, GuardRole.POST, Optional.of(B), Optional.empty()),
                new GuardAction.Assign(A, GuardRole.AREA, Optional.empty(), Optional.empty()),
                new GuardAction.Assign(A, GuardRole.PATROL, Optional.empty(), Optional.of(B)),
                new GuardAction.Assign(A, GuardRole.PATROL, Optional.empty(), Optional.empty()), new GuardAction.Rename("Bob"), new GuardAction.Rename("Bob", Optional.of(io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL)), new GuardAction.Release(), new GuardAction.Recruit(),
                new GuardAction.Unassign(), new GuardAction.MoveHome(B, new BlockPos(-3, 70, 12)), new GuardAction.Mount(),
                new GuardAction.Dismount(), new GuardAction.MountHorse(A), new GuardAction.MoveOut(),
                new GuardAction.SwapSeats(), new GuardAction.DismountBoth(), new GuardAction.RoamSettlement(), new GuardAction.CancelStay())) {
            for (Optional<BlockPos> board : List.of(Optional.<BlockPos>empty(), Optional.of(new BlockPos(5, 6, 7)))) {
                GuardActionPayload p = new GuardActionPayload(77, board, a);
                assertEquals(p, roundTrip(GuardActionPayload.STREAM_CODEC, p));
            }
        }
    }

    @Test
    void mountActionsHaveTheirFixedTags() {
        for (var e : java.util.Map.<GuardAction, Integer>of(new GuardAction.Mount(), 10, new GuardAction.Dismount(), 11, new GuardAction.MoveOut(), 13, new GuardAction.SwapSeats(), 14, new GuardAction.DismountBoth(), 15, new GuardAction.RoamSettlement(), 16, new GuardAction.CancelStay(), 17).entrySet()) {
            ByteBuf buf = Unpooled.buffer();
            GuardAction.STREAM_CODEC.encode(buf, e.getKey());
            assertEquals(e.getValue(), buf.readUnsignedByte(), "tag of " + e.getKey());
            assertEquals(0, buf.readableBytes(), "a unit action has no body");
        }
        ByteBuf unknown = Unpooled.buffer();
        unknown.writeByte(18);
        assertThrows(DecoderException.class, () -> GuardAction.STREAM_CODEC.decode(unknown), "tag 18 is free, not defined");
    }

    @Test
    void ordersActionsRoundTrip() {
        for (OrdersAction a : List.of(new OrdersAction.AddArea(RectArea.of(0, 1, 2, 3, 4, 5)),
                new OrdersAction.AddArea(CircleArea.of(1, 2, 3, 4, 5)), new OrdersAction.RemoveArea(A),
                new OrdersAction.AddPost(new BlockPos(1, 2, 3), "North gate"), new OrdersAction.AddPost(new BlockPos(1, 2, 3), ""),
                new OrdersAction.RemovePost(B),
                new OrdersAction.StartRoute("Wall walk", new BlockPos(-1, 2, 3)), new OrdersAction.StartRoute("", new BlockPos(0, 0, 0)),
                new OrdersAction.InsertRoutePoint(B, 2, new BlockPos(1, 2, 3), new BlockPos(4, 5, 6)),
                new OrdersAction.RemoveRoutePoint(B, 3, new BlockPos(-7, 8, 9)), new OrdersAction.FinishRoute(B, 0, new BlockPos(1, 1, 1)),
                new OrdersAction.RemoveRoute(B), new OrdersAction.RenamePost(A, "Tower"), new OrdersAction.RenameRoute(B, "Loop"), new OrdersAction.RenameArea(A, "Field"),
                new OrdersAction.AssignRoute(A, B), new OrdersAction.AssignPost(B, A), new OrdersAction.AssignArea(B))) {
            OrdersActionPayload p = new OrdersActionPayload(A, a);
            assertEquals(p, roundTrip(OrdersActionPayload.STREAM_CODEC, p));
        }
    }

    @Test
    void unknownTagsAndOverlongNamesFailToDecode() {
        for (StreamCodec<ByteBuf, ?> codec : List.of(BoardAction.STREAM_CODEC, GuardAction.STREAM_CODEC, OrdersAction.STREAM_CODEC)) {
            ByteBuf buf = Unpooled.buffer();
            buf.writeByte(99);
            assertThrows(DecoderException.class, () -> codec.decode(buf));
        }
        ByteBuf buf = Unpooled.buffer();
        buf.writeByte(1);
        ByteBufCodecs.stringUtf8(1000).encode(buf, "x".repeat(33));
        assertThrows(DecoderException.class, () -> BoardAction.STREAM_CODEC.decode(buf), "33 characters exceed the name limit");
        assertThrows(io.netty.handler.codec.EncoderException.class, () -> BoardAction.STREAM_CODEC.encode(Unpooled.buffer(),
                new BoardAction.CreateTerritory("x".repeat(33))));
    }

    @Test
    void guardGenderRoundTrips() {
        for (io.github.linusx1402.garrison.naming.GuardGender g : io.github.linusx1402.garrison.naming.GuardGender.values()) {
            GuardEntry guard = new GuardEntry(5, "Bob", GuardRole.AREA, Optional.of(A), "Alex", new io.github.linusx1402.garrison.network.GuardVitals(18.5F, 20F, 4F, 1),
                    GuardEntry.Relation.OTHER, true, false, true, armed(), Optional.of(B), new GuardStatus(true), g);
            assertEquals(guard, roundTripReg(GuardEntry.STREAM_CODEC, guard));
            assertEquals(g, roundTripReg(GuardEntry.STREAM_CODEC, guard).gender());
        }
    }

    @Test
    void snapshotsRoundTrip() {
        GuardEntry guard = new GuardEntry(5, "Bob", GuardRole.AREA, Optional.of(A), "Alex", new io.github.linusx1402.garrison.network.GuardVitals(18.5F, 20F, 4F, 1),
                GuardEntry.Relation.OTHER, true, false, true, armed(), Optional.of(B), new GuardStatus(true));
        BoardSnapshot snapshot = new BoardSnapshot(new RankProgress(120.5, 100, 7, 25, false, false, true, 150, 200), A,
                SettlementKind.BOARD, new BlockPos(9, 64, -9), List.of(new TerritoryEntry(territory(1), "Alex", true, status()), new TerritoryEntry(territory(2), "Ann", false)),
                true, Optional.of(B), List.of(guard), List.of(new TrustEntry(B, "Steve")),
                List.of(new LogEntry(LogKind.TRADE, 3, 6.5, 123456L), new LogEntry(LogKind.KILL_GUARD, 1, -20, 99L)),
                new SettlementInfo("Hohenbrück", io.github.linusx1402.garrison.model.NameSource.CUSTOM));
        assertEquals(snapshot, roundTripReg(BoardSnapshot.STREAM_CODEC, snapshot));
        BoardViewPayload view = new BoardViewPayload(new BlockPos(1, 2, 3), snapshot, true);
        assertEquals(view, roundTripReg(BoardViewPayload.STREAM_CODEC, view));
        GuardOrdersViewPayload orders = new GuardOrdersViewPayload(new GuardOrdersSnapshot(guard, List.of()));
        assertEquals(orders, roundTripReg(GuardOrdersViewPayload.STREAM_CODEC, orders));
        OrdersTerritoryPayload payload = new OrdersTerritoryPayload(Optional.of(A), List.of(territory(1), territory(2)));
        assertEquals(payload, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, payload));
        assertEquals(OrdersTerritoryPayload.EMPTY, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, OrdersTerritoryPayload.EMPTY));
        OrdersTerritoryPayload framed = new OrdersTerritoryPayload(Optional.of(A), List.of(territory(1)), Optional.of(new OrdersFrame(new BlockPos(5, 70, -5), List.of(ChunkPos.pack(0, -1), ChunkPos.pack(-3, 4)), "Oakvale")));
        assertEquals(framed, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, framed));
        assertEquals(Optional.empty(), roundTrip(OrdersTerritoryPayload.STREAM_CODEC, payload).frame());
    }

    @Test
    void outsideLandFieldsRoundTrip() {
        TerritoryStatus far = new TerritoryStatus(List.of(), List.of(), 0, List.of(A, B));
        assertEquals(far, roundTrip(TerritoryStatus.STREAM_CODEC, far));
        assertEquals(true, far.isBeyondReach(A));
        assertEquals(List.of(), new TerritoryStatus(List.of(), List.of(), 3).outsideLand());
        SettlementInfo info = SettlementInfo.DEFAULT;
        assertEquals(info, roundTrip(SettlementInfo.STREAM_CODEC, info));
    }

    @Test
    void ordersFrameChunkListIsBoundedAndOverLimitClaimsAreCut() {
        int max = io.github.linusx1402.garrison.model.Limits.LAND_CHUNKS_MAX;
        java.util.List<Long> full = new java.util.ArrayList<>();
        for (int i = 0; i < max; i++) full.add(ChunkPos.pack(i, 0));
        OrdersFrame ok = new OrdersFrame(BlockPos.ZERO, full, "Oakvale");
        assertEquals(ok, roundTrip(OrdersFrame.STREAM_CODEC, ok));
        OrdersFrame empty = new OrdersFrame(BlockPos.ZERO, List.of(), "");
        assertEquals(empty, roundTrip(OrdersFrame.STREAM_CODEC, empty));
        java.util.List<Long> over = new java.util.ArrayList<>(full);
        over.add(ChunkPos.pack(max, 0));
        assertThrows(io.netty.handler.codec.EncoderException.class,
                () -> OrdersFrame.STREAM_CODEC.encode(Unpooled.buffer(), new OrdersFrame(BlockPos.ZERO, over, "x")));
        // A claim over the bound is cut to the chunks nearest the centre chunk, so it always encodes.
        java.util.Set<ChunkPos> huge = new java.util.HashSet<>();
        for (int x = 0; x < max + 200; x++) huge.add(new ChunkPos(x, 0));
        OrdersFrame cut = OrdersFrame.of(new BlockPos(8, 64, 8), huge, "Big");
        assertEquals(max, cut.chunks().size());
        assertEquals(true, cut.chunks().contains(ChunkPos.pack(0, 0)));
        assertEquals(false, cut.chunks().contains(ChunkPos.pack(max + 100, 0)));
        assertEquals(cut, roundTrip(OrdersFrame.STREAM_CODEC, cut));
    }

    @Test
    void settlementNameFieldsRoundTrip() {
        for (var source : io.github.linusx1402.garrison.model.NameSource.values()) {
            SettlementInfo named = new SettlementInfo("Ober-Lindenau XII", source);
            assertEquals(named, roundTrip(SettlementInfo.STREAM_CODEC, named));
        }
        SettlementInfo longest = new SettlementInfo("Ä".repeat(32), io.github.linusx1402.garrison.model.NameSource.CUSTOM);
        assertEquals(longest, roundTrip(SettlementInfo.STREAM_CODEC, longest));
    }

    private static TerritoryStatus status() {
        return new TerritoryStatus(List.of(new BlockedSpot(A, BlockedSpot.POST, new BlockPos(1, 64, 2), "no_floor"),
                new BlockedSpot(B, 3, new BlockPos(-4, 70, 9), "no_headroom")), List.of(new StuckMark(A, "Bob"), new StuckMark(B, "Guard")));
    }

    @Test
    void statusFieldsRoundTrip() {
        GuardStatus stuck = new GuardStatus(true);
        assertEquals(stuck, roundTripReg(GuardStatus.STREAM_CODEC, stuck));
        assertEquals(GuardKind.STRAY, stuck.kind(), "the one-argument constructor defaults to a stray");
        for (GuardKind kind : GuardKind.values()) {
            for (boolean isStuck : new boolean[] {false, true}) {
                GuardStatus status = new GuardStatus(isStuck, kind);
                assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
            }
        }
        assertEquals(GuardStatus.NONE, roundTripReg(GuardStatus.STREAM_CODEC, GuardStatus.NONE));
        TerritoryStatus status = status();
        assertEquals(status, roundTrip(TerritoryStatus.STREAM_CODEC, status));
        assertEquals(5, roundTrip(TerritoryStatus.STREAM_CODEC, new TerritoryStatus(List.of(), List.of(), 5)).missing());
        assertEquals(true, new TerritoryStatus(List.of(), List.of(), 7).nothingToGuard());
        assertEquals(true, new TerritoryStatus(List.of(), List.of(), 2).lacks(io.github.linusx1402.garrison.model.GuardRole.POST));
        TerritoryEntry entry = new TerritoryEntry(territory(1), "Alex", true, status);
        TerritoryEntry back = roundTrip(TerritoryEntry.STREAM_CODEC, entry);
        assertEquals(entry, back);
        assertEquals("no_headroom", back.status().blockedAt(B, 3).reason());
        assertEquals(List.of("Bob"), back.status().stuckAt(A));
        assertNull(back.status().blockedAt(A, 0));
    }

    @Test
    void recruitOfferRoundTrip() {
        assertEquals(GuardStatus.RecruitOffer.NONE, new GuardStatus(false, GuardKind.VILLAGE, 3).recruit(), "old constructors have no offer");
        for (var reason : io.github.linusx1402.garrison.rules.RecruitRules.Reason.values()) {
            GuardStatus.RecruitOffer offer = new GuardStatus.RecruitOffer(reason, 12, 7, -40, 150, 8, reason.ordinal() % 2 == 0);
            GuardStatus status = new GuardStatus(true, GuardKind.VILLAGE, 0b000110, offer);
            GuardStatus back = roundTripReg(GuardStatus.STREAM_CODEC, status);
            assertEquals(status, back);
            assertEquals(reason == io.github.linusx1402.garrison.rules.RecruitRules.Reason.NOT_RECRUITABLE
                    ? io.github.linusx1402.garrison.rules.RecruitRules.Reason.NONE : reason, back.recruit().reason(),
                    "not recruitable shows no card, like NONE");
        }
        GuardEntry entry = new GuardEntry(7, "Wächter", GuardRole.HOME, Optional.empty(), "", new io.github.linusx1402.garrison.network.GuardVitals(10, 20, 0, 0),
                GuardEntry.Relation.UNCLAIMED, false, false, false, GuardEquipment.EMPTY, Optional.empty(),
                new GuardStatus(false, GuardKind.VILLAGE, 0, new GuardStatus.RecruitOffer(
                        io.github.linusx1402.garrison.rules.RecruitRules.Reason.NO_EMERALDS, 8, 3, 200, 150, 8)));
        assertEquals(entry, roundTripReg(GuardEntry.STREAM_CODEC, entry));
    }


    @Test
    void moveOfferRoundTrip() {
        assertEquals(GuardStatus.MoveOffer.NONE, new GuardStatus(false, GuardKind.PERSONAL, 3, GuardStatus.RecruitOffer.NONE).move(),
                "old constructors have no move card");
        for (var kind : io.github.linusx1402.garrison.rules.MoveRules.Kind.values()) {
            for (var reason : io.github.linusx1402.garrison.rules.MoveRules.Reason.values()) {
                GuardStatus status = new GuardStatus(false, GuardKind.PERSONAL, 0b11, GuardStatus.RecruitOffer.NONE,
                        new GuardStatus.MoveOffer(kind, reason, 33, 32));
                assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
            }
        }
        GuardEntry entry = new GuardEntry(9, "", GuardRole.STAY, Optional.empty(), "Alex", new io.github.linusx1402.garrison.network.GuardVitals(10, 20, 0, 2),
                GuardEntry.Relation.OWN, true, true, false, GuardEquipment.EMPTY, Optional.empty(),
                new GuardStatus(false, GuardKind.SETTLEMENT_OWNED, 0b111111, GuardStatus.RecruitOffer.NONE,
                        new GuardStatus.MoveOffer(io.github.linusx1402.garrison.rules.MoveRules.Kind.OUT,
                                io.github.linusx1402.garrison.rules.MoveRules.Reason.NO_SLOT, 8, 8)));
        assertEquals(entry, roundTripReg(GuardEntry.STREAM_CODEC, entry));
        ByteBuf buf = Unpooled.buffer();
        buf.writeByte(io.github.linusx1402.garrison.rules.MoveRules.Kind.values().length);
        assertThrows(DecoderException.class, () -> io.github.linusx1402.garrison.rules.MoveRules.Kind.STREAM_CODEC.decode(buf), "unknown kind");
    }

    @Test
    void mountedRoundTrip() {
        assertEquals(false, new GuardStatus(false, GuardKind.PERSONAL, 3).mounted(), "old constructors are not mounted");
        for (boolean mounted : new boolean[]{false, true}) {
            GuardStatus status = new GuardStatus(false, GuardKind.PERSONAL, 0b11, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE,
                    GuardStatus.Ownership.NONE, GuardStatus.Follow.NONE, GuardStatus.NO_GUARD, GuardAssignment.NONE, mounted);
            assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
            assertEquals(mounted, roundTripReg(GuardStatus.STREAM_CODEC, status).mounted());
        }
    }
    @Test
    void rideRoundTrip() {
        assertEquals(java.util.Optional.empty(), new GuardStatus(false, GuardKind.PERSONAL, 3).ride(), "old constructors have no ride");
        MountLook look = new MountLook(io.github.linusx1402.garrison.rules.MountKind.CAMEL, 0, net.minecraft.world.item.ItemStack.EMPTY, true);
        for (java.util.Optional<RideInfo> ride : java.util.List.of(java.util.Optional.<RideInfo>empty(), java.util.Optional.of(new RideInfo(4, look, false, java.util.Optional.empty())))) {
            GuardStatus status = new GuardStatus(false, GuardKind.PERSONAL, 0b11, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE,
                    GuardStatus.Ownership.NONE, GuardStatus.Follow.NONE, GuardStatus.NO_GUARD, GuardAssignment.NONE, true, true, false, ride);
            assertEquals(ride, roundTripReg(GuardStatus.STREAM_CODEC, status).ride());
        }
    }


    @Test
    void mountOrderedRoundTrip() {
        assertEquals(false, new GuardStatus(false, GuardKind.PERSONAL, 3).mountOrdered(), "old constructors have no order");
        for (boolean ordered : new boolean[]{false, true}) {
            GuardStatus status = new GuardStatus(false, GuardKind.PERSONAL, 0b11, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE,
                    GuardStatus.Ownership.NONE, GuardStatus.Follow.NONE, GuardStatus.NO_GUARD, GuardAssignment.NONE, false, false, ordered);
            assertEquals(ordered, roundTripReg(GuardStatus.STREAM_CODEC, status).mountOrdered());
        }
    }

    @Test
    void followStateRoundTrip() {
        assertEquals(FollowState.NONE, new GuardStatus(false, GuardKind.PERSONAL, 3).follow().state(), "old constructors have no follow state");
        for (FollowState state : FollowState.values()) {
            GuardStatus status = new GuardStatus(false, GuardKind.PERSONAL, 0b11, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE,
                    GuardStatus.Ownership.NONE, new GuardStatus.Follow(state));
            assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
            assertEquals(state, roundTripReg(GuardStatus.STREAM_CODEC, status).follow().state());
        }
        assertEquals(GuardStatus.Follow.NONE, new GuardStatus.Follow(null), "a missing state is NONE");
        assertEquals(GuardStatus.Follow.NONE, new GuardStatus(false, GuardKind.PERSONAL, 0, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE,
                GuardStatus.Ownership.NONE, null).follow());
    }
    @Test
    void ownershipRoundTrip() {
        assertEquals(GuardStatus.Ownership.NONE, new GuardStatus(false, GuardKind.PERSONAL, 3, GuardStatus.RecruitOffer.NONE).ownership(),
                "old constructors have no ownership facts");
        for (var own : List.of(GuardStatus.Ownership.NONE, new GuardStatus.Ownership("Jürgen", false, "Eastbrook", ""),
                new GuardStatus.Ownership("Alex", true, "", "Weißenfels-Zweite"), new GuardStatus.Ownership("", false, "A".repeat(NetLimits.TEXT), "B".repeat(NetLimits.TEXT)),
                new GuardStatus.Ownership("Alex", true, "Eastbrook", "", Optional.of(A)))) {
            GuardStatus status = new GuardStatus(false, GuardKind.SETTLEMENT_OWNED, 0b11, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE, own);
            assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
        }
        RosterRow mine = new RosterRow(A, "Bob", "Alex", GuardKind.PERSONAL, GuardRole.HOME, Optional.empty(), GlobalPos.of(Level.END, BlockPos.ZERO), false, true);
        assertEquals(mine, roundTrip(RosterRow.STREAM_CODEC, mine));
        assertEquals(false, new RosterRow(A, "Bob", "", GuardKind.VILLAGE, GuardRole.HOME, Optional.empty(), GlobalPos.of(Level.END, BlockPos.ZERO), false).ownerIsViewer());
    }

    @Test
    void allowedOrdersAndCapsRoundTrip() {
        assertEquals(0, new GuardStatus(true, GuardKind.VILLAGE).orders(), "the two-argument constructor allows no orders");
        for (int orders : new int[] {0, 1, 0b011110, 0b111111, io.github.linusx1402.garrison.rules.CommandPolicy.SIMPLE_ORDERS}) {
            GuardStatus status = new GuardStatus(false, GuardKind.SETTLEMENT_OWNED, orders);
            assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
        }
        GuardEntry entry = new GuardEntry(7, "Wächter", GuardRole.AREA, Optional.of(A), "Alex", new io.github.linusx1402.garrison.network.GuardVitals(10, 20, 0, 2),
                GuardEntry.Relation.OTHER, true, true, false, GuardEquipment.EMPTY, Optional.empty(),
                new GuardStatus(false, GuardKind.PERSONAL, 0b111111));
        assertEquals(entry, roundTripReg(GuardEntry.STREAM_CODEC, entry));

        MembersInfo old = new MembersInfo(List.of(), 4);
        assertEquals(0, old.cap(), "the old constructor has no cap");
        assertEquals(MembersInfo.Personal.NONE, old.personal());
        MembersInfo over = new MembersInfo(List.of(row(1, "Bob", "", GuardKind.VILLAGE, Level.OVERWORLD)), 40, 32,
                new MembersInfo.Personal(9, 8));
        MembersInfo back = roundTrip(MembersInfo.STREAM_CODEC, over);
        assertEquals(over, back);
        assertEquals(40, back.members());
        assertEquals(32, back.cap());
        assertEquals(new MembersInfo.Personal(9, 8), back.personal());
        MembersInfo zero = new MembersInfo(List.of(), 0, 0, MembersInfo.Personal.NONE);
        assertEquals(zero, roundTrip(MembersInfo.STREAM_CODEC, zero));
    }

    private static RosterRow row(int i, String name, String owner, GuardKind kind, ResourceKey<Level> dimension) {
        return new RosterRow(new UUID(0L, i), name, owner, kind, GuardRole.POST, Optional.of(B),
                GlobalPos.of(dimension, new BlockPos(-1234, 70, 99_999)), i % 2 == 0);
    }

    @Test
    void unloadedMembersRoundTrip() {
        String longest = "Äöü-ß".repeat(6) + "Ae"; // 32 characters with umlauts and ß
        assertEquals(NetLimits.TEXT, longest.length());
        RosterRow other = row(1, longest, "Jürgen-Weißenfels-Zweite-1234", GuardKind.SETTLEMENT_OWNED, Level.NETHER);
        assertEquals(other, roundTrip(RosterRow.STREAM_CODEC, other));
        for (GuardKind kind : GuardKind.values()) {
            RosterRow r = row(2, "", kind.isOwned() ? "Alex" : "", kind, Level.OVERWORLD);
            assertEquals(r, roundTrip(RosterRow.STREAM_CODEC, r));
        }
        RosterRow noTerritory = new RosterRow(A, "Bob", "", GuardKind.VILLAGE, GuardRole.HOME, Optional.empty(),
                GlobalPos.of(Level.END, BlockPos.ZERO), false);
        assertEquals(noTerritory, roundTrip(RosterRow.STREAM_CODEC, noTerritory));

        assertEquals(MembersInfo.NONE, roundTrip(MembersInfo.STREAM_CODEC, MembersInfo.NONE));
        List<RosterRow> atCap = new ArrayList<>();
        for (int i = 0; i < NetLimits.LISTED_GUARDS; i++) atCap.add(row(i, "Wächter " + i, "Alex", GuardKind.PERSONAL, Level.OVERWORLD));
        MembersInfo full = new MembersInfo(atCap, 300);
        assertEquals(full, roundTrip(MembersInfo.STREAM_CODEC, full));

        List<RosterRow> over = new ArrayList<>(atCap);
        over.add(row(999, "one too many", "", GuardKind.STRAY, Level.OVERWORLD));
        RegistryFriendlyByteBuf tooMany = reg();
        listBytes(RosterRow.STREAM_CODEC, over, tooMany);
        ByteBufCodecs.VAR_INT.encode(tooMany, 5);
        assertThrows(DecoderException.class, () -> MembersInfo.STREAM_CODEC.decode(tooMany));

        ByteBuf longName = Unpooled.buffer();
        UUIDUtil.STREAM_CODEC.encode(longName, A);
        ByteBufCodecs.stringUtf8(NetLimits.TEXT + 1).encode(longName, "x".repeat(NetLimits.TEXT + 1));
        assertThrows(DecoderException.class, () -> RosterRow.STREAM_CODEC.decode(longName), "an over-long name is refused");
    }

    @Test
    void boardSnapshotWithMembersRoundTrips() {
        BoardSnapshot plain = new BoardSnapshot(new RankProgress(1, 100, 0, 25, false, false, false, 150, 200), A, SettlementKind.VILLAGE,
                BlockPos.ZERO, List.of(), false, Optional.empty(), List.of(), List.of(), List.of(), SettlementInfo.DEFAULT);
        assertEquals(MembersInfo.NONE, plain.members(), "the old constructor has no unloaded members");
        assertEquals(plain, roundTripReg(BoardSnapshot.STREAM_CODEC, plain));
        MembersInfo members = new MembersInfo(List.of(row(1, "Bob", "Alex", GuardKind.SETTLEMENT_OWNED, Level.OVERWORLD),
                row(2, "", "", GuardKind.VILLAGE, Level.NETHER)), 9);
        BoardSnapshot with = new BoardSnapshot(plain.rank(), A, SettlementKind.BOARD, BlockPos.ZERO, List.of(), true, Optional.of(B),
                List.of(), List.of(), List.of(), new SettlementInfo("Hohenbrück", io.github.linusx1402.garrison.model.NameSource.CUSTOM), members);
        BoardSnapshot back = roundTripReg(BoardSnapshot.STREAM_CODEC, with);
        assertEquals(with, back);
        assertEquals(9, back.members().members());
        assertEquals(2, back.members().unloaded().size());
    }

    @Test
    void boardActionTagsAreStable() {
        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
        BoardAction.STREAM_CODEC.encode(buf, new BoardAction.UnassignOffline(A));
        assertEquals(12, buf.readUnsignedByte());
        buf.clear();
        BoardAction.STREAM_CODEC.encode(buf, new BoardAction.Abandon());
        assertEquals(19, buf.readUnsignedByte());
        for (int tag = 13; tag <= 16; tag++) {
            BoardAction action = switch (tag) {
                case 13 -> new BoardAction.Claim();
                case 14 -> new BoardAction.Transfer(A);
                case 15 -> new BoardAction.ListAdd("Steve", true);
                default -> new BoardAction.ListRemove(B, false);
            };
            io.netty.buffer.ByteBuf b = io.netty.buffer.Unpooled.buffer();
            BoardAction.STREAM_CODEC.encode(b, action);
            assertEquals(tag, b.readUnsignedByte());
        }
        io.netty.buffer.ByteBuf bad = io.netty.buffer.Unpooled.buffer();
        bad.writeByte(20);
        assertThrows(DecoderException.class, () -> BoardAction.STREAM_CODEC.decode(bad));
    }

    @Test
    void boardSnapshotWithAccessRoundTrips() {
        BoardSnapshot plain = new BoardSnapshot(new RankProgress(1, 100, 0, 25, false, false, false, 150, 200), A, SettlementKind.VILLAGE,
                BlockPos.ZERO, List.of(), false, Optional.empty(), List.of(), List.of(), List.of(), SettlementInfo.DEFAULT);
        assertEquals(io.github.linusx1402.garrison.network.AccessView.NONE, plain.access());
        assertEquals(plain, roundTripReg(BoardSnapshot.STREAM_CODEC, plain));
        for (io.github.linusx1402.garrison.rules.ClaimState claim : io.github.linusx1402.garrison.rules.ClaimState.values())
        for (io.github.linusx1402.garrison.rules.SettlementRule.Dissolve why : io.github.linusx1402.garrison.rules.SettlementRule.Dissolve.values()) {
            io.github.linusx1402.garrison.network.AccessView view = new io.github.linusx1402.garrison.network.AccessView("Alex", true, true, true, why, claim, 64,
                    List.of(new TrustEntry(A, "Bob")), List.of(new TrustEntry(B, "")), List.of("Steve", "Zed"), List.of(new TrustEntry(A, "Bob")), List.of("Alma", "Zora"));
            BoardSnapshot with = new BoardSnapshot(plain.rank(), A, SettlementKind.BOARD, BlockPos.ZERO, List.of(), true, Optional.of(B),
                    List.of(), List.of(), List.of(), SettlementInfo.DEFAULT, MembersInfo.NONE, view);
            assertEquals(with, roundTripReg(BoardSnapshot.STREAM_CODEC, with));
        }
    }

    @Test
    void actionResultRoundTrips() {
        ActionResultPayload result = new ActionResultPayload(false, Component.translatable("message.guardvillagersgarrison.net.too_far"));
        assertEquals(result, roundTrip(ActionResultPayload.STREAM_CODEC, result));
    }

    /** Writes {@code count} elements with a loose bound, then decodes with the payload's real (tight) bound. */
    private static <B extends ByteBuf, T> B listBytes(StreamCodec<B, T> element, List<T> items, B prefix) {
        element.apply(ByteBufCodecs.list(10_000)).encode(prefix, items);
        return prefix;
    }

    @Test
    void overLimitListsFailToDecode() {
        List<Territory> tooMany = new ArrayList<>();
        for (int i = 0; i <= Limits.TERRITORIES_PER_SETTLEMENT; i++) tooMany.add(territory(i));
        ByteBuf orders = Unpooled.buffer();
        ActionCodecs.OPTIONAL_UUID.encode(orders, Optional.empty());
        listBytes(Territory.STREAM_CODEC, tooMany, orders);
        assertThrows(DecoderException.class, () -> OrdersTerritoryPayload.STREAM_CODEC.decode(orders));

        // The same for the lists inside a territory.
        List<BlockPos> patrol = new ArrayList<>();
        for (int i = 0; i <= Limits.PATROL_POINTS; i++) patrol.add(new BlockPos(i, 64, 0));
        ByteBuf t = Unpooled.buffer();
        Territory.STREAM_CODEC.apply(ByteBufCodecs.list(1)); // codec exists
        UUIDStub.write(t);
        ByteBufCodecs.stringUtf8(32).encode(t, "T");
        UUIDStub.write(t);
        ByteBufCodecs.VAR_INT.encode(t, 0);
        ByteBufCodecs.VAR_INT.encode(t, 0);
        BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(10_000)).encode(t, patrol);
        assertThrows(DecoderException.class, () -> Territory.STREAM_CODEC.decode(t));

        List<GuardEntry> guards = new ArrayList<>();
        for (int i = 0; i <= NetLimits.LISTED_GUARDS; i++) {
            guards.add(new GuardEntry(i, "", GuardRole.HOME, Optional.empty(), "", new io.github.linusx1402.garrison.network.GuardVitals(1, 1, 0, 0), GuardEntry.Relation.UNCLAIMED, false, false, false, GuardEquipment.EMPTY, Optional.empty(), GuardStatus.NONE));
        }
        RegistryFriendlyByteBuf board = reg();
        BoardSnapshot.RANK_CODEC.encode(board, new RankProgress(0, 100, 0, 25, false, false, false, 150, 200));
        net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(board, A);
        SettlementKind.STREAM_CODEC.encode(board, SettlementKind.BOARD);
        BlockPos.STREAM_CODEC.encode(board, BlockPos.ZERO);
        ByteBufCodecs.VAR_INT.encode(board, 0);
        board.writeBoolean(false);
        ActionCodecs.OPTIONAL_UUID.encode(board, Optional.empty());
        listBytes(GuardEntry.STREAM_CODEC, guards, board);
        assertThrows(DecoderException.class, () -> BoardSnapshot.STREAM_CODEC.decode(board));
    }

    private static final class UUIDStub {
        static void write(ByteBuf buf) {
            net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(buf, A);
        }
    }

    /** M4-S2/S3: every camp action round-trips with its fixed tag (0-13); an unknown tag and an overlong post name fail. */
    @Test
    void campActionsRoundTripWithTheirTags() {
        List<CampAction> actions = List.of(new CampAction.SetUp(), new CampAction.Break(),
                new CampAction.SetArea(CircleArea.of(1, 2, 12, 60, 70)), new CampAction.AddPost(new BlockPos(1, 64, -3), "Gate"),
                new CampAction.RemovePost(A), new CampAction.Select(true), new CampAction.RenamePost(B, "North"),
                new CampAction.AssignGuard(A, Optional.of(B)),
                new CampAction.StartRoute(new BlockPos(4, 64, 5)), new CampAction.InsertRoutePoint(2, new BlockPos(1, 64, 1), new BlockPos(2, 64, 3)),
                new CampAction.RemoveRoutePoint(1, new BlockPos(1, 64, 1)), new CampAction.FinishRoute(0, new BlockPos(-7, 70, 9)),
                new CampAction.RemoveRoute(), new CampAction.AssignRoute(A));
        for (int tag = 0; tag < actions.size(); tag++) {
            CampActionPayload p = new CampActionPayload(actions.get(tag));
            assertEquals(p, roundTrip(CampActionPayload.STREAM_CODEC, p));
            ByteBuf buf = Unpooled.buffer();
            CampAction.STREAM_CODEC.encode(buf, actions.get(tag));
            assertEquals(tag, buf.readUnsignedByte(), "tag of " + actions.get(tag));
        }
        CampActionPayload rect = new CampActionPayload(new CampAction.SetArea(RectArea.of(-5, 60, -5, 5, 66, 5)));
        assertEquals(rect, roundTrip(CampActionPayload.STREAM_CODEC, rect));
        CampActionPayload blank = new CampActionPayload(new CampAction.AddPost(BlockPos.ZERO, ""));
        assertEquals(blank, roundTrip(CampActionPayload.STREAM_CODEC, blank));

        CampActionPayload area = new CampActionPayload(new CampAction.AssignGuard(A, Optional.empty()));
        assertEquals(area, roundTrip(CampActionPayload.STREAM_CODEC, area));

        ByteBuf unknown = Unpooled.buffer();
        unknown.writeByte(14);
        assertThrows(DecoderException.class, () -> CampAction.STREAM_CODEC.decode(unknown), "tag 14 is free, not defined");
        ByteBuf longName = Unpooled.buffer();
        longName.writeByte(3);
        BlockPos.STREAM_CODEC.encode(longName, BlockPos.ZERO);
        ByteBufCodecs.stringUtf8(1000).encode(longName, "x".repeat(Limits.NAME_LENGTH + 1));
        assertThrows(DecoderException.class, () -> CampAction.STREAM_CODEC.decode(longName));
    }

    /** M4-S3: the camp part of the orders payload round-trips; NONE stays NONE; the post list is capped on the wire. */
    @Test
    void campInfoRoundTripsInTheOrdersPayload() {
        io.github.linusx1402.garrison.model.Camp camp = new io.github.linusx1402.garrison.model.Camp(A,
                GlobalPos.of(Level.NETHER, new BlockPos(10, 70, -4)), CircleArea.of(10, -4, 12, 68, 76),
                List.of(new Post(B, new BlockPos(12, 70, -4), "Camp post 1")));
        CampInfo info = new CampInfo(Optional.of(camp), 24, 2, true);
        assertEquals(info, roundTrip(CampInfo.STREAM_CODEC, info));
        // P3: the camp's route travels with it; a second route is cut off on the wire.
        PatrolRoute route = new PatrolRoute(B, "Camp route", List.of(new BlockPos(10, 70, -4), new BlockPos(14, 70, -4), new BlockPos(14, 70, 0)),
                Optional.of(0));
        CampInfo withRoute = new CampInfo(Optional.of(camp.withRoutes(List.of(route))), 24, 2, true);
        assertEquals(withRoute, roundTrip(CampInfo.STREAM_CODEC, withRoute));
        CampInfo twoRoutes = new CampInfo(Optional.of(camp.withRoutes(List.of(route, route.withName("Second")))), 24, 2, true);
        assertEquals(1, twoRoutes.camp().orElseThrow().routes().size());
        List<BlockPos> many33 = java.util.stream.IntStream.range(0, 40).mapToObj(i -> new BlockPos(i, 70, 0)).toList();
        CampInfo longRoute = new CampInfo(Optional.of(camp.withRoutes(List.of(new PatrolRoute(B, "Long", many33)))), 24, 2, true);
        assertEquals(32, longRoute.camp().orElseThrow().routes().getFirst().points().size(), "points are cut to the wire cap");
        assertEquals(longRoute, roundTrip(CampInfo.STREAM_CODEC, longRoute), "and the encode no longer throws");
        assertTrue(info.drawsCamp());
        assertEquals(CampInfo.NONE, roundTrip(CampInfo.STREAM_CODEC, CampInfo.NONE));
        assertFalse(new CampInfo(Optional.empty(), 24, 2, true).selected(), "no camp, nothing selected");

        OrdersTerritoryPayload campOnly = OrdersTerritoryPayload.campOnly(info);
        assertEquals(campOnly, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, campOnly));
        assertFalse(campOnly.isEmpty(), "a camp alone is something to draw");
        OrdersTerritoryPayload both = new OrdersTerritoryPayload(Optional.of(A), List.of(territory(1)),
                Optional.of(new OrdersFrame(new BlockPos(5, 70, -5), List.of(ChunkPos.pack(0, -1), ChunkPos.pack(-3, 4)), "Oakvale")), new CampInfo(Optional.of(camp), 24, 2, false));
        assertEquals(both, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, both));
        assertEquals(CampInfo.NONE, new OrdersTerritoryPayload(Optional.of(A), List.of()).camp());

        List<Post> many = new ArrayList<>();
        for (int i = 0; i < CampInfo.MAX_POSTS + 3; i++) many.add(new Post(UUID.randomUUID(), new BlockPos(i, 70, 0), "P" + i));
        CampInfo capped = new CampInfo(Optional.of(camp.withPosts(many)), 24, 8, false);
        assertEquals(CampInfo.MAX_POSTS, capped.camp().orElseThrow().posts().size());
        assertEquals(capped, roundTrip(CampInfo.STREAM_CODEC, capped));
    }

    // ---- M3-S1: assignments, the selected guard and followers ----------------------------------------------------

    private static final GuardAssignment POSTED = new GuardAssignment(Optional.of(A), Optional.of(B), 3,
            Optional.of(GlobalPos.of(Level.NETHER, new BlockPos(-7, 70, 9))));

    @Test
    void assignmentModeIsWorkedOutFromRoleHomeAndCentreAndRoundTrips() {
        GlobalPos centre = GlobalPos.of(Level.OVERWORLD, new BlockPos(10, 64, 10));
        GlobalPos own = GlobalPos.of(Level.OVERWORLD, new BlockPos(14, 64, 12));
        GuardAssignment circle = GuardAssignment.of(Optional.empty(), Optional.empty(), 0, Optional.of(own), "", GuardRole.HOME, Optional.of(centre));
        assertEquals(HomeMode.CIRCLE, circle.mode());
        assertEquals(true, circle.mayRoam());
        GuardAssignment roam = GuardAssignment.of(Optional.empty(), Optional.empty(), 0, Optional.of(centre), "", GuardRole.HOME, Optional.of(centre));
        assertEquals(HomeMode.SETTLEMENT, roam.mode());
        assertEquals(false, roam.mayRoam());
        GuardAssignment loner = GuardAssignment.of(Optional.empty(), Optional.empty(), 0, Optional.of(own), "", GuardRole.HOME, Optional.empty());
        assertEquals(HomeMode.CIRCLE, loner.mode());
        assertEquals(false, loner.mayRoam(), "no settlement, nothing to roam");
        GuardAssignment posted = GuardAssignment.of(Optional.empty(), Optional.empty(), 0, Optional.of(own), "", GuardRole.POST, Optional.of(centre));
        assertEquals(HomeMode.NONE, posted.mode());
        assertEquals(false, posted.mayRoam());
        for (GuardAssignment g : List.of(circle, roam, loner, posted)) assertEquals(g, roundTrip(GuardAssignment.STREAM_CODEC, g));
        assertEquals(HomeMode.NONE, POSTED.mode());
    }

    @Test
    void assignmentPlaceRoundTripsAndOldConstructorHasNone() {
        assertEquals("", POSTED.place());
        GuardAssignment named = new GuardAssignment(POSTED.post(), POSTED.route(), 3, POSTED.home(), "Gate");
        assertEquals(named, roundTrip(GuardAssignment.STREAM_CODEC, named));
        GuardAssignment longPlace = new GuardAssignment(Optional.empty(), Optional.empty(), 0, Optional.empty(), "P".repeat(NetLimits.TEXT + 50));
        assertEquals(NetLimits.TEXT, longPlace.place().length());
        assertEquals(longPlace, roundTrip(GuardAssignment.STREAM_CODEC, longPlace));
        assertEquals(Optional.empty(), new GuardStatus.Ownership("Alex", true, "Eastbrook", "").settlementId());
    }

    @Test
    void assignmentsRoundTripInEveryView() {
        assertEquals(POSTED, roundTrip(GuardAssignment.STREAM_CODEC, POSTED));
        assertEquals(GuardAssignment.NONE, roundTrip(GuardAssignment.STREAM_CODEC, GuardAssignment.NONE));
        GuardStatus status = new GuardStatus(true, GuardKind.VILLAGE, 7, null, null, null, null, B, POSTED);
        assertEquals(status, roundTripReg(GuardStatus.STREAM_CODEC, status));
        assertEquals(GuardStatus.NO_GUARD, new GuardStatus(false, GuardKind.VILLAGE, 0, null, null, null, null).guard());
        RosterRow row = new RosterRow(A, "Ulf", "Alex", GuardKind.VILLAGE, GuardRole.POST, Optional.of(B),
                GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), false, true, POSTED);
        assertEquals(row, roundTrip(RosterRow.STREAM_CODEC, row));
        RosterRow rider = new RosterRow(A, "Ulf", "Alex", GuardKind.VILLAGE, GuardRole.POST, Optional.of(B),
                GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), false, true, POSTED, true);
        assertEquals(rider, roundTrip(RosterRow.STREAM_CODEC, rider));
        PersonalRow p = personalRow(3, false);
        PersonalRow posted = new PersonalRow(p.guard(), p.entityId(), p.name(), p.kind(), p.role(), p.place(), p.lastPos(), p.loaded(),
                p.distance(), p.stuck(), p.follow(), p.savedFollowing(), p.maySimple(), p.mayFull(), p.settlementName(), p.mayMoveOut(), POSTED);
        assertEquals(posted, roundTripReg(PersonalRow.STREAM_CODEC, posted));
        PersonalRow mounted = new PersonalRow(p.guard(), p.entityId(), p.name(), p.kind(), p.role(), p.place(), p.lastPos(), p.loaded(),
                p.distance(), p.stuck(), p.follow(), p.savedFollowing(), p.maySimple(), p.mayFull(), p.settlementName(), p.mayMoveOut(), POSTED, true);
        assertEquals(mounted, roundTripReg(PersonalRow.STREAM_CODEC, mounted));
    }

    @Test
    void assignedShapesRoundTripAndAreCapped() {
        Assigned ulf = new Assigned(A, 2, "Ulf #2");
        TerritoryStatus status = new TerritoryStatus(List.of(), List.of(), 0, List.of(), List.of(ulf));
        assertEquals(status, roundTrip(TerritoryStatus.STREAM_CODEC, status));
        assertEquals(Optional.of(ulf), status.assignedAt(A));
        assertEquals(Optional.empty(), status.assignedAt(B));
        OrdersTerritoryPayload orders = new OrdersTerritoryPayload(Optional.of(A), List.of(territory(1)), Optional.empty(), CampInfo.NONE, List.of(ulf));
        assertEquals(orders, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, orders));
        assertEquals(Optional.of(ulf), orders.withCamp(CampInfo.NONE).assignedAt(A), "a new camp keeps the counts");

        List<Assigned> many = new ArrayList<>();
        for (int i = 0; i < NetLimits.ASSIGNED_SHAPES + 5; i++) many.add(new Assigned(new UUID(1L, i), 1, "Ä".repeat(60)));
        TerritoryStatus cappedStatus = new TerritoryStatus(List.of(), List.of(), 0, List.of(), many);
        assertEquals(NetLimits.STATUS_MARKS, roundTrip(TerritoryStatus.STREAM_CODEC, cappedStatus).assigned().size());
        OrdersTerritoryPayload cappedOrders = OrdersTerritoryPayload.campOnly(CampInfo.NONE, many);
        assertEquals(NetLimits.ASSIGNED_SHAPES, roundTrip(OrdersTerritoryPayload.STREAM_CODEC, cappedOrders).assigned().size());
        assertEquals(NetLimits.LABEL, many.getFirst().holder().length(), "a long name is cut");
    }

    @Test
    void focusAndFollowersRoundTrip() {
        for (Optional<UUID> guard : List.of(Optional.of(A), Optional.<UUID>empty())) {
            assertEquals(new GuardFocusPayload(guard), roundTrip(GuardFocusPayload.STREAM_CODEC, new GuardFocusPayload(guard)));
        }
        GuardFocus unloaded = new GuardFocus(A, -1, "Ä".repeat(NetLimits.TEXT + 9), 0x7F, GuardRole.CAMP_POST, Optional.empty(), POSTED, 12,
                GlobalPos.of(Level.END, new BlockPos(1, 2, 3)));
        assertEquals(NetLimits.TEXT, unloaded.name().length());
        assertFalse(unloaded.loaded());
        GuardFocusViewPayload view = new GuardFocusViewPayload(Optional.of(unloaded));
        assertEquals(view, roundTrip(GuardFocusViewPayload.STREAM_CODEC, view));
        assertEquals(GuardFocusViewPayload.EMPTY, roundTrip(GuardFocusViewPayload.STREAM_CODEC, GuardFocusViewPayload.EMPTY));

        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < NetLimits.FOLLOWERS + 5; i++) ids.add(i);
        FollowersPayload followers = new FollowersPayload(ids);
        assertEquals(NetLimits.FOLLOWERS, followers.guards().size());
        assertEquals(followers, roundTrip(FollowersPayload.STREAM_CODEC, followers));
    }

    // ---- M4-S4: the Personal Guards screen ----------------------------------------------------------------------

    private static PersonalRow personalRow(int n, boolean loaded) {
        return new PersonalRow(UUID.nameUUIDFromBytes(("g" + n).getBytes()), loaded ? 100 + n : -1, "Guard " + n, GuardKind.PERSONAL,
                GuardRole.CAMP_POST, "Camp post 1", GlobalPos.of(Level.OVERWORLD, new BlockPos(n, 64, -n)), loaded, loaded ? n : -1,
                n % 2 == 0, loaded ? FollowState.HOLDING_FOR_YOU : FollowState.NONE, !loaded, loaded, loaded && n % 3 == 0,
                n % 5 == 0 ? "Oakridge" : "", loaded && n % 5 == 0);
    }


    /** The settlement id of a row and the settlement tally of the view round-trip; the tally survives a cut row list. */
    @Test
    void personalViewCarriesSettlementIdsAndTallies() {
        UUID oak = UUID.nameUUIDFromBytes("oak".getBytes());
        PersonalRow p = personalRow(4, true);
        PersonalRow member = new PersonalRow(p.guard(), p.entityId(), p.name(), GuardKind.SETTLEMENT_OWNED, p.role(), p.place(), p.lastPos(),
                p.loaded(), p.distance(), p.stuck(), p.follow(), p.savedFollowing(), p.maySimple(), p.mayFull(), "Oakridge", true,
                GuardAssignment.NONE, false, Optional.empty(), "", false, io.github.linusx1402.garrison.naming.GuardGender.FEMALE, Optional.of(oak));
        assertEquals(member, roundTripReg(PersonalRow.STREAM_CODEC, member));
        assertEquals(Optional.empty(), roundTripReg(PersonalRow.STREAM_CODEC, p).settlementId());
        GlobalPos here = GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO);
        PersonalView view = new PersonalView(List.of(p), List.of(member), Optional.empty(), Optional.empty(), here, true, 8, 1, 300,
                PersonalView.NO_RANK, List.of(), List.of(), List.of(new SettlementTally(oak, "Oakridge", 300, 2, 12), new SettlementTally(A, "Far", 1, 0, -1)));
        PersonalView back = roundTripReg(PersonalView.STREAM_CODEC, view);
        assertEquals(view, back);
        assertEquals(300, back.settlements().get(0).count());
        assertEquals(-1, back.settlements().get(1).nearest());
    }

    /** P6: the multi-guard order round-trips with and without a board, at the list cap; over the cap or an unknown order fails to decode. */
    @Test
    void multiActionRoundTripsAndIsCapped() {
        PersonalAction.Multi withBoard = new PersonalAction.Multi(List.of(A, B), PersonalAction.MultiOrder.MOVE_IN, Optional.of(new BlockPos(3, 64, -9)));
        assertEquals(withBoard, roundTrip(PersonalActionPayload.STREAM_CODEC, new PersonalActionPayload(withBoard)).action());
        PersonalAction.Multi empty = new PersonalAction.Multi(List.of(), PersonalAction.MultiOrder.DISMISS, Optional.empty());
        assertEquals(empty, roundTrip(PersonalActionPayload.STREAM_CODEC, new PersonalActionPayload(empty)).action());
        List<UUID> atCap = new ArrayList<>();
        for (int i = 0; i < NetLimits.MULTI_GUARDS; i++) atCap.add(new UUID(0L, i));
        PersonalAction.Multi full = new PersonalAction.Multi(atCap, PersonalAction.MultiOrder.STAY, Optional.empty());
        assertEquals(full, roundTrip(PersonalActionPayload.STREAM_CODEC, new PersonalActionPayload(full)).action());
        RegistryFriendlyByteBuf tooMany = reg();
        tooMany.writeByte(12);
        ByteBufCodecs.VAR_INT.encode(tooMany, NetLimits.MULTI_GUARDS + 1);
        assertThrows(DecoderException.class, () -> PersonalAction.STREAM_CODEC.decode(tooMany));
    }

    /** Every personal action round-trips with its fixed tag (0-15); an unknown tag and an overlong name fail to decode. */
    @Test
    void personalActionsRoundTripWithTheirTags() {
        List<PersonalAction> actions = List.of(new PersonalAction.Refresh(), new PersonalAction.Follow(A), new PersonalAction.Unfollow(B),
                new PersonalAction.Stay(A), new PersonalAction.GuardCamp(A, Optional.of(B)), new PersonalAction.MoveIn(B, new BlockPos(3, 64, -9)),
                new PersonalAction.MoveOut(A), new PersonalAction.Dismiss(B), new PersonalAction.Rename(A, "Rex"), new PersonalAction.RecallAll(),
                new PersonalAction.Unassign(B), new PersonalAction.FollowAll(true),
                new PersonalAction.Multi(List.of(A, B), PersonalAction.MultiOrder.STAY, Optional.empty()),
                new PersonalAction.AddTrusted("Steve"), new PersonalAction.RemoveTrusted(B), new PersonalAction.CancelStay(A));
        for (int tag = 0; tag < actions.size(); tag++) {
            PersonalActionPayload p = new PersonalActionPayload(actions.get(tag));
            assertEquals(p, roundTrip(PersonalActionPayload.STREAM_CODEC, p));
            ByteBuf buf = Unpooled.buffer();
            PersonalAction.STREAM_CODEC.encode(buf, actions.get(tag));
            assertEquals(tag, buf.readUnsignedByte(), "tag of " + actions.get(tag));
        }
        PersonalActionPayload stopAll = new PersonalActionPayload(new PersonalAction.FollowAll(false));
        assertEquals(stopAll, roundTrip(PersonalActionPayload.STREAM_CODEC, stopAll));
        PersonalActionPayload noPost = new PersonalActionPayload(new PersonalAction.GuardCamp(A, Optional.empty()));
        assertEquals(noPost, roundTrip(PersonalActionPayload.STREAM_CODEC, noPost));
        PersonalActionPayload cancelAll = new PersonalActionPayload(new PersonalAction.Multi(List.of(A, B), PersonalAction.MultiOrder.CANCEL_STAY, Optional.empty()));
        assertEquals(cancelAll, roundTrip(PersonalActionPayload.STREAM_CODEC, cancelAll));
        ByteBuf unknown = Unpooled.buffer();
        unknown.writeByte(16);
        assertThrows(DecoderException.class, () -> PersonalAction.STREAM_CODEC.decode(unknown));
        ByteBuf longName = Unpooled.buffer();
        longName.writeByte(8);
        UUIDUtil.STREAM_CODEC.encode(longName, A);
        ByteBufCodecs.stringUtf8(1000).encode(longName, "x".repeat(Limits.NAME_LENGTH + 1));
        assertThrows(DecoderException.class, () -> PersonalAction.STREAM_CODEC.decode(longName));
    }

    /** The view round-trips full and empty; the lists are capped on the wire and on construction; names are cut. */
    @Test
    void personalViewRoundTripsAndIsCapped() {
        io.github.linusx1402.garrison.model.Camp camp = new io.github.linusx1402.garrison.model.Camp(A,
                GlobalPos.of(Level.NETHER, new BlockPos(10, 70, -4)), CircleArea.of(10, -4, 12, 68, 76),
                List.of(new Post(B, new BlockPos(12, 70, -4), "Camp post 1")));
        GlobalPos here = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 64, 1));
        List<PersonalRow> rows = new ArrayList<>();
        for (int i = 0; i < 12; i++) rows.add(personalRow(i, i % 2 == 0));
        PersonalView full = new PersonalView(rows, List.of(personalRow(40, true)), Optional.of(CampSummary.of(camp, 24, 2)),
                Optional.of(new PersonalView.NearBoard(new BlockPos(0, 64, 0), "Oakridge", 3, 8)), here, true, 8, 12, 1,
                new RankProgress(120.5, 100, 7, 25, false, false, true, 150, 200), List.of(new TrustEntry(A, "Bob"), new TrustEntry(B, "")), List.of("Alma", "Zora"));
        assertEquals(full, roundTripReg(PersonalViewPayload.STREAM_CODEC, new PersonalViewPayload(full)).view());
        CampSummary routed = CampSummary.of(camp.withRoutes(List.of(new io.github.linusx1402.garrison.model.PatrolRoute(B, "Fence", List.of(new BlockPos(11, 70, -4)), Optional.of(0)))), 24, 2);
        assertEquals(routed, roundTrip(CampSummary.STREAM_CODEC, routed));
        assertEquals(1, routed.routes().size());
        PersonalView empty = PersonalView.empty(here, 8);
        assertEquals(empty, roundTripReg(PersonalView.STREAM_CODEC, empty));

        PersonalRow longNames = new PersonalRow(A, 5, "n".repeat(100), GuardKind.SETTLEMENT_OWNED, GuardRole.AREA, "p".repeat(100), here,
                true, 3, false, FollowState.NONE, false, true, true, "s".repeat(100), true);
        assertEquals(NetLimits.TEXT, longNames.name().length());
        assertEquals(NetLimits.TEXT, longNames.settlementName().length());
        assertEquals(-1, personalRow(1, false).entityId(), "no entity id without a loaded guard");

        List<PersonalRow> many = new ArrayList<>();
        for (int i = 0; i < NetLimits.PERSONAL_ROWS + 5; i++) many.add(personalRow(i, false));
        List<PersonalRow> manyOwned = new ArrayList<>();
        for (int i = 0; i < NetLimits.OWNED_ROWS + 5; i++) manyOwned.add(personalRow(i, false));
        PersonalView capped = new PersonalView(many, manyOwned, Optional.empty(), Optional.empty(), here, false, 8, many.size(), manyOwned.size(), PersonalView.NO_RANK);
        assertEquals(NetLimits.PERSONAL_ROWS, capped.personal().size());
        assertEquals(NetLimits.OWNED_ROWS, capped.settlementOwned().size());
        assertEquals(capped, roundTripReg(PersonalView.STREAM_CODEC, capped));

        // A hand-made packet with one row too many fails to decode.
        RegistryFriendlyByteBuf tooMany = reg();
        ByteBufCodecs.VAR_INT.encode(tooMany, NetLimits.PERSONAL_ROWS + 1);
        assertThrows(DecoderException.class, () -> PersonalView.STREAM_CODEC.decode(tooMany));
    }

    // ---- B3-2: ride blockers and the check request ----------------------------------------------------------------

    /** The blocker payload and the request round-trip; a list over the cap and an unknown reason fail to decode without reading the cells. */
    @Test
    void rideBlockersRoundTripAndAreBounded() {
        List<RideBlockersPayload.BlockerCell> atCap = new ArrayList<>();
        for (int i = 0; i < io.github.linusx1402.garrison.rules.RideCheck.MAX_BLOCKERS; i++) {
            atCap.add(new RideBlockersPayload.BlockerCell(new BlockPos(i, 64, -i),
                    io.github.linusx1402.garrison.rules.Rideable.Reason.values()[i % io.github.linusx1402.garrison.rules.Rideable.Reason.values().length]));
        }
        RideBlockersPayload full = new RideBlockersPayload(A, B, atCap);
        assertEquals(full, roundTrip(RideBlockersPayload.STREAM_CODEC, full));
        RideBlockersPayload whole = new RideBlockersPayload(A, RideBlockersPayload.WHOLE, List.of());
        assertEquals(whole, roundTrip(RideBlockersPayload.STREAM_CODEC, whole));
        // The constructor itself never keeps more than the cap.
        atCap.add(new RideBlockersPayload.BlockerCell(BlockPos.ZERO, io.github.linusx1402.garrison.rules.Rideable.Reason.LADDER));
        assertEquals(io.github.linusx1402.garrison.rules.RideCheck.MAX_BLOCKERS, new RideBlockersPayload(A, B, atCap).cells().size());

        RegistryFriendlyByteBuf tooMany = reg();
        UUIDUtil.STREAM_CODEC.encode(tooMany, A);
        UUIDUtil.STREAM_CODEC.encode(tooMany, B);
        ByteBufCodecs.VAR_INT.encode(tooMany, io.github.linusx1402.garrison.rules.RideCheck.MAX_BLOCKERS + 1);
        assertThrows(DecoderException.class, () -> RideBlockersPayload.STREAM_CODEC.decode(tooMany), "claimed size above the cap, no cells follow");

        ByteBuf badReason = Unpooled.buffer();
        UUIDUtil.STREAM_CODEC.encode(badReason, A);
        UUIDUtil.STREAM_CODEC.encode(badReason, B);
        ByteBufCodecs.VAR_INT.encode(badReason, 1);
        BlockPos.STREAM_CODEC.encode(badReason, BlockPos.ZERO);
        ByteBufCodecs.VAR_INT.encode(badReason, io.github.linusx1402.garrison.rules.Rideable.Reason.values().length);
        assertThrows(DecoderException.class, () -> RideBlockersPayload.STREAM_CODEC.decode(badReason), "unknown reason ordinal");

        for (RideCheckRequestPayload request : List.of(new RideCheckRequestPayload(A, Optional.empty(), Optional.empty()),
                new RideCheckRequestPayload(A, Optional.of(B), Optional.of(new BlockPos(3, 64, -9))))) {
            assertEquals(request, roundTrip(RideCheckRequestPayload.STREAM_CODEC, request));
        }
    }

    @Test
    void guardVitalsPayloadRoundTrips() {
        net.minecraft.resources.Identifier strength = net.minecraft.resources.Identifier.withDefaultNamespace("strength");
        net.minecraft.resources.Identifier other = net.minecraft.resources.Identifier.fromNamespaceAndPath("othermod", "bleeding");
        for (GuardVitalsPayload payload : List.of(
                new GuardVitalsPayload(3, 0, 0, List.of()),
                new GuardVitalsPayload(4, 6.5F, GuardVitals.WITHER, List.of(
                        new GuardVitalsPayload.EffectView(strength, 1, 600),
                        new GuardVitalsPayload.EffectView(other, 0, -1))))) {
            assertEquals(payload, roundTrip(GuardVitalsPayload.STREAM_CODEC, payload));
        }
    }

    @Test
    void guardVitalsPayloadRejectsTooManyEffects() {
        net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.withDefaultNamespace("speed");
        List<GuardVitalsPayload.EffectView> many = new ArrayList<>();
        for (int i = 0; i <= NetLimits.SHOWN_EFFECTS; i++) many.add(new GuardVitalsPayload.EffectView(id, i, 20));
        GuardVitalsPayload payload = new GuardVitalsPayload(1, 0, 0, many);
        ByteBuf buf = Unpooled.buffer();
        assertThrows(RuntimeException.class, () -> GuardVitalsPayload.STREAM_CODEC.encode(buf, payload));
        ByteBuf raw = Unpooled.buffer();
        ByteBufCodecs.VAR_INT.encode(raw, 1);
        raw.writeFloat(0);
        ByteBufCodecs.VAR_INT.encode(raw, 0);
        ByteBufCodecs.VAR_INT.encode(raw, NetLimits.SHOWN_EFFECTS + 1);
        assertThrows(DecoderException.class, () -> GuardVitalsPayload.STREAM_CODEC.decode(raw));
    }

    @Test
    void guardVitalsDelegates() {
        GuardVitals v = new GuardVitals(7, 20, 2, GuardVitals.POISON);
        assertEquals(v, roundTrip(GuardVitals.STREAM_CODEC, v));
    }

    @Test
    void landInfoRoundTripsAndBoundsAreEnforced() {
        CostLine cost = new CostLine(net.minecraft.resources.Identifier.withDefaultNamespace("emerald"), false, 32, 10);
        CostLine tag = new CostLine(net.minecraft.resources.Identifier.withDefaultNamespace("logs"), true, 64, 64);
        UpgradeInfo up = new UpgradeInfo(io.github.linusx1402.garrison.land.SettlementLevel.VILLAGE, 64, 32, 200.5, 120, List.of(cost, tag), true);
        LandInfo info = new LandInfo(io.github.linusx1402.garrison.land.SettlementLevel.HAMLET, 36, 16, ChunkPos.pack(-3, 4),
                List.of(ChunkPos.pack(0, 0), ChunkPos.pack(-1, -1)), true,
                List.of(new NeighbourLand("Oakvale", List.of(ChunkPos.pack(5, 5)))), Optional.of(up), List.of(ChunkPos.pack(0, 0)));
        assertEquals(info, roundTrip(LandInfo.STREAM_CODEC, info));
        assertEquals(LandInfo.NONE, roundTrip(LandInfo.STREAM_CODEC, LandInfo.NONE));
        int max = Limits.LAND_CHUNKS_MAX;
        List<Long> over = new java.util.ArrayList<>();
        for (int i = 0; i <= max; i++) over.add(ChunkPos.pack(i, 0));
        assertThrows(io.netty.handler.codec.EncoderException.class, () -> LandInfo.STREAM_CODEC.encode(Unpooled.buffer(),
                new LandInfo(LandInfo.NONE.level(), 0, 0, 0, over, false, List.of(), Optional.empty(), List.of())));
        assertThrows(io.netty.handler.codec.EncoderException.class, () -> LandInfo.STREAM_CODEC.encode(Unpooled.buffer(),
                new LandInfo(LandInfo.NONE.level(), 0, 0, 0, List.of(), false, List.of(), Optional.empty(), over)));
        List<Long> tooMany = new java.util.ArrayList<>();
        for (int i = 0; i <= Limits.LAND_CHUNKS_MAX; i++) tooMany.add(ChunkPos.pack(i, 0));
        assertThrows(io.netty.handler.codec.EncoderException.class, () -> LandInfo.STREAM_CODEC.encode(Unpooled.buffer(),
                new LandInfo(LandInfo.NONE.level(), 0, 0, 0, List.of(), false, List.of(new NeighbourLand("x", tooMany)), Optional.empty(), List.of())));
    }

    /** Far claims with negative coordinates survive the compact offsets. */
    @Test
    void neighbourLandRoundTripsFarAndNegativeChunks() {
        List<Long> chunks = List.of(ChunkPos.pack(-1_900_000, 1_900_000), ChunkPos.pack(-1_899_999, 1_900_001), ChunkPos.pack(-1_899_990, 1_899_000),
                ChunkPos.pack(1_000_000, -1_000_000), ChunkPos.pack(0, 0));
        NeighbourLand far = new NeighbourLand("Far", chunks);
        ByteBuf buf = Unpooled.buffer();
        NeighbourLand.STREAM_CODEC.encode(buf, far);
        assertEquals(far, NeighbourLand.STREAM_CODEC.decode(buf));
        assertEquals(new NeighbourLand("E", List.of()), roundTrip(NeighbourLand.STREAM_CODEC, new NeighbourLand("E", List.of())));
    }

    /** Worst case the server sends: full own and blocked lists with negative coordinates (longest varlongs), the most neighbour chunks spread far apart in the most settlements, longest names. */
    @Test
    void landInfoWorstCaseStaysFarBelowThePacketLimit() {
        List<Long> own = new java.util.ArrayList<>();
        for (int i = 0; i < Limits.LAND_CHUNKS_MAX; i++) own.add(ChunkPos.pack(-1_000_000 - i, -1_000_000));
        List<NeighbourLand> neighbours = new java.util.ArrayList<>();
        int each = Limits.LAND_NEIGHBOUR_CHUNKS / Limits.LAND_NEIGHBOURS;
        for (int g = 0; g < Limits.LAND_NEIGHBOURS; g++) {
            List<Long> chunks = new java.util.ArrayList<>();
            for (int i = 0; i < each; i++) chunks.add(ChunkPos.pack(i % 2 == 0 ? -1_900_000 + i * 1_000 : 1_900_000 - i * 1_000, i % 3 == 0 ? 1_800_000 - g : -1_800_000 + g));
            neighbours.add(new NeighbourLand("\u20AC".repeat(NetLimits.TEXT), chunks));
        }
        List<CostLine> costs = new java.util.ArrayList<>();
        for (int i = 0; i < io.github.linusx1402.garrison.rules.UpgradeCost.MAX_ENTRIES; i++) {
            costs.add(new CostLine(net.minecraft.resources.Identifier.withDefaultNamespace("emerald_block"), false, 4096, 4096));
        }
        LandInfo worst = new LandInfo(io.github.linusx1402.garrison.land.SettlementLevel.TOWN, 100, 48, Long.MIN_VALUE, own, true, neighbours,
                Optional.of(new UpgradeInfo(io.github.linusx1402.garrison.land.SettlementLevel.CASTLE, 144, 64, 300, 300, costs, false)), own);
        ByteBuf buf = Unpooled.buffer();
        LandInfo.STREAM_CODEC.encode(buf, worst);
        assertEquals(worst, LandInfo.STREAM_CODEC.decode(buf));
        // A clientbound custom payload may be 1 MiB; the land part, with every claim of the dimension, must stay under 384 KiB of it.
        assertTrue(buf.writerIndex() < 384 * 1024, "land part is " + buf.writerIndex() + " bytes");
    }
}
