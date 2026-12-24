package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** M4-S2: the camp record, its saved form and its in-memory territory view. */
class CampTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    private static Camp sample() {
        return new Camp(ID, GlobalPos.of(Level.END, new BlockPos(100, 64, -50)), RectArea.of(90, 62, -60, 110, 70, -40),
                List.of(new Post(UUID.randomUUID(), new BlockPos(101, 64, -50), "Camp post 1"),
                        new Post(UUID.randomUUID(), new BlockPos(95, 64, -45), "Gate")));
    }

    @Test
    void codecRoundTripJsonAndNbt() {
        Camp camp = sample();
        assertEquals(camp, Camp.CODEC.parse(JsonOps.INSTANCE, Camp.CODEC.encodeStart(JsonOps.INSTANCE, camp).getOrThrow()).getOrThrow());
        assertEquals(camp, Camp.CODEC.parse(NbtOps.INSTANCE, Camp.CODEC.encodeStart(NbtOps.INSTANCE, camp).getOrThrow()).getOrThrow());
        Map<UUID, Camp> map = Map.of(OWNER, camp);
        assertEquals(map, Camp.LENIENT_MAP.parse(JsonOps.INSTANCE, Camp.LENIENT_MAP.encodeStart(JsonOps.INSTANCE, map).getOrThrow()).getOrThrow());
        assertEquals(Level.END, camp.dimension());
    }

    @Test
    void campWithoutPostsLoadsAndBadPostsAreSkipped() {
        var json = Camp.CODEC.encodeStart(JsonOps.INSTANCE, sample()).getOrThrow().getAsJsonObject();
        var noPosts = json.deepCopy();
        noPosts.remove("posts");
        assertTrue(Camp.CODEC.parse(JsonOps.INSTANCE, noPosts).getOrThrow().posts().isEmpty());
        json.getAsJsonArray("posts").add(new com.google.gson.JsonPrimitive("junk"));
        assertEquals(2, Camp.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().posts().size(), "the bad post is skipped, the others stay");
    }

    @Test
    void malformedEntrySkippedOthersKept() {
        var map = Camp.LENIENT_MAP.encodeStart(JsonOps.INSTANCE, Map.of(OWNER, sample())).getOrThrow().getAsJsonArray();
        var noArea = map.get(0).deepCopy().getAsJsonObject();
        noArea.getAsJsonObject("camp").remove("area");
        noArea.addProperty("owner", UUID.randomUUID().toString());
        map.add(noArea);
        map.add(new com.google.gson.JsonPrimitive(7));
        assertEquals(java.util.Set.of(OWNER),
                Camp.LENIENT_MAP.parse(JsonOps.INSTANCE, map).getOrThrow().keySet());
    }

    @Test
    void viewIsATerritoryShapeOfTheCamp() {
        Camp camp = sample();
        Territory view = camp.view(OWNER);
        assertEquals(camp.id(), view.id());
        assertEquals(OWNER, view.ownerId());
        // Territory gives unnamed areas a default name; only the id and the shape matter here.
        assertEquals(List.of(camp.areaId()), view.areas().stream().map(AreaEntry::id).toList());
        assertEquals(List.of(camp.area()), view.areas().stream().map(AreaEntry::area).toList());
        assertEquals(camp.posts(), view.posts());
        assertTrue(view.routes().isEmpty());
        // The area id survives a redraw, so the AI keeps one id for the camp's area.
        assertEquals(camp.areaId(), camp.withArea(CircleArea.of(100, -50, 5, 60, 70)).areaId());
        assertNotEquals(camp.areaId(), camp.id());
        assertEquals(camp.posts().get(1), camp.post(camp.posts().get(1).id()).orElseThrow());
        assertTrue(camp.post(UUID.randomUUID()).isEmpty());
    }
}
