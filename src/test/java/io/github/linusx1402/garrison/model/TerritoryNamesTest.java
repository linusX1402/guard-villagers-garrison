package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** Area names: defaults, the smallest free number and one case-insensitive namespace with posts and routes. */
class TerritoryNamesTest {
    private static final UUID T = UUID.fromString("00000000-0000-0000-0000-0000000000f1");

    private static AreaEntry area(String name) {
        return new AreaEntry(UUID.randomUUID(), RectArea.of(0, 60, 0, 4, 70, 4), name);
    }

    private static Territory territory(List<AreaEntry> areas, List<Post> posts, List<PatrolRoute> routes) {
        return new Territory(T, "Gate", T, T, areas, posts, routes);
    }

    @Test
    void unnamedAreasGetAreaNInOrder() {
        Territory t = territory(List.of(area(""), area(""), area("")), List.of(), List.of());
        assertEquals(List.of("Area 1", "Area 2", "Area 3"), t.areas().stream().map(AreaEntry::name).toList());
    }

    @Test
    void defaultsSkipNamesInUseAnywhereInTheTerritory() {
        // "Area 1" is taken by a post and "area 3" by a route (case ignored); the blank areas fill the gaps.
        Territory t = territory(List.of(area(""), area("Area 2"), area("")),
                List.of(new Post(UUID.randomUUID(), BlockPos.ZERO, "Area 1")),
                List.of(new PatrolRoute(UUID.randomUUID(), "area 3", List.of(BlockPos.ZERO))));
        assertEquals(List.of("Area 4", "Area 2", "Area 5"), t.areas().stream().map(AreaEntry::name).toList());
    }

    @Test
    void defaultNameIsTheSmallestUnusedNumber() {
        Territory t = territory(List.of(area("Area 1"), area("Area 3"), area("Field")), List.of(), List.of());
        assertEquals("Area 2", t.defaultName(Territory.AREA_PREFIX));
        assertEquals("Area 1", territory(List.of(area("Area 2")), List.of(), List.of()).defaultName(Territory.AREA_PREFIX));
        assertEquals("Area 1", territory(List.of(), List.of(), List.of()).defaultName(Territory.AREA_PREFIX));
        // Posts and routes avoid area names too; a post saved without a name is shown (and counted) as "Post n".
        Territory mixed = territory(List.of(area("Post 2")), List.of(new Post(UUID.randomUUID(), BlockPos.ZERO)), List.of());
        assertEquals("Post 3", mixed.defaultName(Territory.POST_PREFIX));
    }

    @Test
    void namesAreUniqueIgnoringCaseAcrossAreasPostsAndRoutes() {
        AreaEntry field = area("Field");
        Post gate = new Post(UUID.randomUUID(), BlockPos.ZERO, "North gate");
        PatrolRoute wall = new PatrolRoute(UUID.randomUUID(), "Wall walk", List.of(BlockPos.ZERO));
        Territory t = territory(List.of(field, area("")), List.of(gate), List.of(wall));
        assertTrue(t.nameTaken("north GATE", field.id()), "area may not take a post's name");
        assertTrue(t.nameTaken("wall walk", field.id()), "area may not take a route's name");
        assertTrue(t.nameTaken("FIELD", gate.id()), "post may not take an area's name");
        assertTrue(t.nameTaken("area 1", wall.id()), "default area names count");
        assertFalse(t.nameTaken("field", field.id()), "renaming to its own name in another case is fine");
        assertFalse(t.nameTaken("Orchard", null));
    }

    @Test
    void oldSaveAreasWithoutNamesLoadWithDefaults() {
        Territory named = territory(List.of(area("Field"), area("Area 1")), List.of(), List.of());
        var json = Territory.CODEC.encodeStart(JsonOps.INSTANCE, named).getOrThrow().getAsJsonObject();
        // Strip the names as a save from before area names would have them.
        for (var e : json.getAsJsonArray("areas")) e.getAsJsonObject().remove("name");
        Territory loaded = Territory.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of("Area 1", "Area 2"), loaded.areas().stream().map(AreaEntry::name).toList());
        assertEquals(loaded, Territory.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(), "same names on every load");

        var entry = AreaEntry.CODEC.encodeStart(JsonOps.INSTANCE, area("x")).getOrThrow().getAsJsonObject();
        entry.remove("name");
        assertEquals("", AreaEntry.CODEC.parse(JsonOps.INSTANCE, entry).getOrThrow().name());
    }

    @Test
    void areaNameTravelsOverTheNetwork() {
        AreaEntry entry = area("Orchard");
        ByteBuf buf = Unpooled.buffer();
        AreaEntry.STREAM_CODEC.encode(buf, entry);
        assertEquals(entry, AreaEntry.STREAM_CODEC.decode(buf));
        assertThrows(RuntimeException.class, () -> AreaEntry.STREAM_CODEC.encode(Unpooled.buffer(), entry.withName("x".repeat(Limits.NAME_LENGTH + 1))));
    }
}
