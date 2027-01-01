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
        return new Territory(A, "North wall", B,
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
        roundTrip(PlayerStanding.CODEC, s.withRaids(Map.of(A, new RepeatCounter(1.5, 5), B, new RepeatCounter(0.5, 7))));
        // a standing saved before raids were counted per village has no such field and still loads
        var old = PlayerStanding.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow().getAsJsonObject();
        old.remove("raids_by_settlement");
        assertEquals(s, PlayerStanding.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow());
        assertEquals(Map.of(), s.raidsBySettlement());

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
        assertFalse(saved.has("owner_id"), "the old owner key is read and ignored, never written");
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

    private static final GlobalPos HELD = GlobalPos.of(Level.OVERWORLD, new BlockPos(7, 64, 8));

    private static final GuardDuty FULL_DUTY = new GuardDuty(GuardRole.POST, Optional.of(A), Optional.of(B),
            Optional.of(A), Optional.of(B), Optional.of(GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3))),
            Optional.of(A), new Membership(Optional.of(B), Optional.of(A), 123_456L, false), GuardDuty.MODEL_VERSION);

    @Test
    void dutyMembershipAndVersionRoundTrip() {
        roundTrip(GuardDuty.CODEC, FULL_DUTY);
        roundTrip(GuardDuty.CODEC, GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        roundTrip(GuardDuty.CODEC, FULL_DUTY.withModelVersion(GuardDuty.LEGACY));
        roundTrip(GuardDuty.CODEC, GuardDuty.UNASSIGNED);
        assertEquals(GuardDuty.MODEL_VERSION, GuardDuty.UNASSIGNED.modelVersion());
        assertEquals(Membership.NONE, GuardDuty.UNASSIGNED.membership());

        var json = GuardDuty.CODEC.encodeStart(JsonOps.INSTANCE, GuardDuty.UNASSIGNED).getOrThrow().getAsJsonObject();
        assertEquals(GuardDuty.MODEL_VERSION, json.get("model_version").getAsInt(), "current version is written");
        var full = GuardDuty.CODEC.encodeStart(JsonOps.INSTANCE, FULL_DUTY).getOrThrow().getAsJsonObject();
        for (String k : List.of("settlement", "origin", "member_since", "model_version")) {
            assertTrue(full.has(k), "flat key " + k + " in " + full);
        }
        assertFalse(full.has("membership"), "membership is flattened, not nested");
    }

    @Test
    void heldHomeIsOptionalAndOnlyKeptWhileStaying() {
        GuardDuty staying = FULL_DUTY.withRole(GuardRole.STAY).withHeldHome(Optional.of(HELD));
        roundTrip(GuardDuty.CODEC, staying);
        assertEquals(Optional.of(HELD), GuardDuty.CODEC.parse(JsonOps.INSTANCE, GuardDuty.CODEC.encodeStart(JsonOps.INSTANCE, staying).getOrThrow()).getOrThrow().heldHome());
        var json = GuardDuty.CODEC.encodeStart(JsonOps.INSTANCE, staying).getOrThrow().getAsJsonObject();
        assertTrue(json.has("held_home"));
        json.remove("held_home");
        GuardDuty old = GuardDuty.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.empty(), old.heldHome(), "an old save has no held home");
        assertEquals(GuardRole.STAY, old.role());
        assertFalse(GuardDuty.CODEC.encodeStart(JsonOps.INSTANCE, FULL_DUTY).getOrThrow().getAsJsonObject().has("held_home"));
        assertEquals(Optional.empty(), staying.withRole(GuardRole.HOME).heldHome(), "dropped when the role is not STAY");
        assertEquals(Optional.empty(), FULL_DUTY.withHeldHome(Optional.of(HELD)).heldHome());
    }

    @Test
    void legacyDutyLoadsWithoutMembership() {
        // A duty as 07a3a3c wrote it: no membership keys, no model_version.
        var json = new com.google.gson.JsonObject();
        json.addProperty("role", "area");
        for (String k : List.of("commander", "leader", "territory_id", "post_id", "route_id")) {
            json.add(k, net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, k.equals("leader") ? B : A).getOrThrow());
        }
        GlobalPos home = GlobalPos.of(Level.OVERWORLD, new BlockPos(4, 5, 6));
        json.add("home", GlobalPos.CODEC.encodeStart(JsonOps.INSTANCE, home).getOrThrow());
        GuardDuty loaded = GuardDuty.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Membership.NONE, loaded.membership());
        assertEquals(GuardDuty.LEGACY, loaded.modelVersion());
        assertEquals(GuardRole.AREA, loaded.role());
        assertEquals(Optional.of(A), loaded.commander());
        assertEquals(Optional.of(B), loaded.leader());
        assertEquals(Optional.of(A), loaded.territoryId());
        assertEquals(Optional.of(A), loaded.routeId());
        assertEquals(Optional.of(home), loaded.home());
    }

    @Test
    void malformedNewDutyFieldsFallBack() {
        var json = GuardDuty.CODEC.encodeStart(JsonOps.INSTANCE, FULL_DUTY).getOrThrow().getAsJsonObject();
        json.addProperty("member_since", "x");
        json.addProperty("settlement", 5);
        json.addProperty("origin", "not-a-uuid");
        json.addProperty("pending_village", "maybe");
        json.addProperty("model_version", "a");
        GuardDuty loaded = GuardDuty.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(FULL_DUTY.role(), loaded.role());
        assertEquals(FULL_DUTY.commander(), loaded.commander());
        assertEquals(FULL_DUTY.home(), loaded.home());
        assertEquals(FULL_DUTY.territoryId(), loaded.territoryId());
        assertEquals(Membership.NONE, loaded.membership());
        assertEquals(GuardDuty.LEGACY, loaded.modelVersion());

        var nbt = (net.minecraft.nbt.CompoundTag) GuardDuty.CODEC.encodeStart(NbtOps.INSTANCE, FULL_DUTY).getOrThrow();
        nbt.putString("member_since", "x");
        nbt.putInt("settlement", 5);
        nbt.putString("model_version", "a");
        GuardDuty fromNbt = GuardDuty.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        assertEquals(FULL_DUTY.commander(), fromNbt.commander());
        assertEquals(FULL_DUTY.home(), fromNbt.home());
        assertEquals(Optional.empty(), fromNbt.membership().settlement());
        assertEquals(0L, fromNbt.membership().memberSince());
        assertEquals(FULL_DUTY.membership().origin(), fromNbt.membership().origin());
        assertEquals(GuardDuty.LEGACY, fromNbt.modelVersion());
    }

    @Test
    void everyWithKeepsMembershipAndVersion() {
        GuardDuty d = FULL_DUTY.withModelVersion(7);
        Membership m = d.membership();
        List<GuardDuty> changed = List.of(
                d.withRole(GuardRole.AREA), d.withCommander(Optional.empty()), d.withLeader(Optional.empty()),
                d.withTerritoryId(Optional.empty()), d.withPostId(Optional.empty()), d.withHome(Optional.empty()),
                d.withRouteId(Optional.empty()));
        for (GuardDuty c : changed) {
            assertEquals(m, c.membership(), c.toString());
            assertEquals(7, c.modelVersion(), c.toString());
        }
        assertEquals(7, d.withMembership(Membership.NONE).modelVersion());
        assertEquals(Membership.NONE, d.withMembership(Membership.NONE).membership());
        assertEquals(m, d.withModelVersion(3).membership());
        assertEquals(3, d.withModelVersion(3).modelVersion());
        assertEquals(d.commander(), d.owner());
    }

    @Test
    void compatConstructorsAreCurrent() {
        GuardDuty six = new GuardDuty(GuardRole.HOME, Optional.of(A), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        GuardDuty seven = new GuardDuty(GuardRole.HOME, Optional.of(A), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(B));
        for (GuardDuty d : List.of(six, seven)) {
            assertEquals(GuardDuty.MODEL_VERSION, d.modelVersion());
            assertEquals(Membership.NONE, d.membership());
        }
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

    @Test
    void rosterEntryRoundTrip() {
        GlobalPos pos = GlobalPos.of(Level.NETHER, new BlockPos(-7, 70, 9));
        RosterEntry full = new RosterEntry(A, "Bertram", Optional.of(B), Optional.of(A), GuardRole.PATROL,
                Optional.of(B), pos, 123_456L, 99L, true, true);
        roundTrip(RosterEntry.CODEC, full);
        roundTrip(RosterEntry.CODEC, new RosterEntry(B, "", Optional.of(A), Optional.empty(), GuardRole.HOME,
                Optional.empty(), pos, 0L, 0L, false, false));
        roundTrip(RosterEntry.LENIENT_LIST, List.of(full));
        RosterEntry recruited = new RosterEntry(B, "", Optional.of(A), Optional.empty(), GuardRole.STAY,
                Optional.empty(), pos, 5L, 0L, false, false, Optional.of(A));
        roundTrip(RosterEntry.CODEC, recruited);
        assertEquals(Optional.of(A), recruited.withSeen(pos, 9L).origin(), "a new sighting keeps the origin");
        assertEquals(Optional.of(A), recruited.withoutSettlement().origin(), "leaving a settlement keeps the origin");
        RosterEntry posted = new RosterEntry(B, "", Optional.empty(), Optional.of(A), GuardRole.POST, Optional.of(A), pos, 5L, 0L,
                false, false, Optional.empty(), Optional.of(A), Optional.of(B), Optional.of(pos));
        roundTrip(RosterEntry.CODEC, posted);
        assertEquals(List.of(Optional.of(A), Optional.of(B), Optional.of(pos)),
                List.of(posted.withSeen(pos, 9L).post(), posted.withSeen(pos, 9L).route(), posted.withSeen(pos, 9L).home()));
    }

    @Test
    void rosterEntryWithoutOriginDecodes() {
        GlobalPos pos = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3));
        var json = new com.google.gson.JsonObject();
        json.add("guard", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, A).getOrThrow());
        json.add("last_pos", GlobalPos.CODEC.encodeStart(JsonOps.INSTANCE, pos).getOrThrow());
        json.add("owner", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, B).getOrThrow());
        assertEquals(Optional.empty(), RosterEntry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().origin(), "saves from before M3b-S2");
        json.addProperty("origin", "not-a-uuid");
        RosterEntry broken = RosterEntry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.empty(), broken.origin(), "a malformed origin falls back to none");
        assertEquals(Optional.of(B), broken.owner(), "and the rest is kept");
    }

    @Test
    void rosterEntryLenientDecoding() {
        GlobalPos pos = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3));
        var json = new com.google.gson.JsonObject();
        json.add("guard", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, A).getOrThrow());
        json.add("last_pos", GlobalPos.CODEC.encodeStart(JsonOps.INSTANCE, pos).getOrThrow());
        RosterEntry minimal = RosterEntry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(new RosterEntry(A, "", Optional.empty(), Optional.empty(), GuardRole.UNASSIGNED, Optional.empty(),
                pos, 0L, 0L, false, false), minimal);
        assertTrue(minimal.post().isEmpty() && minimal.route().isEmpty() && minimal.home().isEmpty(), "saves from before posts were listed");

        // Malformed optional fields fall back one by one; the rest is kept.
        json.add("owner", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, B).getOrThrow());
        json.addProperty("name", 5);
        json.addProperty("settlement", "not-a-uuid");
        json.addProperty("role", "bogus");
        json.addProperty("last_seen", "x");
        json.addProperty("stuck", "maybe");
        json.addProperty("post", "not-a-uuid");
        json.addProperty("home", 3);
        RosterEntry messy = RosterEntry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.of(B), messy.owner());
        assertEquals(GuardRole.UNASSIGNED, messy.role());
        assertEquals(Optional.empty(), messy.settlement());
        assertEquals(0L, messy.lastSeen());
        assertFalse(messy.stuck());
        assertTrue(messy.post().isEmpty() && messy.home().isEmpty());

        // Required fields: without them the entry is unreadable, and the list skips it.
        var noPos = new com.google.gson.JsonObject();
        noPos.add("guard", json.get("guard"));
        assertTrue(RosterEntry.CODEC.parse(JsonOps.INSTANCE, noPos).isError());
        var list = new com.google.gson.JsonArray();
        list.add(noPos);
        list.add(new com.google.gson.JsonPrimitive("junk"));
        list.add(json);
        assertEquals(List.of(messy), RosterEntry.LENIENT_LIST.parse(JsonOps.INSTANCE, list).getOrThrow());
    }

    /** M4-S2: the camp roles are saved by name; a roster entry of a camp guard reads back, a newer unknown role falls back. */
    @Test
    void campRolesByName() {
        assertEquals("camp", GuardRole.CAMP.getSerializedName());
        assertEquals("camp_post", GuardRole.CAMP_POST.getSerializedName());
        assertEquals(GuardRole.CAMP_POST, GuardRole.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonPrimitive("camp_post")).getOrThrow());
        assertTrue(GuardRole.CAMP.isCamp() && GuardRole.CAMP_POST.isCamp() && !GuardRole.POST.isCamp() && !GuardRole.AREA.isCamp());
        // Appended to the enum: the older ordinals (stream codec) are unchanged.
        assertEquals(5, GuardRole.PATROL.ordinal());
        assertEquals(6, GuardRole.CAMP.ordinal());
        // P3: the route role is appended after the post role, saved by name, and counts as a camp role.
        assertEquals(8, GuardRole.CAMP_ROUTE.ordinal());
        assertEquals("camp_route", GuardRole.CAMP_ROUTE.getSerializedName());
        assertEquals(GuardRole.CAMP_ROUTE, GuardRole.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonPrimitive("camp_route")).getOrThrow());
        assertTrue(GuardRole.CAMP_ROUTE.isCamp());
        GlobalPos pos = GlobalPos.of(Level.NETHER, new BlockPos(1, 2, 3));
        RosterEntry entry = new RosterEntry(A, "Ana", Optional.of(B), Optional.empty(), GuardRole.CAMP_POST, Optional.empty(),
                pos, 10L, 0L, false, false);
        roundTrip(RosterEntry.CODEC, entry);
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.CAMP).withCommander(Optional.of(B)).withHome(Optional.of(pos));
        roundTrip(GuardDuty.CODEC, duty);
    }
}
