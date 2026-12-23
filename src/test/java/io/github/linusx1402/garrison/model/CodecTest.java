package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class CodecTest {
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static <T> void roundTrip(Codec<T> codec, T value) {
        var json = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
        assertEquals(value, codec.parse(JsonOps.INSTANCE, json).getOrThrow());
        var nbt = codec.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
        assertEquals(value, codec.parse(NbtOps.INSTANCE, nbt).getOrThrow());
    }

    private static <T> T stream(StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf buf = Unpooled.buffer();
        codec.encode(buf, value);
        T out = codec.decode(buf);
        assertEquals(0, buf.readableBytes());
        return out;
    }

    private static Territory sampleTerritory() {
        return new Territory(A, "North wall", B, A,
                List.of(new AreaEntry(A, RectArea.of(-3, 60, -9, 4, 70, 8)),
                        new AreaEntry(B, CircleArea.of(-100, 50, 12, 55, 80))),
                List.of(new Post(A, new BlockPos(-1, 64, 3))),
                List.of(new PatrolRoute(A, "Wall walk", List.of(new BlockPos(1, 2, 3), new BlockPos(-4, 5, -6), new BlockPos(7, 8, 9)), Optional.of(1)),
                        new PatrolRoute(B, "Gate", List.of(new BlockPos(0, 1, 2)))));
    }

    @Test
    void areaCodecs() {
        for (Area a : List.of(RectArea.of(-3, 60, -9, 4, 70, 8), CircleArea.of(-100, 50, 12, 55, 80))) {
            roundTrip(Area.CODEC, a);
            assertEquals(a, stream(Area.STREAM_CODEC, a));
        }
    }

    @Test
    void unknownAreaTypeIsAnError() {
        var json = new com.google.gson.JsonObject();
        json.addProperty("type", "triangle");
        assertTrue(Area.CODEC.parse(JsonOps.INSTANCE, json).isError());
    }

    @Test
    void entryPostTerritorySettlementCodecs() {
        AreaEntry entry = new AreaEntry(A, CircleArea.of(1, 2, 3, 4, 5));
        roundTrip(AreaEntry.CODEC, entry);
        assertEquals(entry, stream(AreaEntry.STREAM_CODEC, entry));

        Post post = new Post(B, new BlockPos(-7, 8, 9));
        roundTrip(Post.CODEC, post);
        assertEquals(post, stream(Post.STREAM_CODEC, post));

        Territory t = sampleTerritory();
        roundTrip(Territory.CODEC, t);
        assertEquals(t, stream(Territory.STREAM_CODEC, t));

        Settlement s = new Settlement(A, SettlementKind.BOARD, Level.NETHER, new BlockPos(-1000, 64, 2000));
        roundTrip(Settlement.CODEC, s);
        assertEquals(s, stream(Settlement.STREAM_CODEC, s));
    }

    @Test
    void roleAndKindStreamCodecs() {
        for (GuardRole r : GuardRole.values()) {
            assertEquals(r, stream(GuardRole.STREAM_CODEC, r));
            roundTrip(GuardRole.CODEC, r);
        }
        for (SettlementKind k : SettlementKind.values()) {
            assertEquals(k, stream(SettlementKind.STREAM_CODEC, k));
        }
    }

    @Test
    void streamCodecsRejectOversizedLists() {
        Territory big = sampleTerritory().withRoutes(List.of(new PatrolRoute(A, "r",
                java.util.stream.IntStream.range(0, Limits.PATROL_POINTS + 1).mapToObj(i -> new BlockPos(i, 0, 0)).toList())));
        Territory manyRoutes = sampleTerritory().withRoutes(java.util.stream.IntStream.range(0, Limits.ROUTES_PER_TERRITORY + 1)
                .mapToObj(i -> new PatrolRoute(UUID.randomUUID(), "r" + i, List.of())).toList());
        assertThrows(RuntimeException.class, () -> Territory.STREAM_CODEC.encode(Unpooled.buffer(), manyRoutes));
        ByteBuf buf = Unpooled.buffer();
        Territory.STREAM_CODEC.encode(buf, sampleTerritory());
        assertDoesNotThrow(() -> Territory.STREAM_CODEC.decode(buf));
        assertThrows(RuntimeException.class, () -> Territory.STREAM_CODEC.encode(Unpooled.buffer(), big));

        Territory longName = sampleTerritory().withName("x".repeat(Limits.NAME_LENGTH + 1));
        assertThrows(RuntimeException.class, () -> Territory.STREAM_CODEC.encode(Unpooled.buffer(), longName));
    }

    @Test
    void standingAndDutyCodecs() {
        PlayerStanding s = PlayerStanding.EMPTY
                .withReputation(123.5).withCommander(true).withDefenceKills(7).withRaidWon(true)
                .withActivity(Activity.CURE, new RepeatCounter(2.5, 4000))
                .withHelp(A, new RepeatCounter(1.5, 99))
                .withTrusted(B, true).withLastKnownName("Steve");
        roundTrip(PlayerStanding.CODEC, s);
        roundTrip(PlayerStanding.CODEC, PlayerStanding.EMPTY);

        GuardDuty d = GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withCommander(Optional.of(A)).withLeader(Optional.of(B))
                .withTerritoryId(Optional.of(A)).withPostId(Optional.of(B))
                .withHome(Optional.of(GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3))));
        roundTrip(GuardDuty.CODEC, d);
        roundTrip(GuardDuty.CODEC, d.withRouteId(Optional.of(A)));
        roundTrip(GuardDuty.CODEC, GuardDuty.UNASSIGNED);
    }

    
    @Test
    void routesAndPostNamesCodecs() {
        PatrolRoute route = new PatrolRoute(A, "Wall", List.of(new BlockPos(1, 2, 3), new BlockPos(4, 5, 6)), Optional.of(0));
        roundTrip(PatrolRoute.CODEC, route);
        assertEquals(route, stream(PatrolRoute.STREAM_CODEC, route));
        PatrolRoute noJoin = new PatrolRoute(B, "", List.of(new BlockPos(1, 2, 3)));
        roundTrip(PatrolRoute.CODEC, noJoin);
        assertEquals(noJoin, stream(PatrolRoute.STREAM_CODEC, noJoin));
        assertEquals(Optional.empty(), new PatrolRoute(A, "x", List.of(new BlockPos(0, 0, 0)), Optional.of(0)).join(), "join needs two points");
        assertEquals(Optional.empty(), new PatrolRoute(A, "x", List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), Optional.of(5)).join());

        Post named = new Post(B, new BlockPos(-7, 8, 9), "Gate");
        roundTrip(Post.CODEC, named);
        assertEquals(named, stream(Post.STREAM_CODEC, named));
        assertThrows(RuntimeException.class, () -> Post.STREAM_CODEC.encode(Unpooled.buffer(), named.withName("x".repeat(Limits.NAME_LENGTH + 1))));

        var legacyPost = new com.google.gson.JsonObject();
        legacyPost.add("id", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, B).getOrThrow());
        legacyPost.add("pos", BlockPos.CODEC.encodeStart(JsonOps.INSTANCE, new BlockPos(1, 2, 3)).getOrThrow());
        assertEquals("", Post.CODEC.parse(JsonOps.INSTANCE, legacyPost).getOrThrow().name());
    }

    @Test
    void legacyPatrolListLoadsAsRouteOne() {
        var json = new com.google.gson.JsonObject();
        json.add("id", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, A).getOrThrow());
        json.addProperty("name", "Old");
        json.add("settlement_id", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, B).getOrThrow());
        json.add("owner_id", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, A).getOrThrow());
        var patrol = new com.google.gson.JsonArray();
        List<BlockPos> points = List.of(new BlockPos(1, 64, 1), new BlockPos(9, 64, 1), new BlockPos(9, 64, 9));
        for (BlockPos p : points) patrol.add(BlockPos.CODEC.encodeStart(JsonOps.INSTANCE, p).getOrThrow());
        json.add("patrol", patrol);
        Territory loaded = Territory.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(1, loaded.routes().size());
        assertEquals("Route 1", loaded.routes().getFirst().name());
        assertEquals(points, loaded.routes().getFirst().points());
        assertEquals(Optional.empty(), loaded.routes().getFirst().join());
        assertEquals(loaded, Territory.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(), "same id on every load");
        var saved = Territory.CODEC.encodeStart(JsonOps.INSTANCE, loaded).getOrThrow().getAsJsonObject();
        assertFalse(saved.has("patrol"), "saved in the new shape");
        assertEquals(loaded, Territory.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow());

        var empty = new com.google.gson.JsonObject();
        for (String k : List.of("id", "name", "settlement_id", "owner_id")) empty.add(k, json.get(k));
        assertTrue(Territory.CODEC.parse(JsonOps.INSTANCE, empty).getOrThrow().routes().isEmpty());
    }

    @Test
    void dutyWithoutRouteIdLoads() {
        var json = new com.google.gson.JsonObject();
        json.addProperty("role", "patrol");
        GuardDuty loaded = GuardDuty.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.empty(), loaded.routeId());
    }

    @Test
    void withMethodsDoNotMutate() {
        PlayerStanding s = PlayerStanding.EMPTY.withTrusted(A, true);
        assertTrue(s.trusts(A));
        assertFalse(PlayerStanding.EMPTY.trusts(A));
        assertFalse(s.withTrusted(A, false).trusts(A));
        assertEquals(Map.of(), PlayerStanding.EMPTY.activity());
        assertEquals(Set.of(), PlayerStanding.EMPTY.trusted());
    }
}
